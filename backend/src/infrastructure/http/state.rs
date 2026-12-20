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
use axum::http::{Extensions, HeaderMap, header};
use std::net::{IpAddr, SocketAddr};
use std::path::PathBuf;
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
    pub trusted_proxies: Vec<IpAddr>,
    pub upload_spool_dir: PathBuf,
    pub max_upload_size_bytes: u64,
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

/// Reverse-proxy IPs allowed to assert the real client IP via `X-Forwarded-For` / `X-Real-IP`.
/// Inserted into request extensions by the router; empty by default (headers are then ignored).
#[derive(Clone, Debug, Default)]
pub struct TrustedProxies(pub Vec<IpAddr>);

/// Extracts the client IP. `X-Forwarded-For` / `X-Real-IP` are only honored when the direct
/// peer is a configured trusted proxy, otherwise they are trivially spoofable and would allow
/// bypassing IP-based rate limiting. Against a trusted proxy, the rightmost untrusted
/// `X-Forwarded-For` hop wins so a client cannot inject a fake leftmost entry.
pub fn extract_client_ip(headers: &HeaderMap, extensions: &Extensions) -> Option<IpAddr> {
    let peer = extensions
        .get::<axum::extract::ConnectInfo<SocketAddr>>()
        .map(|c| c.0.ip());
    let trusted = extensions
        .get::<TrustedProxies>()
        .map(|t| t.0.as_slice())
        .unwrap_or(&[]);
    let peer_is_trusted = peer.is_some_and(|p| trusted.contains(&p));

    if peer_is_trusted {
        if let Some(xff) = headers.get("x-forwarded-for").and_then(|v| v.to_str().ok()) {
            let hops: Vec<IpAddr> = xff
                .split(',')
                .filter_map(|s| s.trim().parse::<IpAddr>().ok())
                .collect();
            for ip in hops.iter().rev() {
                if !trusted.contains(ip) {
                    return Some(*ip);
                }
            }
            if let Some(first) = hops.first() {
                return Some(*first);
            }
        }
        if let Some(real_ip) = headers.get("x-real-ip").and_then(|v| v.to_str().ok())
            && let Ok(ip) = real_ip.trim().parse::<IpAddr>()
        {
            return Some(ip);
        }
    }

    peer
}

/// Returns the `Secure` cookie attribute suffix when the public base URL is served over HTTPS.
pub fn secure_cookie_suffix(public_base_url: &str) -> &'static str {
    if public_base_url.trim_start().starts_with("https://") {
        "; Secure"
    } else {
        ""
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::extract::ConnectInfo;
    use axum::http::HeaderValue;
    use std::net::Ipv4Addr;

    fn peer(ip: [u8; 4], port: u16) -> ConnectInfo<SocketAddr> {
        ConnectInfo(SocketAddr::new(IpAddr::V4(Ipv4Addr::from(ip)), port))
    }

    fn extensions_with(
        peer_ip: Option<ConnectInfo<SocketAddr>>,
        trusted: Vec<IpAddr>,
    ) -> Extensions {
        let mut ext = Extensions::new();
        if let Some(p) = peer_ip {
            ext.insert(p);
        }
        ext.insert(TrustedProxies(trusted));
        ext
    }

    #[test]
    fn spoofed_forwarded_for_is_ignored_when_peer_is_not_a_trusted_proxy() {
        let mut headers = HeaderMap::new();
        headers.insert("x-forwarded-for", HeaderValue::from_static("1.2.3.4"));
        headers.insert("x-real-ip", HeaderValue::from_static("5.6.7.8"));
        let ext = extensions_with(Some(peer([203, 0, 113, 10], 4242)), vec![]);
        assert_eq!(
            extract_client_ip(&headers, &ext),
            Some(IpAddr::V4(Ipv4Addr::new(203, 0, 113, 10)))
        );
    }

    #[test]
    fn forwarded_for_is_honored_when_peer_is_a_trusted_proxy() {
        let mut headers = HeaderMap::new();
        headers.insert("x-forwarded-for", HeaderValue::from_static("1.2.3.4"));
        let ext = extensions_with(
            Some(peer([127, 0, 0, 1], 8080)),
            vec![IpAddr::V4(Ipv4Addr::LOCALHOST)],
        );
        assert_eq!(
            extract_client_ip(&headers, &ext),
            Some(IpAddr::V4(Ipv4Addr::new(1, 2, 3, 4)))
        );
    }

    #[test]
    fn rightmost_untrusted_forwarded_for_hop_wins_over_spoofed_leftmost() {
        let mut headers = HeaderMap::new();
        // Client spoofs the leftmost entry; the trusted proxy appends the real client IP.
        headers.insert(
            "x-forwarded-for",
            HeaderValue::from_static("9.9.9.9, 1.2.3.4"),
        );
        let ext = extensions_with(
            Some(peer([127, 0, 0, 1], 8080)),
            vec![IpAddr::V4(Ipv4Addr::LOCALHOST)],
        );
        assert_eq!(
            extract_client_ip(&headers, &ext),
            Some(IpAddr::V4(Ipv4Addr::new(1, 2, 3, 4)))
        );
    }

    #[test]
    fn trusted_proxy_hops_are_skipped_in_forwarded_chain() {
        let mut headers = HeaderMap::new();
        headers.insert(
            "x-forwarded-for",
            HeaderValue::from_static("1.2.3.4, 127.0.0.1"),
        );
        let ext = extensions_with(
            Some(peer([127, 0, 0, 1], 8080)),
            vec![IpAddr::V4(Ipv4Addr::LOCALHOST)],
        );
        assert_eq!(
            extract_client_ip(&headers, &ext),
            Some(IpAddr::V4(Ipv4Addr::new(1, 2, 3, 4)))
        );
    }

    #[test]
    fn x_real_ip_is_used_when_trusted_proxy_sends_no_forwarded_for() {
        let mut headers = HeaderMap::new();
        headers.insert("x-real-ip", HeaderValue::from_static("5.6.7.8"));
        let ext = extensions_with(
            Some(peer([127, 0, 0, 1], 8080)),
            vec![IpAddr::V4(Ipv4Addr::LOCALHOST)],
        );
        assert_eq!(
            extract_client_ip(&headers, &ext),
            Some(IpAddr::V4(Ipv4Addr::new(5, 6, 7, 8)))
        );
    }

    #[test]
    fn trusted_proxy_without_headers_falls_back_to_peer_ip() {
        let headers = HeaderMap::new();
        let ext = extensions_with(
            Some(peer([127, 0, 0, 1], 8080)),
            vec![IpAddr::V4(Ipv4Addr::LOCALHOST)],
        );
        assert_eq!(
            extract_client_ip(&headers, &ext),
            Some(IpAddr::V4(Ipv4Addr::LOCALHOST))
        );
    }

    #[test]
    fn no_peer_and_no_trusted_proxy_yields_no_ip() {
        let mut headers = HeaderMap::new();
        headers.insert("x-forwarded-for", HeaderValue::from_static("1.2.3.4"));
        let ext = extensions_with(None, vec![]);
        assert_eq!(extract_client_ip(&headers, &ext), None);
    }

    #[test]
    fn secure_cookie_suffix_follows_public_base_url_scheme() {
        assert_eq!(secure_cookie_suffix("https://s.domaine.fr"), "; Secure");
        assert_eq!(
            secure_cookie_suffix("https://s.domaine.fr/passerelle-api"),
            "; Secure"
        );
        assert_eq!(secure_cookie_suffix("http://localhost:8080"), "");
        assert_eq!(secure_cookie_suffix(""), "");
    }
}
