use super::*;
use crate::application::fakes::{
    FakePasswordHasher, FakeSessionRepository, FakeShareRepository, FakeTokenService,
    FakeTotpRepository, FakeUserRepository,
};
use crate::infrastructure::security::Rfc6238Totp;

async fn make_auth() -> (
    AuthUseCases,
    Arc<FakeSessionRepository>,
    Arc<FakeUserRepository>,
    Arc<FakeTotpRepository>,
) {
    let user_repo = Arc::new(FakeUserRepository::default());
    let session_repo = Arc::new(FakeSessionRepository::default());
    let share_repo = Arc::new(FakeShareRepository::default());
    let hasher = Arc::new(FakePasswordHasher);
    let token_svc = Arc::new(FakeTokenService::default());
    let totp_repo = Arc::new(FakeTotpRepository::default());
    let totp = TotpServices {
        repo: totp_repo.clone(),
        service: Arc::new(Rfc6238Totp),
    };
    let uc = AuthUseCases::new(
        "https://s.domaine.fr".to_string(),
        user_repo.clone(),
        session_repo.clone(),
        share_repo,
        hasher,
        token_svc,
        totp,
    );
    uc.seed_initial_admin_if_empty("admin", "secret-pass")
        .await
        .unwrap();
    (uc, session_repo, user_repo, totp_repo)
}

#[tokio::test]
async fn login_succeeds_and_creates_session() {
    let (uc, repo, _, _) = make_auth().await;
    let res = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: Some("PWA Web".to_string()),
            totp_code: None,
            recovery_code: None,
        })
        .await
        .expect("login succeeds");

    assert_eq!(res.expires_in_seconds, 900);
    assert_eq!(res.public_base_url, "https://s.domaine.fr");
    assert_eq!(res.user.username, "admin");
    assert_eq!(res.user.role, UserRole::Admin);
    assert!(res.refresh_token.starts_with("rt_"));
    assert_eq!(repo.sessions.lock().unwrap().len(), 1);
}

#[tokio::test]
async fn login_rejects_invalid_credentials() {
    let (uc, _, _, _) = make_auth().await;
    let err = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "wrong".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: None,
        })
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::InvalidCredentials);

    let err2 = uc
        .login(LoginCommand {
            username: "other".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: None,
        })
        .await
        .unwrap_err();
    assert_eq!(err2, DomainError::InvalidCredentials);
}

#[tokio::test]
async fn refresh_rotates_token_and_invalidates_old_one() {
    let (uc, _, _, _) = make_auth().await;
    let first = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: None,
        })
        .await
        .unwrap();

    let second = uc.refresh(&first.refresh_token).await.expect("refresh ok");
    assert_ne!(second.refresh_token, first.refresh_token);

    // Old refresh token can no longer be reused
    let replay = uc.refresh(&first.refresh_token).await;
    assert_eq!(replay, Err(DomainError::Unauthorized));
}

#[tokio::test]
async fn logout_deletes_session_and_invalidates_access_token_immediately() {
    let (uc, repo, _, _) = make_auth().await;
    let tokens = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: None,
        })
        .await
        .unwrap();

    let actor = uc.authenticate_token(&tokens.access_token).await.unwrap();
    uc.logout(actor.session_id).await.unwrap();
    assert!(repo.sessions.lock().unwrap().is_empty());
    assert_eq!(
        uc.authenticate_token(&tokens.access_token)
            .await
            .unwrap_err(),
        DomainError::Unauthorized
    );
    assert_eq!(
        uc.refresh(&tokens.refresh_token).await,
        Err(DomainError::Unauthorized)
    );
}

