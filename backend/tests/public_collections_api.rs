mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
use image::{ImageBuffer, Rgb};
use passerelle_backend::build_app_with_limits;
use passerelle_backend::infrastructure::config::{
    Config, DEFAULT_MAX_ZIP_SIZE_BYTES, DataDirConfig,
};
use serde_json::{Value, json};
use std::io::{Cursor, Read};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::time::Duration;
use tempfile::TempDir;
use tower::ServiceExt;
use zip::ZipArchive;

struct Phase2Env {
    _data_dir: TempDir,
    _state_dir: TempDir,
    app: axum::Router,
}

impl Phase2Env {
    async fn new() -> Self {
        let data_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        let shared = data_dir.path().join("Album");
        let sub = shared.join("Day1");
        let sibling = data_dir.path().join("Secret");
        let folder_a = data_dir.path().join("FolderA");
        let folder_b = data_dir.path().join("FolderB");
        std::fs::create_dir_all(&sub).unwrap();
        std::fs::create_dir_all(&sibling).unwrap();
        std::fs::create_dir_all(&folder_a).unwrap();
        std::fs::create_dir_all(&folder_b).unwrap();

        std::fs::write(shared.join("hello.txt"), b"0123456789ABCDEF").unwrap();
        std::fs::write(shared.join(".hidden"), b"nope").unwrap();
        std::fs::write(sub.join("day1.txt"), b"Day 1 notes").unwrap();
        std::fs::write(sibling.join("secret.txt"), b"TOP_SECRET").unwrap();

        // Colliding filenames across two folders for collection ZIP test
        std::fs::write(folder_a.join("dup.txt"), b"FROM_A").unwrap();
        std::fs::write(folder_b.join("dup.txt"), b"FROM_B").unwrap();

        // Valid PNG image inside Album
        let img = ImageBuffer::from_fn(200, 150, |x, y| {
            Rgb([(x % 255) as u8, (y % 255) as u8, 100])
        });
        img.save(shared.join("cover.png")).unwrap();

        // Symlink inside Album pointing to sibling secret file
        #[cfg(unix)]
        std::os::unix::fs::symlink(sibling.join("secret.txt"), shared.join("escape.txt")).unwrap();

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
            base_path: "".to_string(),
            allowed_origins: vec!["http://localhost:3000".to_string()],
            max_zip_size_bytes: DEFAULT_MAX_ZIP_SIZE_BYTES,
            search_index_refresh_secs: 0,
            ..Config::default()
        };

        let app = build_app_with_limits(&config, 50, 50, Duration::from_secs(60))
            .await
            .unwrap();

