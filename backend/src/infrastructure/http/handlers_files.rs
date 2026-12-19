use crate::application::audit_use_cases::AuditRecordInput;
use crate::domain::entities::{DirectoryListing, SortBy, SortOrder};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AppState, AuthUser, extract_client_ip};
use axum::Json;
use axum::body::Body;
use axum::extract::{Multipart, Query, Request, State};
use axum::http::{Extensions, HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use chrono::{DateTime, Utc};
use futures::TryStreamExt;
use serde::{Deserialize, Serialize};
use serde_json::json;
use tokio_util::io::StreamReader;
use tower::ServiceExt;
use tower_http::services::ServeFile;

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ListFilesQuery {
    #[serde(default)]
    pub path: String,
    #[serde(default)]
    pub sort_by: SortBy,
    #[serde(default)]
    pub sort_order: SortOrder,
    #[serde(default)]
    pub show_hidden: bool,
}

pub async fn list_files(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Query(query): Query<ListFilesQuery>,
) -> Result<Json<DirectoryListing>, ApiError> {
    let listing = state
        .files
        .list_directory(
            &actor,
            &query.path,
            query.sort_by,
            query.sort_order,
            query.show_hidden,
        )
        .await?;
    Ok(Json(listing))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchFilesQuery {
    pub q: String,
    #[serde(default)]
    pub path: String,
    #[serde(default)]
    pub show_hidden: bool,
    #[serde(rename = "type", default)]
    pub category: Option<crate::domain::entities::FileCategory>,
    #[serde(default)]
    pub sort_by: SortBy,
    #[serde(default)]
    pub sort_order: SortOrder,
    #[serde(default)]
    pub limit: Option<usize>,
    #[serde(default)]
    pub refresh: bool,
}

pub async fn search_files(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Query(query): Query<SearchFilesQuery>,
) -> Result<Json<crate::domain::entities::SearchResult>, ApiError> {
    let result = state
        .files
        .search_files(
            &actor,
            crate::domain::entities::SearchOptions {
                query: query.q,
                base_path: query.path,
                show_hidden: query.show_hidden,
                category: query.category,
                sort_by: query.sort_by,
                sort_order: query.sort_order,
                limit: query.limit,
                refresh: query.refresh,
            },
        )
        .await?;
    Ok(Json(result))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PathQuery {
    pub path: String,
}

pub async fn get_thumbnail(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    Query(query): Query<PathQuery>,
) -> Result<Response, ApiError> {
    let payload = state.files.get_thumbnail(&actor, &query.path).await?;

    if let Some(if_none_match) = headers
        .get(header::IF_NONE_MATCH)
        .and_then(|v| v.to_str().ok())
    {
        if if_none_match.trim() == payload.etag {
            return Ok((
                StatusCode::NOT_MODIFIED,
                [
                    (header::CACHE_CONTROL, "private, max-age=86400"),
                    (header::ETAG, payload.etag.as_str()),
                ],
            )
                .into_response());
        }
    }

    let mut resp = Response::new(Body::from(payload.bytes));
    *resp.status_mut() = StatusCode::OK;
    resp.headers_mut()
        .insert(header::CONTENT_TYPE, HeaderValue::from_static("image/webp"));
    resp.headers_mut().insert(
        header::CACHE_CONTROL,
        HeaderValue::from_static("private, max-age=86400"),
    );
    if let Ok(etag_val) = HeaderValue::from_str(&payload.etag) {
        resp.headers_mut().insert(header::ETAG, etag_val);
    }
    Ok(resp)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadTicketRequest {
    pub path: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadTicketResponse {
    pub ticket: String,
    pub expires_in_seconds: i64,
}

pub async fn create_download_ticket(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<DownloadTicketRequest>,
) -> Result<Json<DownloadTicketResponse>, ApiError> {
    let meta = state
        .files
        .resolve_download(Some(&actor), &body.path)
        .await?;
    let (ticket, expires_in_seconds) = state
        .auth
        .issue_download_ticket(meta.relative_path.as_str())?;
    Ok(Json(DownloadTicketResponse {
        ticket,
        expires_in_seconds,
    }))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AdminDownloadQuery {
    pub path: String,
    #[serde(default)]
    pub inline: bool,
    pub ticket: Option<String>,
}

pub async fn download_admin_file(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<AdminDownloadQuery>,
    req: Request,
) -> Result<Response, ApiError> {
    let actor = if let Some(auth_header) = headers.get(header::AUTHORIZATION) {
        let token = auth_header
            .to_str()
            .ok()
            .and_then(|v| v.strip_prefix("Bearer "))
            .map(str::trim)
            .filter(|t| !t.is_empty())
            .ok_or(ApiError(DomainError::Unauthorized))?;
        Some(
            state
                .auth
                .authenticate_token(token)
                .await
                .map_err(ApiError)?,
        )
    } else if let Some(ticket) = query.ticket.as_deref() {
        let rel_path = crate::domain::value_objects::RelativeFilePath::parse(&query.path)
            .map_err(|_| ApiError(DomainError::Unauthorized))?;
        if !state.auth.verify_download_ticket(ticket, rel_path.as_str()) {
            return Err(ApiError(DomainError::Unauthorized));
        }
        None
    } else {
        return Err(ApiError(DomainError::Unauthorized));
    };

    let meta = state
        .files
        .resolve_download(actor.as_ref(), &query.path)
        .await?;
    let abs_path = state.path_guard.resolve(&meta.relative_path)?;

    let mut response = ServeFile::new(abs_path)
        .oneshot(req)
        .await
        .map_err(|e| ApiError(DomainError::Internal(format!("ServeFile error: {e}"))))?;

    let disposition_kind = if query.inline { "inline" } else { "attachment" };
    let encoded_name = urlencoding::encode(&meta.name);
    let disp = format!(
        "{disposition_kind}; filename=\"{}\"; filename*=UTF-8''{}",
        sanitize_filename(&meta.name),
        encoded_name
    );
    if let Ok(val) = HeaderValue::from_str(&disp) {
        response
            .headers_mut()
            .insert(header::CONTENT_DISPOSITION, val);
    }

    Ok(response.map(Body::new))
}

pub fn sanitize_filename(name: &str) -> String {
    name.chars()
        .map(|c| {
            if c == '"' || c == '\\' || c.is_control() {
                '_'
            } else {
                c
            }
        })
        .collect()
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RenameFileRequest {
    pub path: String,
    pub new_name: String,
    #[serde(default)]
    pub overwrite: bool,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DeleteFilesRequest {
    pub paths: Vec<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransferFilesRequest {
    pub paths: Vec<String>,
    pub destination_dir: String,
    #[serde(default)]
    pub overwrite: bool,
}

pub async fn rename_file(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<RenameFileRequest>,
) -> Result<Json<crate::application::file_use_cases::RenameResult>, ApiError> {
    let res = state
        .files
        .rename_file(&actor, &body.path, &body.new_name, body.overwrite)
        .await?;
    Ok(Json(res))
}

pub async fn delete_preview(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<DeleteFilesRequest>,
) -> Result<Json<crate::application::file_use_cases::DeletePreviewResult>, ApiError> {
    let res = state.files.delete_preview(&actor, &body.paths).await?;
    Ok(Json(res))
}

pub async fn delete_files(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    Json(body): Json<DeleteFilesRequest>,
) -> Result<Json<crate::application::file_use_cases::DeleteResult>, ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    let paths_snapshot = body.paths.clone();
    let res = state.files.delete_files(&actor, &body.paths).await?;
    state.audit.record_async(AuditRecordInput {
        event_type: "file.deleted".to_string(),
        actor_user_id: Some(actor.user_id),
        actor_username: Some(actor.username),
        target_type: Some("file".to_string()),
        target_id: None,
        summary: format!("Deleted {} item(s)", res.deleted_count),
        client_ip: ip,
        metadata: Some(json!({
            "paths": paths_snapshot,
            "deletedCount": res.deleted_count,
        })),
    });
    Ok(Json(res))
}

pub async fn copy_files(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<TransferFilesRequest>,
) -> Result<Json<crate::application::file_use_cases::CopyResult>, ApiError> {
    let res = state
        .files
        .copy_files(&actor, &body.paths, &body.destination_dir, body.overwrite)
        .await?;
    Ok(Json(res))
}

pub async fn move_files(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<TransferFilesRequest>,
) -> Result<Json<crate::application::file_use_cases::MoveResult>, ApiError> {
    let res = state
        .files
        .move_files(&actor, &body.paths, &body.destination_dir, body.overwrite)
        .await?;
    Ok(Json(res))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateDirectoryRequest {
    #[serde(default)]
    pub parent_path: String,
    pub name: String,
}

pub async fn create_directory(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<CreateDirectoryRequest>,
) -> Result<
    (
        StatusCode,
        Json<crate::application::file_use_cases::CreateDirectoryResult>,
    ),
    ApiError,
> {
    let res = state
        .files
        .create_directory(&actor, &body.parent_path, &body.name)
        .await?;
    Ok((StatusCode::CREATED, Json(res)))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UploadFilesQuery {
    pub destination_dir: Option<String>,
    pub overwrite: Option<bool>,
}

pub async fn upload_files(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    Query(query): Query<UploadFilesQuery>,
    mut multipart: Multipart,
) -> Result<
    (
        StatusCode,
        Json<crate::application::file_use_cases::UploadFilesResult>,
    ),
    ApiError,
> {
    let ip = extract_client_ip(&headers, &extensions);
    actor.require_scope(crate::domain::entities::ApiTokenScope::FilesWrite)?;
    let mut destination_dir = query.destination_dir.unwrap_or_default();
    let mut overwrite = query.overwrite.unwrap_or(false);
    let mut uploaded = Vec::new();

    while let Some(field) = multipart
        .next_field()
        .await
        .map_err(|e| ApiError(DomainError::ValidationError(e.to_string())))?
    {
        let field_name = field.name().unwrap_or("").to_string();
        if field_name == "file" {
            let Some(filename) = field.file_name().map(str::to_string) else {
                return Err(ApiError(DomainError::ValidationError(
                    "Uploaded file part is missing a filename.".to_string(),
                )));
            };
            let byte_stream = field.map_err(|e| std::io::Error::other(e.to_string()));
            let mut reader = StreamReader::new(byte_stream);
            let entry = state
                .files
                .upload_file(&actor, &destination_dir, &filename, &mut reader, overwrite)
                .await?;
            uploaded.push(entry);
        } else {
            let text = field
                .text()
                .await
                .map_err(|e| ApiError(DomainError::ValidationError(e.to_string())))?;
            match field_name.as_str() {
                "destinationDir" => destination_dir = text,
                "overwrite" => {
                    overwrite = text.eq_ignore_ascii_case("true") || text == "1";
                }
                _ => {}
            }
        }
    }

    if uploaded.is_empty() {
        return Err(ApiError(DomainError::ValidationError(
            "At least one 'file' part is required.".to_string(),
        )));
    }

    state.audit.record_async(AuditRecordInput {
        event_type: "file.uploaded".to_string(),
        actor_user_id: Some(actor.user_id),
        actor_username: Some(actor.username),
        target_type: Some("file".to_string()),
        target_id: None,
        summary: format!(
            "Uploaded {} file(s) to '{}'",
            uploaded.len(),
            destination_dir
        ),
        client_ip: ip,
        metadata: Some(json!({
            "destinationDir": destination_dir,
            "fileCount": uploaded.len(),
        })),
    });

    Ok((
        StatusCode::CREATED,
        Json(crate::application::file_use_cases::UploadFilesResult { entries: uploaded }),
    ))
}

pub async fn get_file_content(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Query(query): Query<PathQuery>,
) -> Result<Json<crate::application::file_use_cases::FileTextContentDto>, ApiError> {
    let content = state.files.read_text_file(&actor, &query.path).await?;
    Ok(Json(content))
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WriteTextFileRequest {
    pub path: String,
    pub content: String,
    pub expected_modified_at: Option<DateTime<Utc>>,
}

pub async fn put_file_content(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Json(body): Json<WriteTextFileRequest>,
) -> Result<Json<crate::application::file_use_cases::WriteTextFileResult>, ApiError> {
    let res = state
        .files
        .write_text_file(&actor, &body.path, &body.content, body.expected_modified_at)
        .await?;
    Ok(Json(res))
}