async fn enable_totp(
    uc: &AuthUseCases,
    user_repo: &Arc<FakeUserRepository>,
    totp_repo: &Arc<FakeTotpRepository>,
) -> Vec<String> {
    let user = user_repo.users.lock().unwrap()[0].clone();
    let setup = uc
        .start_totp_setup(user.id, user.username.as_str())
        .await
        .expect("setup starts");
    assert!(
        setup
            .otpauth_url
            .starts_with("otpauth://totp/Passerelle:admin?secret=")
    );
    let svc = Rfc6238Totp;
    let code = svc
        .totp_at_step(&setup.secret, svc.current_step(Utc::now()))
        .unwrap();
    let codes = uc
        .confirm_totp_setup(user.id, TotpConfirmCommand { code })
        .await
        .expect("confirm ok");
    assert_eq!(codes.recovery_codes.len(), RECOVERY_CODE_COUNT);
    assert!(
        totp_repo
            .get(user.id)
            .await
            .unwrap()
            .is_some_and(|c| c.is_confirmed())
    );
    codes.recovery_codes
}

#[tokio::test]
async fn totp_login_flow_requires_then_accepts_code() {
    let (uc, _, user_repo, totp_repo) = make_auth().await;
    let codes = enable_totp(&uc, &user_repo, &totp_repo).await;

    // Without a code, login is refused with TotpRequired
    let err = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: None,
        })
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::TotpRequired);

    // Wrong code
    let err = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: Some("000000".to_string()),
            recovery_code: None,
        })
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::InvalidTotpCode);

    // Valid code logs in
    let svc = Rfc6238Totp;
    let user = user_repo.users.lock().unwrap()[0].clone();
    let config = totp_repo.get(user.id).await.unwrap().unwrap();
    // confirm_totp_setup already consumed the current step: use the next one
    let code = svc
        .totp_at_step(&config.secret, svc.current_step(Utc::now()) + 1)
        .unwrap();
    let res = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: Some(code.clone()),
            recovery_code: None,
        })
        .await
        .expect("login with TOTP succeeds");
    assert_eq!(res.user.username, "admin");

    // Replaying the same code is rejected (anti-replay)
    let replay = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: Some(code),
            recovery_code: None,
        })
        .await
        .unwrap_err();
    assert_eq!(replay, DomainError::InvalidTotpCode);

    // A recovery code works once, then is consumed
    let res = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: Some(codes[0].clone()),
        })
        .await
        .expect("recovery code login succeeds");
    assert_eq!(res.user.username, "admin");
    let again = uc
        .login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
            totp_code: None,
            recovery_code: Some(codes[0].clone()),
        })
        .await
        .unwrap_err();
    assert_eq!(again, DomainError::InvalidTotpCode);
}

#[tokio::test]
async fn disable_totp_requires_password_and_second_factor() {
    let (uc, _, user_repo, totp_repo) = make_auth().await;
    enable_totp(&uc, &user_repo, &totp_repo).await;
    let user = user_repo.users.lock().unwrap()[0].clone();

    // Wrong password
    let err = uc
        .disable_totp(
            user.id,
            TotpDisableCommand {
                password: "wrong".to_string(),
                totp_code: None,
                recovery_code: None,
            },
        )
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::InvalidPassword);

    // Correct password but missing second factor
    let err = uc
        .disable_totp(
            user.id,
            TotpDisableCommand {
                password: "secret-pass".to_string(),
                totp_code: None,
                recovery_code: None,
            },
        )
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::TotpRequired);

    // Correct password + valid TOTP disables 2FA
    let svc = Rfc6238Totp;
    let config = totp_repo.get(user.id).await.unwrap().unwrap();
    let code = svc
        .totp_at_step(&config.secret, svc.current_step(Utc::now()) + 1)
        .unwrap();
    uc.disable_totp(
        user.id,
        TotpDisableCommand {
            password: "secret-pass".to_string(),
            totp_code: Some(code),
            recovery_code: None,
        },
    )
    .await
    .expect("disable ok");
    assert!(totp_repo.get(user.id).await.unwrap().is_none());

    // Login works with password only again
    uc.login(LoginCommand {
        username: "admin".to_string(),
        password: "secret-pass".to_string(),
        device_name: None,
        totp_code: None,
        recovery_code: None,
    })
    .await
    .expect("password-only login succeeds after disable");
}
