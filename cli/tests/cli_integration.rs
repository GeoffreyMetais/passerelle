use passerelle_backend::build_app_with_limits;
use passerelle_backend::infrastructure::config::{Config, DataDirConfig};
use passerelle_cli::CliError;
use passerelle_cli::client::{
    CreateFileRequestPayload, CreateShareRequest, CreateTextShareRequest, PasserelleClient,
    UploadShareOptions, render_qr_unicode,
};
use passerelle_cli::config::{CliConfig, load_config_from, save_config_to};
use passerelle_cli::crypto::{append_fragment_key, decrypt_fragment_key, encrypt_fragment_key};
use serde_json::{Value, json};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::time::Duration;
use tempfile::TempDir;
use tokio::net::TcpListener;

struct TestServer {
    base_url: String,
    _data_dir: TempDir,
    _state_dir: TempDir,
    pat: String,
    _task: tokio::task::JoinHandle<()>,
}

impl TestServer {
    async fn start() -> Self {
        let data_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        std::fs::create_dir_all(data_dir.path().join("Inbox")).unwrap();
        std::fs::write(data_dir.path().join("readme.txt"), b"hello passerelle").unwrap();

        let listener = TcpListener::bind(SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0))
            .await
            .unwrap();
        let addr = listener.local_addr().unwrap();
        let base_url = format!("http://{addr}");

        let config = Config {
            bind_addr: addr,
            data_dirs: vec![DataDirConfig {
                name: Some("files".to_string()),
                path: data_dir.path().to_path_buf(),
                is_read_only: false,
            }],
            state_dir: state_dir.path().to_path_buf(),
            admin_username: "admin".to_string(),
            admin_password: Some("super-admin-password".to_string()),
            jwt_secret: "cli-test-hmac-secret-at-least-32-bytes!".to_string(),
            public_base_url: base_url.clone(),
            base_path: String::new(),
            allowed_origins: vec![base_url.clone()],
            search_index_refresh_secs: 0,
            ..Config::default()
        };

        let app = build_app_with_limits(&config, 100, 100, Duration::from_secs(60))
            .await
            .unwrap();

        let task = tokio::spawn(async move {
            let _ = axum::serve(listener, app).await;
        });

        let http = reqwest::Client::new();
        let login_resp = http
            .post(format!("{base_url}/api/v1/auth/login"))
            .json(&json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "CLI Integration Test"
            }))
            .send()
            .await
            .unwrap();
        assert!(login_resp.status().is_success());
        let login_json: Value = login_resp.json().await.unwrap();
        let access_token = login_json["accessToken"].as_str().unwrap().to_string();

        let pat_resp = http
            .post(format!("{base_url}/api/v1/auth/tokens"))
            .bearer_auth(&access_token)
            .json(&json!({
                "name": "CLI Test PAT",
                "scopes": [
                    "files:read",
                    "files:write",
                    "shares:read",
                    "shares:write",
                    "requests:write"
                ],
                "expiresInSeconds": 3600
            }))
            .send()
            .await
            .unwrap();
        assert_eq!(pat_resp.status(), reqwest::StatusCode::CREATED);
        let pat_json: Value = pat_resp.json().await.unwrap();
        let pat = pat_json["secret"].as_str().unwrap().to_string();

        Self {
            base_url,
            _data_dir: data_dir,
            _state_dir: state_dir,
            pat,
            _task: task,
        }
    }

    fn client(&self) -> PasserelleClient {
        PasserelleClient::new(&self.base_url, &self.pat).unwrap()
    }
}

#[cfg(unix)]
#[test]
fn config_file_is_saved_with_0600_permissions() {
    use std::os::unix::fs::PermissionsExt;

    let tmp = TempDir::new().unwrap();
    let path = tmp.path().join("passerelle").join("config.toml");
    let cfg = CliConfig {
        url: "https://share.example.com".to_string(),
        token: "pat_secret123".to_string(),
    };

    save_config_to(&path, &cfg).unwrap();
    let mode = std::fs::metadata(&path).unwrap().permissions().mode() & 0o777;
    assert_eq!(mode, 0o600);

    let loaded = load_config_from(&path).unwrap();
    assert_eq!(loaded, cfg);
}

