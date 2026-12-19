mod common;

use axum::Router;
use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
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

struct MultiRootEnv {
    _ro_dir: TempDir,
    _rw_a_dir: TempDir,
    _rw_b_dir: TempDir,
    _outside_dir: TempDir,
    _state_dir: TempDir,
    app: Router,
}

impl MultiRootEnv {
    async fn new() -> Self {
        let ro_dir = TempDir::new().unwrap();
        let rw_a_dir = TempDir::new().unwrap();
        let rw_b_dir = TempDir::new().unwrap();
        let outside_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        std::fs::create_dir_all(ro_dir.path().join("Sub")).unwrap();
        std::fs::write(ro_dir.path().join("ro_file.txt"), b"from-ro").unwrap();
        std::fs::write(ro_dir.path().join("Sub").join("nested.txt"), b"nested-ro").unwrap();

        let outside_secret = outside_dir.path().join("secret.txt");
        std::fs::write(&outside_secret, b"top-secret").unwrap();
        #[cfg(unix)]
        std::os::unix::fs::symlink(
            &outside_secret,
            ro_dir.path().join("Sub").join("escape_link"),
        )
        .unwrap();

        std::fs::create_dir_all(rw_a_dir.path().join("Album")).unwrap();
        std::fs::write(rw_a_dir.path().join("Album").join("pic.txt"), b"pic-data").unwrap();
        std::fs::write(rw_a_dir.path().join("root_a.txt"), b"a-data").unwrap();

        std::fs::create_dir_all(rw_b_dir.path().join("Dest")).unwrap();

        let config = Config {
            bind_addr: SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0),
            data_dirs: vec![
                DataDirConfig {
                    name: Some("ReadOnlyRoot".to_string()),
                    path: ro_dir.path().to_path_buf(),
                    is_read_only: true,
                },
                DataDirConfig {
                    name: Some("WorkA".to_string()),
                    path: rw_a_dir.path().to_path_buf(),
                    is_read_only: false,
                },
                DataDirConfig {
                    name: Some("WorkB".to_string()),
                    path: rw_b_dir.path().to_path_buf(),
                    is_read_only: false,
                },
            ],
            state_dir: state_dir.path().to_path_buf(),
            admin_username: "admin".to_string(),
            admin_password: Some("super-admin-password".to_string()),
            jwt_secret: "test-hmac-secret-at-least-32-bytes-long!".to_string(),
            public_base_url: "https://s.domaine.fr".to_string(),
            base_path: String::new(),
            allowed_origins: vec!["http://localhost:3000".to_string()],
            max_zip_size_bytes: DEFAULT_MAX_ZIP_SIZE_BYTES,
            search_index_refresh_secs: 0,
            ..Config::default()
        };

        let app = build_app_with_limits(&config, 50, 50, Duration::from_secs(60))
            .await
            .unwrap();

        Self {
            _ro_dir: ro_dir,
            _rw_a_dir: rw_a_dir,
            _rw_b_dir: rw_b_dir,
            _outside_dir: outside_dir,
            _state_dir: state_dir,
            app,
        }
    }

    async fn send(&self, req: Request<Body>) -> (StatusCode, Vec<u8>) {
        let resp = self.app.clone().oneshot(req).await.unwrap();
        let status = resp.status();
        let bytes = resp
            .into_body()
            .collect()
            .await
            .unwrap()
            .to_bytes()
            .to_vec();
        (status, bytes)
    }

    async fn login(&self) -> String {
        let req = Request::builder()
            .method("POST")
            .uri("/api/v1/auth/login")
            .header(header::CONTENT_TYPE, "application/json")
            .body(Body::from(
                json!({
                    "username": "admin",
                    "password": "super-admin-password",
                    "deviceName": "MutationTest"
                })
                .to_string(),
            ))
            .unwrap();
        let (status, bytes) = self.send(req).await;
        assert_eq!(status, StatusCode::OK);
        let v: Value = serde_json::from_slice(&bytes).unwrap();
        v["accessToken"].as_str().unwrap().to_string()
    }
}

