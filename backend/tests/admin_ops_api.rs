use axum::Router;
use axum::body::Body;
use axum::extract::State;
use axum::http::{HeaderMap, Request, StatusCode, header};
use axum::routing::post;
use hmac::{Hmac, KeyInit, Mac};
use http_body_util::BodyExt;
use passerelle_backend::build_app_with_limits;
use passerelle_backend::infrastructure::config::{Config, DataDirConfig};
use serde_json::{Value, json};
use sha2::Sha256;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::sync::Arc;
use std::time::Duration;
use tempfile::TempDir;
use tokio::net::TcpListener;
use tokio::sync::Mutex;
use tower::ServiceExt;

type HmacSha256 = Hmac<Sha256>;

struct AdminOpsEnv {
    data_dir: TempDir,
    state_dir: TempDir,
    app: Router,
}

impl AdminOpsEnv {
    async fn new(allow_private_webhooks: bool) -> Self {
        let data_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        std::fs::create_dir_all(data_dir.path().join("Inbox")).unwrap();
        std::fs::write(data_dir.path().join("readme.txt"), b"hello passerelle").unwrap();

        let config = Config {
            bind_addr: SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0),
            data_dirs: vec![DataDirConfig {
                name: Some("files".to_string()),
                path: data_dir.path().to_path_buf(),
                is_read_only: false,
            }],
            state_dir: state_dir.path().to_path_buf(),
            admin_username: "admin".to_string(),
            admin_password: Some("super-admin-password".to_string()),
            jwt_secret: "test-hmac-secret-at-least-32-bytes-long!".to_string(),
            public_base_url: "https://s.domaine.fr".to_string(),
            base_path: "".to_string(),
            allowed_origins: vec!["http://localhost:3000".to_string()],
            search_index_refresh_secs: 0,
            webhook_allow_private_networks: allow_private_webhooks,
            trusted_proxies: vec![IpAddr::V4(Ipv4Addr::LOCALHOST)],
            ..Config::default()
        };

        let app = build_app_with_limits(&config, 100, 100, Duration::from_secs(60))
            .await
            .unwrap();

        Self {
            data_dir,
            state_dir,
            app,
        }
    }

    async fn send(&self, req: Request<Body>) -> (StatusCode, HeaderMap, Vec<u8>) {
        // Simulate a trusted reverse proxy peer so X-Forwarded-For is honored.
        let mut req = req;
        req.extensions_mut()
            .insert(axum::extract::ConnectInfo(SocketAddr::new(
                IpAddr::V4(Ipv4Addr::LOCALHOST),
                8080,
            )));
        let resp = self.app.clone().oneshot(req).await.unwrap();
        let status = resp.status();
        let headers = resp.headers().clone();
        let bytes = resp
            .into_body()
            .collect()
            .await
            .unwrap()
            .to_bytes()
            .to_vec();
        (status, headers, bytes)
    }

    async fn login_with_ip(&self, username: &str, password: &str, xff: Option<&str>) -> String {
        let mut builder = Request::builder()
            .method("POST")
            .uri("/api/v1/auth/login")
            .header(header::CONTENT_TYPE, "application/json");
        if let Some(ip) = xff {
            builder = builder.header("x-forwarded-for", ip);
        }
        let req = builder
            .body(Body::from(
                json!({
                    "username": username,
                    "password": password,
                    "deviceName": "AdminOpsTest"
                })
                .to_string(),
            ))
            .unwrap();
        let (st, _, bytes) = self.send(req).await;
        assert_eq!(
            st,
            StatusCode::OK,
            "login failed: {}",
            String::from_utf8_lossy(&bytes)
        );
        let v: Value = serde_json::from_slice(&bytes).unwrap();
        v["accessToken"].as_str().unwrap().to_string()
    }
}

#[derive(Clone, Debug)]
struct CapturedRequest {
    headers: HeaderMap,
    body: Vec<u8>,
}

