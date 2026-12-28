use crate::application::audit_use_cases::AuditRecordInput;
use crate::application::share_use_cases::{
    PublicBreadcrumb, PublicEntryItem, PublicPreviewKind, PublicShareStatus,
};
use crate::domain::entities::{EncryptionMode, ShareKind, ShareLink};
use crate::domain::errors::DomainError;
use crate::infrastructure::fs::{
    collect_collection_zip_entries, collect_zip_entries, stream_directory_zip,
};
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::handlers_files::sanitize_filename;
use crate::infrastructure::http::state::{AppState, extract_client_ip};
use askama::Template;
use axum::Form;
use axum::Json;
use axum::body::Body;
use axum::extract::{Path, Query, Request, State};
use axum::http::{Extensions, HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{Html, IntoResponse, Redirect, Response};
use base64::Engine;
use base64::engine::general_purpose::STANDARD as BASE64;
use serde::{Deserialize, Serialize};
use serde_json::json;
use tower::ServiceExt;
use tower_http::services::ServeFile;

const UNLOCK_COOKIE_PREFIX: &str = "passerelle_unlock_";
const FAVICON_ICO: &[u8] = include_bytes!("assets/favicon.ico");
const BRAND_ICON_PNG: &[u8] = include_bytes!("assets/icon-64.png");
const PUBLIC_ICON_CACHE_CONTROL: &str = "public, max-age=604800";

pub async fn favicon() -> Response {
    (
        StatusCode::OK,
        [
            (
                header::CONTENT_TYPE,
                HeaderValue::from_static("image/x-icon"),
            ),
            (
                header::CACHE_CONTROL,
                HeaderValue::from_static(PUBLIC_ICON_CACHE_CONTROL),
            ),
        ],
        FAVICON_ICO,
    )
        .into_response()
}

pub async fn brand_icon() -> Response {
    (
        StatusCode::OK,
        [
            (header::CONTENT_TYPE, HeaderValue::from_static("image/png")),
            (
                header::CACHE_CONTROL,
                HeaderValue::from_static(PUBLIC_ICON_CACHE_CONTROL),
            ),
        ],
        BRAND_ICON_PNG,
    )
        .into_response()
}

#[derive(Template)]
#[template(path = "share.html")]
struct SharePageTemplate {
    title: String,
    og_title: String,
    og_description: String,
    og_url: String,
    public_path_prefix: String,
    state: PublicViewState,
}

struct BrowseEntryView {
    name: String,
    encoded_path: String,
    is_directory: bool,
    size_label: String,
    preview_kind: String,
    has_thumbnail: bool,
}

struct BreadcrumbView {
    label: String,
    encoded_subpath: String,
}

enum PublicViewState {
    Gone {
        heading: String,
        message: String,
    },
    Locked {
        slug: String,
        target_name: String,
        is_directory: bool,
        size_label: String,
        expires_label: Option<String>,
        has_error: bool,
    },
    Ready {
        slug: String,
        target_name: String,
        is_directory: bool,
        size_label: String,
        expires_label: Option<String>,
        preview_kind: String,
        inline_url: String,
    },
    ReadyBrowse {
        slug: String,
        target_name: String,
        is_collection: bool,
        size_label: String,
        expires_label: Option<String>,
        breadcrumbs: Vec<BreadcrumbView>,
        entries: Vec<BrowseEntryView>,
        item_count: usize,
    },
    ReadyText {
        slug: String,
        target_name: String,
        size_label: String,
        expires_label: Option<String>,
        is_markdown: bool,
        is_encrypted: bool,
        encryption_mode_str: String,
        is_burn_after_reading: bool,
    },
}

fn preview_kind_str(kind: PublicPreviewKind) -> String {
    match kind {
        PublicPreviewKind::Image => "image",
        PublicPreviewKind::Video => "video",
        PublicPreviewKind::Audio => "audio",
        PublicPreviewKind::Pdf => "pdf",
        PublicPreviewKind::Markdown => "markdown",
        PublicPreviewKind::None => "none",
    }
    .to_string()
}

#[derive(Debug, Deserialize)]
pub struct PublicPageQuery {
    pub error: Option<String>,
    pub subpath: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct PublicItemQuery {
    #[serde(default)]
    pub path: String,
    #[serde(default)]
    pub inline: bool,
}

#[derive(Debug, Deserialize)]
pub struct PublicThumbQuery {
    pub path: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RevealTextResponse {
    pub content: String,
    pub is_markdown: bool,
    pub is_encrypted: bool,
    pub encryption_mode: Option<EncryptionMode>,
    pub encryption_iv: Option<String>,
    pub encryption_salt: Option<String>,
}

pub async fn get_public_share(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    headers: HeaderMap,
    Query(query): Query<PublicPageQuery>,
) -> Response {
    let cookie_val = extract_unlock_cookie(&headers, &slug);
    let og_url = format!("{}/{}", state.public_base_url, slug);
    let prefix = state.public_path_prefix.clone();

    match state
        .shares
        .get_public_share_info(&slug, cookie_val.as_deref())
        .await
    {
        Ok(PublicShareStatus::Locked {
            share,
            total_size_bytes,
        }) => {
            let size_label = format_human_size(total_size_bytes);
            let expires_label = share
                .expires_at
                .map(|dt| dt.format("%d/%m/%Y à %H:%M UTC").to_string());
            let tpl = SharePageTemplate {
                title: format!("{} — Passerelle", share.target_name),
                og_title: share.target_name.clone(),
                og_description: format!("Partage protégé ({size_label})"),
                og_url,
                public_path_prefix: prefix,
                state: PublicViewState::Locked {
                    slug: share.slug.as_str().to_string(),
                    target_name: share.target_name,
                    is_directory: share.is_directory,
                    size_label,
                    expires_label,
                    has_error: query.error.is_some(),
                },
            };
            render_html(StatusCode::OK, tpl)
        }
        Ok(PublicShareStatus::Ready {
            share,
            total_size_bytes,
        }) => {
            let size_label = format_human_size(total_size_bytes);
            let expires_label = share
                .expires_at
                .map(|dt| dt.format("%d/%m/%Y à %H:%M UTC").to_string());
            if share.kind == ShareKind::Text {
                let encryption_mode_str = match share.encryption_mode {
                    Some(EncryptionMode::FragmentKey) => "fragmentKey".to_string(),
                    Some(EncryptionMode::Passphrase) => "passphrase".to_string(),
                    None => "".to_string(),
                };
                let is_burn_after_reading = share.max_downloads.is_some();
                let tpl = SharePageTemplate {
                    title: format!("{} — Passerelle", share.target_name),
                    og_title: share.target_name.clone(),
                    og_description: format!("Note textuelle · {size_label}"),
                    og_url,
                    public_path_prefix: prefix,
                    state: PublicViewState::ReadyText {
                        slug: share.slug.as_str().to_string(),
                        target_name: share.target_name,
                        size_label,
                        expires_label,
                        is_markdown: share.is_markdown,
                        is_encrypted: share.is_encrypted,
                        encryption_mode_str,
                        is_burn_after_reading,
                    },
                };
                render_html(StatusCode::OK, tpl)
            } else if share.kind == ShareKind::Collection
                || (share.kind == ShareKind::File
                    && share.is_directory
                    && share.allow_folder_browse)
            {
                if let Some(raw_sub) = query
                    .subpath
                    .as_deref()
                    .map(str::trim)
                    .map(|s| s.trim_matches('/'))
                    .filter(|s| !s.is_empty())
                {
                    let Ok(parsed_sub) =
                        crate::domain::value_objects::RelativeFilePath::parse(raw_sub)
                    else {
                        return ApiError(DomainError::ForbiddenPath).into_response();
                    };
                    let check_res = if share.kind == ShareKind::Collection {
                        share
                            .collection_items
                            .iter()
                            .find(|item| {
                                item.is_directory
                                    && parsed_sub.is_same_or_descendant_of(&item.relative_path)
                            })
                            .ok_or(DomainError::ForbiddenPath)
                            .and_then(|owner| {
                                state
                                    .path_guard
                                    .resolve_within_base(&owner.relative_path, &parsed_sub)
                            })
                    } else {
                        crate::domain::value_objects::RelativeFilePath::parse(&format!(
                            "{}/{}",
                            share.relative_path.as_str(),
                            parsed_sub.as_str()
                        ))
                        .and_then(|target| {
                            state
                                .path_guard
                                .resolve_within_base(&share.relative_path, &target)
                        })
                    };
                    if check_res.is_err() {
                        return ApiError(DomainError::ForbiddenPath).into_response();
                    }
                }

                let (breadcrumbs, entries) = match state
                    .shares
                    .list_public_entries(&share, query.subpath.as_deref())
                    .await
                {
                    Ok((bc, items, _)) => (bc, items),
                    Err(DomainError::ForbiddenPath | DomainError::Forbidden) => {
                        return ApiError(DomainError::ForbiddenPath).into_response();
                    }
                    Err(err) => return ApiError(err).into_response(),
                };
                let is_collection = share.kind == ShareKind::Collection;
                let item_count = entries.len();
                let kind_label = if is_collection {
                    "Collection"
                } else {
                    "Dossier"
                };
                let bc_views = breadcrumbs
                    .into_iter()
                    .map(|b: PublicBreadcrumb| BreadcrumbView {
                        label: b.label,
                        encoded_subpath: urlencoding::encode(&b.subpath).into_owned(),
                    })
                    .collect();
                let entry_views = entries
                    .into_iter()
                    .map(|e: PublicEntryItem| BrowseEntryView {
                        name: e.name,
                        encoded_path: urlencoding::encode(&e.item_path).into_owned(),
                        is_directory: e.is_directory,
                        size_label: e.size_label,
                        preview_kind: preview_kind_str(e.preview_kind),
                        has_thumbnail: e.has_thumbnail,
                    })
                    .collect();
                let tpl = SharePageTemplate {
                    title: format!("{} — Passerelle", share.target_name),
                    og_title: share.target_name.clone(),
                    og_description: format!("{kind_label} · {size_label}"),
                    og_url,
                    public_path_prefix: prefix,
                    state: PublicViewState::ReadyBrowse {
                        slug: share.slug.as_str().to_string(),
                        target_name: share.target_name,
                        is_collection,
                        size_label,
                        expires_label,
                        breadcrumbs: bc_views,
                        entries: entry_views,
                        item_count,
                    },
                };
                render_html(StatusCode::OK, tpl)
            } else {
                let kind = match share.kind {
                    ShareKind::File => {
                        if share.is_directory {
                            "Archive ZIP"
                        } else {
                            "Fichier"
                        }
                    }
                    ShareKind::UploadedFile => "Fichier téléversé",
                    ShareKind::Text => "Note textuelle",
                    ShareKind::Collection => "Collection",
                };
                let preview_kind = if share.is_directory {
                    "none".to_string()
                } else {
                    preview_kind_str(PublicPreviewKind::from_mime_and_name(
                        share.mime_type.as_deref(),
                        &share.target_name,
                    ))
                };
                let inline_url = format!("{prefix}/d/{}/item?inline=true", share.slug.as_str());
                let tpl = SharePageTemplate {
                    title: format!("{} — Passerelle", share.target_name),
                    og_title: share.target_name.clone(),
                    og_description: format!("{kind} · {size_label}"),
                    og_url,
                    public_path_prefix: prefix,
                    state: PublicViewState::Ready {
                        slug: share.slug.as_str().to_string(),
                        target_name: share.target_name,
                        is_directory: share.is_directory,
                        size_label,
                        expires_label,
                        preview_kind,
                        inline_url,
                    },
                };
                render_html(StatusCode::OK, tpl)
            }
        }
        Err(DomainError::ShareExpired) => render_gone(
            "Lien expiré",
            "Ce lien de partage a dépassé sa date de validité.",
            og_url,
            prefix,
        ),
        Err(DomainError::ShareRevoked) => render_gone(
            "Lien révoqué",
            "Ce lien de partage a été désactivé par son propriétaire.",
            og_url,
            prefix,
        ),
        Err(DomainError::QuotaExceeded) => render_gone(
            "Quota atteint",
            "Le nombre maximal de téléchargements autorisés pour ce lien a été atteint.",
            og_url,
            prefix,
        ),
        Err(DomainError::NotFound)
        | Err(DomainError::InvalidSlug)
        | Err(DomainError::ReservedSlug) => {
            let tpl = SharePageTemplate {
                title: "Partage introuvable — Passerelle".to_string(),
                og_title: "Partage introuvable".to_string(),
                og_description: "Ce lien de partage n'existe pas.".to_string(),
                og_url,
                public_path_prefix: prefix,
                state: PublicViewState::Gone {
                    heading: "Lien introuvable".to_string(),
                    message: "Aucun fichier ou dossier ne correspond à cette adresse.".to_string(),
                },
            };
            render_html(StatusCode::NOT_FOUND, tpl)
        }
        Err(err) => ApiError(err).into_response(),
    }
}

#[derive(Debug, Deserialize)]
pub struct UnlockForm {
    pub password: String,
}

pub async fn unlock_public_share(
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

    let prefix = &state.public_path_prefix;
    match state.shares.unlock_share(&slug, &form.password).await {
        Ok(signed_cookie) => {
            let cookie_name = format!("{UNLOCK_COOKIE_PREFIX}{slug}");
            let cookie_path = if prefix.is_empty() {
                "/".to_string()
            } else {
                format!("{prefix}/")
            };
            let set_cookie = format!(
                "{cookie_name}={signed_cookie}; Path={cookie_path}; Max-Age=3600; HttpOnly; SameSite=Lax{}",
                crate::infrastructure::http::state::secure_cookie_suffix(&state.public_base_url)
            );
            let mut resp = Redirect::to(&format!("{prefix}/{slug}")).into_response();
            if let Ok(val) = HeaderValue::from_str(&set_cookie) {
                resp.headers_mut().insert(header::SET_COOKIE, val);
            }
            resp
        }
        Err(DomainError::InvalidPassword) => {
            Redirect::to(&format!("{prefix}/{slug}?error=1")).into_response()
        }
        Err(DomainError::ShareExpired) => render_gone(
            "Lien expiré",
            "Ce lien de partage a dépassé sa date de validité.",
            format!("{}/{}", state.public_base_url, slug),
            prefix.clone(),
        ),
        Err(DomainError::ShareRevoked) => render_gone(
            "Lien révoqué",
            "Ce lien de partage a été désactivé par son propriétaire.",
            format!("{}/{}", state.public_base_url, slug),
            prefix.clone(),
        ),
        Err(DomainError::QuotaExceeded) => render_gone(
            "Quota atteint",
            "Le nombre maximal de téléchargements autorisés pour ce lien a été atteint.",
            format!("{}/{}", state.public_base_url, slug),
            prefix.clone(),
        ),
        Err(err) => ApiError(err).into_response(),
    }
}

pub async fn reveal_public_share(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    headers: HeaderMap,
    req: Request,
) -> Result<Json<RevealTextResponse>, ApiError> {
    let ip = extract_client_ip(&headers, req.extensions());
    let cookie_val = extract_unlock_cookie(&headers, &slug);
    let provided_password = extract_basic_auth_password(req.headers());

    let share = state
        .shares
        .reveal_text_share(&slug, cookie_val.as_deref(), provided_password.as_deref())
        .await?;

    state.audit.record_async(AuditRecordInput {
        event_type: "share.revealed".to_string(),
        actor_user_id: None,
        actor_username: None,
        target_type: Some("share".to_string()),
        target_id: Some(share.id.to_string()),
        summary: format!("Revealed text share '{}'", share.slug.as_str()),
        client_ip: ip,
        metadata: Some(json!({ "slug": share.slug.as_str() })),
    });

    Ok(Json(RevealTextResponse {
        content: share.text_content.unwrap_or_default(),
        is_markdown: share.is_markdown,
        is_encrypted: share.is_encrypted,
        encryption_mode: share.encryption_mode,
        encryption_iv: share.encryption_iv,
        encryption_salt: share.encryption_salt,
    }))
}

pub async fn download_public_share(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    req: Request,
) -> Result<Response, ApiError> {
    let ip = extract_client_ip(req.headers(), req.extensions());
    let cookie_val = extract_unlock_cookie(req.headers(), &slug);
    let provided_password = extract_basic_auth_password(req.headers());

    let is_range_continuation = is_nonzero_range_header(req.headers());

    let share = state
        .shares
        .prepare_public_download(
            &slug,
            cookie_val.as_deref(),
            provided_password.as_deref(),
            is_range_continuation,
        )
        .await?;

    if !is_range_continuation {
        state.audit.record_async(AuditRecordInput {
            event_type: "share.downloaded".to_string(),
            actor_user_id: None,
            actor_username: None,
            target_type: Some("share".to_string()),
            target_id: Some(share.id.to_string()),
            summary: format!("Downloaded share '{}'", share.slug.as_str()),
            client_ip: ip,
            metadata: Some(json!({
                "slug": share.slug.as_str(),
                "targetName": share.target_name,
            })),
        });
    }

    match share.kind {
        ShareKind::File => {
            let abs_path = state.path_guard.resolve(&share.relative_path)?;
            if share.is_directory {
                let zip_entries =
                    collect_zip_entries(&state.path_guard, &abs_path, &share.target_name).await?;
                let stream = stream_directory_zip(zip_entries);
                let zip_name = format!("{}.zip", share.target_name);
                let disp = format!(
                    "attachment; filename=\"{}\"; filename*=UTF-8''{}",
                    sanitize_filename(&zip_name),
                    urlencoding::encode(&zip_name)
                );
                let mut resp = Response::new(Body::from_stream(stream));
                *resp.status_mut() = StatusCode::OK;
                resp.headers_mut().insert(
                    header::CONTENT_TYPE,
                    HeaderValue::from_static("application/zip"),
                );
                if let Ok(val) = HeaderValue::from_str(&disp) {
                    resp.headers_mut().insert(header::CONTENT_DISPOSITION, val);
                }
                resp.headers_mut()
                    .insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
                Ok(resp)
            } else {
                let mut response = ServeFile::new(abs_path).oneshot(req).await.map_err(|e| {
                    ApiError(DomainError::Internal(format!("ServeFile error: {e}")))
                })?;

                let disp = format!(
                    "attachment; filename=\"{}\"; filename*=UTF-8''{}",
                    sanitize_filename(&share.target_name),
                    urlencoding::encode(&share.target_name)
                );
                if let Ok(val) = HeaderValue::from_str(&disp) {
                    response
                        .headers_mut()
                        .insert(header::CONTENT_DISPOSITION, val);
                }
                Ok(response.map(Body::new))
            }
        }
        ShareKind::UploadedFile => {
            let abs_path = state
                .upload_storage
                .resolve_path(share.id, &share.target_name)
                .await?;
            let mut response = ServeFile::new(abs_path)
                .oneshot(req)
                .await
                .map_err(|e| ApiError(DomainError::Internal(format!("ServeFile error: {e}"))))?;

            let disp = format!(
                "attachment; filename=\"{}\"; filename*=UTF-8''{}",
                sanitize_filename(&share.target_name),
                urlencoding::encode(&share.target_name)
            );
            if let Ok(val) = HeaderValue::from_str(&disp) {
                response
                    .headers_mut()
                    .insert(header::CONTENT_DISPOSITION, val);
            }
            Ok(response.map(Body::new))
        }
        ShareKind::Text => {
            let content = share.text_content.unwrap_or_default();
            let filename = format!("{}.txt", share.target_name);
            let disp = format!(
                "attachment; filename=\"{}\"; filename*=UTF-8''{}",
                sanitize_filename(&filename),
                urlencoding::encode(&filename)
            );
            let mut resp = Response::new(Body::from(content));
            *resp.status_mut() = StatusCode::OK;
            let ctype = share
                .mime_type
                .as_deref()
                .unwrap_or("text/plain; charset=utf-8");
            if let Ok(val) = HeaderValue::from_str(ctype) {
                resp.headers_mut().insert(header::CONTENT_TYPE, val);
            }
            if let Ok(val) = HeaderValue::from_str(&disp) {
                resp.headers_mut().insert(header::CONTENT_DISPOSITION, val);
            }
            resp.headers_mut()
                .insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
            Ok(resp)
        }
        ShareKind::Collection => {
            let items = share
                .collection_items
                .into_iter()
                .map(|c| (c.relative_path, c.display_name, c.is_directory))
                .collect();
            let zip_entries = collect_collection_zip_entries(&state.path_guard, items).await?;
            let stream = stream_directory_zip(zip_entries);
            let zip_name = format!("{}.zip", share.target_name);
            let disp = format!(
                "attachment; filename=\"{}\"; filename*=UTF-8''{}",
                sanitize_filename(&zip_name),
                urlencoding::encode(&zip_name)
            );
            let mut resp = Response::new(Body::from_stream(stream));
            *resp.status_mut() = StatusCode::OK;
            resp.headers_mut().insert(
                header::CONTENT_TYPE,
                HeaderValue::from_static("application/zip"),
            );
            if let Ok(val) = HeaderValue::from_str(&disp) {
                resp.headers_mut().insert(header::CONTENT_DISPOSITION, val);
            }
            resp.headers_mut()
                .insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
            Ok(resp)
        }
    }
}

pub async fn download_public_share_item(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    Query(query): Query<PublicItemQuery>,
    req: Request,
) -> Result<Response, ApiError> {
    let ip = extract_client_ip(req.headers(), req.extensions());
    let cookie_val = extract_unlock_cookie(req.headers(), &slug);
    let provided_password = extract_basic_auth_password(req.headers());
    let is_range_continuation = is_nonzero_range_header(req.headers());

    let (share, resolved) = state
        .shares
        .resolve_public_item_checked(
            &slug,
            cookie_val.as_deref(),
            provided_password.as_deref(),
            &query.path,
        )
        .await?;

    let abs_path = if share.kind == ShareKind::UploadedFile {
        state
            .upload_storage
            .resolve_path(share.id, &share.target_name)
            .await?
    } else {
        // Double-boundary canonical verification: root + share base directory/item.
        state
            .path_guard
            .resolve_within_base(&resolved.base_path, &resolved.target_path)?
    };

    if !query.inline && !is_range_continuation_exempt(&share, is_range_continuation) {
        state.shares.commit_public_download(share.id).await?;
        state.audit.record_async(AuditRecordInput {
            event_type: "share.downloaded".to_string(),
            actor_user_id: None,
            actor_username: None,
            target_type: Some("share".to_string()),
            target_id: Some(share.id.to_string()),
            summary: format!(
                "Downloaded item '{}' from share '{}'",
                resolved.filename,
                share.slug.as_str()
            ),
            client_ip: ip,
            metadata: Some(json!({
                "slug": share.slug.as_str(),
                "item": resolved.filename,
            })),
        });
    }

    let mut response = ServeFile::new(abs_path)
        .oneshot(req)
        .await
        .map_err(|e| ApiError(DomainError::Internal(format!("ServeFile error: {e}"))))?;

    let disp_kind = if query.inline { "inline" } else { "attachment" };
    let disp = format!(
        "{disp_kind}; filename=\"{}\"; filename*=UTF-8''{}",
        sanitize_filename(&resolved.filename),
        urlencoding::encode(&resolved.filename)
    );
    if let Ok(val) = HeaderValue::from_str(&disp) {
        response
            .headers_mut()
            .insert(header::CONTENT_DISPOSITION, val);
    }
    if let Some(mime) = resolved.mime_type.as_deref()
        && let Ok(val) = HeaderValue::from_str(mime)
    {
        response.headers_mut().insert(header::CONTENT_TYPE, val);
    }
    Ok(response.map(Body::new))
}

pub async fn get_public_share_thumbnail(
    State(state): State<AppState>,
    Path(slug): Path<String>,
    Query(query): Query<PublicThumbQuery>,
    headers: HeaderMap,
) -> Result<Response, ApiError> {
    let cookie_val = extract_unlock_cookie(&headers, &slug);
    let provided_password = extract_basic_auth_password(&headers);

    let resolved = state
        .shares
        .resolve_public_thumbnail(
            &slug,
            cookie_val.as_deref(),
            provided_password.as_deref(),
            &query.path,
        )
        .await?;

    // Double-boundary canonical verification before thumbnail generation.
    state
        .path_guard
        .resolve_within_base(&resolved.base_path, &resolved.target_path)?;

    let payload = state
        .thumbnailer
        .get_or_generate_webp(&resolved.target_path)
        .await?;

    if let Some(if_none_match) = headers
        .get(header::IF_NONE_MATCH)
        .and_then(|v| v.to_str().ok())
        && if_none_match.trim() == payload.etag
    {
        return Ok((
            StatusCode::NOT_MODIFIED,
            [
                (header::CACHE_CONTROL, "private, max-age=3600"),
                (header::ETAG, payload.etag.as_str()),
            ],
        )
            .into_response());
    }

    let mut resp = Response::new(Body::from(payload.bytes));
    *resp.status_mut() = StatusCode::OK;
    resp.headers_mut()
        .insert(header::CONTENT_TYPE, HeaderValue::from_static("image/webp"));
    resp.headers_mut().insert(
        header::CACHE_CONTROL,
        HeaderValue::from_static("private, max-age=3600"),
    );
    if let Ok(etag_val) = HeaderValue::from_str(&payload.etag) {
        resp.headers_mut().insert(header::ETAG, etag_val);
    }
    Ok(resp)
}

fn render_gone(
    heading: &str,
    message: &str,
    og_url: String,
    public_path_prefix: String,
) -> Response {
    let tpl = SharePageTemplate {
        title: format!("{heading} — Passerelle"),
        og_title: heading.to_string(),
        og_description: message.to_string(),
        og_url,
        public_path_prefix,
        state: PublicViewState::Gone {
            heading: heading.to_string(),
            message: message.to_string(),
        },
    };
    render_html(StatusCode::GONE, tpl)
}

fn render_html(status: StatusCode, tpl: SharePageTemplate) -> Response {
    match tpl.render() {
        Ok(html) => (status, Html(html)).into_response(),
        Err(e) => {
            ApiError(DomainError::Internal(format!("Template render error: {e}"))).into_response()
        }
    }
}

fn extract_unlock_cookie(headers: &HeaderMap, slug: &str) -> Option<String> {
    let target_name = format!("{UNLOCK_COOKIE_PREFIX}{slug}");
    let raw_cookies = headers.get(header::COOKIE)?.to_str().ok()?;
    for pair in raw_cookies.split(';') {
        let trimmed = pair.trim();
        if let Some((name, value)) = trimmed.split_once('=') {
            if name.trim() == target_name {
                return Some(value.trim().to_string());
            }
        }
    }
    None
}

fn extract_basic_auth_password(headers: &HeaderMap) -> Option<String> {
    let auth = headers.get(header::AUTHORIZATION)?.to_str().ok()?;
    let encoded = auth.strip_prefix("Basic ")?.trim();
    let decoded_bytes = BASE64.decode(encoded).ok()?;
    let decoded = String::from_utf8(decoded_bytes).ok()?;
    let (_, pass) = decoded.split_once(':')?;
    Some(pass.to_string())
}

/// A range request may only skip quota accounting when the share has no download quota
/// (nothing to bypass) — with `maxDownloads` set, every request counts so the quota
/// cannot be bypassed by always sending a `Range` header.
fn is_range_continuation_exempt(share: &ShareLink, is_range_continuation: bool) -> bool {
    is_range_continuation && share.max_downloads.is_none()
}

fn is_nonzero_range_header(headers: &HeaderMap) -> bool {
    let Some(range) = headers.get(header::RANGE).and_then(|v| v.to_str().ok()) else {
        return false;
    };
    let Some(spec) = range.trim().strip_prefix("bytes=") else {
        return false;
    };
    let first_range = spec.split(',').next().unwrap_or("").trim();
    let Some((start_str, _)) = first_range.split_once('-') else {
        return false;
    };
    if start_str.is_empty() {
        // Suffix range `bytes=-500` can cover the whole file: it is not a resume
        // and must never exempt the request from download quota accounting.
        return false;
    }
    matches!(start_str.parse::<u64>(), Ok(start) if start > 0)
}

fn format_human_size(bytes: u64) -> String {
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

#[cfg(test)]
mod tests;