async fn post_json(env: &TestEnv, token: &str, uri: &str, payload: Value) -> (StatusCode, Value) {
    let req = Request::builder()
        .method("POST")
        .uri(uri)
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(payload.to_string()))
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    let body = serde_json::from_slice(&bytes).unwrap_or(Value::Null);
    (status, body)
}

async fn create_share(env: &TestEnv, token: &str, path: &str, slug: &str) -> Value {
    let (status, body) = post_json(
        env,
        token,
        "/api/v1/shares",
        json!({
            "relativePath": path,
            "customSlug": slug
        }),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED);
    body
}

#[tokio::test]
async fn rename_syncs_exact_and_descendant_shares_handles_overwrite_and_invalidates_caches() {
    let env = TestEnv::new().await;
    let (token, _) = env.login().await;

    // Warm thumbnail cache and search index
    let thumb_req = Request::builder()
        .uri("/api/v1/files/thumbnail?path=Photos/Vacances/plage.png")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(thumb_req).await;
    assert_eq!(status, StatusCode::OK);

    // Create shares on the folder AND on a descendant file inside it
    let folder_share = create_share(&env, &token, "Photos/Vacances", "vacances-dir").await;
    let file_share = create_share(
        &env,
        &token,
        "Photos/Vacances/Japon/kyoto.txt",
        "kyoto-file",
    )
    .await;

    // Validation errors on newName
    for bad_name in ["", "   ", ".", "..", "a/b", "a\\b", "a\0b"] {
        let (status, body) = post_json(
            &env,
            &token,
            "/api/v1/files/rename",
            json!({ "path": "readme.txt", "newName": bad_name }),
        )
        .await;
        assert_eq!(status, StatusCode::BAD_REQUEST, "failed on {bad_name:?}");
        assert_eq!(body["code"], "VALIDATION_ERROR");
    }

    // Cannot rename root folder itself ("")
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/rename",
        json!({ "path": "", "newName": "nope" }),
    )
    .await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert_eq!(body["code"], "INVALID_OPERATION");

    // Rename directory "Photos/Vacances" -> "Photos/Trips"
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/rename",
        json!({ "path": "Photos/Vacances", "newName": "Trips" }),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["entry"]["name"], "Trips");
    assert_eq!(body["entry"]["path"], "Photos/Trips");
    assert_eq!(body["entry"]["isWritable"], true);
    assert_eq!(body["updatedShareCount"], 2);

    // Check share synchronization
    let list_req = Request::builder()
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (_, _, bytes) = env.send(list_req).await;
    let shares: Value = serde_json::from_slice(&bytes).unwrap();
    let all = shares["shares"].as_array().unwrap();
    let updated_folder = all.iter().find(|s| s["id"] == folder_share["id"]).unwrap();
    let updated_file = all.iter().find(|s| s["id"] == file_share["id"]).unwrap();
    assert_eq!(updated_folder["relativePath"], "Photos/Trips");
    assert_eq!(updated_folder["targetName"], "Trips");
    assert_eq!(updated_file["relativePath"], "Photos/Trips/Japon/kyoto.txt");
    assert_eq!(updated_file["targetName"], "kyoto.txt");

    // Public download through synced share still works!
    let dl_req = Request::builder()
        .uri("/d/kyoto-file")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(dl_req).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(bytes, b"Kyoto temple");

    // Search index reflects the new path immediately
    let search_req = Request::builder()
        .uri("/api/v1/files/search?q=Trips/Japon%20kyoto")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(search_req).await;
    assert_eq!(status, StatusCode::OK);
    let search: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(search["totalCount"], 1);
    assert_eq!(search["results"][0]["path"], "Photos/Trips/Japon/kyoto.txt");

    // Conflict when target exists and overwrite=false
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/rename",
        json!({ "path": "Photos/Trips/notes.txt", "newName": "plage.png" }),
    )
    .await;
    assert_eq!(status, StatusCode::CONFLICT);
    assert_eq!(body["code"], "ALREADY_EXISTS");

    // Type mismatch when overwrite=true (file over dir) -> 400 INVALID_OPERATION
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/rename",
        json!({ "path": "Photos/Trips/notes.txt", "newName": "Japon", "overwrite": true }),
    )
    .await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert_eq!(body["code"], "INVALID_OPERATION");

    // Same-type overwrite (file over file) -> 200 OK
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/rename",
        json!({ "path": "Photos/Trips/notes.txt", "newName": "plage.png", "overwrite": true }),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["entry"]["name"], "plage.png");
}

