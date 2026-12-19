use crate::application::api_token_use_cases::ApiTokenUseCases;
use crate::application::audit_use_cases::AuditUseCases;
use crate::application::auth_use_cases::{AuthUseCases, AuthenticatedActor};
use crate::application::file_request_use_cases::FileRequestUseCases;
use crate::application::file_use_cases::FileUseCases;
use crate::application::root_use_cases::RootUseCases;
use crate::application::share_use_cases::ShareUseCases;
use crate::application::storage_use_cases::StorageUseCases;
use crate::application::two_factor_use_cases::TwoFactorUseCases;
use crate::application::user_use_cases::UserUseCases;
use crate::application::webhook_use_cases::WebhookUseCases;
use crate::domain::errors::DomainError;
use crate::domain::ports::{ThumbnailPort, UploadStoragePort};
use crate::infrastructure::fs::PathGuard;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::rate_limit::RateLimiter;
use axum::extract::FromRequestParts;
use axum::http::request::Parts;
use axum::http::{HeaderMap, header};
use std::net::{IpAddr, SocketAddr};
use std::sync::Arc;

#[derive(Clone)]
pub struct AppState {
    pub auth: AuthUseCases,
    pub api_tokens: ApiTokenUseCases,
    pub two_factor: TwoFactorUseCases,
    pub users: UserUseCases,
    pub files: FileUseCases,
    pub shares: ShareUseCases,
    pub requests: FileRequestUseCases,
    pub roots: RootUseCases,
    pub audit: AuditUseCases,
    pub webhooks: WebhookUseCases,
    pub storage: StorageUseCases,
    pub path_guard: PathGuard,
    pub upload_storage: Arc<dyn UploadStoragePort>,
    pub thumbnailer: Arc<dyn ThumbnailPort>,
    pub public_base_url: String,
    pub public_path_prefix: String,
    pub login_limiter: Arc<RateLimiter>,
    pub unlock_limiter: Arc<RateLimiter>,
    pub request_upload_limiter: Arc<RateLimiter>,
}

/// Bearer JWT or Personal Access Token authentication extractor for `/api/v1/*` routes.
#[derive(Debug, Clone)]
pub struct AuthUser(pub AuthenticatedActor);

impl FromRequestParts<AppState> for AuthUser {
    type Rejection = ApiError;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        let auth_header = parts
            .headers
            .get(header::AUTHORIZATION)
            .and_then(|v| v.to_str().ok())
            .ok_or(ApiError(DomainError::Unauthorized))?;

        let token = auth_header
            .strip_prefix("Bearer ")
            .map(str::trim)
            .filter(|t| !t.is_empty())
            .ok_or(ApiError(DomainError::Unauthorized))?;

        let actor = state
            .auth
            .authenticate_token(token)
            .await
            .map_err(ApiError)?;

        Ok(Self(actor))
    }
}

/// Interactive session JWT authentication extractor restricting access to active administrators only (blocks PATs).
#[derive(Debug, Clone)]
pub struct AdminOnly(pub AuthenticatedActor);

impl FromRequestParts<AppState> for AdminOnly {
    type Rejection = ApiError;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        let AuthUser(actor) = AuthUser::from_request_parts(parts, state).await?;
        actor.require_session()?;
        if !actor.role.is_admin() {
            return Err(ApiError(DomainError::Forbidden));
        }
        Ok(Self(actor))
    }
}

/// Extracts the client IP from `X-Forwarded-For` / `X-Real-IP` or `Extensions` (`ConnectInfo<SocketAddr>`, absent in `oneshot` tests).
pub fn extract_client_ip(
    headers: &HeaderMap,
    extensions: &axum::http::Extensions,
) -> Option<IpAddr> {
    if let Some(xff) = headers.get("x-forwarded-for").and_then(|v| v.to_str().ok()) {
        if let Some(first) = xff.split(',').next().map(str::trim) {
            if let Ok(ip) = first.parse::<IpAddr>() {
                return Some(ip);
            }
        }
    }
    if let Some(real_ip) = headers.get("x-real-ip").and_then(|v| v.to_str().ok()) {
        if let Ok(ip) = real_ip.trim().parse::<IpAddr>() {
            return Some(ip);
        }
    }
    extensions
        .get::<axum::extract::ConnectInfo<SocketAddr>>()
        .map(|c| c.0.ip())
}
