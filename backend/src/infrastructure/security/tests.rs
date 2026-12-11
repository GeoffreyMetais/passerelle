use super::*;

#[test]
fn argon2_hash_and_verify() {
    let hasher = Argon2Hasher;
    let h1 = hasher.hash_password("hunter2").unwrap();
    let h2 = hasher.hash_password("hunter2").unwrap();
    assert_ne!(h1, h2);
    assert!(hasher.verify_password("hunter2", &h1).unwrap());
    assert!(!hasher.verify_password("wrong", &h1).unwrap());
}

#[test]
fn jwt_and_unlock_cookie_roundtrip() {
    let svc = JwtTokenService::new(b"super-secret-hmac-key-32-bytes!!".to_vec(), 900);
    let sid = Uuid::now_v7();
    let uid = Uuid::now_v7();
    let token = svc
        .issue_access_token(sid, uid, "admin", crate::domain::entities::UserRole::Admin)
        .unwrap();
    let claims = svc.verify_access_token(&token).unwrap();
    assert_eq!(claims.session_id, sid);
    assert_eq!(claims.user_id, uid);
    assert_eq!(claims.username, "admin");
    assert_eq!(claims.role, crate::domain::entities::UserRole::Admin);

    let cookie = svc.sign_unlock_cookie("my-slug", 3600).unwrap();
    assert!(svc.verify_unlock_cookie(&cookie, "my-slug"));
    assert!(!svc.verify_unlock_cookie(&cookie, "other-slug"));
    assert!(!svc.verify_download_ticket(&cookie, "my-slug"));

    let ticket = svc.sign_download_ticket("Photos/plage.jpg", 60).unwrap();
    assert!(svc.verify_download_ticket(&ticket, "Photos/plage.jpg"));
    assert!(!svc.verify_download_ticket(&ticket, "Photos/autre.jpg"));
    assert!(!svc.verify_unlock_cookie(&ticket, "Photos/plage.jpg"));
}
