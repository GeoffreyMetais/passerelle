mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
use serde_json::{Value, json};

#[tokio::test]
async fn unified_text_and_uploaded_file_shares_lifecycle() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    // 1. POST /api/v1/shares/text - plaintext text share with maxDownloads = 1
    let req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares/text")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "content": "Secret secret note content",
                "title": "Secret Note",
                "isMarkdown": false,
                "isEncrypted": false,
                "customSlug": "secret-note-1",
                "maxDownloads": 1
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = env.send(req).await;
    assert_eq!(status, StatusCode::CREATED);
    let share: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(share["slug"], "secret-note-1");
    assert_eq!(share["kind"], "text");
    assert_eq!(share["downloadCount"], 0);

    // 2. GET /secret-note-1 -> 200 OK HTML (ReadyText) and does NOT increment download_count
    let get_page = Request::builder()
        .uri("/secret-note-1")
        .body(Body::empty())
        .unwrap();
    let (status, _headers, html_bytes) = env.send(get_page).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(html_bytes).unwrap();
    assert!(html.contains("Secret Note"));
    assert!(html.contains("Révéler le contenu"));

    // Verify download_count is still 0
    let list_req = Request::builder()
        .uri("/api/v1/shares?activeOnly=false")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let (_, _, list_bytes) = env.send(list_req).await;
    let list_res: Value = serde_json::from_slice(&list_bytes).unwrap();
    let created_share = list_res["shares"]
        .as_array()
        .unwrap()
        .iter()
        .find(|s| s["slug"] == "secret-note-1")
        .unwrap();
    assert_eq!(created_share["downloadCount"], 0);

    // 3. POST /secret-note-1/reveal -> 200 OK JSON with "content", increments download_count
    let reveal_req = Request::builder()
        .method("POST")
        .uri("/secret-note-1/reveal")
        .body(Body::empty())
        .unwrap();
    let (status, _, reveal_bytes) = env.send(reveal_req).await;
    assert_eq!(status, StatusCode::OK);
    let reveal_res: Value = serde_json::from_slice(&reveal_bytes).unwrap();
    assert_eq!(reveal_res["content"], "Secret secret note content");
    assert_eq!(reveal_res["isEncrypted"], false);

    // Second POST /secret-note-1/reveal -> 410 Gone (QUOTA_EXCEEDED)
    let reveal_req2 = Request::builder()
        .method("POST")
        .uri("/secret-note-1/reveal")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(reveal_req2).await;
    assert_eq!(status, StatusCode::GONE);

    // 4. POST /api/v1/shares/text with oversized content -> 413 Payload Too Large
    let oversized = "a".repeat(2 * 1024 * 1024); // 2 MB > 1 MiB max
    let oversized_req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares/text")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "content": oversized,
                "title": "Oversized"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, _) = env.send(oversized_req).await;
    assert_eq!(status, StatusCode::PAYLOAD_TOO_LARGE);

    // 5. POST /api/v1/shares/upload (multipart file upload)
    let boundary = "------------------------1234567890abcdef";
    let multipart_body = format!(
        "--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"test-upload.txt\"\r\nContent-Type: text/plain\r\n\r\nHello uploaded file content for streaming and deletion\r\n--{boundary}\r\nContent-Disposition: form-data; name=\"customSlug\"\r\n\r\nuploaded-file-slug\r\n--{boundary}--\r\n"
    );
    let upload_req = Request::builder()
        .method("POST")
        .uri("/api/v1/shares/upload")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(
            header::CONTENT_TYPE,
            format!("multipart/form-data; boundary={boundary}"),
        )
        .body(Body::from(multipart_body))
        .unwrap();

    let (status, _, upload_bytes) = env.send(upload_req).await;
    assert_eq!(status, StatusCode::CREATED);
    let up_share: Value = serde_json::from_slice(&upload_bytes).unwrap();
    assert_eq!(up_share["slug"], "uploaded-file-slug");
    assert_eq!(up_share["kind"], "uploadedFile");
    let share_id = up_share["id"].as_str().unwrap().to_string();

    // GET /uploaded-file-slug -> 200 OK HTML (download page)
    let page_req = Request::builder()
        .uri("/uploaded-file-slug")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(page_req).await;
    assert_eq!(status, StatusCode::OK);

    // GET /d/uploaded-file-slug with Range header -> 206 Partial Content
    let range_req = Request::builder()
        .uri("/d/uploaded-file-slug")
        .header(header::RANGE, "bytes=0-5")
        .body(Body::empty())
        .unwrap();
    let (status, _, range_bytes) = env.send(range_req).await;
    assert_eq!(status, StatusCode::PARTIAL_CONTENT);
    assert_eq!(range_bytes, b"Hello ");

    // DELETE /api/v1/shares/{share_id} -> 204 No Content (deletes uploaded file)
    let delete_req = Request::builder()
        .method("DELETE")
        .uri(format!("/api/v1/shares/{share_id}"))
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(delete_req).await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    // Subsequent GET /d/uploaded-file-slug -> 404/410 (Gone/NotFound)
    let missing_req = Request::builder()
        .uri("/uploaded-file-slug")
        .body(Body::empty())
        .unwrap();
    let (status, _, _) = env.send(missing_req).await;
    assert_eq!(status, StatusCode::NOT_FOUND);
}
