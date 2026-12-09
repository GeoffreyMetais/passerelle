//! Passerelle Backend — Pure Clean Architecture (Domain ← Application ← Infrastructure).

pub mod application;
pub mod domain;
pub mod infrastructure;

use crate::application::auth_use_cases::{ACCESS_TOKEN_TTL_SECONDS, AuthUseCases};
use crate::application::file_use_cases::FileUseCases;
use crate::application::root_use_cases::RootUseCases;
use crate::application::share_use_cases::ShareUseCases;
use crate::domain::errors::DomainError;
use crate::domain::ports::{PasswordHasher, RootFolderRepository, RootRegistryPort};
use crate::infrastructure::config::{Config, extract_url_path_prefix};
use crate::infrastructure::fs::{LocalFileSystem, LocalUploadStorage, PathGuard, WebpThumbnailer};
use crate::infrastructure::http::build_router;
use crate::infrastructure::http::rate_limit::RateLimiter;
use crate::infrastructure::http::state::AppState;
use crate::infrastructure::persistence::{
    SqliteRootFolderRepository, SqliteSessionRepository, SqliteShareRepository, init_sqlite_pool,
};
use crate::infrastructure::security::{Argon2Hasher, JwtTokenService};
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

    let local_fs = Arc::new(LocalFileSystem::new(path_guard.clone()));
    local_fs
        .search_index()
        .spawn_background_refresher(Duration::from_secs(config.search_index_refresh_secs));
    let thumbnailer = Arc::new(WebpThumbnailer::new(path_guard.clone(), &config.state_dir).await?);

    let share_repo = Arc::new(SqliteShareRepository::new(pool.clone()));
    let session_repo = Arc::new(SqliteSessionRepository::new(pool));
    let hasher = Arc::new(Argon2Hasher);
    let token_service = Arc::new(JwtTokenService::new(
        config.jwt_secret.as_bytes().to_vec(),
        ACCESS_TOKEN_TTL_SECONDS,
    ));

    let admin_password_hash = hasher.hash_password(&config.admin_password)?;

    let auth = AuthUseCases::new(
        config.admin_username.clone(),
        admin_password_hash,
        config.public_base_url.clone(),
        session_repo,
        hasher.clone(),
        token_service.clone(),
    );
    let files = FileUseCases::new(
        local_fs.clone(),
        local_fs.clone(),
        share_repo.clone(),
        thumbnailer,
    );
    let upload_storage = Arc::new(LocalUploadStorage::new(config.state_dir.clone()));
    let shares = ShareUseCases::new(
        share_repo,
        local_fs,
        upload_storage.clone(),
        hasher,
        token_service,
        config.public_base_url.clone(),
        config.max_zip_size_bytes,
        config.max_upload_size_bytes,
        config.max_text_size_bytes,
    );
    let roots = RootUseCases::new(root_repo, Arc::new(path_guard.clone()));

    let public_path_prefix = extract_url_path_prefix(&config.public_base_url);

    let state = AppState {
        auth,
        files,
        shares,
        roots,
        path_guard,
        upload_storage,
        public_base_url: config.public_base_url.clone(),
        public_path_prefix,
        login_limiter: Arc::new(RateLimiter::new(login_max_requests, rate_window)),
        unlock_limiter: Arc::new(RateLimiter::new(unlock_max_requests, rate_window)),
    };

    Ok(build_router(
        state,
        &config.allowed_origins,
        &config.base_path,
    ))
}
