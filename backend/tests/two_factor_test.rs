mod common;

use axum::body::Body;
use axum::http::{Request, StatusCode, header};
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use chrono::Utc;
use common::TestEnv;
use passerelle_backend::infrastructure::security::totp::{base32_decode, compute_totp};
use ring::digest;
use ring::rand::SystemRandom;
use ring::signature::{ECDSA_P256_SHA256_ASN1_SIGNING, EcdsaKeyPair, KeyPair};
use serde_json::{Value, json};

fn auth_req(method: &str, uri: &str, token: &str, body: Option<Value>) -> Request<Body> {
    let mut b = Request::builder()
        .method(method)
        .uri(uri)
        .header(header::AUTHORIZATION, format!("Bearer {token}"))
        .header(header::ORIGIN, "http://localhost:3000");
    if let Some(v) = body {
        b = b.header(header::CONTENT_TYPE, "application/json");
        b.body(Body::from(v.to_string())).unwrap()
    } else {
        b.body(Body::empty()).unwrap()
    }
}

fn public_post(uri: &str, body: Value) -> Request<Body> {
    Request::builder()
        .method("POST")
        .uri(uri)
        .header(header::CONTENT_TYPE, "application/json")
        .header(header::ORIGIN, "http://localhost:3000")
        .body(Body::from(body.to_string()))
        .unwrap()
}

fn build_es256_cose_key(uncompressed_pub: &[u8]) -> Vec<u8> {
    let x = &uncompressed_pub[1..33];
    let y = &uncompressed_pub[33..65];
    let mut out = vec![0xa5];
    out.extend([0x01, 0x02]); // 1: 2 (EC2)
    out.extend([0x03, 0x26]); // 3: -7 (ES256)
    out.extend([0x20, 0x01]); // -1: 1 (P-256)
    out.extend([0x21, 0x58, 32]); // -2: bytes(32)
    out.extend_from_slice(x);
    out.extend([0x22, 0x58, 32]); // -3: bytes(32)
    out.extend_from_slice(y);
    out
}

fn build_attestation_object(
    rp_id: &str,
    cred_id: &[u8],
    cose_key: &[u8],
    sign_count: u32,
) -> Vec<u8> {
    let rp_hash = digest::digest(&digest::SHA256, rp_id.as_bytes());
    let mut auth_data = Vec::new();
    auth_data.extend_from_slice(rp_hash.as_ref());
    auth_data.push(0x41); // UP | AT
    auth_data.extend_from_slice(&sign_count.to_be_bytes());
    auth_data.extend_from_slice(&[0u8; 16]);
    auth_data.extend_from_slice(&(cred_id.len() as u16).to_be_bytes());
    auth_data.extend_from_slice(cred_id);
    auth_data.extend_from_slice(cose_key);

    let mut att_obj = vec![0xa3];
    // "fmt": "none"
    att_obj.extend([0x63, b'f', b'm', b't', 0x64, b'n', b'o', b'n', b'e']);
    // "attStmt": {}
    att_obj.extend([0x67, b'a', b't', b't', b'S', b't', b'm', b't', 0xa0]);
    // "authData": bstr
    att_obj.extend([0x68, b'a', b'u', b't', b'h', b'D', b'a', b't', b'a']);
    if auth_data.len() <= u8::MAX as usize {
        att_obj.push(0x58);
        att_obj.push(auth_data.len() as u8);
    } else {
        att_obj.push(0x59);
        att_obj.extend_from_slice(&(auth_data.len() as u16).to_be_bytes());
    }
    att_obj.extend_from_slice(&auth_data);
    att_obj
}