#[tokio::test]
async fn delete_preview_and_delete_revoke_shares_and_respect_preconditions() {
    let env = TestEnv::new().await;
    let (token, _) = env.login().await;

    let _s1 = create_share(&env, &token, "Photos/Vacances", "vacances-s").await;
    let _s2 = create_share(&env, &token, "Photos/Vacances/Japon/kyoto.txt", "kyoto-s").await;
    let _s3 = create_share(&env, &token, "readme.txt", "readme-s").await;

    // Revoke s3 so it must NOT be counted in delete-preview
    let patch_req = Request::builder()
        .method("PATCH")
        .uri(format!("/api/v1/shares/{}", _s3["id"].as_str().unwrap()))
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(json!({ "isRevoked": true }).to_string()))
        .unwrap();
    let (status, _, _) = env.send(patch_req).await;
    assert_eq!(status, StatusCode::OK);

    // delete-preview on Photos/Vacances + readme.txt -> counts s1 and s2 (2 active, not s3, no double count)
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/delete-preview",
        json!({
            "paths": [
                "Photos/Vacances",
                "Photos/Vacances/Japon/kyoto.txt",
                "readme.txt"
            ]
        }),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["affectedShareCount"], 2);

    // Pre-validation failure (one missing path) must NOT delete the valid sibling
    let (status, _) = post_json(
        &env,
        &token,
        "/api/v1/files/delete",
        json!({ "paths": ["readme.txt", "does-not-exist.txt"] }),
    )
    .await;
    assert_eq!(status, StatusCode::NOT_FOUND);

    // Verify readme.txt still exists
    let dl_req = Request::builder()
        .uri("/api/v1/files/download?path=readme.txt")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(dl_req).await;
    assert_eq!(status, StatusCode::OK);

    // Cannot delete root folder
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/delete",
        json!({ "paths": [""] }),
    )
    .await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert_eq!(body["code"], "INVALID_OPERATION");

    // Delete Photos/Vacances -> deletes directory recursively and revokes s1 and s2
    let (status, body) = post_json(
        &env,
        &token,
        "/api/v1/files/delete",
        json!({ "paths": ["Photos/Vacances"] }),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["deletedCount"], 1);
    assert_eq!(body["revokedShareCount"], 2);

    // Revoked public share now returns 410 Gone
    let dl_revoked = Request::builder()
        .uri("/d/kyoto-s")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(dl_revoked).await;
    assert_eq!(status, StatusCode::GONE);
}

