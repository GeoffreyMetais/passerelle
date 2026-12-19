use crate::application::auth_use_cases::AuthenticatedActor;
use crate::domain::entities::{ApiTokenScope, FileRequest};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    FileMutationPort, FileRequestPatch, FileRequestRepository, FileSystemPort, PasswordHasher,
    RootRegistryPort, ShareRepository, TokenService,
};
use crate::domain::value_objects::{RelativeFilePath, Slug, sanitize_deposit_filename};
use chrono::{DateTime, Duration, Utc};
use qrcode::QrCode;
use qrcode::render::svg;
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use uuid::Uuid;

pub const REQUEST_UNLOCK_COOKIE_TTL_SECONDS: i64 = 3600;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateFileRequestCommand {
    pub destination_path: String,
    pub title: String,
    pub description: Option<String>,
    pub custom_slug: Option<String>,
    pub password: Option<String>,
    pub expires_in_seconds: Option<i64>,
    pub max_files: Option<i64>,
    pub max_file_size_bytes: Option<i64>,
    pub max_total_bytes: Option<i64>,
    pub allowed_extensions: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateFileRequestCommand {
    pub title: Option<String>,
    pub description: Option<String>,
    #[serde(default)]
    pub clear_description: bool,
    pub is_revoked: Option<bool>,
    pub expires_at: Option<DateTime<Utc>>,
    #[serde(default)]
    pub clear_expiration: bool,
    pub max_files: Option<i64>,
    #[serde(default)]
    pub clear_max_files: bool,
    pub max_file_size_bytes: Option<i64>,
    #[serde(default)]
    pub clear_max_file_size_bytes: bool,
    pub max_total_bytes: Option<i64>,
    #[serde(default)]
    pub clear_max_total_bytes: bool,
    pub allowed_extensions: Option<Vec<String>>,
    #[serde(default)]
    pub clear_allowed_extensions: bool,
    pub new_password: Option<String>,
    #[serde(default)]
    pub clear_password: bool,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct FileRequestDto {
    pub id: Uuid,
    pub slug: String,
    pub public_url: String,
    pub title: String,
    pub description: Option<String>,
    pub destination_path: String,
    pub has_password: bool,
    pub expires_at: Option<DateTime<Utc>>,
    pub max_files: Option<u64>,
    pub uploaded_files_count: u64,
    pub max_file_size_bytes: Option<u64>,
    pub max_total_bytes: Option<u64>,
    pub uploaded_total_bytes: u64,
    pub allowed_extensions: Vec<String>,
    pub is_revoked: bool,
    pub is_active: bool,
    pub created_at: DateTime<Utc>,
    pub last_upload_at: Option<DateTime<Utc>>,
    pub created_by_username: Option<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DepositedFileResult {
    pub original_name: String,
    pub stored_name: String,
    pub size_bytes: u64,
}

#[derive(Debug, Clone)]
pub enum PublicRequestStatus {
    Locked(FileRequest),
    Ready(FileRequest),
}

#[derive(Clone)]
pub struct FileRequestUseCases {
    requests: Arc<dyn FileRequestRepository>,
    shares: Arc<dyn ShareRepository>,
    fs: Arc<dyn FileSystemPort>,
    mutations: Arc<dyn FileMutationPort>,
    roots: Arc<dyn RootRegistryPort>,
    hasher: Arc<dyn PasswordHasher>,
    token_service: Arc<dyn TokenService>,
    public_base_url: String,
    server_max_upload_bytes: u64,
}

impl FileRequestUseCases {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        requests: Arc<dyn FileRequestRepository>,
        shares: Arc<dyn ShareRepository>,
        fs: Arc<dyn FileSystemPort>,
        mutations: Arc<dyn FileMutationPort>,
        roots: Arc<dyn RootRegistryPort>,
        hasher: Arc<dyn PasswordHasher>,
        token_service: Arc<dyn TokenService>,
        public_base_url: String,
        server_max_upload_bytes: u64,
    ) -> Self {
        Self {
            requests,
            shares,
            fs,
            mutations,
            roots,
            hasher,
            token_service,
            public_base_url: public_base_url.trim_end_matches('/').to_string(),
            server_max_upload_bytes,
        }
    }

    pub fn to_dto(&self, req: &FileRequest, now: DateTime<Utc>) -> FileRequestDto {
        FileRequestDto {
            id: req.id,
            slug: req.slug.as_str().to_string(),
            public_url: format!("{}/r/{}", self.public_base_url, req.slug.as_str()),
            title: req.title.clone(),
            description: req.description.clone(),
            destination_path: req.destination_path.as_str().to_string(),
            has_password: req.has_password(),
            expires_at: req.expires_at,
            max_files: req.max_files,
            uploaded_files_count: req.uploaded_files_count,
            max_file_size_bytes: req.max_file_size_bytes,
            max_total_bytes: req.max_total_bytes,
            uploaded_total_bytes: req.uploaded_total_bytes,
            allowed_extensions: req.allowed_extensions.clone(),
            is_revoked: req.is_revoked,
            is_active: req.is_active(now),
            created_at: req.created_at,
            last_upload_at: req.last_upload_at,
            created_by_username: req.created_by_username.clone(),
        }
    }

    pub async fn create_request(
        &self,
        actor: &AuthenticatedActor,
        cmd: CreateFileRequestCommand,
    ) -> Result<FileRequestDto, DomainError> {
        actor.require_scope(ApiTokenScope::RequestsWrite)?;
        let title = cmd.title.trim();
        if title.is_empty() || title.len() > 120 {
            return Err(DomainError::ValidationError(
                "Title must be between 1 and 120 characters.".to_string(),
            ));
        }
        let dest = RelativeFilePath::parse(&cmd.destination_path)?;
        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_write(&dest, &all_roots)?;

        let listing = self.fs.list_directory(&dest, false).await?;
        if !listing.is_writable {
            return Err(DomainError::ReadOnly);
        }

        let now = Utc::now();
        let expires_at = match cmd.expires_in_seconds {
            Some(s) if s <= 0 => {
                return Err(DomainError::ValidationError(
                    "expiresInSeconds must be strictly positive.".to_string(),
                ));
            }
            Some(s) => Some(now + Duration::seconds(s)),
            None => None,
        };
        let max_files = parse_opt_positive(cmd.max_files, "maxFiles")?;
        let max_file_size_bytes = parse_opt_positive(cmd.max_file_size_bytes, "maxFileSizeBytes")?;
        let max_total_bytes = parse_opt_positive(cmd.max_total_bytes, "maxTotalBytes")?;
        let allowed_extensions = normalize_extensions(cmd.allowed_extensions.unwrap_or_default());

        let password_hash = match cmd.password {
            Some(ref p) if p.is_empty() => {
                return Err(DomainError::ValidationError(
                    "Password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let slug = match cmd.custom_slug {
            Some(ref raw) => {
                let s = Slug::parse(raw)?;
                if self.requests.find_by_slug(&s).await?.is_some()
                    || self.shares.find_by_slug(&s).await?.is_some()
                {
                    return Err(DomainError::SlugAlreadyExists);
                }
                s
            }
            None => self.generate_unique_slug().await?,
        };

        let req = FileRequest {
            id: Uuid::now_v7(),
            slug,
            title: title.to_string(),
            description: cmd
                .description
                .map(|d| d.trim().to_string())
                .filter(|d| !d.is_empty()),
            destination_path: dest,
            password_hash,
            expires_at,
            max_files,
            uploaded_files_count: 0,
            max_file_size_bytes,
            max_total_bytes,
            uploaded_total_bytes: 0,
            allowed_extensions,
            is_revoked: false,
            created_by_user_id: Some(actor.user_id),
            created_by_username: Some(actor.username.clone()),
            created_at: now,
            last_upload_at: None,
        };

        self.requests.create(&req).await?;
        Ok(self.to_dto(&req, now))
    }

    pub async fn list_requests(
        &self,
        actor: &AuthenticatedActor,
    ) -> Result<Vec<FileRequestDto>, DomainError> {
        actor.require_scope(ApiTokenScope::RequestsWrite)?;
        let now = Utc::now();
        let list = self.requests.list(actor.owner_filter()).await?;
        Ok(list.iter().map(|r| self.to_dto(r, now)).collect())
    }

    pub async fn update_request(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
        cmd: UpdateFileRequestCommand,
    ) -> Result<FileRequestDto, DomainError> {
        actor.require_scope(ApiTokenScope::RequestsWrite)?;
        self.verify_ownership(actor, id).await?;

        let new_password_hash = match cmd.new_password {
            Some(ref p) if p.is_empty() => {
                return Err(DomainError::ValidationError(
                    "Password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let patch = FileRequestPatch {
            title: cmd
                .title
                .map(|t| t.trim().to_string())
                .filter(|t| !t.is_empty()),
            description: cmd.description.map(|d| d.trim().to_string()),
            clear_description: cmd.clear_description,
            is_revoked: cmd.is_revoked,
            expires_at: cmd.expires_at,
            clear_expiration: cmd.clear_expiration,
            max_files: parse_opt_positive(cmd.max_files, "maxFiles")?,
            clear_max_files: cmd.clear_max_files,
            max_file_size_bytes: parse_opt_positive(cmd.max_file_size_bytes, "maxFileSizeBytes")?,
            clear_max_file_size_bytes: cmd.clear_max_file_size_bytes,
            max_total_bytes: parse_opt_positive(cmd.max_total_bytes, "maxTotalBytes")?,
            clear_max_total_bytes: cmd.clear_max_total_bytes,
            allowed_extensions: cmd.allowed_extensions.map(normalize_extensions),
            clear_allowed_extensions: cmd.clear_allowed_extensions,
            new_password_hash,
            clear_password: cmd.clear_password,
        };
        let updated = self.requests.update(id, patch).await?;
        Ok(self.to_dto(&updated, Utc::now()))
    }

    pub async fn delete_request(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
    ) -> Result<(), DomainError> {
        actor.require_scope(ApiTokenScope::RequestsWrite)?;
        self.verify_ownership(actor, id).await?;
        self.requests.delete(id).await
    }

    pub async fn generate_qr_svg(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
    ) -> Result<String, DomainError> {
        actor.require_scope(ApiTokenScope::RequestsWrite)?;
        let req = self.verify_ownership(actor, id).await?;
        let url = format!("{}/r/{}", self.public_base_url, req.slug.as_str());
        let code = QrCode::new(url.as_bytes())
            .map_err(|e| DomainError::Internal(format!("QR generation error: {e}")))?;
        Ok(code
            .render::<svg::Color<'_>>()
            .min_dimensions(256, 256)
            .dark_color(svg::Color("#111111"))
            .light_color(svg::Color("#ffffff"))
            .build())
    }

    pub async fn get_public_request_info(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
    ) -> Result<PublicRequestStatus, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let req = self
            .requests
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;
        req.verify_access(Utc::now())?;
        let unlocked = !req.has_password()
            || unlock_cookie.is_some_and(|c| {
                self.token_service
                    .verify_unlock_cookie(c, &format!("req:{}", req.slug.as_str()))
            });
        if unlocked {
            Ok(PublicRequestStatus::Ready(req))
        } else {
            Ok(PublicRequestStatus::Locked(req))
        }
    }

    pub async fn unlock_request(
        &self,
        raw_slug: &str,
        password: &str,
    ) -> Result<String, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let req = self
            .requests
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;
        req.verify_access(Utc::now())?;
        if let Some(ref hash) = req.password_hash
            && !self.hasher.verify_password(password, hash)?
        {
            return Err(DomainError::InvalidPassword);
        }
        self.token_service.sign_unlock_cookie(
            &format!("req:{}", req.slug.as_str()),
            REQUEST_UNLOCK_COOKIE_TTL_SECONDS,
        )
    }

    pub async fn prepare_public_upload(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
    ) -> Result<FileRequest, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let req = self
            .requests
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;
        req.verify_access(Utc::now())?;
        if let Some(ref hash) = req.password_hash {
            let cookie_ok = unlock_cookie.is_some_and(|c| {
                self.token_service
                    .verify_unlock_cookie(c, &format!("req:{}", req.slug.as_str()))
            });
            let pass_ok = match provided_password {
                Some(p) => self.hasher.verify_password(p, hash)?,
                None => false,
            };
            if !cookie_ok && !pass_ok {
                return Err(DomainError::InvalidPassword);
            }
        }
        let listing = self.fs.list_directory(&req.destination_path, false).await?;
        if !listing.is_writable {
            return Err(DomainError::ReadOnly);
        }
        Ok(req)
    }

    pub async fn deposit_file(
        &self,
        req: &FileRequest,
        raw_filename: &str,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
    ) -> Result<DepositedFileResult, DomainError> {
        let safe_name = sanitize_deposit_filename(raw_filename)?;
        if !req.is_extension_allowed(&safe_name) {
            return Err(DomainError::ValidationError(
                "File extension is not allowed for this file request.".to_string(),
            ));
        }

        let per_file_max = req
            .max_file_size_bytes
            .map(|m| m.min(self.server_max_upload_bytes))
            .unwrap_or(self.server_max_upload_bytes);

        let remaining_total = req
            .max_total_bytes
            .map(|m| m.saturating_sub(req.uploaded_total_bytes));
        if matches!(remaining_total, Some(0)) {
            return Err(DomainError::QuotaExceeded);
        }
        let effective_max = match remaining_total {
            Some(rem) => per_file_max.min(rem),
            None => per_file_max,
        };

        let (stored_name, size_bytes) = self
            .mutations
            .write_unique_uploaded_file(&req.destination_path, &safe_name, stream, effective_max)
            .await?;

        let now = Utc::now();
        let recorded = self
            .requests
            .record_upload_atomic(req.id, size_bytes, now)
            .await?;
        if !recorded {
            // Remove the file if a concurrent upload exhausted the quota first.
            let stored_rel = RelativeFilePath::parse(&format!(
                "{}/{}",
                req.destination_path.as_str(),
                stored_name
            ))?;
            let _ = self.mutations.delete(&[stored_rel]).await;
            return Err(DomainError::QuotaExceeded);
        }

        Ok(DepositedFileResult {
            original_name: raw_filename.to_string(),
            stored_name,
            size_bytes,
        })
    }

    async fn verify_ownership(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
    ) -> Result<FileRequest, DomainError> {
        let req = self
            .requests
            .find_by_id(id)
            .await?
            .ok_or(DomainError::NotFound)?;
        if !actor.role.is_admin() && req.created_by_user_id != Some(actor.user_id) {
            return Err(DomainError::Forbidden);
        }
        Ok(req)
    }

    async fn generate_unique_slug(&self) -> Result<Slug, DomainError> {
        for _ in 0..10 {
            let candidate = Slug::generate_random();
            if self.requests.find_by_slug(&candidate).await?.is_none()
                && self.shares.find_by_slug(&candidate).await?.is_none()
            {
                return Ok(candidate);
            }
        }
        Err(DomainError::Internal(
            "Failed to generate unique file request slug.".to_string(),
        ))
    }
}

fn parse_opt_positive(val: Option<i64>, field: &str) -> Result<Option<u64>, DomainError> {
    match val {
        Some(v) if v <= 0 => Err(DomainError::ValidationError(format!(
            "{field} must be strictly positive."
        ))),
        Some(v) => Ok(Some(v as u64)),
        None => Ok(None),
    }
}

fn normalize_extensions(raw: Vec<String>) -> Vec<String> {
    let mut out = Vec::new();
    for item in raw {
        let clean = item.trim().trim_start_matches('.').to_ascii_lowercase();
        if !clean.is_empty() && !out.contains(&clean) {
            out.push(clean);
        }
    }
    out
}
