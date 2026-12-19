mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use common::TestEnv;
use serde_json::{Value, json};
use std::time::Duration;

async fn json_req(
    env: &TestEnv,
    method: &str,
    uri: &str,
    token: Option<&str>,
    body: Option<Value>,
) -> (StatusCode, Value) {
    let mut builder = Request::builder().method(method).uri(uri);
    if let Some(t) = token {
        builder = builder.header(header::AUTHORIZATION, format!("Bearer {t}"));
    }
    let req = match body {
        Some(b) => builder
            .header(header::CONTENT_TYPE, "application/json")
            .body(Body::from(b.to_string()))
            .unwrap(),
        None => builder.body(Body::empty()).unwrap(),
    };
    let (status, _, bytes) = env.send(req).await;
    let parsed = if bytes.is_empty() {
        Value::Null
    } else {
        serde_json::from_slice(&bytes).unwrap_or(Value::Null)
    };
    (status, parsed)
}

#[tokio::test]
async fn pat_lifecycle_scopes_and_session_only_matrix() {
    let env = TestEnv::new().await;
    let (admin_jwt, _) = env.login().await;

    // 1. Create a read-only files PAT via interactive session
    let (status, created) = json_req(
        &env,
        "POST",
        "/api/v1/auth/tokens",
        Some(&admin_jwt),
        Some(json!({
            "name": "Laptop CLI",
            "scopes": ["files:read"],
            "expiresInSeconds": 3600
        })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED, "body: {created}");

    let ro_secret = created["secret"]
        .as_str()
        .expect("secret string")
        .to_string();
    assert!(ro_secret.starts_with("pat_"), "secret must start with pat_");
    let ro_token_dto = &created["token"];
    let ro_id = ro_token_dto["id"].as_str().expect("token id").to_string();
    assert_eq!(ro_token_dto["name"], "Laptop CLI");
    let prefix = ro_token_dto["tokenPrefix"]
        .as_str()
        .expect("tokenPrefix string");
    assert!(ro_secret.starts_with(prefix), "prefix must match secret");
    assert_eq!(ro_token_dto["scopes"], json!(["files:read"]));
    assert!(ro_token_dto["expiresAt"].is_string());
    assert!(ro_token_dto["lastUsedAt"].is_null());
    assert!(ro_token_dto["createdAt"].is_string());

    // 2. GET /api/v1/auth/tokens returns array and NEVER leaks secret
    let (status, list_val) =
        json_req(&env, "GET", "/api/v1/auth/tokens", Some(&admin_jwt), None).await;
    assert_eq!(status, StatusCode::OK, "body: {list_val}");
    let list = list_val
        .as_array()
        .expect("tokens response must be JSON array");
    assert_eq!(list.len(), 1);
    assert_eq!(list[0]["id"], ro_id);
    assert!(list[0].get("secret").is_none());
    let list_raw = serde_json::to_string(&list_val).unwrap();
    assert!(
        !list_raw.contains(&ro_secret),
        "list must never contain raw secret"
    );

    // 3. PAT with ["files:read"] succeeds on files, roots, and /auth/me
    let (status, _) = json_req(&env, "GET", "/api/v1/files", Some(&ro_secret), None).await;
    assert_eq!(status, StatusCode::OK);
    let (status, _) = json_req(&env, "GET", "/api/v1/roots", Some(&ro_secret), None).await;
    assert_eq!(status, StatusCode::OK);
    let (status, me) = json_req(&env, "GET", "/api/v1/auth/me", Some(&ro_secret), None).await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(me["username"], "admin");

    // Verify lastUsedAt was updated after usage
    let (status, list_after) =
        json_req(&env, "GET", "/api/v1/auth/tokens", Some(&admin_jwt), None).await;
    assert_eq!(status, StatusCode::OK);
    assert!(
        list_after[0]["lastUsedAt"].is_string(),
        "lastUsedAt should be populated"
    );

    // And gets 403 on endpoints outside ["files:read"]
    let (status, _) = json_req(
        &env,
        "POST",
        "/api/v1/shares",
        Some(&ro_secret),
        Some(json!({ "relativePath": "readme.txt" })),
    )
    .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    let (status, _) = json_req(
        &env,
        "POST",
        "/api/v1/files/mkdir",
        Some(&ro_secret),
        Some(json!({ "parentPath": "", "name": "forbidden-dir" })),
    )
    .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    let (status, _) = json_req(&env, "GET", "/api/v1/shares", Some(&ro_secret), None).await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    let (status, _) = json_req(&env, "GET", "/api/v1/requests", Some(&ro_secret), None).await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // 4. Create a PAT with ALL scopes (without expiresInSeconds -> non-expiring)
    let (status, all_created) = json_req(
        &env,
        "POST",
        "/api/v1/auth/tokens",
        Some(&admin_jwt),
        Some(json!({
            "name": "Full Scope CI",
            "scopes": [
                "files:read",
                "files:write",
                "shares:read",
                "shares:write",
                "requests:write"
            ]
        })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED, "body: {all_created}");
    assert!(all_created["token"]["expiresAt"].is_null());
    let all_secret = all_created["secret"].as_str().unwrap().to_string();
    let all_id = all_created["token"]["id"].as_str().unwrap().to_string();

    // Scoped endpoints succeed with full-scope PAT
    let (status, _) = json_req(
        &env,
        "POST",
        "/api/v1/files/mkdir",
        Some(&all_secret),
        Some(json!({ "parentPath": "", "name": "pat-dir" })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED);

    let (status, _) = json_req(
        &env,
        "POST",
        "/api/v1/shares",
        Some(&all_secret),
        Some(json!({ "relativePath": "readme.txt" })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED);

    let (status, _) = json_req(&env, "GET", "/api/v1/shares", Some(&all_secret), None).await;
    assert_eq!(status, StatusCode::OK);

    let (status, _) = json_req(&env, "GET", "/api/v1/requests", Some(&all_secret), None).await;
    assert_eq!(status, StatusCode::OK);

    // Full-scope PAT MUST still get 403 on ALL session-only endpoints
    let session_only_calls: Vec<(&str, String, Option<Value>)> = vec![
        (
            "POST",
            "/api/v1/auth/password".to_string(),
            Some(json!({
                "currentPassword": "super-admin-password",
                "newPassword": "new-secure-password"
            })),
        ),
        ("GET", "/api/v1/auth/sessions".to_string(), None),
        (
            "POST",
            "/api/v1/auth/tokens".to_string(),
            Some(json!({ "name": "nested", "scopes": ["files:read"] })),
        ),
        ("GET", "/api/v1/auth/tokens".to_string(), None),
        ("DELETE", format!("/api/v1/auth/tokens/{ro_id}"), None),
        ("DELETE", "/api/v1/auth/logout".to_string(), None),
        ("GET", "/api/v1/auth/2fa/status".to_string(), None),
        ("GET", "/api/v1/security/policy".to_string(), None),
        ("GET", "/api/v1/users".to_string(), None),
        ("GET", "/api/v1/admin/audit".to_string(), None),
        ("GET", "/api/v1/admin/webhooks".to_string(), None),
        ("GET", "/api/v1/admin/storage".to_string(), None),
        (
            "POST",
            "/api/v1/roots".to_string(),
            Some(json!({ "name": "Nope", "path": "/tmp" })),
        ),
        (
            "PATCH",
            "/api/v1/roots/00000000-0000-0000-0000-000000000099".to_string(),
            Some(json!({ "isReadOnly": true })),
        ),
        (
            "DELETE",
            "/api/v1/roots/00000000-0000-0000-0000-000000000099".to_string(),
            None,
        ),
    ];

    for (method, path, body) in session_only_calls {
        let (status, resp) = json_req(&env, method, &path, Some(&all_secret), body).await;
        assert_eq!(
            status,
            StatusCode::FORBIDDEN,
            "expected 403 for PAT on {method} {path}, got {status} ({resp})"
        );
    }

    // 5. Revoking a PAT returns 204 and immediately invalidates it (401)
    let (status, _) = json_req(
        &env,
        "DELETE",
        &format!("/api/v1/auth/tokens/{all_id}"),
        Some(&admin_jwt),
        None,
    )
    .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    let (status, _) = json_req(&env, "GET", "/api/v1/files", Some(&all_secret), None).await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // 6. Expired PAT is rejected with 401
    let (status, exp_created) = json_req(
        &env,
        "POST",
        "/api/v1/auth/tokens",
        Some(&admin_jwt),
        Some(json!({
            "name": "Short-lived",
            "scopes": ["files:read"],
            "expiresInSeconds": 1
        })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED);
    let exp_secret = exp_created["secret"].as_str().unwrap().to_string();
    tokio::time::sleep(Duration::from_millis(1200)).await;
    let (status, err) = json_req(&env, "GET", "/api/v1/files", Some(&exp_secret), None).await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);
    assert_eq!(err["code"], "TOKEN_EXPIRED");

    // 7. Disabling the owning user immediately rejects their PAT
    let (status, alice) = json_req(
        &env,
        "POST",
        "/api/v1/users",
        Some(&admin_jwt),
        Some(json!({
            "username": "alice",
            "password": "AlicePassword123!",
            "role": "user",
            "rootPermissions": []
        })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED, "body: {alice}");
    let alice_id = alice["id"].as_str().unwrap().to_string();

    let (status, alice_login) = json_req(
        &env,
        "POST",
        "/api/v1/auth/login",
        None,
        Some(json!({
            "username": "alice",
            "password": "AlicePassword123!",
            "deviceName": "Test"
        })),
    )
    .await;
    assert_eq!(status, StatusCode::OK);
    let alice_jwt = alice_login["accessToken"].as_str().unwrap().to_string();

    let (status, alice_pat) = json_req(
        &env,
        "POST",
        "/api/v1/auth/tokens",
        Some(&alice_jwt),
        Some(json!({
            "name": "Alice CLI",
            "scopes": ["files:read"]
        })),
    )
    .await;
    assert_eq!(status, StatusCode::CREATED);
    let alice_secret = alice_pat["secret"].as_str().unwrap().to_string();
    let alice_pat_id = alice_pat["token"]["id"].as_str().unwrap().to_string();

    // Non-admin PAT gets 200 on /auth/me, 403 on /roots
    let (status, _) = json_req(&env, "GET", "/api/v1/auth/me", Some(&alice_secret), None).await;
    assert_eq!(status, StatusCode::OK);
    let (status, _) = json_req(&env, "GET", "/api/v1/roots", Some(&alice_secret), None).await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // Another user cannot delete Alice's PAT
    let (status, _) = json_req(
        &env,
        "DELETE",
        &format!("/api/v1/auth/tokens/{alice_pat_id}"),
        Some(&admin_jwt),
        None,
    )
    .await;
    assert_eq!(status, StatusCode::FORBIDDEN);

    // Disable Alice -> PAT is immediately rejected (403 or 401)
    let (status, _) = json_req(
        &env,
        "PATCH",
        &format!("/api/v1/users/{alice_id}"),
        Some(&admin_jwt),
        Some(json!({ "isActive": false })),
    )
    .await;
    assert_eq!(status, StatusCode::OK);

    let (status, _) = json_req(&env, "GET", "/api/v1/auth/me", Some(&alice_secret), None).await;
    assert!(
        status == StatusCode::FORBIDDEN || status == StatusCode::UNAUTHORIZED,
        "disabled user's PAT must be rejected, got {status}"
    );
}
