mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
use serde_json::{Value, json};

#[tokio::test]
async fn subpath_hosting_prefixes_routes_urls_redirects_and_cookies() {
    let env = TestEnv::with_subpath(
        "https://partage.exemple.fr/passerelle-api",
        "/passerelle-api",
    )
    .await;

    // 1. Root /health (for Docker healthcheck) AND /passerelle-api/health both return 200
    for health_uri in ["/health", "/passerelle-api/health"] {
        let req = Request::builder()
            .uri(health_uri)
            .body(Body::empty())
            .unwrap();
        let (status, _, bytes) = env.send(req).await;
        assert_eq!(status, StatusCode::OK, "Expected 200 on {health_uri}");
        let v: Value = serde_json::from_slice(&bytes).unwrap();
        assert_eq!(v["status"], "ok");
    }

    // 2. POST /passerelle-api/api/v1/auth/login -> 200
    let login_req = Request::builder()
        .method("POST")
        .uri("/passerelle-api/api/v1/auth/login")
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "SubpathTest"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = env.send(login_req).await;
    assert_eq!(status, StatusCode::OK);
    let auth_json: Value = serde_json::from_slice(&bytes).unwrap();
    let access = auth_json["accessToken"].as_str().unwrap().to_string();
    assert_eq!(
        auth_json["publicBaseUrl"],
        "https://partage.exemple.fr/passerelle-api"
    );

    // 3. POST /passerelle-api/api/v1/shares -> publicUrl & directDownloadUrl include /passerelle-api
    let create_req = Request::builder()
        .method("POST")
        .uri("/passerelle-api/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "readme.txt",
                "customSlug": "subpath-secret",
                "password": "subpath-password"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = env.send(create_req).await;
    assert_eq!(status, StatusCode::CREATED);
    let share_json: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(
        share_json["publicUrl"],
        "https://partage.exemple.fr/passerelle-api/subpath-secret"
    );
    assert_eq!(
        share_json["directDownloadUrl"],
        "https://partage.exemple.fr/passerelle-api/d/subpath-secret"
    );

    // 4. GET /passerelle-api/<slug> -> HTML containing action="/passerelle-api/<slug>/unlock"
    let locked_req = Request::builder()
        .uri("/passerelle-api/subpath-secret")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(locked_req).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(bytes).unwrap();
    assert!(
        html.contains(r#"action="/passerelle-api/subpath-secret/unlock""#),
        "Unexpected form action in HTML: {html}"
    );

    // 4b. Wrong password redirects to /passerelle-api/<slug>?error=1
    let bad_unlock = Request::builder()
        .method("POST")
        .uri("/passerelle-api/subpath-secret/unlock")
        .header(header::CONTENT_TYPE, "application/x-www-form-urlencoded")
        .body(Body::from("password=wrong"))
        .unwrap();
    let (status, headers, _) = env.send(bad_unlock).await;
    assert_eq!(status, StatusCode::SEE_OTHER);
    assert_eq!(
        headers.get(header::LOCATION).unwrap().to_str().unwrap(),
        "/passerelle-api/subpath-secret?error=1"
    );

    // 5. POST /passerelle-api/<slug>/unlock -> 303 See Other with Location: /passerelle-api/<slug> and Set-Cookie Path=/passerelle-api
    let unlock_req = Request::builder()
        .method("POST")
        .uri("/passerelle-api/subpath-secret/unlock")
        .header(header::CONTENT_TYPE, "application/x-www-form-urlencoded")
        .body(Body::from("password=subpath-password"))
        .unwrap();
    let (status, headers, _) = env.send(unlock_req).await;
    assert_eq!(status, StatusCode::SEE_OTHER);
    assert_eq!(
        headers.get(header::LOCATION).unwrap().to_str().unwrap(),
        "/passerelle-api/subpath-secret"
    );
    let set_cookie = headers
        .get(header::SET_COOKIE)
        .unwrap()
        .to_str()
        .unwrap()
        .to_string();
    assert!(
        set_cookie.contains("Path=/passerelle-api"),
        "Expected Path=/passerelle-api in Set-Cookie, got: {set_cookie}"
    );
    let cookie_kv = set_cookie.split(';').next().unwrap().to_string();

    // 6. GET /passerelle-api/<slug> with cookie -> HTML containing href="/passerelle-api/d/<slug>"
    let unlocked_req = Request::builder()
        .uri("/passerelle-api/subpath-secret")
        .header(header::COOKIE, &cookie_kv)
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(unlocked_req).await;
    assert_eq!(status, StatusCode::OK);
    let unlocked_html = String::from_utf8(bytes).unwrap();
    assert!(
        unlocked_html.contains(r#"href="/passerelle-api/d/subpath-secret""#),
        "Unexpected download link in HTML: {unlocked_html}"
    );

    // 7. GET /passerelle-api/d/<slug> with cookie -> 200 OK + file contents
    let dl_req = Request::builder()
        .uri("/passerelle-api/d/subpath-secret")
        .header(header::COOKIE, &cookie_kv)
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = env.send(dl_req).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(bytes, b"0123456789ABCDEF");
}

#[tokio::test]
async fn cors_allows_configured_origin_and_rejects_unknown_origin() {
    let env = TestEnv::new().await;

    // Preflight from the allowed origin returns CORS headers
    let preflight = Request::builder()
        .method("OPTIONS")
        .uri("/api/v1/auth/login")
        .header(header::ORIGIN, "http://localhost:3000")
        .header("access-control-request-method", "POST")
        .body(Body::empty())
        .unwrap();
    let (status, headers, _) = env.send(preflight).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        headers.get(header::ACCESS_CONTROL_ALLOW_ORIGIN).unwrap(),
        "http://localhost:3000"
    );

    // Simple GET from the allowed origin echoes the origin
    let simple = Request::builder()
        .uri("/health")
        .header(header::ORIGIN, "http://localhost:3000")
        .body(Body::empty())
        .unwrap();
    let (status, headers, _) = env.send(simple).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(
        headers.get(header::ACCESS_CONTROL_ALLOW_ORIGIN).unwrap(),
        "http://localhost:3000"
    );

    // Unknown origin gets no CORS headers
    let evil = Request::builder()
        .uri("/health")
        .header(header::ORIGIN, "https://evil.example.com")
        .body(Body::empty())
        .unwrap();
    let (status, headers, _) = env.send(evil).await;
    assert_eq!(status, StatusCode::OK);
    assert!(headers.get(header::ACCESS_CONTROL_ALLOW_ORIGIN).is_none());
}

#[tokio::test]
async fn public_favicon_and_brand_icon_are_served_on_root_and_subpath() {
    let root_env = TestEnv::new().await;
    for (uri, expected_type, magic) in [
        (
            "/favicon.ico",
            "image/x-icon",
            &[0x00, 0x00, 0x01, 0x00][..],
        ),
        (
            "/assets/icon.png",
            "image/png",
            &[0x89, b'P', b'N', b'G', 0x0d, 0x0a, 0x1a, 0x0a][..],
        ),
    ] {
        let req = Request::builder().uri(uri).body(Body::empty()).unwrap();
        let (status, headers, bytes) = root_env.send(req).await;
        assert_eq!(status, StatusCode::OK, "Expected 200 on root {uri}");
        assert_eq!(
            headers
                .get(header::CONTENT_TYPE)
                .and_then(|v| v.to_str().ok()),
            Some(expected_type),
            "Unexpected content-type on root {uri}"
        );
        let cache = headers
            .get(header::CACHE_CONTROL)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("");
        assert!(
            cache.contains("public"),
            "Expected public cache-control on root {uri}, got {cache}"
        );
        assert!(
            bytes.starts_with(magic),
            "Unexpected magic bytes on root {uri}"
        );
    }

    let sub_env = TestEnv::with_subpath(
        "https://partage.exemple.fr/passerelle-api",
        "/passerelle-api",
    )
    .await;
    for (uri, expected_type, magic) in [
        (
            "/favicon.ico",
            "image/x-icon",
            &[0x00, 0x00, 0x01, 0x00][..],
        ),
        (
            "/passerelle-api/favicon.ico",
            "image/x-icon",
            &[0x00, 0x00, 0x01, 0x00][..],
        ),
        (
            "/passerelle-api/assets/icon.png",
            "image/png",
            &[0x89, b'P', b'N', b'G', 0x0d, 0x0a, 0x1a, 0x0a][..],
        ),
    ] {
        let req = Request::builder().uri(uri).body(Body::empty()).unwrap();
        let (status, headers, bytes) = sub_env.send(req).await;
        assert_eq!(status, StatusCode::OK, "Expected 200 on subpath {uri}");
        assert_eq!(
            headers
                .get(header::CONTENT_TYPE)
                .and_then(|v| v.to_str().ok()),
            Some(expected_type),
            "Unexpected content-type on subpath {uri}"
        );
        let cache = headers
            .get(header::CACHE_CONTROL)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("");
        assert!(
            cache.contains("public"),
            "Expected public cache-control on subpath {uri}, got {cache}"
        );
        assert!(
            bytes.starts_with(magic),
            "Unexpected magic bytes on subpath {uri}"
        );
    }

    // Create a public share and verify HTML references the prefixed favicon and icon
    let login_req = Request::builder()
        .method("POST")
        .uri("/passerelle-api/api/v1/auth/login")
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "IconTest"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, bytes) = sub_env.send(login_req).await;
    assert_eq!(status, StatusCode::OK);
    let auth_json: Value = serde_json::from_slice(&bytes).unwrap();
    let access = auth_json["accessToken"].as_str().unwrap().to_string();

    let create_req = Request::builder()
        .method("POST")
        .uri("/passerelle-api/api/v1/shares")
        .header(header::AUTHORIZATION, format!("Bearer {access}"))
        .header(header::CONTENT_TYPE, "application/json")
        .body(Body::from(
            json!({
                "relativePath": "readme.txt",
                "customSlug": "icon-check"
            })
            .to_string(),
        ))
        .unwrap();
    let (status, _, _) = sub_env.send(create_req).await;
    assert_eq!(status, StatusCode::CREATED);

    let page_req = Request::builder()
        .uri("/passerelle-api/icon-check")
        .body(Body::empty())
        .unwrap();
    let (status, _, bytes) = sub_env.send(page_req).await;
    assert_eq!(status, StatusCode::OK);
    let html = String::from_utf8(bytes).unwrap();
    assert!(
        html.contains(r#"href="/passerelle-api/favicon.ico""#),
        "Expected prefixed favicon link in share HTML"
    );
    assert!(
        html.contains(r#"src="/passerelle-api/assets/icon.png""#),
        "Expected prefixed brand icon image in share HTML"
    );
}
