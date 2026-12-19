use super::*;
use crate::application::fakes::{
    FakeApiTokenRepository, FakePasswordHasher, FakeSessionRepository, FakeShareRepository,
    FakeTokenService, FakeTwoFactorRepository, FakeUserRepository,
};

async fn make_auth() -> (
    AuthUseCases,
    Arc<FakeSessionRepository>,
    Arc<FakeUserRepository>,
    Arc<FakeTwoFactorRepository>,
) {
    let user_repo = Arc::new(FakeUserRepository::default());
    let session_repo = Arc::new(FakeSessionRepository::default());
    let api_token_repo = Arc::new(FakeApiTokenRepository::default());
    let share_repo = Arc::new(FakeShareRepository::default());
    let two_factor_repo = Arc::new(FakeTwoFactorRepository::default());
    let hasher = Arc::new(FakePasswordHasher);
    let token_svc = Arc::new(FakeTokenService::default());
    let uc = AuthUseCases::new(
        "https://s.domaine.fr".to_string(),
        user_repo.clone(),
        session_repo.clone(),
        api_token_repo,
        share_repo,
        two_factor_repo.clone(),
        hasher,
        token_svc,
    );
    uc.seed_initial_admin_if_empty("admin", "secret-pass")
        .await
        .unwrap();
    (uc, session_repo, user_repo, two_factor_repo)
}

fn unwrap_authenticated(outcome: LoginOutcome) -> AuthTokensResult {
    match outcome {
        LoginOutcome::Authenticated(tokens) => tokens,
        other => panic!("Expected Authenticated, got {other:?}"),
    }
}

#[tokio::test]
async fn login_succeeds_and_creates_session() {
    let (uc, repo, _, _) = make_auth().await;
    let res = unwrap_authenticated(
        uc.login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: Some("PWA Web".to_string()),
        })
        .await
        .expect("login succeeds"),
    );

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
        })
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::InvalidCredentials);

    let err2 = uc
        .login(LoginCommand {
            username: "other".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
        })
        .await
        .unwrap_err();
    assert_eq!(err2, DomainError::InvalidCredentials);
}

#[tokio::test]
async fn refresh_rotates_token_and_invalidates_old_one() {
    let (uc, _, _, _) = make_auth().await;
    let first = unwrap_authenticated(
        uc.login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
        })
        .await
        .unwrap(),
    );

    let second = uc.refresh(&first.refresh_token).await.expect("refresh ok");
    assert_ne!(second.refresh_token, first.refresh_token);

    // Old refresh token can no longer be reused
    let replay = uc.refresh(&first.refresh_token).await;
    assert_eq!(replay, Err(DomainError::Unauthorized));
}

#[tokio::test]
async fn logout_deletes_session_and_invalidates_access_token_immediately() {
    let (uc, repo, _, _) = make_auth().await;
    let tokens = unwrap_authenticated(
        uc.login(LoginCommand {
            username: "admin".to_string(),
            password: "secret-pass".to_string(),
            device_name: None,
        })
        .await
        .unwrap(),
    );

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