#[tokio::test]
async fn copy_and_move_across_roots_enforce_read_only_cycles_and_share_sync() {
    let env = MultiRootEnv::new().await;
    let token = env.login().await;

    // 1. Copy from read-only root to writable WorkA -> 200 OK (skips escaping symlink!)
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/copy")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "paths": ["ReadOnlyRoot/Sub"],
                "destinationDir": "WorkA"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let copied: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(copied["entries"].as_array().unwrap().len(), 1);
    assert_eq!(copied["entries"][0]["path"], "WorkA/Sub");
    assert_eq!(copied["entries"][0]["isWritable"], true);

    // Verify nested.txt was copied, and escaping symlink was skipped
    let list_req = Request::builder()
        .uri("/api/v1/files?path=WorkA/Sub")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, bytes) = env.send(list_req).await;
    assert_eq!(status, StatusCode::OK);
    let sub_list: Value = serde_json::from_slice(&bytes).unwrap();
    let names: Vec<&str> = sub_list["entries"]
        .as_array()
        .unwrap()
        .iter()
        .map(|e| e["name"].as_str().unwrap())
        .collect();
    assert!(names.contains(&"nested.txt"));
    assert!(!names.contains(&"escape_link"));

    // 2. Copy into ReadOnlyRoot or virtual multi-root ("") -> 403 READ_ONLY
    for dest in ["ReadOnlyRoot", ""] {
        let req = Request::builder()
            .method("POST")
            .uri("/api/v1/files/copy")
            .header(header::AUTHORIZATION, format!("Bearer {token}"))
            .header(header::CONTENT_TYPE, "application/json")
            .body(Body::from(
                json!({
                    "paths": ["WorkA/root_a.txt"],
                    "destinationDir": dest
                })
                .to_string(),
            ))
            .unwrap();
        let (status, bytes) = env.send(req).await;
        assert_eq!(status, StatusCode::FORBIDDEN, "dest={dest:?}");
        let err: Value = serde_json::from_slice(&bytes).unwrap();
        assert_eq!(err["code"], "READ_ONLY");
    }

    // 3. Copy directory into itself -> 400 INVALID_OPERATION
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/copy")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "paths": ["WorkA/Album"],
                "destinationDir": "WorkA/Album"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "INVALID_OPERATION");

    // 4. Move from ReadOnlyRoot -> 403 READ_ONLY
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/move")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "paths": ["ReadOnlyRoot/ro_file.txt"],
                "destinationDir": "WorkB/Dest"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "READ_ONLY");

    // 5. Cannot rename/delete/move a root folder itself in multi-root mode
    for (uri, payload) in [
        (
            "/api/v1/files/rename",
            json!({ "path": "WorkA", "newName": "WorkZ" }),
        ),
        ("/api/v1/files/delete", json!({ "paths": ["WorkA"] })),
        (
            "/api/v1/files/move",
            json!({ "paths": ["WorkA"], "destinationDir": "WorkB/Dest" }),
        ),
    ] {
        let req = Request::builder()
            .method("POST")
            .uri(uri)
            .header(header::AUTHORIZATION, format!("Bearer {token}"))
            .header(header::CONTENT_TYPE, "application/json")
            .body(Body::from(payload.to_string()))
            .unwrap();
        let (status, bytes) = env.send(req).await;
        assert_eq!(status, StatusCode::BAD_REQUEST, "uri={uri}");
        let err: Value = serde_json::from_slice(&bytes).unwrap();
        assert_eq!(err["code"], "INVALID_OPERATION");
    }

    // 6. Create share on WorkA/Album/pic.txt, then move WorkA/Album -> WorkB/Dest
    let share_req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "WorkA/Album/pic.txt",
                "customSlug": "moved-pic"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _) = env.send(share_req).await;
    assert_eq!(status, StatusCode::CREATED);

    let move_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/move")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "paths": ["WorkA/Album"],
                "destinationDir": "WorkB/Dest"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(move_req).await;
    assert_eq!(status, StatusCode::OK);
    let moved: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(moved["updatedShareCount"], 1);
    assert_eq!(moved["entries"][0]["path"], "WorkB/Dest/Album");

    // Public download via share works at new location
    let dl_req = Request::builder()
        .uri("/d/moved-pic")
        .body(Body::empty())
        .unwrap();
    let (status, bytes) = env.send(dl_req).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(bytes, b"pic-data");
}

fn build_multipart_body(boundary: &str, parts: &[(&str, Option<&str>, &[u8])]) -> Vec<u8> {
    let mut body = Vec::new();
    for (name, filename, content) in parts {
        body.extend_from_slice(format!("--{boundary}\r\n").as_bytes());
        if let Some(fname) = filename {
            body.extend_from_slice(
                format!(
                    "Content-Disposition: form-data; name=\"{name}\"; filename=\"{fname}\"\r\nContent-Type: application/octet-stream\r\n\r\n"
                )
                .as_bytes(),
            );
        } else {
            body.extend_from_slice(
                format!("Content-Disposition: form-data; name=\"{name}\"\r\n\r\n").as_bytes(),
            );
        }
        body.extend_from_slice(content);
        body.extend_from_slice(b"\r\n");
    }
    body.extend_from_slice(format!("--{boundary}--\r\n").as_bytes());
    body
}

