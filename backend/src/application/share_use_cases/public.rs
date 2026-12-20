use super::ShareUseCases;
use super::commands::{
    PublicBreadcrumb, PublicEntryItem, PublicPreviewKind, PublicResolvedItem, PublicShareStatus,
    UNLOCK_COOKIE_TTL_SECONDS,
};
use crate::domain::entities::{ShareKind, ShareLink};
use crate::domain::errors::DomainError;
use crate::domain::value_objects::{RelativeFilePath, Slug};
use chrono::Utc;

impl ShareUseCases {
    pub async fn get_public_share_info(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
    ) -> Result<PublicShareStatus, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let share = self
            .shares
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;

        let now = Utc::now();
        share.verify_access(now)?;

        let total_size_bytes = match share.kind {
            ShareKind::File => {
                let meta = self.fs.get_metadata(&share.relative_path).await?;
                meta.total_size_bytes
            }
            _ => share.file_size_bytes.unwrap_or(0),
        };

        let unlocked = !share.has_password()
            || unlock_cookie.is_some_and(|c| {
                self.token_service
                    .verify_unlock_cookie(c, share.slug.as_str())
            });

        if unlocked {
            Ok(PublicShareStatus::Ready {
                share,
                total_size_bytes,
            })
        } else {
            Ok(PublicShareStatus::Locked {
                share,
                total_size_bytes,
            })
        }
    }

    pub async fn unlock_share(
        &self,
        raw_slug: &str,
        password: &str,
    ) -> Result<String, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let share = self
            .shares
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;

        share.verify_access(Utc::now())?;

        if let Some(ref hash) = share.password_hash {
            if !self.hasher.verify_password(password, hash)? {
                return Err(DomainError::InvalidPassword);
            }
        }

        self.token_service
            .sign_unlock_cookie(share.slug.as_str(), UNLOCK_COOKIE_TTL_SECONDS)
    }

    pub async fn prepare_public_download(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
        is_range_continuation: bool,
    ) -> Result<ShareLink, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let share = self
            .shares
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;

        let now = Utc::now();
        share.verify_access(now)?;
        self.verify_public_auth(&share, unlock_cookie, provided_password)?;

        match share.kind {
            ShareKind::File => {
                let _meta = self.fs.get_metadata(&share.relative_path).await?;
            }
            ShareKind::UploadedFile => {
                let _path = self
                    .upload_storage
                    .resolve_path(share.id, &share.target_name)
                    .await?;
            }
            ShareKind::Text => {
                // Text shares use reveal endpoint or direct text download
            }
            ShareKind::Collection => {
                if share.collection_items.is_empty() {
                    return Err(DomainError::NotFound);
                }
            }
        }

        // Range resumes only skip quota accounting when the share has no download quota:
        // with `maxDownloads` set, every request counts so sending a `Range` header
        // cannot bypass the quota (a suffix range can even return the whole file).
        let resume_exempt = is_range_continuation && share.max_downloads.is_none();
        if !resume_exempt {
            let incremented = self.shares.increment_download_atomic(share.id, now).await?;
            if !incremented {
                if let Some(fresh) = self.shares.find_by_id(share.id).await? {
                    fresh.verify_access(now)?;
                }
                return Err(DomainError::QuotaExceeded);
            }
        }

        Ok(share)
    }

    /// Lists visible entries for a browsable directory share or a collection share.
    /// Does NOT increment `download_count`.
    pub async fn list_public_entries(
        &self,
        share: &ShareLink,
        raw_subpath: Option<&str>,
    ) -> Result<(Vec<PublicBreadcrumb>, Vec<PublicEntryItem>, String), DomainError> {
        let subpath_str = raw_subpath.unwrap_or("").trim().trim_matches('/');
        let parsed_sub = RelativeFilePath::parse(subpath_str)?;
        if has_hidden_segment(&parsed_sub) {
            return Err(DomainError::ForbiddenPath);
        }

        match share.kind {
            ShareKind::File if share.is_directory => {
                if !share.allow_folder_browse {
                    return Err(DomainError::Forbidden);
                }
                let target_rel = if parsed_sub.is_root() {
                    share.relative_path.clone()
                } else {
                    RelativeFilePath::parse(&format!(
                        "{}/{}",
                        share.relative_path.as_str(),
                        parsed_sub.as_str()
                    ))?
                };
                if !target_rel.is_same_or_descendant_of(&share.relative_path) {
                    return Err(DomainError::ForbiddenPath);
                }

                let listing = self.fs.list_directory(&target_rel, false).await?;
                let mut breadcrumbs = vec![PublicBreadcrumb {
                    label: share.target_name.clone(),
                    subpath: String::new(),
                }];
                if !parsed_sub.is_root() {
                    let mut acc = Vec::new();
                    for seg in parsed_sub.as_str().split('/') {
                        acc.push(seg);
                        breadcrumbs.push(PublicBreadcrumb {
                            label: seg.to_string(),
                            subpath: acc.join("/"),
                        });
                    }
                }

                let mut items = Vec::with_capacity(listing.entries.len());
                for e in listing.entries {
                    let item_rel_str = if parsed_sub.is_root() {
                        e.name.clone()
                    } else {
                        format!("{}/{}", parsed_sub.as_str(), e.name)
                    };
                    let mime = e.mime_type.clone().unwrap_or_default();
                    let preview_kind = if e.is_directory {
                        PublicPreviewKind::None
                    } else {
                        PublicPreviewKind::from_mime_and_name(e.mime_type.as_deref(), &e.name)
                    };
                    let size_label = if e.is_directory {
                        "Dossier".to_string()
                    } else {
                        format_public_size(e.size_bytes.unwrap_or(0))
                    };
                    items.push(PublicEntryItem {
                        name: e.name,
                        item_path: item_rel_str,
                        is_directory: e.is_directory,
                        size_label,
                        mime_type: mime,
                        preview_kind,
                        has_thumbnail: e.has_thumbnail,
                    });
                }
                Ok((breadcrumbs, items, parsed_sub.as_str().to_string()))
            }
            ShareKind::Collection => {
                if parsed_sub.is_root() {
                    let breadcrumbs = vec![PublicBreadcrumb {
                        label: share.target_name.clone(),
                        subpath: String::new(),
                    }];
                    let mut items = Vec::with_capacity(share.collection_items.len());
                    for col in &share.collection_items {
                        let Ok(meta) = self.fs.get_metadata(&col.relative_path).await else {
                            continue;
                        };
                        let preview_kind = if meta.is_directory {
                            PublicPreviewKind::None
                        } else {
                            PublicPreviewKind::from_mime_and_name(
                                meta.mime_type.as_deref(),
                                &col.display_name,
                            )
                        };
                        let size_label = if meta.is_directory {
                            format!("Dossier · {}", format_public_size(meta.total_size_bytes))
                        } else {
                            format_public_size(meta.total_size_bytes)
                        };
                        items.push(PublicEntryItem {
                            name: col.display_name.clone(),
                            item_path: col.relative_path.as_str().to_string(),
                            is_directory: meta.is_directory,
                            size_label,
                            mime_type: meta.mime_type.unwrap_or_default(),
                            preview_kind,
                            has_thumbnail: meta.has_thumbnail,
                        });
                    }
                    Ok((breadcrumbs, items, String::new()))
                } else {
                    let owner = find_collection_dir_owner(share, &parsed_sub)
                        .ok_or(DomainError::ForbiddenPath)?;
                    let listing = self.fs.list_directory(&parsed_sub, false).await?;
                    let mut breadcrumbs = vec![PublicBreadcrumb {
                        label: share.target_name.clone(),
                        subpath: String::new(),
                    }];
                    let owner_str = owner.relative_path.as_str();
                    breadcrumbs.push(PublicBreadcrumb {
                        label: owner.display_name.clone(),
                        subpath: owner_str.to_string(),
                    });
                    if let Some(rest) = parsed_sub
                        .as_str()
                        .strip_prefix(owner_str)
                        .and_then(|s| s.strip_prefix('/'))
                    {
                        let mut acc = owner_str.to_string();
                        for seg in rest.split('/') {
                            if seg.is_empty() {
                                continue;
                            }
                            acc.push('/');
                            acc.push_str(seg);
                            breadcrumbs.push(PublicBreadcrumb {
                                label: seg.to_string(),
                                subpath: acc.clone(),
                            });
                        }
                    }

                    let mut items = Vec::with_capacity(listing.entries.len());
                    for e in listing.entries {
                        let item_rel_str = format!("{}/{}", parsed_sub.as_str(), e.name);
                        let preview_kind = if e.is_directory {
                            PublicPreviewKind::None
                        } else {
                            PublicPreviewKind::from_mime_and_name(e.mime_type.as_deref(), &e.name)
                        };
                        let size_label = if e.is_directory {
                            "Dossier".to_string()
                        } else {
                            format_public_size(e.size_bytes.unwrap_or(0))
                        };
                        items.push(PublicEntryItem {
                            name: e.name,
                            item_path: item_rel_str,
                            is_directory: e.is_directory,
                            size_label,
                            mime_type: e.mime_type.unwrap_or_default(),
                            preview_kind,
                            has_thumbnail: e.has_thumbnail,
                        });
                    }
                    Ok((breadcrumbs, items, parsed_sub.as_str().to_string()))
                }
            }
            _ => Err(DomainError::NotFound),
        }
    }

    /// Resolves a single file inside a shared directory, collection, or single-file share
    /// without incrementing `download_count` yet (so callers can verify canonical filesystem
    /// confinement before consuming quota).
    pub async fn resolve_public_item_checked(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
        raw_item_path: &str,
    ) -> Result<(ShareLink, PublicResolvedItem), DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let share = self
            .shares
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;

        let now = Utc::now();
        share.verify_access(now)?;
        self.verify_public_auth(&share, unlock_cookie, provided_password)?;

        let resolved = self.resolve_scoped_item_path(&share, raw_item_path).await?;
        Ok((share, resolved))
    }

    /// Atomically consumes one download quota unit for an already-authorized and
    /// canonically-verified public download.
    pub async fn commit_public_download(&self, share_id: uuid::Uuid) -> Result<(), DomainError> {
        let now = Utc::now();
        let incremented = self.shares.increment_download_atomic(share_id, now).await?;
        if !incremented {
            if let Some(fresh) = self.shares.find_by_id(share_id).await? {
                fresh.verify_access(now)?;
            }
            return Err(DomainError::QuotaExceeded);
        }
        Ok(())
    }

    /// Resolves a single file inside a shared directory, collection, or single-file share.
    /// Increments `download_count` ONLY when `!inline` and the range resume is exempt
    /// (i.e. the share has no `maxDownloads` quota to protect).
    pub async fn resolve_public_item(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
        raw_item_path: &str,
        inline: bool,
        is_range_continuation: bool,
    ) -> Result<(ShareLink, PublicResolvedItem), DomainError> {
        let (share, resolved) = self
            .resolve_public_item_checked(raw_slug, unlock_cookie, provided_password, raw_item_path)
            .await?;

        let resume_exempt = is_range_continuation && share.max_downloads.is_none();
        if !inline && !resume_exempt {
            self.commit_public_download(share.id).await?;
        }

        Ok((share, resolved))
    }

    /// Resolves a thumbnail target strictly scoped to the share.
    /// NEVER increments `download_count`.
    pub async fn resolve_public_thumbnail(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
        raw_item_path: &str,
    ) -> Result<PublicResolvedItem, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let share = self
            .shares
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;

        let now = Utc::now();
        share.verify_access(now)?;
        self.verify_public_auth(&share, unlock_cookie, provided_password)?;

        self.resolve_scoped_item_path(&share, raw_item_path).await
    }

    async fn resolve_scoped_item_path(
        &self,
        share: &ShareLink,
        raw_item_path: &str,
    ) -> Result<PublicResolvedItem, DomainError> {
        let trimmed = raw_item_path.trim();
        match share.kind {
            ShareKind::File if !share.is_directory => {
                if !trimmed.is_empty() && trimmed != share.target_name {
                    return Err(DomainError::ForbiddenPath);
                }
                let meta = self.fs.get_metadata(&share.relative_path).await?;
                if meta.is_directory {
                    return Err(DomainError::NotFound);
                }
                Ok(PublicResolvedItem {
                    base_path: share.relative_path.clone(),
                    target_path: share.relative_path.clone(),
                    filename: meta.name,
                    mime_type: meta.mime_type,
                })
            }
            ShareKind::File if share.is_directory => {
                if !share.allow_folder_browse {
                    return Err(DomainError::Forbidden);
                }
                let item_rel = RelativeFilePath::parse(trimmed)?;
                if item_rel.is_root() || has_hidden_segment(&item_rel) {
                    return Err(DomainError::ForbiddenPath);
                }
                let target_rel = RelativeFilePath::parse(&format!(
                    "{}/{}",
                    share.relative_path.as_str(),
                    item_rel.as_str()
                ))?;
                if !target_rel.is_same_or_descendant_of(&share.relative_path) {
                    return Err(DomainError::ForbiddenPath);
                }
                let meta = self.fs.get_metadata(&target_rel).await?;
                if meta.is_directory {
                    return Err(DomainError::NotFound);
                }
                Ok(PublicResolvedItem {
                    base_path: share.relative_path.clone(),
                    target_path: target_rel,
                    filename: meta.name,
                    mime_type: meta.mime_type,
                })
            }
            ShareKind::Collection => {
                let target_rel = RelativeFilePath::parse(trimmed)?;
                if target_rel.is_root() || has_hidden_segment(&target_rel) {
                    return Err(DomainError::ForbiddenPath);
                }
                let owner = share
                    .collection_items
                    .iter()
                    .find(|item| {
                        if item.is_directory {
                            target_rel.is_same_or_descendant_of(&item.relative_path)
                        } else {
                            target_rel == item.relative_path
                        }
                    })
                    .ok_or(DomainError::ForbiddenPath)?;
                let meta = self.fs.get_metadata(&target_rel).await?;
                if meta.is_directory {
                    return Err(DomainError::NotFound);
                }
                Ok(PublicResolvedItem {
                    base_path: owner.relative_path.clone(),
                    target_path: target_rel,
                    filename: meta.name,
                    mime_type: meta.mime_type,
                })
            }
            ShareKind::UploadedFile => Ok(PublicResolvedItem {
                base_path: RelativeFilePath::root(),
                target_path: RelativeFilePath::root(),
                filename: share.target_name.clone(),
                mime_type: share.mime_type.clone(),
            }),
            _ => Err(DomainError::NotFound),
        }
    }

    fn verify_public_auth(
        &self,
        share: &ShareLink,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
    ) -> Result<(), DomainError> {
        if let Some(ref hash) = share.password_hash {
            let cookie_ok = unlock_cookie.is_some_and(|c| {
                self.token_service
                    .verify_unlock_cookie(c, share.slug.as_str())
            });
            let password_ok = match provided_password {
                Some(p) => self.hasher.verify_password(p, hash)?,
                None => false,
            };
            if !cookie_ok && !password_ok {
                return Err(DomainError::InvalidPassword);
            }
        }
        Ok(())
    }

    pub async fn reveal_text_share(
        &self,
        raw_slug: &str,
        unlock_cookie: Option<&str>,
        provided_password: Option<&str>,
    ) -> Result<ShareLink, DomainError> {
        let slug = Slug::parse(raw_slug).map_err(|_| DomainError::NotFound)?;
        let share = self
            .shares
            .find_by_slug(&slug)
            .await?
            .ok_or(DomainError::NotFound)?;

        if share.kind != ShareKind::Text {
            return Err(DomainError::NotFound);
        }

        let now = Utc::now();
        share.verify_access(now)?;
        self.verify_public_auth(&share, unlock_cookie, provided_password)?;

        let incremented = self.shares.increment_download_atomic(share.id, now).await?;
        if !incremented {
            if let Some(fresh) = self.shares.find_by_id(share.id).await? {
                fresh.verify_access(now)?;
            }
            return Err(DomainError::QuotaExceeded);
        }

        let updated = self
            .shares
            .find_by_id(share.id)
            .await?
            .ok_or(DomainError::NotFound)?;
        Ok(updated)
    }
}

fn find_collection_dir_owner<'a>(
    share: &'a ShareLink,
    path: &RelativeFilePath,
) -> Option<&'a crate::domain::entities::CollectionItem> {
    share
        .collection_items
        .iter()
        .find(|item| item.is_directory && path.is_same_or_descendant_of(&item.relative_path))
}

fn has_hidden_segment(path: &RelativeFilePath) -> bool {
    if path.is_root() {
        return false;
    }
    path.as_str().split('/').any(|seg| {
        seg.starts_with('.') || seg == "@eaDir" || seg == "#recycle" || seg == "Thumbs.db"
    })
}

fn format_public_size(bytes: u64) -> String {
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
