use crate::domain::admin_ops::{
    StorageCleanupRequest, StorageCleanupResult, StorageMaintenancePort, StorageStats,
};
use crate::domain::errors::DomainError;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use std::collections::HashSet;
use std::path::{Path, PathBuf};
use walkdir::WalkDir;

#[derive(FromRow)]
struct ShareCleanupRow {
    id: String,
    kind: String,
    is_revoked: i64,
    expires_at: Option<String>,
    max_downloads: Option<i64>,
    download_count: i64,
}

impl ShareCleanupRow {
    fn is_expired_or_revoked(&self, now: DateTime<Utc>) -> bool {
        if self.is_revoked != 0 {
            return true;
        }
        if let Some(ref exp_str) = self.expires_at
            && let Ok(exp) = DateTime::parse_from_rfc3339(exp_str)
            && now >= exp.with_timezone(&Utc)
        {
            return true;
        }
        if let Some(max) = self.max_downloads
            && self.download_count >= max
        {
            return true;
        }
        false
    }

    fn is_expired_before(&self, cutoff: DateTime<Utc>) -> bool {
        if let Some(ref exp_str) = self.expires_at
            && let Ok(exp) = DateTime::parse_from_rfc3339(exp_str)
            && exp.with_timezone(&Utc) <= cutoff
        {
            return true;
        }
        false
    }
}

fn dir_or_file_size(path: &Path) -> u64 {
    if path.is_file() {
        return std::fs::metadata(path).map(|m| m.len()).unwrap_or(0);
    }
    if !path.is_dir() {
        return 0;
    }
    WalkDir::new(path)
        .into_iter()
        .flatten()
        .filter(|e| e.file_type().is_file())
        .filter_map(|e| e.metadata().ok())
        .map(|m| m.len())
        .sum()
}

fn remove_entry_safely(path: &Path) -> Result<u64, DomainError> {
    if !path.exists() {
        return Ok(0);
    }
    let size = dir_or_file_size(path);
    if path.is_dir() {
        std::fs::remove_dir_all(path)
            .map_err(|e| DomainError::Internal(format!("Failed to remove directory: {e}")))?;
    } else {
        std::fs::remove_file(path)
            .map_err(|e| DomainError::Internal(format!("Failed to remove file: {e}")))?;
    }
    Ok(size)
}

#[derive(Clone)]
pub struct LocalStorageMaintenance {
    state_dir: PathBuf,
    pool: SqlitePool,
}

impl LocalStorageMaintenance {
    pub fn new(state_dir: PathBuf, pool: SqlitePool) -> Self {
        Self { state_dir, pool }
    }

    fn uploads_root(&self) -> PathBuf {
        self.state_dir.join("uploads")
    }

    fn thumbnails_root(&self) -> PathBuf {
        self.state_dir.join("cache").join("thumbnails")
    }

    async fn fetch_shares(&self) -> Result<Vec<ShareCleanupRow>, DomainError> {
        sqlx::query_as(
            "SELECT id, kind, is_revoked, expires_at, max_downloads, download_count FROM share_links",
        )
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite storage scan error: {e}")))
    }
}

#[async_trait]
impl StorageMaintenancePort for LocalStorageMaintenance {
    async fn get_stats(&self, now: DateTime<Utc>) -> Result<StorageStats, DomainError> {
        let shares = self.fetch_shares().await?;
        let expired_or_revoked_shares_count = shares
            .iter()
            .filter(|s| s.is_expired_or_revoked(now))
            .count() as u64;
        let referenced_upload_ids: HashSet<String> = shares
            .into_iter()
            .filter(|s| s.kind == "uploadedFile")
            .map(|s| s.id)
            .collect();

        let state_dir = self.state_dir.clone();
        let uploads_root = self.uploads_root();
        let thumbs_root = self.thumbnails_root();

        tokio::task::spawn_blocking(move || {
            let db_bytes = ["passerelle.db", "passerelle.db-wal", "passerelle.db-shm"]
                .into_iter()
                .map(|name| {
                    std::fs::metadata(state_dir.join(name))
                        .map(|m| m.len())
                        .unwrap_or(0)
                })
                .sum();

            let uploads_bytes = dir_or_file_size(&uploads_root);
            let thumbnails_bytes = dir_or_file_size(&thumbs_root);

            let mut orphan_uploads_count = 0u64;
            let mut orphan_uploads_bytes = 0u64;
            if let Ok(entries) = std::fs::read_dir(&uploads_root) {
                for entry in entries.flatten() {
                    let name = entry.file_name().to_string_lossy().to_string();
                    if !referenced_upload_ids.contains(&name) {
                        orphan_uploads_count += 1;
                        orphan_uploads_bytes += dir_or_file_size(&entry.path());
                    }
                }
            }

            Ok(StorageStats {
                db_bytes,
                uploads_bytes,
                thumbnails_bytes,
                expired_or_revoked_shares_count,
                orphan_uploads_count,
                orphan_uploads_bytes,
            })
        })
        .await
        .map_err(|e| DomainError::Internal(format!("Storage stats task error: {e}")))?
    }