#[tokio::test]
async fn mkdir_creates_folder_and_enforces_constraints() {
    let env = MultiRootEnv::new().await;
    let token = env.login().await;

    // 1. Create folder in WorkA -> 201 Created
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/mkdir")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({ "parentPath": "WorkA", "name": "NewFolder2026" }).to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);
    let body: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(body["entry"]["path"], "WorkA/NewFolder2026");
    assert_eq!(body["entry"]["isDirectory"], true);
    assert!(env._rw_a_dir.path().join("NewFolder2026").is_dir());

    // 2. Duplicate -> 409 ALREADY_EXISTS
    let dup_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/mkdir")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({ "parentPath": "WorkA", "name": "NewFolder2026" }).to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(dup_req).await;
    assert_eq!(status, StatusCode::CONFLICT);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "ALREADY_EXISTS");

    // 3. Read-only root & virtual multi-root -> 403 READ_ONLY
    for parent in ["ReadOnlyRoot", ""] {
        let ro_req = Request::builder()
            .method("POST")
            .uri("/api/v1/files/mkdir")
            .header(header::AUTHORIZATION, format!("Bearer {token}"))
            .header(header::CONTENT_TYPE, "application/json")
            .body(Body::from(
                json!({ "parentPath": parent, "name": "Blocked" }).to_string(),
            ))
            .unwrap();
        let (status, bytes) = env.send(ro_req).await;
        assert_eq!(status, StatusCode::FORBIDDEN, "parent={parent}");
        let err: Value = serde_json::from_slice(&bytes).unwrap();
        assert_eq!(err["code"], "READ_ONLY");
    }

    // 4. Invalid name / traversal -> 400
    let bad_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/mkdir")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({ "parentPath": "WorkA", "name": "../escape" }).to_string(),
        ))
        .unwrap();
    let (status, _) = env.send(bad_req).await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
}

#[tokio::test]
async fn upload_streams_multiple_files_handles_overwrite_and_rejects_ro() {
    let env = MultiRootEnv::new().await;
    let token = env.login().await;
    let boundary = "----PasserelleTestBoundary";

    // 1. Multi-file upload into WorkA -> 201 Created
    let body = build_multipart_body(
        boundary,
        &[
            ("destinationDir", None, b"WorkA"),
            ("overwrite", None, b"false"),
            ("file", Some("first.txt"), b"hello-1"),
            ("file", Some("second.txt"), b"hello-2"),
        ],
    );
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(body))
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);
    let resp: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(resp["entries"].as_array().unwrap().len(), 2);
    assert_eq!(
        std::fs::read(env._rw_a_dir.path().join("first.txt")).unwrap(),
        b"hello-1"
    );
    assert_eq!(
        std::fs::read(env._rw_a_dir.path().join("second.txt")).unwrap(),
        b"hello-2"
    );

    // 2. Duplicate without overwrite -> 409 ALREADY_EXISTS
    let dup_body = build_multipart_body(
        boundary,
        &[
            ("destinationDir", None, b"WorkA"),
            ("file", Some("first.txt"), b"new-content"),
        ],
    );
    let dup_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(dup_body))
        .unwrap();
    let (status, bytes) = env.send(dup_req).await;
    assert_eq!(status, StatusCode::CONFLICT);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "ALREADY_EXISTS");

    // 3. Duplicate with overwrite=true -> 201 Created and replaces content
    let ov_body = build_multipart_body(
        boundary,
        &[
            ("destinationDir", None, b"WorkA"),
            ("overwrite", None, b"true"),
            ("file", Some("first.txt"), b"overwritten-1"),
        ],
    );
    let ov_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(ov_body))
        .unwrap();
    let (status, _) = env.send(ov_req).await;
    assert_eq!(status, StatusCode::CREATED);
    assert_eq!(
        std::fs::read(env._rw_a_dir.path().join("first.txt")).unwrap(),
        b"overwritten-1"
    );

    // 4. Reject upload to ReadOnlyRoot -> 403 READ_ONLY
    let ro_body = build_multipart_body(
        boundary,
        &[
            ("destinationDir", None, b"ReadOnlyRoot"),
            ("file", Some("blocked.txt"), b"nope"),
        ],
    );
    let ro_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(ro_body))
        .unwrap();
    let (status, bytes) = env.send(ro_req).await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "READ_ONLY");

    // 5. Reject traversal filename -> 400
    let bad_body = build_multipart_body(
        boundary,
        &[
            ("destinationDir", None, b"WorkA"),
            ("file", Some("../evil.txt"), b"evil"),
        ],
    );
    let bad_req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(bad_body))
        .unwrap();
    let (status, _) = env.send(bad_req).await;
    assert_eq!(status, StatusCode::BAD_REQUEST);
    assert!(!env._rw_a_dir.path().join("evil.txt").exists());
}