async fn start_webhook_listener() -> (String, Arc<Mutex<Vec<CapturedRequest>>>) {
    let captured = Arc::new(Mutex::new(Vec::new()));
    let app = Router::new()
        .route(
            "/hook",
            post(
                |State(store): State<Arc<Mutex<Vec<CapturedRequest>>>>,
                 headers: HeaderMap,
                 body: axum::body::Bytes| async move {
                    store.lock().await.push(CapturedRequest {
                        headers,
                        body: body.to_vec(),
                    });
                    StatusCode::OK
                },
            ),
        )
        .with_state(captured.clone());

    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    tokio::spawn(async move {
        let _ = axum::serve(listener, app).await;
    });

    (format!("http://{addr}/hook"), captured)
}

#[tokio::test]
async fn non_admin_receives_403_on_all_admin_ops_endpoints() {
    let env = AdminOpsEnv::new(false).await;
    let admin_token = env
        .login_with_ip("admin", "super-admin-password", Some("203.0.113.10"))
        .await;

    // Create a standard user
    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/users")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "username": "alice",
                        "password": "alice-password-123",
                        "role": "user",
                        "rootPermissions": [{ "rootName": "files", "canWrite": true }]
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(
        st,
        StatusCode::CREATED,
        "create user failed: {}",
        String::from_utf8_lossy(&body)
    );

    let alice_token = env.login_with_ip("alice", "alice-password-123", None).await;

    let checks = [
        ("GET", "/api/v1/admin/audit", Body::empty()),
        ("GET", "/api/v1/admin/webhooks", Body::empty()),
        (
            "POST",
            "/api/v1/admin/webhooks",
            Body::from(
                json!({
                    "name": "test",
                    "preset": "generic",
                    "url": "https://example.com/hook",
                    "events": ["share.created"]
                })
                .to_string(),
            ),
        ),
        ("GET", "/api/v1/admin/storage", Body::empty()),
        (
            "POST",
            "/api/v1/admin/storage/cleanup",
            Body::from(
                json!({
                    "purgeExpiredShares": false,
                    "purgeOrphanUploads": true,
                    "clearThumbnailCache": false
                })
                .to_string(),
            ),
        ),
    ];

    for (method, uri, body) in checks {
        let (st, _, _) = env
            .send(
                Request::builder()
                    .method(method)
                    .uri(uri)
                    .header(header::AUTHORIZATION, format!("Bearer {alice_token}"))
                    .header(header::CONTENT_TYPE, "application/json")
                    .body(body)
                    .unwrap(),
            )
            .await;
        assert_eq!(
            st,
            StatusCode::FORBIDDEN,
            "{method} {uri} must return 403 for non-admin"
        );
    }
}

