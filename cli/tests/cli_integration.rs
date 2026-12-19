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
