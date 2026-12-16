mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
use http_body_util::BodyExt;
use passerelle_backend::build_app;
use passerelle_backend::infrastructure::config::{
    Config, DEFAULT_MAX_ZIP_SIZE_BYTES, DataDirConfig,
};
use serde_json::{Value, json};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use tempfile::TempDir;
use tower::ServiceExt;

#[tokio::test]
async fn search_supports_accents_multi_tokens_path_categories_sorting_and_truncation() {
    let data_dir = TempDir::new().unwrap();
    let state_dir = TempDir::new().unwrap();

    let summer_dir = data_dir.path().join("Photos").join("Été 2025");
    std::fs::create_dir_all(&summer_dir).unwrap();
    std::fs::write(summer_dir.join("Plage_Été_2025.jpg"), vec![0u8; 4096]).unwrap();
    std::fs::write(summer_dir.join("Montagne_Été.png"), vec![0u8; 1024]).unwrap();
    std::fs::write(summer_dir.join("notes_été.pdf"), vec![0u8; 2048]).unwrap();
    std::fs::write(summer_dir.join("backup_été.zip"), vec![0u8; 8192]).unwrap();
    std::fs::write(summer_dir.join("clip_été.mp4"), vec![0u8; 16384]).unwrap();
    std::fs::write(summer_dir.join("chanson_été.mp3"), vec![0u8; 512]).unwrap();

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
        search_index_refresh_secs: 0,
        ..Config::default()
    };

    let app = build_app(&config).await.unwrap();

    // Login
    let login_req = Request::builder()
        .method("POST")
        .uri("/api/v1/auth/login")
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "SearchTest"
            })
            .to_string(),
        ))
        .unwrap();
    let resp = app.clone().oneshot(login_req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let v: Value = serde_json::from_slice(&body).unwrap();
    let access = v["accessToken"].as_str().unwrap().to_string();

    // 1. Multi-token + accent-insensitive match on filename
    let req = Request::builder()
        .uri("/api/v1/files/search?q=plage%20ete")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 1);
    assert_eq!(payload["truncated"], false);
    assert_eq!(payload["results"][0]["name"], "Plage_Été_2025.jpg");

    // 2. Path match when query contains '/'
    let req = Request::builder()
        .uri("/api/v1/files/search?q=photos/ete%20notes")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 1);
    assert_eq!(payload["results"][0]["name"], "notes_été.pdf");

    // 3. Category filter (image) + sort by size desc
    let req = Request::builder()
        .uri("/api/v1/files/search?q=ete&type=image&sortBy=size&sortOrder=desc")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 2);
    assert_eq!(payload["results"][0]["name"], "Plage_Été_2025.jpg");
    assert_eq!(payload["results"][1]["name"], "Montagne_Été.png");

    // 4. Category filter (folder)
    let req = Request::builder()
        .uri("/api/v1/files/search?q=ete&type=folder")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 1);
    assert_eq!(payload["results"][0]["name"], "Été 2025");

    // 5. Limit + totalCount + truncated
    let req = Request::builder()
        .uri("/api/v1/files/search?q=ete&limit=2")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["results"].as_array().unwrap().len(), 2);
    assert_eq!(payload["totalCount"], 7);
    assert_eq!(payload["truncated"], true);

    // 6. New file on disk is picked up when refresh=true
    std::fs::write(summer_dir.join("soleil_été.txt"), b"sun").unwrap();
    let req = Request::builder()
        .uri("/api/v1/files/search?q=soleil&refresh=true")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 1);
    assert_eq!(payload["results"][0]["name"], "soleil_été.txt");
}

#[tokio::test]
async fn search_existing_test_env_returns_total_count_and_truncated_fields() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    let req = Request::builder()
        .uri("/api/v1/files/search?q=kyoto")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, body) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 1);
    assert_eq!(payload["truncated"], false);
    assert_eq!(payload["results"][0]["name"], "kyoto.txt");
}

#[tokio::test]
async fn search_sqlite_mode_works_end_to_end_via_http_api() {
    let data_dir = TempDir::new().unwrap();
    let state_dir = TempDir::new().unwrap();

    let summer_dir = data_dir.path().join("Photos").join("Été 2025");
    std::fs::create_dir_all(&summer_dir).unwrap();
    std::fs::write(summer_dir.join("Plage_Été_2025.jpg"), vec![0u8; 4096]).unwrap();
    std::fs::write(summer_dir.join("cv.pdf"), vec![0u8; 1024]).unwrap();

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
        search_index_refresh_secs: 0,
        search_index_mode: passerelle_backend::infrastructure::config::SearchIndexMode::Sqlite,
        ..Config::default()
    };

    let app = build_app(&config).await.unwrap();

    let login_req = Request::builder()
        .method("POST")
        .uri("/api/v1/auth/login")
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "SqliteSearchTest"
            })
            .to_string(),
        ))
        .unwrap();
    let resp = app.clone().oneshot(login_req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let v: Value = serde_json::from_slice(&body).unwrap();
    let access = v["accessToken"].as_str().unwrap().to_string();

    let req = Request::builder()
        .uri("/api/v1/files/search?q=plage%20ete&refresh=true")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let body = resp.into_body().collect().await.unwrap().to_bytes();
    let payload: Value = serde_json::from_slice(&body).unwrap();
    assert_eq!(payload["totalCount"], 1);
    assert_eq!(payload["results"][0]["name"], "Plage_Été_2025.jpg");

    assert!(state_dir.path().join("search_index.db").exists());
}