    async fn cleanup(
        &self,
        req: &StorageCleanupRequest,
        now: DateTime<Utc>,
    ) -> Result<StorageCleanupResult, DomainError> {
        let mut freed_bytes = 0u64;
        let mut removed_items = 0u64;

        let shares = self.fetch_shares().await?;
        let mut expired_ids = Vec::new();
        let mut expired_upload_ids = Vec::new();
        let mut remaining_upload_ids = HashSet::new();

        for share in shares {
            if req.purge_expired_shares && share.is_expired_or_revoked(now) {
                if share.kind == "uploadedFile" {
                    expired_upload_ids.push(share.id.clone());
                }
                expired_ids.push(share.id);
            } else if share.kind == "uploadedFile" {
                remaining_upload_ids.insert(share.id);
            }
        }

        if req.purge_expired_shares && !expired_ids.is_empty() {
            for id in &expired_ids {
                let res = sqlx::query("DELETE FROM share_links WHERE id = ?")
                    .bind(id)
                    .execute(&self.pool)
                    .await
                    .map_err(|e| {
                        DomainError::Internal(format!("Failed to delete expired share: {e}"))
                    })?;
                removed_items += res.rows_affected();
            }
        }

        let uploads_root = self.uploads_root();
        let thumbs_root = self.thumbnails_root();
        let purge_orphans = req.purge_orphan_uploads;
        let clear_thumbs = req.clear_thumbnail_cache;

        let (fs_freed, fs_removed) =
            tokio::task::spawn_blocking(move || -> Result<(u64, u64), DomainError> {
                let mut freed = 0u64;
                let mut removed = 0u64;

                // Remove upload directories belonging to purged expired/revoked shares.
                for id in expired_upload_ids {
                    let target = uploads_root.join(&id);
                    if target.starts_with(&uploads_root) && target.exists() {
                        freed += remove_entry_safely(&target)?;
                    }
                }

                // Remove orphan upload entries not referenced by any remaining uploadedFile share.
                if purge_orphans && let Ok(entries) = std::fs::read_dir(&uploads_root) {
                    for entry in entries.flatten() {
                        let name = entry.file_name().to_string_lossy().to_string();
                        if !remaining_upload_ids.contains(&name) {
                            let path = entry.path();
                            if path.starts_with(&uploads_root) {
                                freed += remove_entry_safely(&path)?;
                                removed += 1;
                            }
                        }
                    }
                }

                // Clear cached WebP thumbnails.
                if clear_thumbs && let Ok(entries) = std::fs::read_dir(&thumbs_root) {
                    for entry in entries.flatten() {
                        let path = entry.path();
                        if path.extension().and_then(|e| e.to_str()) == Some("webp")
                            && path.starts_with(&thumbs_root)
                        {
                            freed += remove_entry_safely(&path)?;
                            removed += 1;
                        }
                    }
                }

                Ok((freed, removed))
            })
            .await
            .map_err(|e| DomainError::Internal(format!("Storage cleanup task error: {e}")))??;

        freed_bytes += fs_freed;
        removed_items += fs_removed;

        Ok(StorageCleanupResult {
            freed_bytes,
            removed_items,
        })
    }

    async fn purge_expired_uploads_older_than(
        &self,
        cutoff: DateTime<Utc>,
    ) -> Result<StorageCleanupResult, DomainError> {
        let shares = self.fetch_shares().await?;
        let target_ids: Vec<String> = shares
            .into_iter()
            .filter(|s| s.kind == "uploadedFile" && s.is_expired_before(cutoff))
            .map(|s| s.id)
            .collect();

        if target_ids.is_empty() {
            return Ok(StorageCleanupResult {
                freed_bytes: 0,
                removed_items: 0,
            });
        }

        let uploads_root = self.uploads_root();
        let (freed_bytes, removed_items) =
            tokio::task::spawn_blocking(move || -> Result<(u64, u64), DomainError> {
                let mut freed = 0u64;
                let mut removed = 0u64;
                for id in target_ids {
                    let target = uploads_root.join(&id);
                    if target.starts_with(&uploads_root) && target.exists() {
                        freed += remove_entry_safely(&target)?;
                        removed += 1;
                    }
                }
                Ok((freed, removed))
            })
            .await
            .map_err(|e| {
                DomainError::Internal(format!("Expired upload purge task error: {e}"))
            })??;

        Ok(StorageCleanupResult {
            freed_bytes,
            removed_items,
        })
    }
}
