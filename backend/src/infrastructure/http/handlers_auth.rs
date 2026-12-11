use crate::application::auth_use_cases::{
    AuthTokensResult, ChangePasswordCommand, CurrentUserDto, LoginCommand, RecoveryCodesDto,
    SessionDto, SetupCommand, TotpConfirmCommand, TotpDisableCommand, TotpSetupDto, TotpStatusDto,
};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AppState, AuthUser, extract_client_ip};
use axum::Json;
use axum::extract::{Path, State};
use axum::http::{Extensions, HeaderMap, StatusCode};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HealthResponse {
    pub status: &'static str,
    pub version: &'static str,
}

pub async fn health() -> Json<HealthResponse> {
    Json(HealthResponse {
        status: "ok",
        version: env!("CARGO_PKG_VERSION"),
    })
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthStatusResponse {
    pub needs_setup: bool,
}

pub async fn status(State(state): State<AppState>) -> Result<Json<AuthStatusResponse>, ApiError> {
    let needs_setup = state.auth.needs_setup().await?;
    Ok(Json(AuthStatusResponse { needs_setup }))
}

pub async fn setup(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<SetupCommand>,
) -> Result<(StatusCode, Json<AuthTokensResult>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }

    let tokens = state.auth.setup_first_admin(payload).await?;
    Ok((StatusCode::CREATED, Json(tokens)))
}

pub async fn login(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<LoginCommand>,
) -> Result<Json<AuthTokensResult>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }

    let tokens = state.auth.login(payload).await?;
    Ok(Json(tokens))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RefreshRequest {
    pub refresh_token: String,
}

pub async fn refresh(
    State(state): State<AppState>,
    Json(payload): Json<RefreshRequest>,
) -> Result<Json<AuthTokensResult>, ApiError> {
    let tokens = state.auth.refresh(&payload.refresh_token).await?;
    Ok(Json(tokens))
}

pub async fn logout(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<StatusCode, ApiError> {
    state.auth.logout(actor.session_id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn me(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<CurrentUserDto>, ApiError> {
    let user = state.auth.get_me(actor.user_id).await?;
    Ok(Json(user))
}

pub async fn change_password(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<ChangePasswordCommand>,
) -> Result<StatusCode, ApiError> {
    state
        .auth
        .change_password(actor.user_id, actor.session_id, payload)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn totp_status(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<TotpStatusDto>, ApiError> {
    let status = state.auth.totp_status(actor.user_id).await?;
    Ok(Json(status))
}

pub async fn start_totp_setup(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<TotpSetupDto>, ApiError> {
    let setup = state
        .auth
        .start_totp_setup(actor.user_id, &actor.username)
        .await?;
    Ok(Json(setup))
}

pub async fn confirm_totp_setup(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<TotpConfirmCommand>,
) -> Result<Json<RecoveryCodesDto>, ApiError> {
    let codes = state
        .auth
        .confirm_totp_setup(actor.user_id, payload)
        .await?;
    Ok(Json(codes))
}

pub async fn disable_totp(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<TotpDisableCommand>,
) -> Result<StatusCode, ApiError> {
    state.auth.disable_totp(actor.user_id, payload).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn regenerate_recovery_codes(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<TotpDisableCommand>,
) -> Result<Json<RecoveryCodesDto>, ApiError> {
    let codes = state
        .auth
        .regenerate_recovery_codes(actor.user_id, payload)
        .await?;
    Ok(Json(codes))
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SessionsResponse {
    pub sessions: Vec<SessionDto>,
}

pub async fn list_sessions(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<SessionsResponse>, ApiError> {
    let sessions = state
        .auth
        .list_sessions(actor.user_id, actor.session_id)
        .await?;
    Ok(Json(SessionsResponse { sessions }))
}

pub async fn revoke_session(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.auth.revoke_session(actor.user_id, id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn revoke_other_sessions(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<StatusCode, ApiError> {
    state
        .auth
        .revoke_other_sessions(actor.user_id, actor.session_id)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}
