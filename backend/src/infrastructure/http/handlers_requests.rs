use crate::application::audit_use_cases::AuditRecordInput;
use crate::application::file_request_use_cases::{
    CreateFileRequestCommand, DepositedFileResult, FileRequestDto, PublicRequestStatus,
    REQUEST_UNLOCK_COOKIE_TTL_SECONDS, UpdateFileRequestCommand,
};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AppState, AuthUser, extract_client_ip};
use askama::Template;
use axum::Form;
use axum::Json;
use axum::extract::{Multipart, Path, Query, State};
use axum::http::{Extensions, HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{Html, IntoResponse, Redirect, Response};
use futures::TryStreamExt;
use serde::{Deserialize, Serialize};
use serde_json::json;
use tokio_util::io::StreamReader;
use uuid::Uuid;

const REQUEST_UNLOCK_COOKIE_PREFIX: &str = "passerelle_req_unlock_";

#[derive(Template)]
#[template(path = "file_request.html")]
struct FileRequestTemplate {
    title: String,
    og_title: String,
    og_description: String,
    og_url: String,
    public_path_prefix: String,
    state: RequestViewState,
}

enum RequestViewState {
    Gone {
        heading: String,
        message: String,
    },
    Locked {
        slug: String,
        req_title: String,
        description: Option<String>,
        has_error: bool,
    },
    Ready {
        slug: String,
        req_title: String,
        description: Option<String>,
        max_file_size_label: Option<String>,
        remaining_files_label: Option<String>,
        allowed_ext_label: Option<String>,
        expires_label: Option<String>,
    },
}

#[derive(Debug, Deserialize)]
pub struct RequestPageQuery {
    pub error: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct UnlockForm {
    pub password: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UploadResponse {
    pub uploaded: Vec<DepositedFileResult>,
}

pub async fn create_request(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    headers: HeaderMap,
    extensions: Extensions,
    Json(cmd): Json<CreateFileRequestCommand>,
) -> Result<(StatusCode, Json<FileRequestDto>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    let dto = state.requests.create_request(&actor, cmd).await?;
    state.audit.record_async(AuditRecordInput {
        event_type: "request.created".to_string(),
        actor_user_id: Some(actor.user_id),
        actor_username: Some(actor.username),
        target_type: Some("request".to_string()),
        target_id: Some(dto.id.to_string()),
        summary: format!(
            "Created file request '{}' for {}",
            dto.slug, dto.destination_path
        ),
        client_ip: ip,
        metadata: Some(json!({
            "slug": dto.slug,
            "destinationPath": dto.destination_path,
        })),
    });
    Ok((StatusCode::CREATED, Json(dto)))
}

pub async fn list_requests(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
) -> Result<Json<Vec<FileRequestDto>>, ApiError> {
    let items = state.requests.list_requests(&actor).await?;
    Ok(Json(items))
}

pub async fn update_request(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
    Json(cmd): Json<UpdateFileRequestCommand>,
) -> Result<Json<FileRequestDto>, ApiError> {
    let dto = state.requests.update_request(&actor, id, cmd).await?;
    Ok(Json(dto))
}

pub async fn delete_request(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.requests.delete_request(&actor, id).await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn get_request_qr(
    State(state): State<AppState>,
    AuthUser(actor): AuthUser,
    Path(id): Path<Uuid>,
) -> Result<Response, ApiError> {
    let svg = state.requests.generate_qr_svg(&actor, id).await?;
    Ok((
        StatusCode::OK,
        [(header::CONTENT_TYPE, "image/svg+xml; charset=utf-8")],
        svg,
    )
        .into_response())
}

pub async fn get_public_request(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    headers: HeaderMap,
    Query(query): Query<RequestPageQuery>,
) -> Response {
    let cookie = extract_req_unlock_cookie(&headers, &slug);
    let og_url = format!("{}/r/{slug}", state.public_base_url);
    let prefix = state.public_path_prefix.clone();

    match state
        .requests
        .get_public_request_info(&slug, cookie.as_deref())
        .await
    {
        Ok(PublicRequestStatus::Locked(req)) => {
            let tpl = FileRequestTemplate {
                title: format!("{} — Passerelle", req.title),
                og_title: req.title.clone(),
                og_description: req
                    .description
                    .clone()
                    .unwrap_or_else(|| "Boîte de dépôt sécurisée Passerelle".to_string()),
                og_url,
                public_path_prefix: prefix,
                state: RequestViewState::Locked {
                    slug: req.slug.as_str().to_string(),
                    req_title: req.title,
                    description: req.description,
                    has_error: query.error.is_some(),
                },
            };
            render_html(StatusCode::OK, tpl)
        }
        Ok(PublicRequestStatus::Ready(req)) => {
            let max_file_size_label = req.max_file_size_bytes.map(format_size);
            let remaining_files_label = req.max_files.map(|max| {
                let rem = max.saturating_sub(req.uploaded_files_count);
                format!("{rem} / {max} fichier(s) restant(s)")
            });
            let allowed_ext_label = if req.allowed_extensions.is_empty() {
                None
            } else {
                Some(req.allowed_extensions.join(", "))
            };
            let expires_label = req
                .expires_at
                .map(|dt| dt.format("%d/%m/%Y à %H:%M UTC").to_string());
            let tpl = FileRequestTemplate {
                title: format!("{} — Passerelle", req.title),
                og_title: req.title.clone(),
                og_description: req
                    .description
                    .clone()
                    .unwrap_or_else(|| "Boîte de dépôt sécurisée Passerelle".to_string()),
                og_url,
                public_path_prefix: prefix,
                state: RequestViewState::Ready {
                    slug: req.slug.as_str().to_string(),
                    req_title: req.title,
                    description: req.description,
                    max_file_size_label,
                    remaining_files_label,
                    allowed_ext_label,
                    expires_label,
                },
            };
            render_html(StatusCode::OK, tpl)
        }
        Err(DomainError::ShareExpired) => render_gone(
            "Boîte de dépôt expirée",
            "Ce lien de dépôt n'est plus actif.",
            og_url,
            prefix,
        ),
        Err(DomainError::ShareRevoked) => render_gone(
            "Boîte de dépôt fermée",
            "Cette boîte de dépôt a été désactivée par son propriétaire.",
            og_url,
            prefix,
        ),
        Err(DomainError::QuotaExceeded) => render_gone(
            "Quota atteint",
            "Cette boîte de dépôt a atteint sa limite de fichiers ou de volume.",
            og_url,
            prefix,
        ),
        Err(DomainError::NotFound) => render_gone(
            "Boîte de dépôt introuvable",
            "Ce lien de dépôt n'existe pas ou a été supprimé.",
            og_url,
            prefix,
        ),
        Err(e) => ApiError(e).into_response(),
    }
}

pub async fn unlock_public_request(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    headers: HeaderMap,
    extensions: Extensions,
    Form(form): Form<UnlockForm>,
) -> Response {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.unlock_limiter.check_and_record(ip) {
        return ApiError(DomainError::RateLimited).into_response();
    }
    let prefix = state.public_path_prefix.clone();
    match state.requests.unlock_request(&slug, &form.password).await {
        Ok(cookie_val) => {
            let mut resp = Redirect::to(&format!("{prefix}/r/{slug}")).into_response();
            let secure = if state.public_base_url.starts_with("https://") {
                "; Secure"
            } else {
                ""
            };
            let cookie = format!(
                "{REQUEST_UNLOCK_COOKIE_PREFIX}{slug}={cookie_val}; Path={prefix}/r/{slug}; HttpOnly; SameSite=Lax; Max-Age={REQUEST_UNLOCK_COOKIE_TTL_SECONDS}{secure}"
            );
            if let Ok(hv) = HeaderValue::from_str(&cookie) {
                resp.headers_mut().append(header::SET_COOKIE, hv);
            }
            resp
        }
        Err(DomainError::InvalidPassword) => {
            Redirect::to(&format!("{prefix}/r/{slug}?error=1")).into_response()
        }
        Err(e) => ApiError(e).into_response(),
    }
}

pub async fn upload_to_public_request(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    headers: HeaderMap,
    extensions: Extensions,
    mut multipart: Multipart,
) -> Result<(StatusCode, Json<UploadResponse>), ApiError> {
    let ip = extract_client_ip(&headers, &extensions);
    if !state.request_upload_limiter.check_and_record(ip) {
        return Err(ApiError(DomainError::RateLimited));
    }
    let cookie = extract_req_unlock_cookie(&headers, &slug);
    let mut req = state
        .requests
        .prepare_public_upload(&slug, cookie.as_deref(), None)
        .await?;

    let mut uploaded = Vec::new();
    while let Some(field) = multipart.next_field().await.map_err(|e| {
        ApiError(DomainError::ValidationError(format!(
            "Invalid multipart: {e}"
        )))
    })? {
        if field.name() != Some("file") {
            continue;
        }
        let Some(raw_filename) = field.file_name().map(str::to_string) else {
            return Err(ApiError(DomainError::ValidationError(
                "Uploaded file must include a filename.".to_string(),
            )));
        };

        let byte_stream = field.map_err(std::io::Error::other);
        let mut reader = StreamReader::new(byte_stream);
        let res = state
            .requests
            .deposit_file(&req, &raw_filename, &mut reader)
            .await?;

        req.uploaded_files_count = req.uploaded_files_count.saturating_add(1);
        req.uploaded_total_bytes = req.uploaded_total_bytes.saturating_add(res.size_bytes);
        uploaded.push(res);
    }

    if uploaded.is_empty() {
        return Err(ApiError(DomainError::ValidationError(
            "No file field provided.".to_string(),
        )));
    }

    state.audit.record_async(AuditRecordInput {
        event_type: "request.uploaded".to_string(),
        actor_user_id: None,
        actor_username: None,
        target_type: Some("request".to_string()),
        target_id: Some(req.id.to_string()),
        summary: format!(
            "Uploaded {} file(s) to request '{}'",
            uploaded.len(),
            req.slug.as_str()
        ),
        client_ip: ip,
        metadata: Some(json!({
            "slug": req.slug.as_str(),
            "fileCount": uploaded.len(),
        })),
    });

    Ok((StatusCode::CREATED, Json(UploadResponse { uploaded })))
}

fn render_gone(
    heading: &str,
    message: &str,
    og_url: String,
    public_path_prefix: String,
) -> Response {
    let tpl = FileRequestTemplate {
        title: format!("{heading} — Passerelle"),
        og_title: heading.to_string(),
        og_description: message.to_string(),
        og_url,
        public_path_prefix,
        state: RequestViewState::Gone {
            heading: heading.to_string(),
            message: message.to_string(),
        },
    };
    render_html(StatusCode::GONE, tpl)
}

fn render_html(status: StatusCode, tpl: FileRequestTemplate) -> Response {
    match tpl.render() {
        Ok(html) => (status, Html(html)).into_response(),
        Err(e) => {
            ApiError(DomainError::Internal(format!("Template render error: {e}"))).into_response()
        }
    }
}

fn extract_req_unlock_cookie(headers: &HeaderMap, slug: &str) -> Option<String> {
    let target = format!("{REQUEST_UNLOCK_COOKIE_PREFIX}{slug}");
    let raw = headers.get(header::COOKIE)?.to_str().ok()?;
    for pair in raw.split(';') {
        if let Some((name, val)) = pair.trim().split_once('=')
            && name.trim() == target
        {
            return Some(val.trim().to_string());
        }
    }
    None
}

fn format_size(bytes: u64) -> String {
    const KIB: f64 = 1024.0;
    const MIB: f64 = KIB * 1024.0;
    const GIB: f64 = MIB * 1024.0;
    let b = bytes as f64;
    if b >= GIB {
        format!("{:.2} Go", b / GIB)
    } else if b >= MIB {
        format!("{:.1} Mo", b / MIB)
    } else if b >= KIB {
        format!("{:.1} Ko", b / KIB)
    } else {
        format!("{bytes} o")
    }
}