#[tokio::test]
async fn audit_log_records_events_filters_paginates_and_anonymizes_ip() {
    let env = AdminOpsEnv::new(false).await;
    let admin_token = env
        .login_with_ip("admin", "super-admin-password", Some("203.0.113.42"))
        .await;

    // Create a share
    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/shares")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .header("x-forwarded-for", "203.0.113.42")
                .body(Body::from(
                    json!({
                        "relativePath": "readme.txt",
                        "customSlug": "audit-share"
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(
        st,
        StatusCode::CREATED,
        "create share failed: {}",
        String::from_utf8_lossy(&body)
    );

    // Download the share
    let (st, _, _) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/d/audit-share")
                .header("x-forwarded-for", "198.51.100.77")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);

    // Create a file request
    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/requests")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "destinationPath": "Inbox",
                        "title": "Audit Drop",
                        "customSlug": "audit-drop"
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(
        st,
        StatusCode::CREATED,
        "create request failed: {}",
        String::from_utf8_lossy(&body)
    );

    // Upload a file to the public file request
    let boundary = "----PasserelleAuditBoundary";
    let multipart_body = format!(
        "--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"note.txt\"\r\nContent-Type: text/plain\r\n\r\nhello dropbox\r\n--{boundary}--\r\n"
    );
    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/r/audit-drop/upload")
                .header(
                    header::CONTENT_TYPE,
                    format!("multipart/form-data; boundary={boundary}"),
                )
                .header("x-forwarded-for", "192.0.2.15")
                .body(Body::from(multipart_body))
                .unwrap(),
        )
        .await;
    assert_eq!(
        st,
        StatusCode::CREATED,
        "request upload failed: {}",
        String::from_utf8_lossy(&body)
    );

    // Allow async audit writes to flush
    tokio::time::sleep(Duration::from_millis(100)).await;

    // Fetch all audit events
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/api/v1/admin/audit?limit=50")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let page: Value = serde_json::from_slice(&bytes).unwrap();
    let events = page["events"].as_array().unwrap();
    let event_types: Vec<&str> = events
        .iter()
        .filter_map(|e| e["eventType"].as_str())
        .collect();

    for expected in [
        "auth.login",
        "share.created",
        "share.downloaded",
        "request.created",
        "request.uploaded",
    ] {
        assert!(
            event_types.contains(&expected),
            "expected audit event '{expected}', got {event_types:?}"
        );
    }

    // Verify IPv4 /24 anonymization
    let login_event = events
        .iter()
        .find(|e| e["eventType"] == "auth.login")
        .unwrap();
    assert_eq!(login_event["ipRedacted"], "203.0.113.0");
    assert_eq!(login_event["actorUsername"], "admin");

    // Verify eventType filter
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/api/v1/admin/audit?eventType=share.downloaded")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let filtered: Value = serde_json::from_slice(&bytes).unwrap();
    let filtered_events = filtered["events"].as_array().unwrap();
    assert_eq!(filtered_events.len(), 1);
    assert_eq!(filtered_events[0]["eventType"], "share.downloaded");
    assert_eq!(filtered_events[0]["ipRedacted"], "198.51.100.0");

    // Verify actor filter
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/api/v1/admin/audit?actor=admin")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let actor_filtered: Value = serde_json::from_slice(&bytes).unwrap();
    let actor_events = actor_filtered["events"].as_array().unwrap();
    assert!(actor_events.len() >= 3);
    assert!(actor_events.iter().all(|e| e["actorUsername"] == "admin"));

    // Verify keyset cursor pagination (limit=2)
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/api/v1/admin/audit?limit=2")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let p1: Value = serde_json::from_slice(&bytes).unwrap();
    let p1_events = p1["events"].as_array().unwrap();
    assert_eq!(p1_events.len(), 2);
    let cursor = p1["nextCursor"]
        .as_str()
        .expect("nextCursor should be present");
    let encoded_cursor = urlencoding::encode(cursor);

    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri(format!(
                    "/api/v1/admin/audit?limit=2&cursor={encoded_cursor}"
                ))
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let p2: Value = serde_json::from_slice(&bytes).unwrap();
    let p2_events = p2["events"].as_array().unwrap();
    assert_eq!(p2_events.len(), 2);

    let p1_ids: Vec<&str> = p1_events.iter().filter_map(|e| e["id"].as_str()).collect();
    let p2_ids: Vec<&str> = p2_events.iter().filter_map(|e| e["id"].as_str()).collect();
    assert!(p2_ids.iter().all(|id| !p1_ids.contains(id)));
}

#[tokio::test]
async fn webhook_ssrf_guard_rejects_private_and_metadata_urls() {
    let env = AdminOpsEnv::new(false).await;
    let admin_token = env
        .login_with_ip("admin", "super-admin-password", None)
        .await;

    for blocked in [
        "http://127.0.0.1:9999/hook",
        "http://169.254.169.254/latest/meta-data",
    ] {
        let (st, _, bytes) = env
            .send(
                Request::builder()
                    .method("POST")
                    .uri("/api/v1/admin/webhooks")
                    .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                    .header(header::CONTENT_TYPE, "application/json")
                    .body(Body::from(
                        json!({
                            "name": "SSRF test",
                            "preset": "generic",
                            "url": blocked,
                            "events": ["share.created"]
                        })
                        .to_string(),
                    ))
                    .unwrap(),
            )
            .await;
        assert_eq!(
            st,
            StatusCode::BAD_REQUEST,
            "expected 400 for blocked URL {blocked}, got {st}: {}",
            String::from_utf8_lossy(&bytes)
        );
    }
}

#[tokio::test]
async fn webhooks_crud_test_and_live_dispatch_with_signatures_and_presets() {
    let (hook_url, captured) = start_webhook_listener().await;
    let env = AdminOpsEnv::new(true).await;
    let admin_token = env
        .login_with_ip("admin", "super-admin-password", None)
        .await;

    // 1. Create generic webhook with secret
    let secret = "super-webhook-secret";
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/admin/webhooks")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "name": "Generic Hook",
                        "preset": "generic",
                        "url": hook_url,
                        "secret": secret,
                        "events": ["share.created"],
                        "isEnabled": true
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);
    let generic: Value = serde_json::from_slice(&bytes).unwrap();
    let generic_id = generic["id"].as_str().unwrap().to_string();
    assert_eq!(generic["hasSecret"], true);
    assert!(
        generic.get("secret").is_none(),
        "raw secret must never be returned"
    );

    // 2. GET list
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/api/v1/admin/webhooks")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let list: Value = serde_json::from_slice(&bytes).unwrap();
    let arr = list.as_array().expect("webhooks list must be a JSON array");
    assert_eq!(arr.len(), 1);
    assert!(arr[0].get("secret").is_none());

    // 3. Test endpoint on generic webhook verifies HMAC-SHA256 signature
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("POST")
                .uri(format!("/api/v1/admin/webhooks/{generic_id}/test"))
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let test_res: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(test_res["ok"], true);
    assert_eq!(test_res["statusCode"], 200);
    assert!(test_res["error"].is_null());

    {
        let reqs = captured.lock().await;
        assert_eq!(reqs.len(), 1);
        let sig = reqs[0]
            .headers
            .get("x-passerelle-signature")
            .and_then(|v| v.to_str().ok())
            .expect("missing X-Passerelle-Signature header");
        let mut mac = HmacSha256::new_from_slice(secret.as_bytes()).unwrap();
        mac.update(&reqs[0].body);
        let expected_sig = format!("sha256={}", hex::encode(mac.finalize().into_bytes()));
        assert_eq!(sig, expected_sig);
    }

    // 4. Create ntfy, gotify, discord webhooks and verify preset payloads via /test
    let presets = ["ntfy", "gotify", "discord"];
    let mut created_ids = vec![generic_id.clone()];
    for preset in presets {
        captured.lock().await.clear();
        let (st, _, bytes) = env
            .send(
                Request::builder()
                    .method("POST")
                    .uri("/api/v1/admin/webhooks")
                    .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                    .header(header::CONTENT_TYPE, "application/json")
                    .body(Body::from(
                        json!({
                            "name": format!("{preset} hook"),
                            "preset": preset,
                            "url": hook_url,
                            "events": ["share.created"],
                            "isEnabled": false
                        })
                        .to_string(),
                    ))
                    .unwrap(),
            )
            .await;
        assert_eq!(st, StatusCode::CREATED);
        let wh: Value = serde_json::from_slice(&bytes).unwrap();
        let id = wh["id"].as_str().unwrap().to_string();
        assert_eq!(wh["hasSecret"], false);
        assert_eq!(wh["preset"], preset);

        let (st, _, bytes) = env
            .send(
                Request::builder()
                    .method("POST")
                    .uri(format!("/api/v1/admin/webhooks/{id}/test"))
                    .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                    .body(Body::empty())
                    .unwrap(),
            )
            .await;
        assert_eq!(st, StatusCode::OK);
        let tres: Value = serde_json::from_slice(&bytes).unwrap();
        assert_eq!(tres["ok"], true);

        let reqs = captured.lock().await;
        assert_eq!(reqs.len(), 1);
        let payload: Value = serde_json::from_slice(&reqs[0].body).unwrap();
        match preset {
            "ntfy" => assert!(payload.get("message").is_some() && payload.get("title").is_some()),
            "gotify" => {
                assert!(payload.get("title").is_some() && payload.get("message").is_some())
            }
            "discord" => assert!(payload.get("content").is_some()),
            _ => unreachable!(),
        }
        created_ids.push(id);
    }

    // 5. Live dispatch on share.created hits enabled generic webhook
    captured.lock().await.clear();
    let (st, _, _) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/shares")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "relativePath": "readme.txt",
                        "customSlug": "webhook-live"
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);

    tokio::time::sleep(Duration::from_millis(200)).await;
    {
        let reqs = captured.lock().await;
        assert_eq!(reqs.len(), 1, "expected 1 live webhook dispatch");
        let payload: Value = serde_json::from_slice(&reqs[0].body).unwrap();
        assert_eq!(payload["eventType"], "share.created");
    }

    // 6. PATCH clears secret and disables
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("PATCH")
                .uri(format!("/api/v1/admin/webhooks/{generic_id}"))
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "name": "Updated Hook",
                        "clearSecret": true,
                        "isEnabled": false
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let patched: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(patched["name"], "Updated Hook");
    assert_eq!(patched["hasSecret"], false);
    assert_eq!(patched["isEnabled"], false);

    // 7. DELETE removes webhook
    let (st, _, _) = env
        .send(
            Request::builder()
                .method("DELETE")
                .uri(format!("/api/v1/admin/webhooks/{generic_id}"))
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::NO_CONTENT);
}