#[tokio::test]
async fn upload_enforces_max_size_and_cleans_up_temp_files() {
    let data_dir = TempDir::new().unwrap();
    let state_dir = TempDir::new().unwrap();
    let config = Config {
        bind_addr: SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0),
        data_dirs: vec![DataDirConfig {
            name: None,
            path: data_dir.path().to_path_buf(),
            is_read_only: false,
        }],
        state_dir: state_dir.path().to_path_buf(),
        admin_username: "admin".to_string(),
        admin_password: Some("super-admin-password".to_string()),
        jwt_secret: "test-hmac-secret-at-least-32-bytes-long!".to_string(),
        public_base_url: "https://s.domaine.fr".to_string(),
        base_path: String::new(),
        allowed_origins: vec!["http://localhost:3000".to_string()],
        max_zip_size_bytes: DEFAULT_MAX_ZIP_SIZE_BYTES,
        max_upload_size_bytes: 10,
        max_text_size_bytes: 16,
        search_index_refresh_secs: 0,
        ..Config::default()
    };
    let app = build_app_with_limits(&config, 50, 50, Duration::from_secs(60))
        .await
        .unwrap();

    let login_req = Request::builder()
        .method("POST")
        .uri("/api/v1/auth/login")
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({ "username": "admin", "password": "super-admin-password" }).to_string(),
        ))
        .unwrap();
    let resp = app.clone().oneshot(login_req).await.unwrap();
    let login_json: Value =
        serde_json::from_slice(&resp.into_body().collect().await.unwrap().to_bytes()).unwrap();
    let token = login_json["accessToken"].as_str().unwrap().to_string();

    let boundary = "----PasserelleLimitBoundary";
    let body = build_multipart_body(boundary, &[("file", Some("big.txt"), b"0123456789abcdef")]);
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(body))
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::PAYLOAD_TOO_LARGE);
    let remaining: Vec<_> = std::fs::read_dir(data_dir.path()).unwrap().collect();
    assert!(
        remaining.is_empty(),
        "Expected no leftover files or .tmp files, found {remaining:?}"
    );
}

#[tokio::test]
async fn text_content_get_and_put_handle_utf8_conflict_and_readonly() {
    let env = MultiRootEnv::new().await;
    let token = env.login().await;

    // Seed a binary file to ensure GET rejects non-UTF-8
    std::fs::write(
        env._rw_a_dir.path().join("bin.dat"),
        [0xff, 0xfe, 0x00, 0x80],
    )
    .unwrap();

    // 1. GET text file
    let get_req = Request::builder()
        .uri("/api/v1/files/content?path=WorkA/root_a.txt")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, bytes) = env.send(get_req).await;
    assert_eq!(status, StatusCode::OK);
    let doc: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(doc["content"], "a-data");
    assert_eq!(doc["isWritable"], true);
    let modified_at = doc["modifiedAt"].as_str().unwrap().to_string();

    // 2. GET binary file -> 400 INVALID_OPERATION
    let bin_req = Request::builder()
        .uri("/api/v1/files/content?path=WorkA/bin.dat")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _) = env.send(bin_req).await;
    assert_eq!(status, StatusCode::BAD_REQUEST);

    // 3. PUT with stale expectedModifiedAt -> 409 CONFLICT
    let conflict_req = Request::builder()
        .method("PUT")
        .uri("/api/v1/files/content")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "path": "WorkA/root_a.txt",
                "content": "stale update",
                "expectedModifiedAt": "2020-01-01T00:00:00Z"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(conflict_req).await;
    assert_eq!(status, StatusCode::CONFLICT);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "CONFLICT");

    // 4. PUT with matching expectedModifiedAt -> 200 OK
    let save_req = Request::builder()
        .method("PUT")
        .uri("/api/v1/files/content")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "path": "WorkA/root_a.txt",
                "content": "fresh content\n",
                "expectedModifiedAt": modified_at
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _) = env.send(save_req).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        std::fs::read_to_string(env._rw_a_dir.path().join("root_a.txt")).unwrap(),
        "fresh content\n"
    );

    // 5. PUT on ReadOnlyRoot -> 403 READ_ONLY
    let ro_req = Request::builder()
        .method("PUT")
        .uri("/api/v1/files/content")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "path": "ReadOnlyRoot/ro_file.txt",
                "content": "blocked"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, bytes) = env.send(ro_req).await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "READ_ONLY");
}

