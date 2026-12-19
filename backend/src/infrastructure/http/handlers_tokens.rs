use crate::application::api_token_use_cases::{
    ApiTokenDto, CreateApiTokenCommand, CreatedApiTokenDto,
};
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AppState, AuthUser};
use axum::Json;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use uuid::Uuid;

pub async fn list_tokens(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<Vec<ApiTokenDto>>, ApiError> {
    actor.require_session()?;
    let tokens = state.api_tokens.list_tokens(actor.user_id).await?;
    Ok(Json(tokens))
}

pub async fn create_token(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(payload): Json<CreateApiTokenCommand>,
) -> Result<(StatusCode, Json<CreatedApiTokenDto>), ApiError> {
    actor.require_session()?;
    let created = state
        .api_tokens
        .create_token(actor.user_id, payload)
        .await?;
    Ok((StatusCode::CREATED, Json(created)))
}

pub async fn delete_token(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    actor.require_session()?;
    state.api_tokens.delete_token(actor.user_id, id).await?;
    Ok(StatusCode::NO_CONTENT)
}
