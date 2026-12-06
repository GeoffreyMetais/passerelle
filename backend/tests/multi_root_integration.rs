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

#[tokio::test]
async fn per_root_read_only_patch_and_is_writable_flags() {
    let env = TestEnv::new().await;
    let (token, _) = env.login().await;

    // Static root defaults to read-write (isReadOnly: false, isOsReadOnly: false)
    let req = Request::builder()
        .uri("/api/v1/roots")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let body: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(body["roots"][0]["isReadOnly"], false);
    assert_eq!(body["roots"][0]["isOsReadOnly"], false);

    // Single-root listing has isWritable: true
    let req = Request::builder()
        .uri("/api/v1/files")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let listing: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(listing["isWritable"], true);
    assert_eq!(listing["entries"][0]["isWritable"], true);

    // Add a dynamic root configured as read-only
    let ro_dir = TempDir::new().unwrap();
    std::fs::write(ro_dir.path().join("doc.txt"), b"read-only").unwrap();

    let add_req = Request::builder()
        .method("POST")
        .uri("/api/v1/roots")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "name": "Archive",
                "path": ro_dir.path().to_string_lossy(),
                "isReadOnly": true
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = env.send(add_req).await;
    assert_eq!(status, StatusCode::CREATED);
    let created: Value = serde_json::from_slice(&bytes).unwrap();
    let archive_id = created["id"].as_str().unwrap().to_string();
    assert_eq!(created["isReadOnly"], true);
    assert_eq!(created["isOsReadOnly"], false);

    // Multi-root virtual root has DirectoryListing.isWritable = false,
    // while each root entry reflects its own !isReadOnly.
    let req = Request::builder()
        .uri("/api/v1/files")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let vroot: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(vroot["isWritable"], false);
    let entries = vroot["entries"].as_array().unwrap();
    let archive_entry = entries.iter().find(|e| e["name"] == "Archive").unwrap();
    let static_entry = entries.iter().find(|e| e["name"] != "Archive").unwrap();
    assert_eq!(archive_entry["isWritable"], false);
    assert_eq!(static_entry["isWritable"], true);

    // Inside Archive: DirectoryListing.isWritable = false and entries have isWritable = false
    let req = Request::builder()
        .uri("/api/v1/files?path=Archive")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let archive_listing: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(archive_listing["isWritable"], false);
    assert_eq!(archive_listing["entries"][0]["isWritable"], false);

    // PATCH /api/v1/roots/{id} toggles isReadOnly to false -> 200 OK
    let patch_req = Request::builder()
        .method("PATCH")
        .uri(format!("/api/v1/roots/{archive_id}"))
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(json!({ "isReadOnly": false }).to_string()))
        .unwrap();
    let (status, _, bytes) = env.send(patch_req).await;
    assert_eq!(status, StatusCode::OK);
    let patched: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(patched["isReadOnly"], false);
    assert_eq!(patched["isOsReadOnly"], false);

    // Now Archive listing has isWritable = true
    let req = Request::builder()
        .uri("/api/v1/files?path=Archive")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::OK);
    let archive_listing: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(archive_listing["isWritable"], true);
    assert_eq!(archive_listing["entries"][0]["isWritable"], true);

    // PATCH unknown root ID -> 404 NOT_FOUND
    let patch_missing = Request::builder()
        .method("PATCH")
        .uri("/api/v1/roots/00000000-0000-0000-0000-000000000099")
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(json!({ "isReadOnly": true }).to_string()))
        .unwrap();
    let (status, _, _) = env.send(patch_missing).await;
    assert_eq!(status, StatusCode::NOT_FOUND);

    // OS-level read-only directory cannot be switched to isReadOnly: false via PATCH
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let os_ro_dir = TempDir::new().unwrap();
        let ro_path = os_ro_dir.path().to_path_buf();
        std::fs::set_permissions(&ro_path, std::fs::Permissions::from_mode(0o555)).unwrap();

        let can_write_probe = std::fs::write(ro_path.join(".probe"), b"x").is_ok();
        if !can_write_probe {
            let add_os_ro = Request::builder()
                .method("POST")
                .uri("/api/v1/roots")
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(
                    json!({
                        "name": "OsLocked",
                        "path": ro_path.to_string_lossy(),
                        "isReadOnly": false
                    })
                    .to_string(),
                ))
                .unwrap();
            let (status, _, bytes) = env.send(add_os_ro).await;
            assert_eq!(status, StatusCode::CREATED);
            let created_os_ro: Value = serde_json::from_slice(&bytes).unwrap();
            assert_eq!(created_os_ro["isOsReadOnly"], true);
            assert_eq!(created_os_ro["isReadOnly"], true);
            let os_ro_id = created_os_ro["id"].as_str().unwrap();

            let patch_unlock = Request::builder()
                .method("PATCH")
                .uri(format!("/api/v1/roots/{os_ro_id}"))
                .header(header::AUTHORIZATION, format!("Bearer {token}"))
                .header(header::CONTENT_TYPE, "application/json")
                .body(Body::from(json!({ "isReadOnly": false }).to_string()))
                .unwrap();
            let (status, _, bytes) = env.send(patch_unlock).await;
            assert_eq!(status, StatusCode::FORBIDDEN);
            let err: Value = serde_json::from_slice(&bytes).unwrap();
            assert_eq!(err["code"], "READ_ONLY");
        }

        std::fs::set_permissions(&ro_path, std::fs::Permissions::from_mode(0o755)).unwrap();
    }
}

#[tokio::test]
async fn sqlite_migration_adds_is_read_only_to_existing_root_folders_table() {
    use passerelle_backend::domain::ports::RootFolderRepository;
    use passerelle_backend::infrastructure::persistence::{
        SqliteRootFolderRepository, init_sqlite_pool,
    };
    use sqlx::sqlite::SqlitePoolOptions;

    let state_dir = TempDir::new().unwrap();
    let db_path = state_dir.path().join("passerelle.db");
    let db_url = format!("sqlite://{}?mode=rwc", db_path.display());

    // Simulate an existing v2 database that has root_folders without is_read_only,
    // and _sqlx_migrations for 0001 and 0002? Instead test via init_sqlite_pool on fresh DB
    // or verify column exists and defaults to false after inserting without column.
    {
        let pool = SqlitePoolOptions::new().connect(&db_url).await.unwrap();
        sqlx::query(
            "CREATE TABLE root_folders (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL UNIQUE COLLATE NOCASE, path TEXT NOT NULL UNIQUE, created_at TEXT NOT NULL);",
        )
        .execute(&pool)
        .await
        .unwrap();
        sqlx::query(
            "INSERT INTO root_folders (id, name, path, created_at) VALUES ('01936d8a-7c10-7000-8000-000000000001', 'Legacy', '/tmp', '2026-01-01T00:00:00Z');",
        )
        .execute(&pool)
        .await
        .unwrap();
        pool.close().await;
    }

    // Remove the pre-created table if sqlx::migrate! expects clean migration history,
    // OR ensure our DB initializer safely handles pre-existing root_folders without is_read_only!
    //Wait: let's test the exact pre-existing DB migration path!
    let pool = init_sqlite_pool(state_dir.path()).await.unwrap();
    let repo = SqliteRootFolderRepository::new(pool);
    let roots = repo.list().await.unwrap();
    assert_eq!(roots.len(), 1);
    assert!(!roots[0].is_read_only);
}