#[tokio::test]
async fn totp_enrollment_login_replay_protection_recovery_codes_and_disable() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    // 1. Setup TOTP
    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/totp/setup",
            &access,
            None,
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let setup: Value = serde_json::from_slice(&bytes).unwrap();
    let secret = setup["secret"].as_str().unwrap().to_string();
    assert!(
        setup["otpauthUri"]
            .as_str()
            .unwrap()
            .starts_with("otpauth://totp/Passerelle:admin")
    );
    assert!(setup["qrSvg"].as_str().unwrap().contains("<svg"));

    // 2. Reject invalid TOTP confirmation code
    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/totp/confirm",
            &access,
            Some(json!({ "code": "000000" })),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "INVALID_TWO_FACTOR_CODE");

    // 3. Confirm with valid TOTP code (use timestamp - 30s so next step is immediately usable in login!)
    let raw_secret = base32_decode(&secret).unwrap();
    let now = Utc::now().timestamp();
    let prev_step_code = compute_totp(&raw_secret, now - 30).unwrap();
    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/totp/confirm",
            &access,
            Some(json!({ "code": prev_step_code })),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let confirm: Value = serde_json::from_slice(&bytes).unwrap();
    let recovery_codes: Vec<String> = confirm["recoveryCodes"]
        .as_array()
        .unwrap()
        .iter()
        .map(|v| v.as_str().unwrap().to_string())
        .collect();
    assert_eq!(recovery_codes.len(), 8);

    // 4. Login now returns twoFactorRequired with challengeToken
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/login",
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "TestBrowser"
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let login_res: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(login_res["status"], "twoFactorRequired");
    let challenge_token = login_res["challengeToken"].as_str().unwrap().to_string();
    let methods = login_res["availableMethods"].as_array().unwrap();
    assert!(methods.iter().any(|m| m == "totp"));
    assert!(methods.iter().any(|m| m == "recoveryCode"));

    // 5. Challenge token must NOT work on protected routes
    let (status, _, _) = env
        .send(auth_req("GET", "/api/v1/auth/me", &challenge_token, None))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // 6. Replay of already-used TOTP step is rejected
    let (status, _, _) = env
        .send(public_post(
            "/api/v1/auth/2fa/verify",
            json!({
                "challengeToken": challenge_token,
                "method": "totp",
                "code": prev_step_code
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // 7. Current step TOTP code succeeds and issues real session
    let current_code = compute_totp(&raw_secret, now).unwrap();
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/verify",
            json!({
                "challengeToken": challenge_token,
                "method": "totp",
                "code": current_code
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let verified: Value = serde_json::from_slice(&bytes).unwrap();
    assert!(verified["accessToken"].as_str().is_some());

    // 7b. Reusing the already-consumed challengeToken must fail without consuming recovery_codes[0]
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/verify",
            json!({
                "challengeToken": challenge_token,
                "method": "recoveryCode",
                "code": recovery_codes[0].to_lowercase()
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);
    let replay_err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(replay_err["code"], "TWO_FACTOR_CHALLENGE_EXPIRED");

    // 8. Recovery code works once on a fresh challengeToken, fails on second use
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/login",
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "TestBrowser2"
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let login_res2: Value = serde_json::from_slice(&bytes).unwrap();
    let challenge_token_2 = login_res2["challengeToken"].as_str().unwrap().to_string();

    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/verify",
            json!({
                "challengeToken": challenge_token_2,
                "method": "recoveryCode",
                "code": recovery_codes[0].to_lowercase()
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let verified2: Value = serde_json::from_slice(&bytes).unwrap();
    assert!(verified2["accessToken"].as_str().is_some());

    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/login",
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "TestBrowser3"
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let login_res3: Value = serde_json::from_slice(&bytes).unwrap();
    let challenge_token_3 = login_res3["challengeToken"].as_str().unwrap().to_string();

    let (status, _, _) = env
        .send(public_post(
            "/api/v1/auth/2fa/verify",
            json!({
                "challengeToken": challenge_token_3,
                "method": "recoveryCode",
                "code": recovery_codes[0]
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // 9. Regenerate recovery codes requires valid password
    let (status, _, _) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/recovery-codes/regenerate",
            &access,
            Some(json!({ "currentPassword": "wrong" })),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/recovery-codes/regenerate",
            &access,
            Some(json!({ "currentPassword": "super-admin-password" })),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let regen: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(regen["recoveryCodes"].as_array().unwrap().len(), 8);

    // 10. Disable TOTP clears 2FA and recovery codes
    let (status, _, _) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/totp/disable",
            &access,
            Some(json!({ "currentPassword": "super-admin-password" })),
        ))
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    let (status, _, bytes) = env
        .send(auth_req("GET", "/api/v1/auth/2fa/status", &access, None))
        .await;
    assert_eq!(status, StatusCode::OK);
    let st: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(st["twoFactorEnabled"], false);
    assert_eq!(st["totpEnabled"], false);
    assert_eq!(st["recoveryCodesRemaining"], 0);
}

#[tokio::test]
async fn webauthn_security_key_register_login_and_delete() {
    let env = TestEnv::new().await;
    let (access, _) = env.login().await;

    // 1. Start WebAuthn registration
    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/webauthn/register/start",
            &access,
            None,
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let start: Value = serde_json::from_slice(&bytes).unwrap();
    let challenge_id = start["challengeId"].as_str().unwrap().to_string();
    let challenge = start["options"]["challenge"].as_str().unwrap().to_string();
    let rp_id = start["options"]["rp"]["id"].as_str().unwrap().to_string();
    assert_eq!(rp_id, "localhost");

    // 2. Generate real ES256 keypair and finish registration
    let rng = SystemRandom::new();
    let pkcs8 = EcdsaKeyPair::generate_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, &rng).unwrap();
    let key_pair =
        EcdsaKeyPair::from_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, pkcs8.as_ref(), &rng).unwrap();
    let cose_key = build_es256_cose_key(key_pair.public_key().as_ref());
    let cred_id_raw = b"yubikey-cred-001";
    let cred_id_b64 = URL_SAFE_NO_PAD.encode(cred_id_raw);
    let att_obj = build_attestation_object(&rp_id, cred_id_raw, &cose_key, 1);
    let client_data_reg = format!(
        r#"{{"type":"webauthn.create","challenge":"{challenge}","origin":"http://localhost:3000"}}"#
    );

    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/webauthn/register/finish",
            &access,
            Some(json!({
                "challengeId": challenge_id,
                "name": "YubiKey 5C",
                "credentialId": cred_id_b64,
                "clientDataJson": URL_SAFE_NO_PAD.encode(client_data_reg.as_bytes()),
                "attestationObject": URL_SAFE_NO_PAD.encode(&att_obj),
                "transports": ["usb", "nfc"]
            })),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let reg_res: Value = serde_json::from_slice(&bytes).unwrap();
    let key_uuid = reg_res["securityKey"]["id"].as_str().unwrap().to_string();
    assert_eq!(reg_res["securityKey"]["name"], "YubiKey 5C");
    assert_eq!(reg_res["recoveryCodes"].as_array().unwrap().len(), 8);

    // 3. Login triggers 2FA with webauthn available
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/login",
            json!({
                "username": "admin",
                "password": "super-admin-password",
                "deviceName": "WebAuthnTest"
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let login_res: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(login_res["status"], "twoFactorRequired");
    let challenge_token = login_res["challengeToken"].as_str().unwrap().to_string();
    assert!(
        login_res["availableMethods"]
            .as_array()
            .unwrap()
            .iter()
            .any(|m| m == "webauthn")
    );

    // 4. Start WebAuthn login assertion
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/webauthn/authenticate/start",
            json!({ "challengeToken": challenge_token }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let auth_start: Value = serde_json::from_slice(&bytes).unwrap();
    let auth_challenge_id = auth_start["challengeId"].as_str().unwrap().to_string();
    let auth_challenge = auth_start["options"]["challenge"]
        .as_str()
        .unwrap()
        .to_string();

    // 5. Sign assertion and finish login
    let client_data_auth = format!(
        r#"{{"type":"webauthn.get","challenge":"{auth_challenge}","origin":"http://localhost:3000"}}"#
    );
    let client_data_hash = digest::digest(&digest::SHA256, client_data_auth.as_bytes());
    let rp_hash = digest::digest(&digest::SHA256, rp_id.as_bytes());
    let mut auth_data = Vec::new();
    auth_data.extend_from_slice(rp_hash.as_ref());
    auth_data.push(0x01); // UP
    auth_data.extend_from_slice(&2u32.to_be_bytes());
    let mut signed_msg = auth_data.clone();
    signed_msg.extend_from_slice(client_data_hash.as_ref());
    let sig = key_pair.sign(&rng, &signed_msg).unwrap();

    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/webauthn/authenticate/finish",
            json!({
                "challengeToken": challenge_token,
                "challengeId": auth_challenge_id,
                "credentialId": cred_id_b64,
                "clientDataJson": URL_SAFE_NO_PAD.encode(client_data_auth.as_bytes()),
                "authenticatorData": URL_SAFE_NO_PAD.encode(&auth_data),
                "signature": URL_SAFE_NO_PAD.encode(sig.as_ref())
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let tokens: Value = serde_json::from_slice(&bytes).unwrap();
    assert!(tokens["accessToken"].as_str().is_some());

    // 5b. Reusing the WebAuthn login challengeToken to start another ceremony must fail
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/webauthn/authenticate/start",
            json!({ "challengeToken": challenge_token }),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "TWO_FACTOR_CHALLENGE_EXPIRED");

    // 6. Delete security key
    let (status, _, _) = env
        .send(auth_req(
            "DELETE",
            &format!("/api/v1/auth/2fa/webauthn/{key_uuid}"),
            &access,
            None,
        ))
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);
}

#[tokio::test]
async fn admin_policy_enforcement_mandatory_onboarding_and_admin_reset() {
    let env = TestEnv::new().await;
    let (admin_access, _) = env.login().await;

    // 1. Admin cannot enable global 2FA without having 2FA enabled themselves
    let (status, _, bytes) = env
        .send(auth_req(
            "PATCH",
            "/api/v1/security/policy",
            &admin_access,
            Some(json!({ "requireTwoFactorGlobal": true })),
        ))
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "TWO_FACTOR_REQUIRED");

    // 2. Create a user with per-user requireTwoFactor = true
    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/users",
            &admin_access,
            Some(json!({
                "username": "bob",
                "password": "bob-password-123",
                "role": "user",
                "requireTwoFactor": true,
                "rootPermissions": []
            })),
        ))
        .await;
    assert_eq!(status, StatusCode::CREATED);
    let bob: Value = serde_json::from_slice(&bytes).unwrap();
    let bob_id = bob["id"].as_str().unwrap().to_string();
    assert_eq!(bob["requireTwoFactor"], true);
    assert_eq!(bob["twoFactorEnabled"], false);

    // 3. Bob logs in -> receives twoFactorSetupRequired
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/login",
            json!({
                "username": "bob",
                "password": "bob-password-123",
                "deviceName": "BobPhone"
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let bob_login: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(bob_login["status"], "twoFactorSetupRequired");
    let setup_token = bob_login["challengeToken"].as_str().unwrap().to_string();

    // Setup token cannot access protected files endpoint
    let (status, _, _) = env
        .send(auth_req("GET", "/api/v1/files", &setup_token, None))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // 4. Bob completes mandatory TOTP onboarding
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/onboarding/totp/setup",
            json!({ "challengeToken": setup_token }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let bob_setup: Value = serde_json::from_slice(&bytes).unwrap();
    let bob_secret = base32_decode(bob_setup["secret"].as_str().unwrap()).unwrap();
    let bob_code = compute_totp(&bob_secret, Utc::now().timestamp()).unwrap();

    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/onboarding/totp/confirm",
            json!({ "challengeToken": setup_token, "code": bob_code }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let onboarding_done: Value = serde_json::from_slice(&bytes).unwrap();
    let bob_access = onboarding_done["auth"]["accessToken"]
        .as_str()
        .unwrap()
        .to_string();
    assert_eq!(
        onboarding_done["recoveryCodes"].as_array().unwrap().len(),
        8
    );

    // 4b. Reusing the onboarding setup_token after completion must fail
    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/2fa/onboarding/totp/setup",
            json!({ "challengeToken": setup_token }),
        ))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "TWO_FACTOR_CHALLENGE_EXPIRED");

    // 5. Bob cannot disable TOTP while requireTwoFactor is true and he has no security keys
    let (status, _, bytes) = env
        .send(auth_req(
            "POST",
            "/api/v1/auth/2fa/totp/disable",
            &bob_access,
            Some(json!({ "currentPassword": "bob-password-123" })),
        ))
        .await;
    assert_eq!(status, StatusCode::FORBIDDEN);
    let err: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(err["code"], "TWO_FACTOR_REQUIRED");

    // 6. Admin resets Bob's 2FA -> Bob's session is revoked and 2FA cleared
    let (status, _, _) = env
        .send(auth_req(
            "POST",
            &format!("/api/v1/users/{bob_id}/reset-2fa"),
            &admin_access,
            None,
        ))
        .await;
    assert_eq!(status, StatusCode::NO_CONTENT);

    // Bob's previous session token is immediately invalid
    let (status, _, _) = env
        .send(auth_req("GET", "/api/v1/auth/me", &bob_access, None))
        .await;
    assert_eq!(status, StatusCode::UNAUTHORIZED);

    // Admin disables per-user requirement on Bob -> Bob can now log in normally
    let (status, _, _) = env
        .send(auth_req(
            "PATCH",
            &format!("/api/v1/users/{bob_id}"),
            &admin_access,
            Some(json!({ "requireTwoFactor": false })),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);

    let (status, _, bytes) = env
        .send(public_post(
            "/api/v1/auth/login",
            json!({
                "username": "bob",
                "password": "bob-password-123",
                "deviceName": "BobPhone"
            }),
        ))
        .await;
    assert_eq!(status, StatusCode::OK);
    let bob_login2: Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(bob_login2["status"], "authenticated");
}
