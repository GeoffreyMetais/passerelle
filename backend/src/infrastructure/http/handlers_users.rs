use crate::application::audit_use_cases::AuditRecordInput;
use crate::application::auth_use_cases::LoginOutcome;
use crate::application::user_use_cases::{
    AcceptInviteCommand, CreateInviteCommand, CreateUserCommand, CreatedInviteDto, InviteDto,
    InvitePreviewDto, ResetPasswordCommand, UpdateUserCommand, UserDto,
};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AdminOnly, AppState, extract_client_ip};
use axum::Json;
use axum::extract::{Path, State};
use axum::http::{Extensions, HeaderMap, StatusCode};
use serde::Serialize;
use serde_json::json;
use uuid::Uuid;

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UsersResponse {
    pub users: Vec<UserDto>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InvitesResponse {
    pub invites: Vec<InviteDto>,
}

pub async fn list_users(
    State(state): State<AppState>,
    _admin: AdminOnly,
) -> Result<Json<UsersResponse>, ApiError> {
    let users = state.users.list_users().await?;
    Ok(Json(UsersResponse { users }))
}

pub async fn create_user(
    State(state): State<AppState>,
    AdminOnly(actor): AdminOnly,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<CreateUserCommand>,
) -> Result<(StatusCode, Json<UserDto>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    let user = state.users.create_user(payload).await?;
    state.audit.record_async(AuditRecordInput {
        event_type: "user.created".to_string(),
        actor_user_id: Some(actor.user_id),
        actor_username: Some(actor.username),
        target_type: Some("user".to_string()),
        target_id: Some(user.id.to_string()),
        summary: format!("Created user '{}' ({})", user.username, user.role.as_str()),
        client_ip: ip,
        metadata: Some(json!({ "username": user.username, "role": user.role.as_str() })),
    });
    Ok((StatusCode::CREATED, Json(user)))
}

pub async fn update_user(
    State(state): State<AppState>,
    AdminOnly(actor): AdminOnly,
    Path(id): Path<Uuid>,
    Json(payload): Json<UpdateUserCommand>,
) -> Result<Json<UserDto>, ApiError> {
    let user = state.users.update_user(actor.user_id, id, payload).await?;
    Ok(Json(user))
}

pub async fn reset_user_password(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Path(id): Path<Uuid>,
    Json(payload): Json<ResetPasswordCommand>,
) -> Result<StatusCode, ApiError> {
    state.users.reset_password(id, payload).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn reset_user_two_factor(
    State(state): State<AppState>,
    AdminOnly(actor): AdminOnly,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.users.reset_two_factor(actor.user_id, id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn delete_user(
    State(state): State<AppState>,
    AdminOnly(actor): AdminOnly,
    headers: HeaderMap,
    extensions: Extensions,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    state.users.delete_user(actor.user_id, id).await?;
    state.audit.record_async(AuditRecordInput {
        event_type: "user.deleted".to_string(),
        actor_user_id: Some(actor.user_id),
        actor_username: Some(actor.username),
        target_type: Some("user".to_string()),
        target_id: Some(id.to_string()),
        summary: format!("Deleted user {id}"),
        client_ip: ip,
        metadata: None,
    });
    Ok(StatusCode::NO_CONTENT)
}

pub async fn list_invites(
    State(state): State<AppState>,
    _admin: AdminOnly,
) -> Result<Json<InvitesResponse>, ApiError> {
    let invites = state.users.list_invites().await?;
    Ok(Json(InvitesResponse { invites }))
}

pub async fn create_invite(
    State(state): State<AppState>,
    AdminOnly(actor): AdminOnly,
    Json(payload): Json<CreateInviteCommand>,
) -> Result<(StatusCode, Json<CreatedInviteDto>), ApiError> {
    let invite = state.users.create_invite(actor.user_id, payload).await?;
    Ok((StatusCode::CREATED, Json(invite)))
}

pub async fn delete_invite(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.users.delete_invite(id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn preview_invite(
    State(state): State<AppState>,
    Path(token): Path<String>,
) -> Result<Json<InvitePreviewDto>, ApiError> {
    let preview = state.users.preview_invite(&token).await?;
    Ok(Json(preview))
}

pub async fn accept_invite(
    State(state): State<AppState>,
    headers: HeaderMap,
    extensions: Extensions,
    Path(token): Path<String>,
    Json(payload): Json<AcceptInviteCommand>,
) -> Result<(StatusCode, Json<LoginOutcome>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.login_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }

    let outcome = state.users.accept_invite(&token, payload).await?;
    Ok((StatusCode::CREATED, Json(outcome)))
}
