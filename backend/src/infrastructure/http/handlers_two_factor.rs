use crate::application::auth_use_cases::AuthTokensResult;
use crate::application::two_factor_use_cases::{
    ChallengeTokenCommand, ConfirmTotpCommand, OnboardingCompleteDto, OnboardingTotpConfirmCommand,
    OnboardingWebAuthnFinishCommand, PasswordConfirmCommand, RecoveryCodesDto,
    RegisterSecurityKeyResultDto, SecurityPolicyDto, TotpSetupDto, TwoFactorStatusDto,
    UpdateSecurityPolicyCommand, VerifyTwoFactorCommand, WebAuthnAuthenticateFinishCommand,
    WebAuthnAuthenticateStartDto, WebAuthnRegisterFinishCommand, WebAuthnRegisterStartDto,
};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AdminOnly, AppState, AuthUser, extract_client_ip};
use axum::Json;
use axum::extract::{Path, State};
use axum::http::{Extensions, HeaderMap, StatusCode, header};
use uuid::Uuid;

fn extract_origin(headers: &HeaderMap) -> Option<&str> {
    headers.get(header::ORIGIN).and_then(|v| v.to_str().ok())
}

// --- Public 2FA login verification routes (protected by rate limiter + challengeToken) ---

pub async fn verify_login_code(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<VerifyTwoFactorCommand>,
) -> Result<Json<AuthTokensResult>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let tokens = state.two_factor.verify_login_code(payload).await?;
    Ok(Json(tokens))
}

pub async fn start_login_webauthn(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<ChallengeTokenCommand>,
) -> Result<Json<WebAuthnAuthenticateStartDto>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let dto = state
        .two_factor
        .start_login_webauthn(&payload.challenge_token, extract_origin(&headers))
        .await?;
    Ok(Json(dto))
}

pub async fn finish_login_webauthn(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<WebAuthnAuthenticateFinishCommand>,
) -> Result<Json<AuthTokensResult>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let tokens = state.two_factor.finish_login_webauthn(payload).await?;
    Ok(Json(tokens))
}

// --- Mandatory 2FA onboarding routes (protected by rate limiter + 2fa_setup challengeToken) ---

pub async fn onboarding_setup_totp(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<ChallengeTokenCommand>,
) -> Result<Json<TotpSetupDto>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let dto = state
        .two_factor
        .onboarding_setup_totp(&payload.challenge_token)
        .await?;
    Ok(Json(dto))
}

pub async fn onboarding_confirm_totp(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<OnboardingTotpConfirmCommand>,
) -> Result<Json<OnboardingCompleteDto>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let dto = state.two_factor.onboarding_confirm_totp(payload).await?;
    Ok(Json(dto))
}

pub async fn onboarding_start_webauthn(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<ChallengeTokenCommand>,
) -> Result<Json<WebAuthnRegisterStartDto>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let dto = state
        .two_factor
        .onboarding_start_webauthn(&payload.challenge_token, extract_origin(&headers))
        .await?;
    Ok(Json(dto))
}

pub async fn onboarding_finish_webauthn(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<OnboardingWebAuthnFinishCommand>,
) -> Result<Json<OnboardingCompleteDto>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let dto = state.two_factor.onboarding_finish_webauthn(payload).await?;
    Ok(Json(dto))
}

// --- Authenticated user 2FA management routes ---

pub async fn get_status(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<TwoFactorStatusDto>, ApiError> {
    actor.require_session()?;
    let status = state.two_factor.get_status(actor.user_id).await?;
    Ok(Json(status))
}

pub async fn setup_totp(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<TotpSetupDto>, ApiError> {
    actor.require_session()?;
    let dto = state.two_factor.setup_totp(actor.user_id).await?;
    Ok(Json(dto))
}

pub async fn confirm_totp(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<ConfirmTotpCommand>,
) -> Result<Json<RecoveryCodesDto>, ApiError> {
    actor.require_session()?;
    let dto = state
        .two_factor
        .confirm_totp(actor.user_id, &payload.code)
        .await?;
    Ok(Json(dto))
}

pub async fn disable_totp(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<PasswordConfirmCommand>,
) -> Result<StatusCode, ApiError> {
    actor.require_session()?;
    state
        .two_factor
        .disable_totp(actor.user_id, &payload.current_password)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn regenerate_recovery_codes(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<PasswordConfirmCommand>,
) -> Result<Json<RecoveryCodesDto>, ApiError> {
    actor.require_session()?;
    let dto = state
        .two_factor
        .regenerate_recovery_codes(actor.user_id, &payload.current_password)
        .await?;
    Ok(Json(dto))
}

pub async fn start_webauthn_registration(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
) -> Result<Json<WebAuthnRegisterStartDto>, ApiError> {
    actor.require_session()?;
    let dto = state
        .two_factor
        .start_webauthn_registration(actor.user_id, extract_origin(&headers))
        .await?;
    Ok(Json(dto))
}

pub async fn finish_webauthn_registration(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<WebAuthnRegisterFinishCommand>,
) -> Result<Json<RegisterSecurityKeyResultDto>, ApiError> {
    actor.require_session()?;
    let dto = state
        .two_factor
        .finish_webauthn_registration(actor.user_id, payload)
        .await?;
    Ok(Json(dto))
}

pub async fn delete_security_key(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    actor.require_session()?;
    state
        .two_factor
        .delete_security_key(actor.user_id, id)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

// --- Admin security policy routes ---

pub async fn get_security_policy(
    State(state): State<AppState>,
    _admin: AdminOnly,
) -> Result<Json<SecurityPolicyDto>, ApiError> {
    let dto = state.two_factor.get_security_policy().await?;
    Ok(Json(dto))
}

pub async fn update_security_policy(
    State(state): State<AppState>,
    AdminOnly(actor): AdminOnly,
    Json(payload): Json<UpdateSecurityPolicyCommand>,
) -> Result<Json<SecurityPolicyDto>, ApiError> {
    let dto = state
        .two_factor
        .update_security_policy(actor.user_id, payload.require_two_factor_global)
        .await?;
    Ok(Json(dto))
}