#[tokio::test]
async fn storage_stats_and_cleanup_removes_orphans_without_touching_active_or_data_roots() {
    let env = AdminOpsEnv::new(false).await;
    let admin_token = env
        .login_with_ip("admin", "super-admin-password", None)
        .await;

    // Create an active uploaded file share
    let boundary = "----PasserelleStorageBoundary";
    let multipart_body = format!(
        "--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"active.bin\"\r\nContent-Type: application/octet-stream\r\n\r\nACTIVE_PAYLOAD_12345\r\n--{boundary}--\r\n"
    );
    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/shares/upload")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(
                    header::CONTENT_TYPE,
                    format!("multipart/form-data; boundary={boundary}"),
                )
                .body(Body::from(multipart_body))
                .unwrap(),
        )
        .await;
    assert_eq!(
        st,
        StatusCode::CREATED,
        "upload share failed: {}",
        String::from_utf8_lossy(&body)
    );
    let created: Value = serde_json::from_slice(&body).unwrap();
    let active_share_id = created["id"].as_str().unwrap().to_string();

    // Create an orphan upload directory under STATE_DIR/uploads/
    let orphan_id = uuid::Uuid::now_v7().to_string();
    let orphan_dir = env.state_dir.path().join("uploads").join(&orphan_id);
    std::fs::create_dir_all(&orphan_dir).unwrap();
    let orphan_data = vec![b'X'; 4096];
    std::fs::write(orphan_dir.join("stale.bin"), &orphan_data).unwrap();

    // Check storage stats
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("GET")
                .uri("/api/v1/admin/storage")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let stats: Value = serde_json::from_slice(&bytes).unwrap();
    assert!(stats["dbBytes"].as_u64().unwrap() > 0);
    assert!(stats["uploadsBytes"].as_u64().unwrap() >= 4096 + 20);
    assert!(stats["thumbnailsBytes"].is_u64());
    assert!(stats["expiredOrRevokedSharesCount"].is_u64());
    assert_eq!(stats["orphanUploadsCount"], 1);
    assert_eq!(stats["orphanUploadsBytes"], 4096);

    // Run cleanup for orphan uploads only
    let (st, _, bytes) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/admin/storage/cleanup")
                .header(header::AUTHORIZATION, format!("Bearer {admin_token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "purgeExpiredShares": false,
                        "purgeOrphanUploads": true,
                        "clearThumbnailCache": false
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let cleanup: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(cleanup["freedBytes"], 4096);
    assert_eq!(cleanup["removedItems"], 1);

    // Verify orphan removed, active upload intact, and /data root untouched
    assert!(!orphan_dir.exists());
    assert!(
        env.state_dir
            .path()
            .join("uploads")
            .join(&active_share_id)
            .join("active.bin")
            .exists()
    );
    assert!(env.data_dir.path().join("readme.txt").exists());
}
