mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use base64::Engine;
use base64::engine::general_purpose::STANDARD as BASE64;
use common::TestEnv;
use serde_json::{Value, json};
use std::io::{Cursor, Read};

#[tokio::test]
async fn password_protected_share_unlock_cookie_basic_auth_and_range_fail_closed_on_quota() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "readme.txt",
                "customSlug": "secure-readme",
                "password": "my-secret-password",
                "maxDownloads": 2
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, _) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);

    // Public page shows the locked form
    let page_req = Request::builder()
        .uri("/secure-readme")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(page_req).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(bytes).unwrap();
    assert!(html.contains("/secure-readme/unlock"));
    assert!(html.len() < 20 * 1024);

    // Download without password is rejected
    let dl_no_auth = Request::builder()
        .uri("/d/secure-readme")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(dl_no_auth).await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // Password in the URL query is rejected: it leaks into logs and browser history
    let dl_query = Request::builder()
        .uri("/d/secure-readme?password=my-secret-password")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(dl_query).await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // Unlock via form -> 303 + Set-Cookie HttpOnly
    let unlock_req = Request::builder()
        .method("POST")
        .uri("/secure-readme/unlock")
        .header(header::CONTENT_TYPE, "application/x-www-form-urlencoded")
        .body(Body::from("password=my-secret-password"))
        .unwrap();
    let (status, headers, _) = env.send(unlock_req).await;
    assert_eq!(status, StatusCode::SEE_OTHER);
    let set_cookie = headers
        .get(header::SET_COOKIE)
        .unwrap()
        .to_str()
        .unwrap()
        .to_string();
    assert!(set_cookie.contains("HttpOnly"));
    let cookie_kv = set_cookie.split(';').next().unwrap().to_string();

    // Unlocked page shows the /d/secure-readme button
    let unlocked_page = Request::builder()
        .uri("/secure-readme")
        .header(header::COOKIE, &cookie_kv)
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(unlocked_page).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(bytes).unwrap();
    assert!(html.contains("/d/secure-readme"));

    // Range download 0-3 (consumes 1 quota -> downloadCount = 1)
    let dl_part1 = Request::builder()
        .uri("/d/secure-readme")
        .header(header::COOKIE, &cookie_kv)
        .header(header::RANGE, "bytes=0-3")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(dl_part1).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(bytes, b"0123");

    // Range resume 4-7 (offset > 0): with maxDownloads set, the resume is NOT exempt
    // (fail-closed) so a Range header cannot bypass the quota -> downloadCount = 2
    let dl_part2 = Request::builder()
        .uri("/d/secure-readme")
        .header(header::COOKIE, &cookie_kv)
        .header(header::RANGE, "bytes=4-7")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(dl_part2).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(bytes, b"4567");

    // Check that downloadCount is now 2 (quota exhausted)
    let list_req = Request::builder()
        .uri("/api/v1/shares?path=readme.txt")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let (_, _, bytes) = env.send(list_req).await;
    let list_json: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(list_json["shares"][0]["downloadCount"], 2);

    // Quota exhausted: even a valid Basic auth download is rejected
    let basic = BASE64.encode("anyuser:my-secret-password");
    let dl_basic = Request::builder()
        .uri("/d/secure-readme")
        .header(header::AUTHORIZATION, format!("Basic {basic}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(dl_basic).await;
    assert_eq!(status, StatusCode::GONE);
}

#[tokio::test]
async fn folder_download_streams_valid_zip_with_nested_structure() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "Photos/Vacances",
                "customSlug": "vacances-zip"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, _) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);

    let dl_req = Request::builder()
        .uri("/d/vacances-zip")
        .body(Body::empty())
        .unwrap();
    let (status, headers, bytes) = env.send(dl_req).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        headers.get(header::CONTENT_TYPE).unwrap(),
        "application/zip"
    );
    assert!(
        headers
            .get(header::CONTENT_DISPOSITION)
            .unwrap()
            .to_str()
            .unwrap()
            .contains("Vacances.zip")
    );

    let mut archive = zip::ZipArchive::new(Cursor::new(bytes)).unwrap();
    let mut file_names = Vec::new();
    for i in 0..archive.len() {
        let f = archive.by_index(i).unwrap();
        file_names.push(f.name().unwrap().into_owned());
    }
    file_names.sort();
    assert_eq!(
        file_names,
        vec![
            "Vacances/Japon/kyoto.txt",
            "Vacances/notes.txt",
            "Vacances/plage.png",
        ]
    );

    let mut kyoto = archive.by_name("Vacances/Japon/kyoto.txt").unwrap();
    let mut content = String::new();
    kyoto.read_to_string(&mut content).unwrap();
    assert_eq!(content, "Kyoto temple");
}

