use super::ShareUseCases;
use super::commands::{
    CreateCollectionShareCommand, CreateShareCommand, CreateTextShareCommand,
    CreateUploadedFileShareCommand, MAX_COLLECTION_ITEMS, ShareDto, UpdateShareCommand,
};
use crate::application::auth_use_cases::AuthenticatedActor;
use crate::domain::entities::{ApiTokenScope, CollectionItem, ShareKind, ShareLink};
use crate::domain::errors::DomainError;
use crate::domain::ports::SharePatch;
use crate::domain::value_objects::{RelativeFilePath, Slug};
use chrono::{Duration, Utc};
use qrcode::QrCode;
use qrcode::render::svg;
use std::collections::HashSet;
use uuid::Uuid;

impl ShareUseCases {
    pub async fn create_share(
        &self,
        actor: &AuthenticatedActor,
        cmd: CreateShareCommand,
    ) -> Result<ShareDto, DomainError> {
        actor.require_scope(ApiTokenScope::SharesWrite)?;
        let rel_path = RelativeFilePath::parse(&cmd.relative_path)?;
        if rel_path.is_root() {
            return Err(DomainError::ForbiddenPath);
        }

        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_read(&rel_path, &all_roots)?;

        let meta = self.fs.get_metadata(&rel_path).await?;
        if meta.is_directory && meta.total_size_bytes > self.max_zip_size_bytes {
            return Err(DomainError::PayloadTooLarge);
        }

        let now = Utc::now();
        let expires_at = match cmd.expires_in_seconds {
            Some(secs) if secs <= 0 => {
                return Err(DomainError::ValidationError(
                    "expiresInSeconds must be strictly positive.".to_string(),
                ));
            }
            Some(secs) => Some(now + Duration::seconds(secs)),
            None => None,
        };

        let max_downloads = match cmd.max_downloads {
            Some(max) if max <= 0 => {
                return Err(DomainError::ValidationError(
                    "maxDownloads must be strictly positive.".to_string(),
                ));
            }
            Some(max) => Some(max as u64),
            None => None,
        };

        let password_hash = match cmd.password {
            Some(ref p) if p.is_empty() => {
                return Err(DomainError::ValidationError(
                    "The password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let slug = match cmd.custom_slug {
            Some(ref raw) => {
                let s = Slug::parse(raw)?;
                if self.shares.find_by_slug(&s).await?.is_some() {
                    return Err(DomainError::SlugAlreadyExists);
                }
                s
            }
            None => self.generate_unique_slug().await?,
        };

        let allow_folder_browse = cmd.allow_folder_browse.unwrap_or(true);

        let share = ShareLink {
            id: Uuid::now_v7(),
            slug,
            relative_path: rel_path,
            target_name: meta.name,
            is_directory: meta.is_directory,
            kind: ShareKind::File,
            allow_folder_browse,
            collection_items: Vec::new(),
            file_size_bytes: Some(meta.total_size_bytes),
            mime_type: meta.mime_type,
            text_content: None,
            is_markdown: false,
            is_encrypted: false,
            encryption_mode: None,
            encryption_iv: None,
            encryption_salt: None,
            password_hash,
            expires_at,
            max_downloads,
            download_count: 0,
            is_revoked: false,
            created_at: now,
            last_accessed_at: None,
            created_by_user_id: Some(actor.user_id),
            created_by_username: Some(actor.username.clone()),
        };

        self.shares.create(&share).await?;
        Ok(self.to_dto(&share, now))
    }

    pub async fn create_collection_share(
        &self,
        actor: &AuthenticatedActor,
        cmd: CreateCollectionShareCommand,
    ) -> Result<ShareDto, DomainError> {
        actor.require_scope(ApiTokenScope::SharesWrite)?;
        if cmd.paths.is_empty() {
            return Err(DomainError::ValidationError(
                "Collection must contain at least one path.".to_string(),
            ));
        }
        if cmd.paths.len() > MAX_COLLECTION_ITEMS {
            return Err(DomainError::ValidationError(format!(
                "Collection cannot exceed {MAX_COLLECTION_ITEMS} items."
            )));
        }

        let all_roots = self.roots.list_all_roots();
        let mut seen = HashSet::new();
        let mut items = Vec::new();
        let mut total_bytes = 0u64;

        for raw in &cmd.paths {
            let rel = RelativeFilePath::parse(raw)?;
            if rel.is_root() {
                return Err(DomainError::ForbiddenPath);
            }
            if !seen.insert(rel.as_str().to_string()) {
                continue;
            }
            actor.access_scope.check_read(&rel, &all_roots)?;
            let meta = self.fs.get_metadata(&rel).await?;
            total_bytes = total_bytes.saturating_add(meta.total_size_bytes);
            if total_bytes > self.max_zip_size_bytes {
                return Err(DomainError::PayloadTooLarge);
            }
            items.push(CollectionItem {
                relative_path: rel,
                display_name: meta.name,
                is_directory: meta.is_directory,
                sort_order: items.len() as i32,
            });
        }

        if items.is_empty() {
            return Err(DomainError::ValidationError(
                "Collection must contain at least one valid path.".to_string(),
            ));
        }

        let now = Utc::now();
        let expires_at = match cmd.expires_in_seconds {
            Some(secs) if secs <= 0 => {
                return Err(DomainError::ValidationError(
                    "expiresInSeconds must be strictly positive.".to_string(),
                ));
            }
            Some(secs) => Some(now + Duration::seconds(secs)),
            None => None,
        };

        let max_downloads = match cmd.max_downloads {
            Some(max) if max <= 0 => {
                return Err(DomainError::ValidationError(
                    "maxDownloads must be strictly positive.".to_string(),
                ));
            }
            Some(max) => Some(max as u64),
            None => None,
        };

        let password_hash = match cmd.password {
            Some(ref p) if p.is_empty() => {
                return Err(DomainError::ValidationError(
                    "The password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let slug = match cmd.custom_slug {
            Some(ref raw) => {
                let s = Slug::parse(raw)?;
                if self.shares.find_by_slug(&s).await?.is_some() {
                    return Err(DomainError::SlugAlreadyExists);
                }
                s
            }
            None => self.generate_unique_slug().await?,
        };

        let target_name = cmd
            .title
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(ToString::to_string)
            .unwrap_or_else(|| format!("Collection ({} elements)", items.len()));

        let share = ShareLink {
            id: Uuid::now_v7(),
            slug,
            relative_path: RelativeFilePath::root(),
            target_name,
            is_directory: true,
            kind: ShareKind::Collection,
            allow_folder_browse: true,
            collection_items: items,
            file_size_bytes: Some(total_bytes),
            mime_type: Some("application/zip".to_string()),
            text_content: None,
            is_markdown: false,
            is_encrypted: false,
            encryption_mode: None,
            encryption_iv: None,
            encryption_salt: None,
            password_hash,
            expires_at,
            max_downloads,
            download_count: 0,
            is_revoked: false,
            created_at: now,
            last_accessed_at: None,
            created_by_user_id: Some(actor.user_id),
            created_by_username: Some(actor.username.clone()),
        };

        self.shares.create(&share).await?;
        Ok(self.to_dto(&share, now))
    }

    pub async fn create_text_share(
        &self,
        actor: &AuthenticatedActor,
        cmd: CreateTextShareCommand,
    ) -> Result<ShareDto, DomainError> {
        actor.require_scope(ApiTokenScope::SharesWrite)?;
        if cmd.content.len() as u64 > self.max_text_size_bytes {
            return Err(DomainError::PayloadTooLarge);
        }

        let now = Utc::now();
        let expires_at = match cmd.expires_in_seconds {
            Some(secs) if secs <= 0 => {
                return Err(DomainError::ValidationError(
                    "expiresInSeconds must be strictly positive.".to_string(),
                ));
            }
            Some(secs) => Some(now + Duration::seconds(secs)),
            None => None,
        };

        let max_downloads = match cmd.max_downloads {
            Some(max) if max <= 0 => {
                return Err(DomainError::ValidationError(
                    "maxDownloads must be strictly positive.".to_string(),
                ));
            }
            Some(max) => Some(max as u64),
            None => None,
        };

        let password_hash = match cmd.password {
            Some(ref p) if p.is_empty() => {
                return Err(DomainError::ValidationError(
                    "The password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let slug = match cmd.custom_slug {
            Some(ref raw) => {
                let s = Slug::parse(raw)?;
                if self.shares.find_by_slug(&s).await?.is_some() {
                    return Err(DomainError::SlugAlreadyExists);
                }
                s
            }
            None => self.generate_unique_slug().await?,
        };

        let target_name = cmd.title.unwrap_or_else(|| "Notes".to_string());
        let share = ShareLink {
            id: Uuid::now_v7(),
            slug,
            relative_path: RelativeFilePath::from_trusted(""),
            target_name,
            is_directory: false,
            kind: ShareKind::Text,
            allow_folder_browse: false,
            collection_items: Vec::new(),
            file_size_bytes: Some(cmd.content.len() as u64),
            mime_type: Some("text/plain; charset=utf-8".to_string()),
            text_content: Some(cmd.content),
            is_markdown: cmd.is_markdown,
            is_encrypted: cmd.is_encrypted,
            encryption_mode: cmd.encryption_mode,
            encryption_iv: cmd.encryption_iv,
            encryption_salt: cmd.encryption_salt,
            password_hash,
            expires_at,
            max_downloads,
            download_count: 0,
            is_revoked: false,
            created_at: now,
            last_accessed_at: None,
            created_by_user_id: Some(actor.user_id),
            created_by_username: Some(actor.username.clone()),
        };

        self.shares.create(&share).await?;
        Ok(self.to_dto(&share, now))
    }

    pub async fn create_uploaded_file_share(
        &self,
        actor: &AuthenticatedActor,
        cmd: CreateUploadedFileShareCommand,
        filename: &str,
        mime_type: Option<String>,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
    ) -> Result<ShareDto, DomainError> {
        actor.require_scope(ApiTokenScope::SharesWrite)?;
        let share_id = Uuid::now_v7();
        let (_, size_bytes) = self
            .upload_storage
            .store_upload(share_id, filename, stream, self.max_upload_size_bytes)
            .await?;

        let now = Utc::now();
        let expires_at = match cmd.expires_in_seconds {
            Some(secs) if secs <= 0 => {
                let _ = self.upload_storage.delete_upload(share_id).await;
                return Err(DomainError::ValidationError(
                    "expiresInSeconds must be strictly positive.".to_string(),
                ));
            }
            Some(secs) => Some(now + Duration::seconds(secs)),
            None => None,
        };

        let max_downloads = match cmd.max_downloads {
            Some(max) if max <= 0 => {
                let _ = self.upload_storage.delete_upload(share_id).await;
                return Err(DomainError::ValidationError(
                    "maxDownloads must be strictly positive.".to_string(),
                ));
            }
            Some(max) => Some(max as u64),
            None => None,
        };

        let password_hash = match cmd.password {
            Some(ref p) if p.is_empty() => {
                let _ = self.upload_storage.delete_upload(share_id).await;
                return Err(DomainError::ValidationError(
                    "The password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let slug = match cmd.custom_slug {
            Some(ref raw) => match Slug::parse(raw) {
                Ok(s) => {
                    if self.shares.find_by_slug(&s).await?.is_some() {
                        let _ = self.upload_storage.delete_upload(share_id).await;
                        return Err(DomainError::SlugAlreadyExists);
                    }
                    s
                }
                Err(e) => {
                    let _ = self.upload_storage.delete_upload(share_id).await;
                    return Err(e);
                }
            },
            None => match self.generate_unique_slug().await {
                Ok(s) => s,
                Err(e) => {
                    let _ = self.upload_storage.delete_upload(share_id).await;
                    return Err(e);
                }
            },
        };

        let resolved_mime = mime_type.or_else(|| {
            mime_guess::from_path(filename)
                .first_raw()
                .map(ToString::to_string)
        });

        let share = ShareLink {
            id: share_id,
            slug,
            relative_path: RelativeFilePath::from_trusted(""),
            target_name: filename.to_string(),
            is_directory: false,
            kind: ShareKind::UploadedFile,
            allow_folder_browse: false,
            collection_items: Vec::new(),
            file_size_bytes: Some(size_bytes),
            mime_type: resolved_mime,
            text_content: None,
            is_markdown: false,
            is_encrypted: false,
            encryption_mode: None,
            encryption_iv: None,
            encryption_salt: None,
            password_hash,
            expires_at,
            max_downloads,
            download_count: 0,
            is_revoked: false,
            created_at: now,
            last_accessed_at: None,
            created_by_user_id: Some(actor.user_id),
            created_by_username: Some(actor.username.clone()),
        };

        if let Err(e) = self.shares.create(&share).await {
            let _ = self.upload_storage.delete_upload(share_id).await;
            return Err(e);
        }

        Ok(self.to_dto(&share, now))
    }

    async fn generate_unique_slug(&self) -> Result<Slug, DomainError> {
        for _ in 0..10 {
            let candidate = Slug::generate_random();
            if self.shares.find_by_slug(&candidate).await?.is_none() {
                return Ok(candidate);
            }
        }
        Err(DomainError::Internal(
            "Failed to generate a unique slug.".to_string(),
        ))
    }

    pub async fn list_shares(
        &self,
        actor: &AuthenticatedActor,
        path_filter: Option<&str>,
        active_only: bool,
    ) -> Result<Vec<ShareDto>, DomainError> {
        actor.require_scope(ApiTokenScope::SharesRead)?;
        let parsed_filter = match path_filter {
            Some(raw) => Some(RelativeFilePath::parse(raw)?),
            None => None,
        };
        let now = Utc::now();
        let shares = self
            .shares
            .list(
                parsed_filter.as_ref(),
                actor.owner_filter(),
                active_only,
                now,
            )
            .await?;
        Ok(shares.iter().map(|s| self.to_dto(s, now)).collect())
    }

    async fn verify_share_ownership(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
    ) -> Result<ShareLink, DomainError> {
        let share = self
            .shares
            .find_by_id(id)
            .await?
            .ok_or(DomainError::NotFound)?;
        if !actor.role.is_admin() && share.created_by_user_id != Some(actor.user_id) {
            return Err(DomainError::Forbidden);
        }
        Ok(share)
    }

    pub async fn update_share(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
        cmd: UpdateShareCommand,
    ) -> Result<ShareDto, DomainError> {
        actor.require_scope(ApiTokenScope::SharesWrite)?;
        self.verify_share_ownership(actor, id).await?;

        let max_downloads = match cmd.max_downloads {
            Some(max) if max <= 0 => {
                return Err(DomainError::ValidationError(
                    "maxDownloads must be strictly positive.".to_string(),
                ));
            }
            Some(max) => Some(max as u64),
            None => None,
        };

        let new_password_hash = match cmd.new_password {
            Some(ref p) if p.is_empty() => {
                return Err(DomainError::ValidationError(
                    "The password cannot be empty.".to_string(),
                ));
            }
            Some(ref p) => Some(self.hasher.hash_password(p)?),
            None => None,
        };

        let patch = SharePatch {
            is_revoked: cmd.is_revoked,
            expires_at: cmd.expires_at,
            clear_expiration: cmd.clear_expiration,
            max_downloads,
            clear_max_downloads: cmd.clear_max_downloads,
            new_password_hash,
            clear_password: cmd.clear_password,
            allow_folder_browse: cmd.allow_folder_browse,
        };

        let updated = self.shares.update(id, patch).await?;
        Ok(self.to_dto(&updated, Utc::now()))
    }

    pub async fn delete_share(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
    ) -> Result<(), DomainError> {
        actor.require_scope(ApiTokenScope::SharesWrite)?;
        let share = self.verify_share_ownership(actor, id).await?;
        self.shares.delete(id).await?;
        if share.kind == ShareKind::UploadedFile {
            let _ = self.upload_storage.delete_upload(id).await;
        }
        Ok(())
    }

    pub async fn generate_qr_svg(
        &self,
        actor: &AuthenticatedActor,
        id: Uuid,
    ) -> Result<String, DomainError> {
        actor.require_scope(ApiTokenScope::SharesRead)?;
        let share = self.verify_share_ownership(actor, id).await?;
        let url = format!("{}/{}", self.public_base_url, share.slug.as_str());
        let code = QrCode::new(url.as_bytes())
            .map_err(|e| DomainError::Internal(format!("QR generation error: {e}")))?;
        let svg_xml = code
            .render::<svg::Color<'_>>()
            .min_dimensions(256, 256)
            .dark_color(svg::Color("#111111"))
            .light_color(svg::Color("#ffffff"))
            .build();
        Ok(svg_xml)
    }
}