#[tokio::test]
async fn cli_client_upload_list_share_qr_and_request_end_to_end() {
    let server = TestServer::start().await;
    let client = server.client();
    let tmp = TempDir::new().unwrap();

    // 1. Upload a local file into the writable directory and list it back.
    let local_upload = tmp.path().join("report.txt");
    std::fs::write(&local_upload, b"quarterly report bytes").unwrap();
    let uploaded = client
        .upload_file(&local_upload, "Inbox", false)
        .await
        .unwrap();
    assert_eq!(uploaded.entries.len(), 1);
    assert_eq!(uploaded.entries[0].name, "report.txt");

    let listing = client.list_files("Inbox").await.unwrap();
    assert!(listing.entries.iter().any(|e| e.name == "report.txt"));

    // 2. Create a remote file share and render a Unicode QR code for its URL.
    let share = client
        .create_share(&CreateShareRequest {
            relative_path: "Inbox/report.txt".to_string(),
            custom_slug: Some("q4-report".to_string()),
            expires_in_seconds: Some(3600),
            max_downloads: Some(5),
            ..Default::default()
        })
        .await
        .unwrap();
    assert_eq!(share.slug, "q4-report");
    let qr = render_qr_unicode(&share.public_url).unwrap();
    assert!(qr.contains('\u{2588}') || qr.contains('\u{2580}') || qr.contains('\u{2584}'));

    // 3. Upload & share a transient local file.
    let transient = tmp.path().join("snapshot.bin");
    std::fs::write(&transient, b"transient upload").unwrap();
    let uploaded_share = client
        .upload_and_share(
            &transient,
            &UploadShareOptions {
                custom_slug: Some("snap-share".to_string()),
                expires_in_seconds: Some(3600),
                max_downloads: Some(2),
                password: None,
            },
        )
        .await
        .unwrap();
    assert_eq!(uploaded_share.slug, "snap-share");
    assert_eq!(uploaded_share.kind, "uploadedFile");

    // 4. Create a file request (dropbox) targeting writable Inbox folder.
    let req = client
        .create_file_request(&CreateFileRequestPayload {
            destination_path: "Inbox".to_string(),
            title: "Team Drop".to_string(),
            description: Some("Drop files here".to_string()),
            custom_slug: Some("team-drop".to_string()),
            expires_in_seconds: Some(86_400),
            max_files: Some(10),
            max_file_size_bytes: Some(5 * 1024 * 1024),
            allowed_extensions: Some(vec!["pdf".to_string(), "png".to_string()]),
            ..Default::default()
        })
        .await
        .unwrap();
    assert_eq!(req.slug, "team-drop");
    assert_eq!(req.destination_path, "Inbox");
    assert_eq!(req.allowed_extensions, vec!["pdf", "png"]);
}

#[tokio::test]
async fn cli_client_paste_burn_e2ee_stores_ciphertext_and_burns_after_first_reveal() {
    let server = TestServer::start().await;
    let client = server.client();
    let plaintext = "API_KEY=sk-live-super-secret-value-12345";

    let encrypted = encrypt_fragment_key(plaintext).unwrap();
    let share = client
        .create_text_share(&CreateTextShareRequest {
            content: encrypted.content.clone(),
            title: Some("Deploy Secret".to_string()),
            is_markdown: false,
            is_encrypted: true,
            encryption_mode: Some(encrypted.encryption_mode.clone()),
            encryption_iv: Some(encrypted.encryption_iv.clone()),
            custom_slug: Some("burn-secret".to_string()),
            expires_in_seconds: Some(3600),
            max_downloads: Some(1),
            ..Default::default()
        })
        .await
        .unwrap();

    let share_url = append_fragment_key(&share.public_url, &encrypted.fragment_key);
    assert!(share_url.ends_with(&format!("#key={}", encrypted.fragment_key)));

    // First reveal returns ciphertext, never plaintext.
    let revealed = client.reveal_text("burn-secret").await.unwrap();
    assert!(revealed.is_encrypted);
    assert_eq!(revealed.encryption_mode.as_deref(), Some("fragmentKey"));
    assert!(!revealed.content.contains(plaintext));
    assert_eq!(revealed.content, encrypted.content);

    // Decrypt using the #key= fragment value (same scheme as backend/templates/share.html).
    let fragment = share_url.split("#key=").nth(1).unwrap();
    let iv = revealed.encryption_iv.as_deref().unwrap();
    let recovered = decrypt_fragment_key(&revealed.content, iv, fragment).unwrap();
    assert_eq!(recovered, plaintext);

    // Second reveal must fail with 410 Gone (burn-after-reading).
    let second_err = client.reveal_text("burn-secret").await.unwrap_err();
    match second_err {
        CliError::Api { status, .. } => assert_eq!(status, 410),
        other => panic!("expected 410 Api error, got: {other}"),
    }
}

async fn spawn_mock_router(app: axum::Router) -> (String, tokio::task::JoinHandle<()>) {
    let listener = TcpListener::bind(SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0))
        .await
        .unwrap();
    let addr = listener.local_addr().unwrap();
    let task = tokio::spawn(async move {
        let _ = axum::serve(listener, app).await;
    });
    (format!("http://{addr}"), task)
}

#[tokio::test]
async fn list_files_html_response_returns_config_error_hinting_api_endpoint() {
    use axum::http::{StatusCode, header};
    use axum::routing::get;

    let app = axum::Router::new().route(
        "/api/v1/files",
        get(|| async {
            (
                StatusCode::OK,
                [(header::CONTENT_TYPE, "text/html; charset=utf-8")],
                "<!doctype html><html><body>Passerelle Web</body></html>",
            )
        }),
    );
    let (base_url, _task) = spawn_mock_router(app).await;
    let client = PasserelleClient::new(&base_url, "pat_test_123").unwrap();

    let err = client.list_files("").await.unwrap_err();
    match err {
        CliError::Config(msg) => {
            let lower = msg.to_ascii_lowercase();
            assert!(lower.contains("html"), "expected html hint, got: {msg}");
            assert!(lower.contains("json"), "expected json hint, got: {msg}");
            assert!(
                lower.contains("api"),
                "expected API endpoint hint, got: {msg}"
            );
            assert!(
                !lower.contains("error decoding response body"),
                "unexpected opaque error: {msg}"
            );
        }
        other => panic!("expected CliError::Config, got: {other:?}"),
    }
}