async fn create_file_share(env: &TestEnv, access: &str, slug: &str, max_downloads: Option<u64>) {
    let mut payload = json!({
        "relativePath": "readme.txt",
        "customSlug": slug,
    });
    if let Some(max) = max_downloads {
        payload["maxDownloads"] = json!(max);
    }
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(payload.to_string()))
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(
        status,
        StatusCode::CREATED,
        "share creation failed: {}",
        String::from_utf8_lossy(&bytes)
    );
}

async fn share_download_count(env: &TestEnv, access: &str) -> i64 {
    let req = Request::builder()
        .uri("/api/v1/shares?path=readme.txt")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let (_, _, bytes) = env.send(req).await;
    let list_json: Value = serde_json::from_slice(&bytes).unwrap();
    list_json["shares"][0]["downloadCount"].as_i64().unwrap()
}

#[tokio::test]
async fn suffix_range_consumes_quota_when_max_downloads_is_set() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;
    create_file_share(&env, &access, "quota-suffix", Some(1)).await;

    // A suffix range `bytes=-16` covers the whole 16-byte file: it is NOT a resume
    // and MUST consume the single download quota.
    let req = Request::builder()
        .uri("/d/quota-suffix")
        .header(header::RANGE, "bytes=-16")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(bytes, b"0123456789ABCDEF");

    assert_eq!(share_download_count(&env, &access).await, 1);

    // Quota is now exhausted: any further download must be rejected.
    let req = Request::builder()
        .uri("/d/quota-suffix")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(req).await;
    assert_eq!(status, StatusCode::GONE);
}

#[tokio::test]
async fn offset_range_first_request_consumes_quota_when_max_downloads_is_set() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;
    create_file_share(&env, &access, "quota-offset", Some(1)).await;

    // A first request with an offset range is not a provable resume: it must consume quota.
    let req = Request::builder()
        .uri("/d/quota-offset")
        .header(header::RANGE, "bytes=1-")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(bytes, b"123456789ABCDEF");

    assert_eq!(share_download_count(&env, &access).await, 1);

    let req = Request::builder()
        .uri("/d/quota-offset")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(req).await;
    assert_eq!(status, StatusCode::GONE);
}

#[tokio::test]
async fn range_resume_still_exempt_when_no_quota_is_configured() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;
    create_file_share(&env, &access, "no-quota-resume", None).await;

    let req = Request::builder()
        .uri("/d/no-quota-resume")
        .header(header::RANGE, "bytes=0-3")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(bytes, b"0123");
    assert_eq!(share_download_count(&env, &access).await, 1);

    // Without a quota there is nothing to bypass: resumes keep not double-counting.
    let req = Request::builder()
        .uri("/d/no-quota-resume")
        .header(header::RANGE, "bytes=4-7")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(bytes, b"4567");
    assert_eq!(share_download_count(&env, &access).await, 1);
}

#[tokio::test]
async fn markdown_file_and_folder_share_render_markdown_preview() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    let docs_dir = env.data_dir().join("Docs");
    std::fs::create_dir_all(&docs_dir).unwrap();
    std::fs::write(
        docs_dir.join("guide.md"),
        b"# Hello Passerelle\n\n**Bold** and `code`.",
    )
    .unwrap();
    std::fs::write(docs_dir.join("plain.txt"), b"Plain text").unwrap();

    // 1. Single markdown file share
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "Docs/guide.md",
                "customSlug": "guide-md"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, _) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);

    let page_req = Request::builder()
        .uri("/guide-md")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(page_req).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(bytes).unwrap();
    assert!(
        html.contains("preview-md"),
        "expected markdown preview container on single .md file share"
    );
    assert!(
        html.contains("/d/guide-md/item?inline=true"),
        "expected inline item URL in markdown preview"
    );
    assert!(
        html.contains("mermaid-block") && html.contains("mermaid@11"),
        "expected lazy Mermaid diagram rendering support in markdown preview"
    );

    // 2. Browsable folder share containing both .md and .txt
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "Docs",
                "customSlug": "docs-folder",
                "allowFolderBrowse": true
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, _) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);

    let browse_req = Request::builder()
        .uri("/docs-folder")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(browse_req).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(bytes).unwrap();
    assert!(
        html.contains(r#"data-kind="markdown""#),
        "expected markdown entry to have data-kind=\"markdown\""
    );
}