        Self {
            _data_dir: data_dir,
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

#[tokio::test]
async fn browsable_folder_blocks_traversal_and_preserves_quota() {
    let env = Phase2Env::new().await;
    let token = env.login().await;

    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/shares")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "relativePath": "Album",
                        "customSlug": "album-pub",
                        "maxDownloads": 1,
                        "allowFolderBrowse": true
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);
    let share: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(share["allowFolderBrowse"], true);

    // 1. Browse root & subpath — visible files shown, hidden omitted
    let (st, _, html_bytes) = env
        .send(
            Request::builder()
                .uri("/album-pub")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let html = String::from_utf8(html_bytes).unwrap();
    assert!(html.contains("hello.txt"));
    assert!(html.contains("cover.png"));
    assert!(html.contains("Day1"));
    assert!(!html.contains(".hidden"));

    let (st, _, sub_bytes) = env
        .send(
            Request::builder()
                .uri("/album-pub?subpath=Day1")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert!(String::from_utf8(sub_bytes).unwrap().contains("day1.txt"));

    // 2. Thumbnail scoped to share returns WebP
    let (st, headers, thumb_bytes) = env
        .send(
            Request::builder()
                .uri("/d/album-pub/thumb?path=cover.png")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert_eq!(
        headers
            .get(header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok()),
        Some("image/webp")
    );
    assert!(!thumb_bytes.is_empty());

    // 3. Inline preview does NOT exhaust quota=1
    let (st, headers, _) = env
        .send(
            Request::builder()
                .uri("/d/album-pub/item?path=hello.txt&inline=true")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert!(
        headers
            .get(header::CONTENT_DISPOSITION)
            .and_then(|v| v.to_str().ok())
            .is_some_and(|s| s.starts_with("inline"))
    );

    // 4. Security: path traversal & symlink escape blocked
    for bad in [
        "/album-pub?subpath=../Secret",
        "/d/album-pub/item?path=../Secret/secret.txt",
        "/d/album-pub/thumb?path=../Secret/secret.txt",
        "/d/album-pub/item?path=escape.txt",
        "/d/album-pub/item?path=.hidden",
    ] {
        let (bad_st, _, _) = env
            .send(Request::builder().uri(bad).body(Body::empty()).unwrap())
            .await;
        assert!(
            matches!(bad_st, StatusCode::FORBIDDEN | StatusCode::NOT_FOUND),
            "Expected 403/404 for {bad}, got {bad_st}"
        );
    }

    // 5. Verify downloadCount is still 0 before real download
    let (st, _, list_body) = env
        .send(
            Request::builder()
                .uri("/api/v1/shares")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let shares: Value = serde_json::from_slice(&list_body).unwrap();
    assert_eq!(shares["shares"][0]["downloadCount"], 0);

    // 6. With maxDownloads set, a range request is NOT exempt (fail-closed):
    // it consumes the quota, so the next full download is rejected.
    let (st, _, range_data) = env
        .send(
            Request::builder()
                .uri("/d/album-pub/item?path=hello.txt")
                .header(header::RANGE, "bytes=10-")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::PARTIAL_CONTENT);
    assert_eq!(range_data, b"ABCDEF");

    let (st, _, _) = env
        .send(
            Request::builder()
                .uri("/d/album-pub/item?path=hello.txt")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::GONE);

    let (st, _, list_body) = env
        .send(
            Request::builder()
                .uri("/api/v1/shares")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let shares: Value = serde_json::from_slice(&list_body).unwrap();
    assert_eq!(shares["shares"][0]["downloadCount"], 1);
}

#[tokio::test]
async fn collection_share_zips_with_dedup_and_scopes_items() {
    let env = Phase2Env::new().await;
    let token = env.login().await;

    let (st, _, body) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/shares/collection")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "paths": ["FolderA/dup.txt", "FolderB/dup.txt", "Album/Day1"],
                        "title": "My Selection",
                        "customSlug": "my-collection"
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);
    let share: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(share["kind"], "collection");
    assert_eq!(share["collectionItemCount"], 3);

    // Public page lists items
    let (st, _, html_bytes) = env
        .send(
            Request::builder()
                .uri("/my-collection")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let html = String::from_utf8(html_bytes).unwrap();
    assert!(html.contains("My Selection"));
    assert!(html.contains("dup.txt"));
    assert!(html.contains("Day1"));

    // Non-member sibling file blocked
    let (st, _, _) = env
        .send(
            Request::builder()
                .uri("/d/my-collection/item?path=Secret/secret.txt")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert!(matches!(st, StatusCode::FORBIDDEN | StatusCode::NOT_FOUND));

    // Member file inside directory item works
    let (st, _, day1) = env
        .send(
            Request::builder()
                .uri("/d/my-collection/item?path=Album/Day1/day1.txt")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert_eq!(day1, b"Day 1 notes");

    // Download ZIP64 contains both colliding files deduplicated + directory subtree
    let (st, headers, zip_bytes) = env
        .send(
            Request::builder()
                .uri("/d/my-collection")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    assert_eq!(
        headers
            .get(header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok()),
        Some("application/zip")
    );
    let mut archive = ZipArchive::new(Cursor::new(zip_bytes)).unwrap();
    let mut contents = Vec::new();
    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).unwrap();
        let mut s = String::new();
        entry.read_to_string(&mut s).unwrap();
        contents.push((entry.name().unwrap().into_owned(), s));
    }
    assert_eq!(contents.len(), 3, "Expected 3 entries in ZIP: {contents:?}");
    let values: Vec<&str> = contents.iter().map(|(_, v)| v.as_str()).collect();
    assert!(values.contains(&"FROM_A"));
    assert!(values.contains(&"FROM_B"));
    assert!(values.contains(&"Day 1 notes"));
}

#[tokio::test]
async fn folder_share_with_allow_folder_browse_false_disables_browsing() {
    let env = TestEnv::new().await;
    let (token, _) = env.login().await;

    let (st, _, _) = env
        .send(
            Request::builder()
                .method("POST")
                .uri("/api/v1/shares")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "relativePath": "Photos/Vacances",
                        "customSlug": "zip-only",
                        "allowFolderBrowse": false
                    })
                    .to_string(),
                ))
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::CREATED);

    let (st, _, html_bytes) = env
        .send(
            Request::builder()
                .uri("/zip-only")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::OK);
    let html = String::from_utf8(html_bytes).unwrap();
    assert!(!html.contains("notes.txt"));
    assert!(html.contains(".zip"));

    let (st, _, _) = env
        .send(
            Request::builder()
                .uri("/d/zip-only/item?path=notes.txt")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
    assert_eq!(st, StatusCode::FORBIDDEN);
}
