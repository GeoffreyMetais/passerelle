use axum::Router;
use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use http_body_util::BodyExt;
use passerelle_backend::build_app_with_limits;
use passerelle_backend::infrastructure::config::{
    Config, DEFAULT_MAX_ZIP_SIZE_BYTES, DataDirConfig,
};
use serde_json::{Value, json};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::time::Duration;
use tempfile::TempDir;
use tower::ServiceExt;

struct MultiUserTestEnv {
    _photos_dir: TempDir,
    _docs_dir: TempDir,
    _state_dir: TempDir,
    app: Router,
}

impl MultiUserTestEnv {
    async fn new_empty() -> Self {
        let photos_dir = TempDir::new().unwrap();
        let docs_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        std::fs::write(photos_dir.path().join("beach.txt"), b"sunny beach").unwrap();
        std::fs::write(docs_dir.path().join("secret.txt"), b"confidential").unwrap();

        let config = Config {
            bind_addr: SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0),
            data_dirs: vec![
                DataDirConfig {
                    name: Some("Photos".to_string()),
                    path: photos_dir.path().to_path_buf(),
                    is_read_only: false,
                },
                DataDirConfig {
                    name: Some("Docs".to_string()),
                    path: docs_dir.path().to_path_buf(),
                    is_read_only: false,
                },
            ],
            state_dir: state_dir.path().to_path_buf(),
            admin_username: "admin".to_string(),
            admin_password: None, // No env seeding -> requires first-run setup!
            jwt_secret: "test-hmac-secret-at-least-32-bytes-long!".to_string(),
            public_base_url: "https://s.domaine.fr".to_string(),
            base_path: String::new(),
            allowed_origins: vec!["http://localhost:3000".to_string()],
            max_zip_size_bytes: DEFAULT_MAX_ZIP_SIZE_BYTES,
            search_index_refresh_secs: 0,
            ..Config::default()
        };

        let app = build_app_with_limits(&config, 100, 100, Duration::from_secs(60))
            .await
            .unwrap();

        Self {
            _photos_dir: photos_dir,
            _docs_dir: docs_dir,
            _state_dir: state_dir,
            app,
        }
    }

    async fn send(&self, req: Request<Body>) -> (StatusCode, Value) {
        let resp = self.app.clone().oneshot(req).await.unwrap();
        let status = resp.status();
        let bytes = resp.into_body().collect().await.unwrap().to_bytes();
        let value = serde_json::from_slice(&bytes).unwrap_or(Value::Null);
        (status, value)
    }

    async fn json_req(
        &self,
        method: &str,
        uri: &str,
        token: Option<&str>,
        body: Option<Value>,
    ) -> (StatusCode, Value) {
        let mut builder = Request::builder().method(method).uri(uri);
        if let Some(t) = token {
            builder = builder.header(header::AUTHORIZATION, format!("Bearer {t}"));
        }
        let req = match body {
            Some(b) => builder
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(b.to_string()))
                .unwrap(),
            None => builder.body(Body::empty()).unwrap(),
        };
        self.send(req).await
    }
}

