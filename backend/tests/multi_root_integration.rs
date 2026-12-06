mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
use serde_json::{Value, json};
use tempfile::TempDir;

#[tokio::test]
async fn dynamic_roots_crud_switches_between_single_and_virtual_root() {
    let env = TestEnv::new().await;
    let (token, _) = env.login().await;

    // 1. Initially only 1 static root -> GET /api/v1/roots returns 1 static root
    let req = Request::builder()
        .uri("/api/v1/roots")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let body: Value = serde_json::from_slice(&bytes).unwrap();
    let roots = body["roots"].as_array().unwrap();
    assert_eq!(roots.len(), 1);
    assert_eq!(roots[0]["isStatic"], true);
    assert!(roots[0]["id"].is_null());

    // 2. Single-root mode lists files directly (readme.txt at root)
    let req = Request::builder()
        .uri("/api/v1/files")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let listing: Value = serde_json::from_slice(&bytes).unwrap();
    let names: Vec<&str> = listing["entries"]
        .as_array()
        .unwrap()
        .iter()
        .map(|e| e["name"].as_str().unwrap())
        .collect();
    assert!(names.contains(&"readme.txt"));

    // 3. Add a dynamic root folder
    let extra_dir = TempDir::new().unwrap();
    std::fs::write(extra_dir.path().join("movie.mp4"), b"video-bytes").unwrap();

    let add_req = Request::builder()
        .method("POST")
        .uri("/api/v1/roots")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "name": "Videos",
                "path": extra_dir.path().to_string_lossy()
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = env.send(add_req).await;
    assert_eq!(status, StatusCode::CREATED);
    let created: Value = serde_json::from_slice(&bytes).unwrap();
    let created_id = created["id"].as_str().unwrap().to_string();
    assert_eq!(created["name"], "Videos");
    assert_eq!(created["isStatic"], false);

    // 4. Duplicate name -> 409 ROOT_ALREADY_EXISTS
    let dup_req = Request::builder()
        .method("POST")
        .uri("/api/v1/roots")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "name": "videos",
                "path": extra_dir.path().to_string_lossy()
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = env.send(dup_req).await;
    assert_eq!(status, StatusCode::CONFLICT);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "ROOT_ALREADY_EXISTS");

    // 5. Now in multi-root mode -> GET /api/v1/files lists virtual root entries
    let req = Request::builder()
        .uri("/api/v1/files")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let listing: Value = serde_json::from_slice(&bytes).unwrap();
    let entries = listing["entries"].as_array().unwrap();
    assert_eq!(entries.len(), 2);
    assert!(
        entries
            .iter()
            .any(|e| e["name"] == "Videos" && e["isDirectory"] == true)
    );

    // 6. Navigate into Videos and list its contents
    let req = Request::builder()
        .uri("/api/v1/files?path=Videos")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let videos_listing: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(videos_listing["entries"][0]["name"], "movie.mp4");
    assert_eq!(videos_listing["entries"][0]["path"], "Videos/movie.mp4");

    // 7. Search from virtual root finds files in both roots
    let req = Request::builder()
        .uri("/api/v1/files/search?q=movie")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let search: Value = serde_json::from_slice(&bytes).unwrap();
    let results = search["results"].as_array().unwrap();
    assert_eq!(results.len(), 1);
    assert_eq!(results[0]["path"], "Videos/movie.mp4");

    // 8. Delete the dynamic root -> reverts to single-root mode
    let del_req = Request::builder()
        .method("DELETE")
        .uri(format!("/api/v1/roots/{created_id}"))
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(del_req).await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    let req = Request::builder()
        .uri("/api/v1/files")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let listing: Value = serde_json::from_slice(&bytes).unwrap();
    let names: Vec<&str> = listing["entries"]
        .as_array()
        .unwrap()
        .iter()
        .map(|e| e["name"].as_str().unwrap())
        .collect();
    assert!(names.contains(&"readme.txt"));
}