fn build_tracked_multipart_body(
    destination_dir: &str,
    file_size: usize,
) -> (
    String,
    Body,
    usize,
    std::sync::Arc<std::sync::atomic::AtomicUsize>,
) {
    use futures::StreamExt as _;
    use std::sync::Arc;
    use std::sync::atomic::{AtomicUsize, Ordering};

    let boundary = "----passerelle-drain-test-boundary";
    let mut payload = Vec::with_capacity(file_size + 512);
    payload.extend_from_slice(
        format!(
            "--{boundary}\r\nContent-Disposition: form-data; name=\"destinationDir\"\r\n\r\n{destination_dir}\r\n"
        )
        .as_bytes(),
    );
    payload.extend_from_slice(
        format!(
            "--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.txt\"\r\nContent-Type: text/plain\r\n\r\n"
        )
        .as_bytes(),
    );
    payload.resize(payload.len() + file_size, b'A');
    payload.extend_from_slice(format!("\r\n--{boundary}--\r\n").as_bytes());

    let total_len = payload.len();
    let consumed = Arc::new(AtomicUsize::new(0));
    let consumed_clone = Arc::clone(&consumed);
    let chunks: Vec<Result<Vec<u8>, std::io::Error>> = payload
        .chunks(64 * 1024)
        .map(|chunk| Ok(chunk.to_vec()))
        .collect();

    let stream = futures::stream::iter(chunks).map(move |item| {
        if let Ok(ref bytes) = item {
            consumed_clone.fetch_add(bytes.len(), Ordering::SeqCst);
        }
        item
    });

    (
        format!("multipart/form-data; boundary={boundary}"),
        Body::from_stream(stream),
        total_len,
        consumed,
    )
}

#[tokio::test]
async fn upload_early_errors_drain_unread_body_before_returning_response() {
    use std::sync::atomic::Ordering;

    let env = MultiRootEnv::new().await;
    let token = env.login().await;
    let file_size = 2 * 1024 * 1024;

    // 1. Non-existent destination "rw" -> 404 NOT_FOUND and full body drained.
    let (ct, body, total_len, consumed) = build_tracked_multipart_body("rw", file_size);
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, ct)
        .body(body)
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::NOT_FOUND);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "NOT_FOUND");
    assert_eq!(
        consumed.load(Ordering::SeqCst),
        total_len,
        "nonexistent destination error must drain unread upload body"
    );

    // 2. Read-only root -> 403 READ_ONLY and full body drained.
    let (ct, body, total_len, consumed) = build_tracked_multipart_body("ReadOnlyRoot", file_size);
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, ct)
        .body(body)
        .unwrap();
    let (status, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "READ_ONLY");
    assert_eq!(
        consumed.load(Ordering::SeqCst),
        total_len,
        "read-only destination error must drain unread upload body"
    );

    // 3. Invalid Bearer token -> 401 UNAUTHORIZED and full body drained.
    let (ct, body, total_len, consumed) = build_tracked_multipart_body("WorkA", file_size);
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/files/upload")
        .header(header::AUTHORIZATION, "Bearer invalid-token")
        .header(header::CONTENT_TYPE, ct)
        .body(body)
        .unwrap();
    let (status, _) = env.send(req).await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);
    assert_eq!(
        consumed.load(Ordering::SeqCst),
        total_len,
        "unauthorized upload error must drain unread upload body"
    );
}
