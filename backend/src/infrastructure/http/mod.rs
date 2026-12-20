pub mod body_drain;
pub mod error;
pub mod handlers_admin;
pub mod handlers_auth;
pub mod handlers_files;
pub mod handlers_public;
pub mod handlers_requests;
pub mod handlers_roots;
pub mod handlers_shares;
pub mod handlers_tokens;
pub mod handlers_two_factor;
pub mod handlers_users;
pub mod rate_limit;
pub mod state;

use crate::infrastructure::http::state::{AppState, TrustedProxies};
use axum::Router;
use axum::http::{HeaderName, HeaderValue, Method, header};
use axum::routing::{delete, get, patch, post};
use tower_http::cors::{AllowOrigin, CorsLayer};
use tower_http::trace::TraceLayer;

pub fn build_router(state: AppState, allowed_origins: &[String], base_path: &str) -> Router {
    let cors = build_cors_layer(allowed_origins);
    let trusted_proxies = TrustedProxies(state.trusted_proxies.clone());

    let app_routes = Router::new()
        .route("/health", get(handlers_auth::health))
        .route("/api/v1/auth/status", get(handlers_auth::status))
        .route("/api/v1/auth/setup", post(handlers_auth::setup))
        .route("/api/v1/auth/login", post(handlers_auth::login))
        .route("/api/v1/auth/refresh", post(handlers_auth::refresh))
        .route("/api/v1/auth/logout", delete(handlers_auth::logout))
        .route("/api/v1/auth/me", get(handlers_auth::me))
        .route(
            "/api/v1/auth/password",
            post(handlers_auth::change_password),
        )
        .route(
            "/api/v1/auth/sessions",
            get(handlers_auth::list_sessions).delete(handlers_auth::revoke_other_sessions),
        )
        .route(
            "/api/v1/auth/sessions/{id}",
            delete(handlers_auth::revoke_session),
        )
        .route(
            "/api/v1/auth/tokens",
            get(handlers_tokens::list_tokens).post(handlers_tokens::create_token),
        )
        .route(
            "/api/v1/auth/tokens/{id}",
            delete(handlers_tokens::delete_token),
        )
        // Two-factor login verification & onboarding
        .route(
            "/api/v1/auth/2fa/verify",
            post(handlers_two_factor::verify_login_code),
        )
        .route(
            "/api/v1/auth/2fa/webauthn/authenticate/start",
            post(handlers_two_factor::start_login_webauthn),
        )
        .route(
            "/api/v1/auth/2fa/webauthn/authenticate/finish",
            post(handlers_two_factor::finish_login_webauthn),
        )
        .route(
            "/api/v1/auth/2fa/onboarding/totp/setup",
            post(handlers_two_factor::onboarding_setup_totp),
        )
        .route(
            "/api/v1/auth/2fa/onboarding/totp/confirm",
            post(handlers_two_factor::onboarding_confirm_totp),
        )
        .route(
            "/api/v1/auth/2fa/onboarding/webauthn/register/start",
            post(handlers_two_factor::onboarding_start_webauthn),
        )
        .route(
            "/api/v1/auth/2fa/onboarding/webauthn/register/finish",
            post(handlers_two_factor::onboarding_finish_webauthn),
        )
        // Authenticated user 2FA management
        .route(
            "/api/v1/auth/2fa/status",
            get(handlers_two_factor::get_status),
        )
        .route(
            "/api/v1/auth/2fa/totp/setup",
            post(handlers_two_factor::setup_totp),
        )
        .route(
            "/api/v1/auth/2fa/totp/confirm",
            post(handlers_two_factor::confirm_totp),
        )
        .route(
            "/api/v1/auth/2fa/totp/disable",
            post(handlers_two_factor::disable_totp),
        )
        .route(
            "/api/v1/auth/2fa/recovery-codes/regenerate",
            post(handlers_two_factor::regenerate_recovery_codes),
        )
        .route(
            "/api/v1/auth/2fa/webauthn/register/start",
            post(handlers_two_factor::start_webauthn_registration),
        )
        .route(
            "/api/v1/auth/2fa/webauthn/register/finish",
            post(handlers_two_factor::finish_webauthn_registration),
        )
        .route(
            "/api/v1/auth/2fa/webauthn/{id}",
            delete(handlers_two_factor::delete_security_key),
        )
        // Admin security policy
        .route(
            "/api/v1/security/policy",
            get(handlers_two_factor::get_security_policy)
                .patch(handlers_two_factor::update_security_policy),
        )
        // Admin operations: audit log, webhooks & storage maintenance
        .route("/api/v1/admin/audit", get(handlers_admin::get_audit_log))
        .route(
            "/api/v1/admin/webhooks",
            get(handlers_admin::list_webhooks).post(handlers_admin::create_webhook),
        )
        .route(
            "/api/v1/admin/webhooks/{id}",
            patch(handlers_admin::update_webhook).delete(handlers_admin::delete_webhook),
        )
        .route(
            "/api/v1/admin/webhooks/{id}/test",
            post(handlers_admin::test_webhook),
        )
        .route(
            "/api/v1/admin/storage",
            get(handlers_admin::get_storage_stats),
        )
        .route(
            "/api/v1/admin/storage/cleanup",
            post(handlers_admin::cleanup_storage),
        )
        .route(
            "/api/v1/invites/{token}",
            get(handlers_users::preview_invite),
        )
        .route(
            "/api/v1/invites/{token}/accept",
            post(handlers_users::accept_invite),
        )
        .route(
            "/api/v1/users",
            get(handlers_users::list_users).post(handlers_users::create_user),
        )
        .route(
            "/api/v1/users/invites",
            get(handlers_users::list_invites).post(handlers_users::create_invite),
        )
        .route(
            "/api/v1/users/invites/{id}",
            delete(handlers_users::delete_invite),
        )
        .route(
            "/api/v1/users/{id}",
            patch(handlers_users::update_user).delete(handlers_users::delete_user),
        )
        .route(
            "/api/v1/users/{id}/reset-password",
            post(handlers_users::reset_user_password),
        )
        .route(
            "/api/v1/users/{id}/reset-2fa",
            post(handlers_users::reset_user_two_factor),
        )
        .route("/api/v1/files", get(handlers_files::list_files))
        .route("/api/v1/files/search", get(handlers_files::search_files))
        .route(
            "/api/v1/files/thumbnail",
            get(handlers_files::get_thumbnail),
        )
        .route(
            "/api/v1/files/download",
            get(handlers_files::download_admin_file),
        )
        .route(
            "/api/v1/files/download-ticket",
            post(handlers_files::create_download_ticket),
        )
        .route("/api/v1/files/rename", post(handlers_files::rename_file))
        .route(
            "/api/v1/files/delete-preview",
            post(handlers_files::delete_preview),
        )
        .route("/api/v1/files/delete", post(handlers_files::delete_files))
        .route("/api/v1/files/copy", post(handlers_files::copy_files))
        .route("/api/v1/files/move", post(handlers_files::move_files))
        .route(
            "/api/v1/files/mkdir",
            post(handlers_files::create_directory),
        )
        .route(
            "/api/v1/files/upload",
            post(handlers_files::upload_files)
                .layer(axum::extract::DefaultBodyLimit::disable())
                .layer(axum::middleware::from_fn(body_drain::drain_unread_body)),
        )
        .route(
            "/api/v1/files/content",
            get(handlers_files::get_file_content).put(handlers_files::put_file_content),
        )
        .route(
            "/api/v1/roots",
            get(handlers_roots::list_roots).post(handlers_roots::add_root),
        )
        .route(
            "/api/v1/roots/{id}",
            patch(handlers_roots::patch_root).delete(handlers_roots::delete_root),
        )
        .route(
            "/api/v1/shares",
            post(handlers_shares::create_share).get(handlers_shares::list_shares),
        )
        .route(
            "/api/v1/shares/collection",
            post(handlers_shares::create_collection_share),
        )
        .route(
            "/api/v1/shares/text",
            post(handlers_shares::create_text_share),
        )
        .route(
            "/api/v1/shares/upload",
            post(handlers_shares::create_uploaded_file_share)
                .layer(axum::extract::DefaultBodyLimit::disable())
                .layer(axum::middleware::from_fn(body_drain::drain_unread_body)),
        )
        .route(
            "/api/v1/shares/{id}",
            patch(handlers_shares::update_share).delete(handlers_shares::delete_share),
        )
        .route("/api/v1/shares/{id}/qr", get(handlers_shares::get_share_qr))
        .route(
            "/api/v1/requests",
            post(handlers_requests::create_request).get(handlers_requests::list_requests),
        )
        .route(
            "/api/v1/requests/{id}",
            patch(handlers_requests::update_request).delete(handlers_requests::delete_request),
        )
        .route(
            "/api/v1/requests/{id}/qr",
            get(handlers_requests::get_request_qr),
        )
        .route("/r/{slug}", get(handlers_requests::get_public_request))
        .route(
            "/r/{slug}/unlock",
            post(handlers_requests::unlock_public_request),
        )
        .route(
            "/r/{slug}/upload",
            post(handlers_requests::upload_to_public_request)
                .layer(axum::extract::DefaultBodyLimit::disable())
                .layer(axum::middleware::from_fn(body_drain::drain_unread_body)),
        )
        .route("/d/{slug}", get(handlers_public::download_public_share))
        .route(
            "/d/{slug}/item",
            get(handlers_public::download_public_share_item),
        )
        .route(
            "/d/{slug}/thumb",
            get(handlers_public::get_public_share_thumbnail),
        )
        .route("/favicon.ico", get(handlers_public::favicon))
        .route("/assets/icon.png", get(handlers_public::brand_icon))
        .route("/{slug}", get(handlers_public::get_public_share))
        .route("/{slug}/unlock", post(handlers_public::unlock_public_share))
        .route("/{slug}/reveal", post(handlers_public::reveal_public_share))
        .with_state(state);

    let normalized_base = crate::infrastructure::config::normalize_base_path(base_path);
    let root_router = if normalized_base.is_empty() {
        app_routes
    } else {
        Router::new()
            .route("/health", get(handlers_auth::health))
            .route("/favicon.ico", get(handlers_public::favicon))
            .nest(&normalized_base, app_routes)
    };

    root_router
        .layer(axum::Extension(trusted_proxies))
        .layer(cors)
        .layer(TraceLayer::new_for_http())
}

fn build_cors_layer(allowed_origins: &[String]) -> CorsLayer {
    let origins: Vec<HeaderValue> = allowed_origins
        .iter()
        .filter_map(|o| HeaderValue::from_str(o).ok())
        .collect();

    let allow_origin = if origins.is_empty() {
        AllowOrigin::list(Vec::<HeaderValue>::new())
    } else {
        AllowOrigin::list(origins)
    };

    CorsLayer::new()
        .allow_origin(allow_origin)
        .allow_methods([
            Method::GET,
            Method::POST,
            Method::PUT,
            Method::PATCH,
            Method::DELETE,
            Method::OPTIONS,
        ])
        .allow_headers([header::AUTHORIZATION, header::CONTENT_TYPE])
        .expose_headers([
            header::CONTENT_DISPOSITION,
            header::ETAG,
            HeaderName::from_static("content-length"),
        ])
}
