use crate::application::audit_use_cases::AuditPageDto;
use crate::application::webhook_use_cases::{
    CreateWebhookCommand, UpdateWebhookCommand, WebhookDto,
};
use crate::domain::admin_ops::{
    AuditQuery, StorageCleanupRequest, StorageCleanupResult, StorageStats, WebhookTestResult,
};
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AdminOnly, AppState};
use axum::Json;
use axum::extract::{Path, Query, State};
use axum::http::StatusCode;
use serde::Deserialize;
use uuid::Uuid;

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuditLogQueryParams {
    pub event_type: Option<String>,
    pub actor: Option<String>,
    #[serde(default)]
    pub limit: u32,
    pub cursor: Option<String>,
}

pub async fn get_audit_log(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Query(params): Query<AuditLogQueryParams>,
) -> Result<Json<AuditPageDto>, ApiError> {
    let page = state
        .audit
        .query(AuditQuery {
            event_type: params.event_type,
            actor: params.actor,
            limit: params.limit,
            cursor: params.cursor,
        })
        .await?;
    Ok(Json(page))
}

pub async fn list_webhooks(
    State(state): State<AppState>,
    _admin: AdminOnly,
) -> Result<Json<Vec<WebhookDto>>, ApiError> {
    let items = state.webhooks.list().await?;
    Ok(Json(items))
}

pub async fn create_webhook(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Json(payload): Json<CreateWebhookCommand>,
) -> Result<(StatusCode, Json<WebhookDto>), ApiError> {
    let created = state.webhooks.create(payload).await?;
    Ok((StatusCode::CREATED, Json(created)))
}

pub async fn update_webhook(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Path(id): Path<Uuid>,
    Json(payload): Json<UpdateWebhookCommand>,
) -> Result<Json<WebhookDto>, ApiError> {
    let updated = state.webhooks.update(id, payload).await?;
    Ok(Json(updated))
}

pub async fn delete_webhook(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.webhooks.delete(id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn test_webhook(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Path(id): Path<Uuid>,
) -> Result<Json<WebhookTestResult>, ApiError> {
    let result = state.webhooks.test_webhook(id).await?;
    Ok(Json(result))
}

pub async fn get_storage_stats(
    State(state): State<AppState>,
    _admin: AdminOnly,
) -> Result<Json<StorageStats>, ApiError> {
    let stats = state.storage.get_stats().await?;
    Ok(Json(stats))
}

pub async fn cleanup_storage(
    State(state): State<AppState>,
    _admin: AdminOnly,
    Json(payload): Json<StorageCleanupRequest>,
) -> Result<Json<StorageCleanupResult>, ApiError> {
    let result = state.storage.cleanup(&payload).await?;
    Ok(Json(result))
}
