//! Passerelle Backend — Pure Clean Architecture (Domain ← Application ← Infrastructure).

pub mod application;
pub mod domain;
pub mod infrastructure;

use crate::application::api_token_use_cases::ApiTokenUseCases;
use crate::application::audit_use_cases::AuditUseCases;
use crate::application::auth_use_cases::{ACCESS_TOKEN_TTL_SECONDS, AuthUseCases};
use crate::application::file_request_use_cases::FileRequestUseCases;
use crate::application::file_use_cases::FileUseCases;
use crate::application::root_use_cases::RootUseCases;
use crate::application::share_use_cases::ShareUseCases;
use crate::application::storage_use_cases::StorageUseCases;
use crate::application::two_factor_use_cases::TwoFactorUseCases;
use crate::application::user_use_cases::UserUseCases;
use crate::application::webhook_use_cases::WebhookUseCases;
use crate::domain::errors::DomainError;
use crate::domain::ports::{RootFolderRepository, RootRegistryPort};
use crate::infrastructure::config::{Config, SearchIndexMode, extract_url_path_prefix};
use crate::infrastructure::fs::{
    LocalFileSystem, LocalStorageMaintenance, LocalUploadStorage, PathGuard, SearchIndex,
    WebpThumbnailer,
};
use crate::infrastructure::http::build_router;
use crate::infrastructure::http::rate_limit::RateLimiter;
use crate::infrastructure::http::state::AppState;
use crate::infrastructure::notifications::AsyncWebhookDispatcher;
use crate::infrastructure::persistence::{
    SqliteApiTokenRepository, SqliteAuditRepository, SqliteFileRequestRepository,
    SqliteInviteRepository, SqliteRootFolderRepository, SqliteSessionRepository,
    SqliteShareRepository, SqliteTwoFactorRepository, SqliteUserRepository,
    SqliteWebhookRepository, init_sqlite_pool,
};
use crate::infrastructure::security::{Argon2Hasher, JwtTokenService, TwoFactorCryptoAdapter};
use axum::Router;
use std::sync::Arc;
use std::time::Duration;

pub async fn build_app(config: &Config) -> Result<Router, DomainError> {
    build_app_with_limits(config, 15, 10, Duration::from_secs(60)).await
}

