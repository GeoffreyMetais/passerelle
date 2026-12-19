use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use passerelle_backend::build_app_with_limits;
use passerelle_backend::infrastructure::config::{Config, DataDirConfig};
use serde_json::{Value, json};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::time::Duration;
use tempfile::TempDir;
use tower::ServiceExt;

struct ReqEnv {
    rw_dir: TempDir,
    _ro_dir: TempDir,
    _state_dir: TempDir,
    app: axum::Router,
}

impl ReqEnv {
    async fn new() -> Self {
        let rw_dir = TempDir::new().unwrap();
        let ro_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        std::fs::create_dir_all(rw_dir.path().join("Inbox")).unwrap();
        std::fs::write(rw_dir.path().join("Inbox").join("doc.txt"), b"EXISTING").unwrap();
        std::fs::create_dir_all(ro_dir.path().join("Locked")).unwrap();

        let config = Config {
            bind_addr: SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0),
            data_dirs: vec![
                DataDirConfig {
                    name: Some("rw".to_string()),
                    path: rw_dir.path().to_path_buf(),
                    is_read_only: false,
                },
                DataDirConfig {
                    name: Some("ro".to_string()),
                    path: ro_dir.path().to_path_buf(),
                    is_read_only: true,
                },
            ],
            state_dir: state_dir.path().to_path_buf(),
            admin_username: "admin".to_string(),
            admin_password: Some("super-admin-password".to_string()),
            jwt_secret: "test-hmac-secret-at-least-32-bytes-long!".to_string(),
            public_base_url: "https://s.domaine.fr".to_string(),
            base_path: "".to_string(),
            allowed_origins: vec!["http://localhost:3000".to_string()],
            search_index_refresh_secs: 0,
            ..Config::default()
        };

        let app = build_app_with_limits(&config, 50, 50, Duration::from_secs(60))
            .await
            .unwrap();

        Self {
            rw_dir,
            _ro_dir: ro_dir,
            _state_dir: state_dir,
            app,
        }
    }

    async fn send(&self, req: Request<Body>) -> (StatusCode, axum::http::HeaderMap, Vec<u8>) {
        let resp = self.app.clone().oneshot(req).await.unwrap();
        let status = resp.status();
        let headers = resp.headers().clone();
        let bytes = http_body_util::BodyExt::collect(resp.into_body())
            .await
            .unwrap()
            .to_bytes()
            .to_vec();
        (status, headers, bytes)
    }

    async fn login(&self) -> String {
        let (st, _, body) = self
            .send(
                Request::builder()
                    .method("POST")
                    .uri("/api/v1/auth/login")
                    .header(header::CONTENT_TYPE, "application/json")
                    .body(Body::from(
                        json!({
                            "username": "admin",
                            "password": "super-admin-password",
                            "deviceName": "Test"
                        })
                        .to_string(),
                    ))
                    .unwrap(),
            )
            .await;
        assert_eq!(st, StatusCode::OK);
        let json: Value = serde_json::from_slice(&body).unwrap();
        json["accessToken"].as_str().unwrap().to_string()
    }
}

fn multipart_body(boundary: &str, filename: &str, content: &[u8]) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(format!("--{boundary}\r\n").as_bytes());
    out.extend_from_slice(
        format!(
            "Content-Disposition: form-data; name=\"file\"; filename=\"{filename}\"\r\nContent-Type: application/octet-stream\r\n\r\n"
        )
        .as_bytes(),
    );
    out.extend_from_slice(content);
    out.extend_from_slice(format!("\r\n--{boundary}--\r\n").as_bytes());
    out
}