#[tokio::test]
async fn first_run_setup_then_invite_rbac_shares_and_lifecycle() {
    let env = MultiUserTestEnv::new_empty().await;

    // 1. Fresh DB needs setup
    let (status, body) = env.json_req("GET", "/api/v1/auth/status", None, None).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["needsSetup"], true);

    // 2. Register first admin
    let (status, admin_auth) = env
        .json_req(
            "POST",
            "/api/v1/auth/setup",
            None,
            Some(json!({
                "username": "superadmin",
                "password": "AdminPassword123!",
                "deviceName": "SetupBrowser"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let admin_token = admin_auth["accessToken"].as_str().unwrap().to_string();
    assert_eq!(admin_auth["user"]["username"], "superadmin");
    assert_eq!(admin_auth["user"]["role"], "admin");

    // 3. Setup is now closed
    let (status, body) = env.json_req("GET", "/api/v1/auth/status", None, None).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["needsSetup"], false);

    let (status, body) = env
        .json_req(
            "POST",
            "/api/v1/auth/setup",
            None,
            Some(json!({
                "username": "secondadmin",
                "password": "AnotherPassword123!"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::CONFLICT);
    assert_eq!(body["code"], "SETUP_ALREADY_COMPLETED");

    // 4. Admin creates a one-time invite for a standard user with read-only access to "Photos"
    let (status, invite) = env
        .json_req(
            "POST",
            "/api/v1/users/invites",
            Some(&admin_token),
            Some(json!({
                "role": "user",
                "rootPermissions": [{ "rootName": "Photos", "canWrite": false }],
                "expiresInSeconds": 3600
            })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let invite_token = invite["token"].as_str().unwrap().to_string();

    // Preview invite (public)
    let (status, preview) = env
        .json_req(
            "GET",
            &format!("/api/v1/invites/{invite_token}"),
            None,
            None,
        )
        .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(preview["role"], "user");
    assert_eq!(preview["rootPermissions"][0]["rootName"], "Photos");

    // Accept invite
    let (status, alice_auth) = env
        .json_req(
            "POST",
            &format!("/api/v1/invites/{invite_token}/accept"),
            None,
            Some(json!({
                "username": "alice",
                "password": "AlicePassword123!",
                "deviceName": "AlicePhone"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let alice_token = alice_auth["accessToken"].as_str().unwrap().to_string();
    let alice_id = alice_auth["user"]["id"].as_str().unwrap().to_string();
    assert_eq!(alice_auth["user"]["role"], "user");

    // Reusing invite fails with 410 INVITE_ALREADY_USED
    let (status, err) = env
        .json_req(
            "POST",
            &format!("/api/v1/invites/{invite_token}/accept"),
            None,
            Some(json!({
                "username": "bob",
                "password": "BobPassword123!"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::GONE);
    assert_eq!(err["code"], "INVITE_ALREADY_USED");

    // 5. RBAC: Alice cannot access admin endpoints
    let (status, _) = env
        .json_req("GET", "/api/v1/users", Some(&alice_token), None)
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let (status, _) = env
        .json_req("GET", "/api/v1/roots", Some(&alice_token), None)
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // 6. RBAC: Alice only sees "Photos" at virtual root and cannot read "Docs"
    let (status, root_listing) = env
        .json_req("GET", "/api/v1/files?path=", Some(&alice_token), None)
        .await;
    assert_eq!(status, StatusCode::OK);
    let entries = root_listing["entries"].as_array().unwrap();
    assert_eq!(entries.len(), 1);
    assert_eq!(entries[0]["name"], "Photos");
    assert_eq!(entries[0]["isWritable"], false);

    let (status, _) = env
        .json_req("GET", "/api/v1/files?path=Docs", Some(&alice_token), None)
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // Alice cannot rename in read-only Photos
    let (status, err) = env
        .json_req(
            "POST",
            "/api/v1/files/rename",
            Some(&alice_token),
            Some(json!({ "path": "Photos/beach.txt", "newName": "sand.txt" })),
        )
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    assert_eq!(err["code"], "READ_ONLY");

    // 7. Share ownership: Admin & Alice create shares
    let (status, admin_share) = env
        .json_req(
            "POST",
            "/api/v1/shares",
            Some(&admin_token),
            Some(json!({ "relativePath": "Docs/secret.txt", "customSlug": "admin-doc" })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let admin_share_id = admin_share["id"].as_str().unwrap().to_string();

    let (status, alice_share) = env
        .json_req(
            "POST",
            "/api/v1/shares",
            Some(&alice_token),
            Some(json!({ "relativePath": "Photos/beach.txt", "customSlug": "alice-beach" })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    assert_eq!(alice_share["createdByUsername"], "alice");

    // Alice cannot create a share on Docs
    let (status, _) = env
        .json_req(
            "POST",
            "/api/v1/shares",
            Some(&alice_token),
            Some(json!({ "relativePath": "Docs/secret.txt" })),
        )
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // Alice lists only her own share
    let (status, alice_shares) = env
        .json_req("GET", "/api/v1/shares", Some(&alice_token), None)
        .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(alice_shares["shares"].as_array().unwrap().len(), 1);
    assert_eq!(alice_shares["shares"][0]["slug"], "alice-beach");

    // Alice cannot delete Admin's share
    let (status, _) = env
        .json_req(
            "DELETE",
            &format!("/api/v1/shares/{admin_share_id}"),
            Some(&alice_token),
            None,
        )
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // Admin sees both shares
    let (status, all_shares) = env
        .json_req("GET", "/api/v1/shares", Some(&admin_token), None)
        .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(all_shares["shares"].as_array().unwrap().len(), 2);

    // 8. Disabling Alice revokes her sessions immediately but keeps her public share active
    let (status, _) = env
        .json_req(
            "PATCH",
            &format!("/api/v1/users/{alice_id}"),
            Some(&admin_token),
            Some(json!({ "isActive": false })),
        )
        .await;
    assert_eq!(status, StatusCode::OK);

    let (status, _) = env
        .json_req("GET", "/api/v1/auth/me", Some(&alice_token), None)
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    let (status, _) = env.json_req("GET", "/alice-beach", None, None).await;
    assert_eq!(status, StatusCode::OK);

    // 9. Deleting Alice deletes her shares too
    let (status, _) = env
        .json_req(
            "DELETE",
            &format!("/api/v1/users/{alice_id}"),
            Some(&admin_token),
            None,
        )
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    let (status, _) = env.json_req("GET", "/alice-beach", None, None).await;
    assert_eq!(status, StatusCode::NOT_FOUND);
}

#[tokio::test]
async fn sessions_list_revoke_and_password_change_and_reset() {
    let env = MultiUserTestEnv::new_empty().await;

    let (status, admin_auth) = env
        .json_req(
            "POST",
            "/api/v1/auth/setup",
            None,
            Some(json!({
                "username": "admin",
                "password": "AdminPassword123!",
                "deviceName": "Desktop"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let token1 = admin_auth["accessToken"].as_str().unwrap().to_string();

    // Second login on another device
    let (status, login2) = env
        .json_req(
            "POST",
            "/api/v1/auth/login",
            None,
            Some(json!({
                "username": "admin",
                "password": "AdminPassword123!",
                "deviceName": "Mobile"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::OK);
    let token2 = login2["accessToken"].as_str().unwrap().to_string();

    // List sessions from token1
    let (status, sessions_res) = env
        .json_req("GET", "/api/v1/auth/sessions", Some(&token1), None)
        .await;
    assert_eq!(status, StatusCode::OK);
    let sessions = sessions_res["sessions"].as_array().unwrap();
    assert_eq!(sessions.len(), 2);

    let other_session_id = sessions.iter().find(|s| s["isCurrent"] == false).unwrap()["id"]
        .as_str()
        .unwrap()
        .to_string();

    // Revoke other session
    let (status, _) = env
        .json_req(
            "DELETE",
            &format!("/api/v1/auth/sessions/{other_session_id}"),
            Some(&token1),
            None,
        )
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    // token2 is immediately rejected
    let (status, _) = env
        .json_req("GET", "/api/v1/auth/me", Some(&token2), None)
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // Change password succeeds and keeps current session valid
    let (status, _) = env
        .json_req(
            "POST",
            "/api/v1/auth/password",
            Some(&token1),
            Some(json!({
                "currentPassword": "AdminPassword123!",
                "newPassword": "NewAdminPassword456!"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    let (status, _) = env
        .json_req("GET", "/api/v1/auth/me", Some(&token1), None)
        .await;
    assert_eq!(status, StatusCode::OK);
}

#[tokio::test]
async fn revoke_other_sessions_signs_out_all_other_devices_but_keeps_current() {
    let env = MultiUserTestEnv::new_empty().await;

    let (status, admin_auth) = env
        .json_req(
            "POST",
            "/api/v1/auth/setup",
            None,
            Some(json!({
                "username": "admin",
                "password": "AdminPassword123!",
                "deviceName": "Desktop"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let token_desktop = admin_auth["accessToken"].as_str().unwrap().to_string();

    let (status, login_mobile) = env
        .json_req(
            "POST",
            "/api/v1/auth/login",
            None,
            Some(json!({
                "username": "admin",
                "password": "AdminPassword123!",
                "deviceName": "Mobile"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::OK);
    let token_mobile = login_mobile["accessToken"].as_str().unwrap().to_string();

    let (status, login_tablet) = env
        .json_req(
            "POST",
            "/api/v1/auth/login",
            None,
            Some(json!({
                "username": "admin",
                "password": "AdminPassword123!",
                "deviceName": "Tablet"
            })),
        )
        .await;
    assert_eq!(status, StatusCode::OK);
    let token_tablet = login_tablet["accessToken"].as_str().unwrap().to_string();

    let (status, sessions_before) = env
        .json_req("GET", "/api/v1/auth/sessions", Some(&token_desktop), None)
        .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(sessions_before["sessions"].as_array().unwrap().len(), 3);

    // Revoke all other devices from Desktop
    let (status, _) = env
        .json_req(
            "DELETE",
            "/api/v1/auth/sessions",
            Some(&token_desktop),
            None,
        )
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    // Mobile and Tablet are immediately signed out
    let (status, _) = env
        .json_req("GET", "/api/v1/auth/me", Some(&token_mobile), None)
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    let (status, _) = env
        .json_req("GET", "/api/v1/auth/me", Some(&token_tablet), None)
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // Desktop remains signed in and is the only active session
    let (status, sessions_after) = env
        .json_req("GET", "/api/v1/auth/sessions", Some(&token_desktop), None)
        .await;
    assert_eq!(status, StatusCode::OK);
    let remaining = sessions_after["sessions"].as_array().unwrap();
    assert_eq!(remaining.len(), 1);
    assert_eq!(remaining[0]["isCurrent"], true);
}
