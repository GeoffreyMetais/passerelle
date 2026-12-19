use crate::application::audit_use_cases::AuditRecordInput;
use crate::application::auth_use_cases::{
    AuthTokensResult, ChangePasswordCommand, CurrentUserDto, LoginCommand, LoginOutcome,
    SessionDto, SetupCommand,
};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AppState, AuthUser, extract_client_ip};
use axum::Json;
use axum::extract::{Path, State};
use axum::http::{Extensions, HeaderMap, StatusCode};
use serde::{Deserialize, Serialize};
use serde_json::json;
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
) -> Result<Json<LoginOutcome>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }

    let attempted_username = payload.username.clone();
    let outcome = match state.auth.login(payload).await {
        Ok(outcome) => outcome,
        Err(err) => {
            state.audit.record_async(AuditRecordInput {
                event_type: "auth.login_failed".to_string(),
                actor_user_id: None,
                actor_username: Some(attempted_username.clone()),
                target_type: Some("user".to_string()),
                target_id: None,
                summary: format!("Failed login attempt for '{attempted_username}'"),
                client_ip: ip,
                metadata: Some(json!({ "reason": err.to_string() })),
            });
            return Err(ApiError(err));
        }
    };

    let (actor_user_id, actor_username, summary) = match &outcome {
        LoginOutcome::Authenticated(tokens) => (
            Some(tokens.user.id),
            Some(tokens.user.username.clone()),
            format!("User '{}' logged in", tokens.user.username),
        ),
        LoginOutcome::TwoFactorRequired { .. } => (
            None,
            Some(attempted_username.clone()),
            format!("User '{attempted_username}' passed password check (2FA required)"),
        ),
        LoginOutcome::TwoFactorSetupRequired { .. } => (
            None,
            Some(attempted_username.clone()),
            format!("User '{attempted_username}' passed password check (2FA setup required)"),
        ),
    };
    state.audit.record_async(AuditRecordInput {
        event_type: "auth.login".to_string(),
        actor_user_id,
        actor_username,
        target_type: Some("user".to_string()),
        target_id: actor_user_id.map(|id| id.to_string()),
        summary,
        client_ip: ip,
        metadata: None,
    });

    Ok(Json(outcome))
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
    actor.require_session()?;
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
    actor.require_session()?;
    state
        .auth
        .change_password(actor.user_id, actor.session_id, payload)
        .await?;
    Ok(StatusCode::NO_CONTENT)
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
    actor.require_session()?;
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
    actor.require_session()?;
    state.auth.revoke_session(actor.user_id, id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn revoke_other_sessions(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<StatusCode, ApiError> {
    actor.require_session()?;
    state
        .auth
        .revoke_other_sessions(actor.user_id, actor.session_id)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}