#[tokio::test]
async fn list_files_invalid_json_returns_decode_error_with_preview() {
    use axum::http::{StatusCode, header};
    use axum::routing::get;

    let app = axum::Router::new().route(
        "/api/v1/files",
        get(|| async {
            (
                StatusCode::OK,
                [(header::CONTENT_TYPE, "application/json")],
                r#"{"unexpected": true}"#,
            )
        }),
    );
    let (base_url, _task) = spawn_mock_router(app).await;
    let client = PasserelleClient::new(&base_url, "pat_test_123").unwrap();

    let err = client.list_files("").await.unwrap_err();
    match err {
        CliError::Decode {
            status,
            url,
            message,
        } => {
            assert_eq!(status, 200);
            assert!(url.contains("/api/v1/files"), "unexpected url: {url}");
            assert!(
                message.contains("unexpected"),
                "expected response preview in message, got: {message}"
            );
        }
        other => panic!("expected CliError::Decode, got: {other:?}"),
    }
}

#[tokio::test]
async fn upload_413_nginx_html_includes_client_max_body_size_hint() {
    use axum::http::{StatusCode, header};
    use axum::routing::post;

    let app = axum::Router::new().route(
        "/api/v1/files/upload",
        post(|| async {
            (
                StatusCode::PAYLOAD_TOO_LARGE,
                [(header::CONTENT_TYPE, "text/html")],
                "<html>\n<head><title>413 Request Entity Too Large</title></head>\n<body>\n<center><h1>413 Request Entity Too Large</h1></center>\n<hr><center>nginx</center>\n</body>\n</html>",
            )
        }),
    );
    let (base_url, _task) = spawn_mock_router(app).await;
    let client = PasserelleClient::new(&base_url, "pat_test_123").unwrap();

    let tmp = TempDir::new().unwrap();
    let local_file = tmp.path().join("rapport_nettoyage.txt");
    std::fs::write(&local_file, b"hello").unwrap();

    let err = client
        .upload_file(&local_file, "rw", false)
        .await
        .unwrap_err();
    match err {
        CliError::Api {
            status, message, ..
        } => {
            assert_eq!(status, 413);
            assert!(
                message.contains("client_max_body_size"),
                "expected client_max_body_size hint, got: {message}"
            );
        }
        other => panic!("expected CliError::Api(413), got: {other:?}"),
    }
}

#[tokio::test]
async fn discover_api_base_url_reads_config_json_and_handles_missing_or_invalid() {
    use axum::http::{StatusCode, header};
    use axum::routing::get;

    let app = axum::Router::new()
        .route(
            "/web/config.json",
            get(|| async {
                (
                    StatusCode::OK,
                    [(header::CONTENT_TYPE, "application/json")],
                    r#"{"apiBaseUrl": "https://host.example/passerelle-api/"}"#,
                )
            }),
        )
        .route(
            "/missing/config.json",
            get(|| async { (StatusCode::NOT_FOUND, "not found") }),
        )
        .route(
            "/bad/config.json",
            get(|| async {
                (
                    StatusCode::OK,
                    [(header::CONTENT_TYPE, "application/json")],
                    "not json",
                )
            }),
        );
    let (base_url, _task) = spawn_mock_router(app).await;

    let found = passerelle_cli::client::discover_api_base_url(&format!("{base_url}/web")).await;
    assert_eq!(
        found.as_deref(),
        Some("https://host.example/passerelle-api")
    );
    assert_eq!(
        passerelle_cli::client::discover_api_base_url(&format!("{base_url}/missing")).await,
        None
    );
    assert_eq!(
        passerelle_cli::client::discover_api_base_url(&format!("{base_url}/bad")).await,
        None
    );
}

#[test]
fn directory_listing_defaults_missing_additive_fields() {
    let raw = r#"{
        "currentPath": "",
        "parentPath": null,
        "entries": [
            {
                "name": "notes.txt",
                "path": "notes.txt",
                "isDirectory": false,
                "sizeBytes": 42,
                "modifiedAt": "2026-01-01T00:00:00Z",
                "mimeType": "text/plain"
            }
        ]
    }"#;
    let parsed: passerelle_cli::client::DirectoryListing = serde_json::from_str(raw).unwrap();
    assert!(!parsed.is_writable);
    assert!(parsed.breadcrumbs.is_empty());
    assert_eq!(parsed.entries.len(), 1);
    assert!(!parsed.entries[0].has_thumbnail);
    assert_eq!(parsed.entries[0].active_share_count, 0);
    assert!(!parsed.entries[0].is_writable);
}