#[tokio::test]
async fn file_requests_lifecycle_anti_overwrite_sanitization_and_quotas() {
    let env = ReqEnv::new().await;
    let token = env.login().await;

    // 1. Reject creating a file request on :ro root
    let (st, _, _) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/requests")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "destinationPath": "ro/Locked",
                        "title": "Blocked"
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::FORBIDDEN);

    // 2. Create password-protected request on :rw with quota maxFiles=2 and allowedExtensions=["txt"]
    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/requests")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "destinationPath": "rw/Inbox",
                        "title": "Notes Drop",
                        "customSlug": "drop-notes",
                        "password": "secret",
                        "maxFiles": 2,
                        "maxTotalBytes": 50,
                        "allowedExtensions": [".txt"]
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);
    let created: Value = serde_json::from_slice(&body).unwrap();
    let req_id = created["id"].as_str().unwrap().to_string();
    assert_eq!(created["publicUrl"], "https://s.domaine.fr/r/drop-notes");

    // 3. Public page locked -> unlock -> ready
    let (st, _, html) = env
        .send(
            Request::builder()
                .uri("/r/drop-notes")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert!(String::from_utf8(html).unwrap().contains("unlock"));

    let (st, headers, _) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/r/drop-notes/unlock")
                .header(header::CONTENT_TYPE, "application/x-www-form-urlencoded")
                .body(Body::from("password=secret"))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::SEE_OTHER);
    let cookie = headers
        .get(header::SET_COOKIE)
        .unwrap()
        .to_str()
        .unwrap()
        .split(';')
        .next()
        .unwrap()
        .to_string();

    // 4. Reject disallowed extension & hidden dotfile
    let b = "BOUNDARY123";
    for bad_name in ["malware.exe", ".htaccess"] {
        let (st, _, _) = env
            .send(
                Request::builder()
                    .method("POST")
                    .uri("/r/drop-notes/upload")
                    .header(header::COOKIE, &cookie)
                    .header(
                        header::CONTENT_TYPE,
                        format!("multipart/form-data; boundary={b}"),
                    )
                    .body(Body::from(multipart_body(b, bad_name, b"nope")))
                    .unwrap(),
            )
            .await;
        assert_eq!(st, StatusCode::BAD_REQUEST, "expected 400 for {bad_name}");
    }

    // 5. Anti-overwrite: uploading doc.txt MUST keep EXISTING intact and save as "doc (1).txt"
    let (st, _, up_body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/r/drop-notes/upload")
                .header(header::COOKIE, &cookie)
                .header(
                    header::CONTENT_TYPE,
                    format!("multipart/form-data; boundary={b}"),
                )
                .body(Body::from(multipart_body(b, "../../doc.txt", b"NEW_DATA")))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);
    let up_json: Value = serde_json::from_slice(&up_body).unwrap();
    assert_eq!(up_json["uploaded"][0]["storedName"], "doc (1).txt");
    assert_eq!(
        std::fs::read(env.rw_dir.path().join("Inbox").join("doc.txt")).unwrap(),
        b"EXISTING"
    );
    assert_eq!(
        std::fs::read(env.rw_dir.path().join("Inbox").join("doc (1).txt")).unwrap(),
        b"NEW_DATA"
    );

    // 6. Second upload succeeds, third fails with 410 QUOTA_EXCEEDED
    let (st, _, _) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/r/drop-notes/upload")
                .header(header::COOKIE, &cookie)
                .header(
                    header::CONTENT_TYPE,
                    format!("multipart/form-data; boundary={b}"),
                )
                .body(Body::from(multipart_body(b, "second.txt", b"12345")))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);

    let (st, _, _) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/r/drop-notes/upload")
                .header(header::COOKIE, &cookie)
                .header(
                    header::CONTENT_TYPE,
                    format!("multipart/form-data; boundary={b}"),
                )
                .body(Body::from(multipart_body(b, "third.txt", b"12345")))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::GONE);

    // 7. QR SVG & DELETE work
    let (st, headers, svg) = env
        .send(
            Request::builder()
                .uri(format!("/api/v1/requests/{req_id}/qr"))
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert_eq!(
        headers
            .get(header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok()),
        Some("image/svg+xml; charset=utf-8")
    );
    assert!(String::from_utf8(svg).unwrap().contains("<svg"));

    let (st, _, _) = env
        .send(
            Request::builder()
                .method("DELETE")
                .uri(format!("/api/v1/requests/{req_id}"))
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::NO_CONTENT);
    // Deposited files remain on disk after deleting the request
    assert!(env.rw_dir.path().join("Inbox").join("doc (1).txt").exists());
}
