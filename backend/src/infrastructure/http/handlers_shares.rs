use crate::application::audit_use_cases::AuditRecordInput;
use crate::application::auth_use_cases::AuthenticatedActor;
use crate::application::share_use_cases::{
    CreateCollectionShareCommand, CreateShareCommand, CreateTextShareCommand,
    CreateUploadedFileShareCommand, ShareDto, UpdateShareCommand,
};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AppState, AuthUser, extract_client_ip};
use axum::Json;
use axum::extract::{Multipart, Path, Query, State};
use axum::http::{Extensions, HeaderMap, StatusCode, header};
use axum::response::{IntoResponse, Response};
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::net::IpAddr;
use uuid::Uuid;

fn record_share_created(
    state: &AppState,
    actor: &AuthenticatedActor,
    dto: &ShareDto,
    client_ip: Option<IpAddr>,
) {
    state.audit.record_async(AuditRecordInput {
        event_type: "share.created".to_string(),
        actor_user_id: Some(actor.user_id),
        actor_username: Some(actor.username.clone()),
        target_type: Some("share".to_string()),
        target_id: Some(dto.id.to_string()),
        summary: format!("Created share '{}' for {}", dto.slug, dto.target_name),
        client_ip,
        metadata: Some(json!({
            "slug": dto.slug,
            "kind": dto.kind,
            "relativePath": dto.relative_path,
        })),
    });
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ListSharesQuery {
    pub path: Option<String>,
    #[serde(default)]
    pub active_only: bool,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ListSharesResponse {
    pub shares: Vec<ShareDto>,
}

pub async fn create_share(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<CreateShareCommand>,
) -> Result<(StatusCode, Json<ShareDto>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    let dto = state.shares.create_share(&actor, payload).await?;
    record_share_created(&state, &actor, &dto, ip);
    Ok((StatusCode::CREATED, Json(dto)))
}

pub async fn create_collection_share(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<CreateCollectionShareCommand>,
) -> Result<(StatusCode, Json<ShareDto>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    let dto = state
        .shares
        .create_collection_share(&actor, payload)
        .await?;
    record_share_created(&state, &actor, &dto, ip);
    Ok((StatusCode::CREATED, Json(dto)))
}

pub async fn create_text_share(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    Json(payload): Json<CreateTextShareCommand>,
) -> Result<(StatusCode, Json<ShareDto>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    let dto = state.shares.create_text_share(&actor, payload).await?;
    record_share_created(&state, &actor, &dto, ip);
    Ok((StatusCode::CREATED, Json(dto)))
}

pub async fn create_uploaded_file_share(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    mut multipart: Multipart,
) -> Result<(StatusCode, Json<ShareDto>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    actor.require_scope(crate::domain::entities::ApiTokenScope::SharesWrite)?;
    let mut filename = "file".to_string();
    let mut mime_type = None;
    let mut custom_slug = None;
    let mut password = None;
    let mut expires_in_seconds = None;
    let mut max_downloads = None;
    let mut file_bytes = None;

    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| ApiError(DomainError::ValidationError(e.to_string())))?
    {
        let name = field.name().unwrap_or("").to_string();
        if name == "file" {
            if let Some(fname) = field.file_name() {
                if !fname.is_empty() {
                    filename = fname.to_string();
                }
            }
            if let Some(m) = field.content_type() {
                mime_type = Some(m.to_string());
            }
            let bytes = field
                .bytes()
                .await
                .map_err(|e| ApiError(DomainError::ValidationError(e.to_string())))?;
            file_bytes = Some(bytes);
        } else {
            let text = field.text().await.unwrap_or_default();
            match name.as_str() {
                "customSlug" => custom_slug = Some(text).filter(|s| !s.is_empty()),
                "password" => password = Some(text).filter(|s| !s.is_empty()),
                "expiresInSeconds" => expires_in_seconds = text.parse().ok(),
                "maxDownloads" => max_downloads = text.parse().ok(),
                _ => {}
            }
        }
    }

    let Some(bytes) = file_bytes else {
        return Err(ApiError(DomainError::ValidationError(
            "Missing file part in multipart upload".to_string(),
        )));
    };

    let mut cursor = std::io::Cursor::new(bytes);

    let cmd = CreateUploadedFileShareCommand {
        custom_slug,
        password,
        expires_in_seconds,
        max_downloads,
    };

    let dto = state
        .shares
        .create_uploaded_file_share(&actor, cmd, &filename, mime_type, &mut cursor)
        .await?;
    record_share_created(&state, &actor, &dto, ip);
    Ok((StatusCode::CREATED, Json(dto)))
}

pub async fn list_shares(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Query(query): Query<ListSharesQuery>,
) -> Result<Json<ListSharesResponse>, ApiError> {
    let shares = state
        .shares
        .list_shares(&actor, query.path.as_deref(), query.active_only)
        .await?;
    Ok(Json(ListSharesResponse { shares }))
}

pub async fn update_share(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
    Json(payload): Json<UpdateShareCommand>,
) -> Result<Json<ShareDto>, ApiError> {
    let dto = state.shares.update_share(&actor, id, payload).await?;
    Ok(Json(dto))
}

pub async fn delete_share(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.shares.delete_share(&actor, id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn get_share_qr(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<Response, ApiError> {
    let svg = state.shares.generate_qr_svg(&actor, id).await?;
    Ok((
        StatusCode::OK,
        [(header::CONTENT_TYPE, "image/svg+xml; charset=utf-8")],
        svg,
    )
        .into_response())
}