pub async fn build_app_with_limits(
    config: &Config,
    login_max_requests: usize,
    unlock_max_requests: usize,
    rate_window: Duration,
) -> Result<Router, DomainError> {
    let pool = init_sqlite_pool(&config.state_dir).await?;
    let static_entries = config
        .data_dirs
        .iter()
        .map(|d| (d.name.clone(), d.path.clone(), d.is_read_only))
        .collect();
    let path_guard = PathGuard::from_static_roots(static_entries)?;

    let root_repo = Arc::new(SqliteRootFolderRepository::new(pool.clone()));
    let stored_dynamic_roots = root_repo.list().await?;
    path_guard.set_dynamic_roots(stored_dynamic_roots)?;

    let search_index = match config.search_index_mode {
        SearchIndexMode::Memory => {
            tracing::info!("Search index mode: memory");
            SearchIndex::new(path_guard.clone())
        }
        SearchIndexMode::Sqlite => {
            tracing::info!("Search index mode: sqlite (FTS5)");
            SearchIndex::new_sqlite(path_guard.clone(), &config.state_dir).await?
        }
    };
    let local_fs = Arc::new(LocalFileSystem::with_search_index(
        path_guard.clone(),
        search_index,
    ));
    local_fs
        .search_index()
        .spawn_background_refresher(Duration::from_secs(config.search_index_refresh_secs));
    let thumbnailer = Arc::new(WebpThumbnailer::new(path_guard.clone(), &config.state_dir).await?);

    let user_repo = Arc::new(SqliteUserRepository::new(pool.clone()));
    let invite_repo = Arc::new(SqliteInviteRepository::new(pool.clone()));
    let share_repo = Arc::new(SqliteShareRepository::new(pool.clone()));
    let session_repo = Arc::new(SqliteSessionRepository::new(pool.clone()));
    let api_token_repo = Arc::new(SqliteApiTokenRepository::new(pool.clone()));
    let request_repo = Arc::new(SqliteFileRequestRepository::new(pool.clone()));
    let two_factor_repo = Arc::new(SqliteTwoFactorRepository::new(pool.clone()));
    let audit_repo = Arc::new(SqliteAuditRepository::new(pool.clone()));
    let webhook_repo = Arc::new(SqliteWebhookRepository::new(pool.clone()));
    let storage_maintenance =
        Arc::new(LocalStorageMaintenance::new(config.state_dir.clone(), pool));
    let hasher = Arc::new(Argon2Hasher);
    let token_service = Arc::new(JwtTokenService::new(
        config.jwt_secret.as_bytes().to_vec(),
        ACCESS_TOKEN_TTL_SECONDS,
    ));
    let two_factor_crypto = Arc::new(TwoFactorCryptoAdapter::new(
        config.jwt_secret.as_bytes(),
        "Passerelle",
        config.public_base_url.clone(),
        config.allowed_origins.clone(),
        config.allow_localhost_webauthn_origins,
    ));
    let root_registry: Arc<dyn RootRegistryPort> = Arc::new(path_guard.clone());

    let auth = AuthUseCases::new(
        config.public_base_url.clone(),
        user_repo.clone(),
        session_repo.clone(),
        api_token_repo.clone(),
        share_repo.clone(),
        two_factor_repo.clone(),
        hasher.clone(),
        token_service.clone(),
    );
    let api_tokens = ApiTokenUseCases::new(api_token_repo, token_service.clone());

    // Optional headless/Docker bootstrap: seed the initial admin when env credentials are provided and DB has 0 users.
    if let Some(ref env_password) = config.admin_password {
        if auth
            .seed_initial_admin_if_empty(&config.admin_username, env_password)
            .await?
        {
            tracing::info!(
                username = %config.admin_username,
                "Seeded initial administrator account from environment variables"
            );
        }
    }

    let two_factor = TwoFactorUseCases::new(
        user_repo.clone(),
        two_factor_repo.clone(),
        hasher.clone(),
        token_service.clone(),
        two_factor_crypto,
        auth.clone(),
    );

    let users = UserUseCases::new(
        user_repo,
        invite_repo,
        session_repo,
        share_repo.clone(),
        two_factor_repo,
        hasher.clone(),
        token_service.clone(),
        auth.clone(),
    );
    let files = FileUseCases::new(
        local_fs.clone(),
        local_fs.clone(),
        share_repo.clone(),
        thumbnailer.clone(),
        root_registry.clone(),
        config.max_upload_size_bytes,
        config.max_text_size_bytes,
    );
    let upload_storage = Arc::new(LocalUploadStorage::new(config.state_dir.clone()));
    let shares = ShareUseCases::new(
        share_repo.clone(),
        local_fs.clone(),
        upload_storage.clone(),
        root_registry.clone(),
        hasher.clone(),
        token_service.clone(),
        config.public_base_url.clone(),
        config.max_zip_size_bytes,
        config.max_upload_size_bytes,
        config.max_text_size_bytes,
    );
    let requests = FileRequestUseCases::new(
        request_repo,
        share_repo,
        local_fs.clone(),
        local_fs,
        root_registry.clone(),
        hasher,
        token_service,
        config.public_base_url.clone(),
        config.max_upload_size_bytes,
    );
    let roots = RootUseCases::new(root_repo, root_registry);
    let webhook_dispatcher = Arc::new(AsyncWebhookDispatcher::new(
        webhook_repo.clone(),
        config.webhook_allow_private_networks,
    )?);
    let audit = AuditUseCases::new(audit_repo, webhook_dispatcher.clone(), config.audit_ip_mode);
    let webhooks = WebhookUseCases::new(webhook_repo, webhook_dispatcher);
    let storage = StorageUseCases::new(storage_maintenance);

    // Daily background maintenance: purge expired audit entries and aged expired upload files.
    let maintenance_audit = audit.clone();
    let maintenance_storage = storage.clone();
    let audit_retention_days = config.audit_retention_days;
    let expired_upload_grace_days = config.expired_upload_grace_days;
    tokio::spawn(async move {
        let first_run = tokio::time::Instant::now() + Duration::from_secs(60);
        let mut interval = tokio::time::interval_at(first_run, Duration::from_secs(86_400));
        loop {
            interval.tick().await;
            if let Err(err) = maintenance_audit
                .purge_older_than_days(audit_retention_days)
                .await
            {
                tracing::warn!(error = %err, "Daily audit retention purge failed");
            }
            if let Err(err) = maintenance_storage
                .purge_expired_uploads_after_grace(expired_upload_grace_days)
                .await
            {
                tracing::warn!(error = %err, "Daily expired upload purge failed");
            }
        }
    });

    let public_path_prefix = extract_url_path_prefix(&config.public_base_url);

    let upload_spool_dir = config.state_dir.join("spool");
    tokio::fs::create_dir_all(&upload_spool_dir)
        .await
        .map_err(|e| DomainError::Internal(format!("Failed to create upload spool dir: {e}")))?;

    let state = AppState {
        auth,
        api_tokens,
        two_factor,
        users,
        files,
        shares,
        requests,
        roots,
        audit,
        webhooks,
        storage,
        path_guard,
        upload_storage,
        thumbnailer,
        public_base_url: config.public_base_url.clone(),
        public_path_prefix,
        login_limiter: Arc::new(RateLimiter::new(login_max_requests, rate_window)),
        unlock_limiter: Arc::new(RateLimiter::new(unlock_max_requests, rate_window)),
        request_upload_limiter: Arc::new(RateLimiter::new(
            unlock_max_requests.max(30),
            rate_window,
        )),
        trusted_proxies: config.trusted_proxies.clone(),
        upload_spool_dir,
        max_upload_size_bytes: config.max_upload_size_bytes,
    };

    Ok(build_router(
        state,
        &config.allowed_origins,
        &config.base_path,
    ))
}
