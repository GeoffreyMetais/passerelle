use crate::domain::entities::{
    BreadcrumbItem, DirectoryListing, FileEntry, SearchOptions, SearchResult, SortBy, SortOrder,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    FileMetadata, FileMutationPort, FileSystemPort, ShareRepository, ThumbnailPayload,
    ThumbnailPort,
};
use crate::domain::value_objects::{EntryName, RelativeFilePath};
use chrono::Utc;
use serde::Serialize;
use std::cmp::Ordering;
use std::collections::HashSet;
use std::sync::Arc;

pub const DEFAULT_SEARCH_LIMIT: usize = 200;
pub const MAX_SEARCH_LIMIT: usize = 500;

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct RenameResult {
    pub entry: FileEntry,
    pub updated_share_count: u64,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DeletePreviewResult {
    pub affected_share_count: u64,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DeleteResult {
    pub deleted_count: u64,
    pub revoked_share_count: u64,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct CopyResult {
    pub entries: Vec<FileEntry>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct MoveResult {
    pub entries: Vec<FileEntry>,
    pub updated_share_count: u64,
}

#[derive(Clone)]
pub struct FileUseCases {
    fs: Arc<dyn FileSystemPort>,
    mutations: Arc<dyn FileMutationPort>,
    shares: Arc<dyn ShareRepository>,
    thumbnailer: Arc<dyn ThumbnailPort>,
}

impl FileUseCases {
    pub fn new(
        fs: Arc<dyn FileSystemPort>,
        mutations: Arc<dyn FileMutationPort>,
        shares: Arc<dyn ShareRepository>,
        thumbnailer: Arc<dyn ThumbnailPort>,
    ) -> Self {
        Self {
            fs,
            mutations,
            shares,
            thumbnailer,
        }
    }

    pub async fn list_directory(
        &self,
        raw_path: &str,
        sort_by: SortBy,
        sort_order: SortOrder,
        show_hidden: bool,
    ) -> Result<DirectoryListing, DomainError> {
        let rel_path = RelativeFilePath::parse(raw_path)?;
        let contents = self.fs.list_directory(&rel_path, show_hidden).await?;
        let mut entries = contents.entries;

        self.enrich_share_counts(&mut entries).await?;
        sort_entries(&mut entries, sort_by, sort_order);

        let breadcrumbs = build_breadcrumbs(&rel_path);
        let parent_path = rel_path.parent().map(|p| p.as_str().to_string());

        Ok(DirectoryListing {
            current_path: rel_path.as_str().to_string(),
            parent_path,
            is_writable: contents.is_writable,
            breadcrumbs,
            entries,
        })
    }

    pub async fn search_files(&self, options: SearchOptions) -> Result<SearchResult, DomainError> {
        let trimmed = options.query.trim();
        if trimmed.is_empty() {
            return Err(DomainError::ValidationError(
                "Search parameter 'q' is required.".to_string(),
            ));
        }

        let base_path = RelativeFilePath::parse(&options.base_path)?;
        let limit = options
            .limit
            .unwrap_or(DEFAULT_SEARCH_LIMIT)
            .clamp(1, MAX_SEARCH_LIMIT);

        let mut results = self
            .fs
            .search(
                &base_path,
                trimmed,
                options.show_hidden,
                options.category,
                options.refresh,
            )
            .await?;

        let total_count = results.len();
        sort_entries(&mut results, options.sort_by, options.sort_order);
        let truncated = total_count > limit;
        results.truncate(limit);
        self.enrich_share_counts(&mut results).await?;

        Ok(SearchResult {
            query: trimmed.to_string(),
            results,
            total_count,
            truncated,
        })
    }

    pub async fn get_thumbnail(&self, raw_path: &str) -> Result<ThumbnailPayload, DomainError> {
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::NotFound);
        }
        let meta = self.fs.get_metadata(&rel_path).await?;
        if meta.is_directory || !meta.has_thumbnail {
            return Err(DomainError::NotFound);
        }
        self.thumbnailer.get_or_generate_webp(&rel_path).await
    }

    pub async fn resolve_download(&self, raw_path: &str) -> Result<FileMetadata, DomainError> {
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::NotFound);
        }
        let meta = self.fs.get_metadata(&rel_path).await?;
        if meta.is_directory {
            return Err(DomainError::ValidationError(
                "Direct admin download supports files only.".to_string(),
            ));
        }
        Ok(meta)
    }

    pub async fn rename_file(
        &self,
        raw_path: &str,
        raw_new_name: &str,
        overwrite: bool,
    ) -> Result<RenameResult, DomainError> {
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::InvalidOperation(
                "Cannot rename a root folder.".to_string(),
            ));
        }
        let new_name = EntryName::parse(raw_new_name)?;
        let (mut entry, new_rel) = self
            .mutations
            .rename(&rel_path, &new_name, overwrite)
            .await?;

        let updated_share_count = if rel_path != new_rel {
            self.shares.remap_paths(&[(rel_path, new_rel)]).await?
        } else {
            0
        };

        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(std::slice::from_mut(&mut entry))
            .await?;

        Ok(RenameResult {
            entry,
            updated_share_count,
        })
    }

    pub async fn delete_preview(
        &self,
        raw_paths: &[String],
    ) -> Result<DeletePreviewResult, DomainError> {
        let paths = parse_non_empty_paths(raw_paths)?;
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot delete a root folder.".to_string(),
                ));
            }
        }
        let affected_share_count = self
            .shares
            .count_affected_active(&paths, Utc::now())
            .await?;
        Ok(DeletePreviewResult {
            affected_share_count,
        })
    }

    pub async fn delete_files(&self, raw_paths: &[String]) -> Result<DeleteResult, DomainError> {
        let paths = parse_non_empty_paths(raw_paths)?;
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot delete a root folder.".to_string(),
                ));
            }
        }
        let deleted_count = self.mutations.delete(&paths).await?;
        let revoked_share_count = self.shares.revoke_by_paths(&paths).await?;
        self.thumbnailer.invalidate_all().await?;

        Ok(DeleteResult {
            deleted_count,
            revoked_share_count,
        })
    }

    pub async fn copy_files(
        &self,
        raw_paths: &[String],
        raw_destination_dir: &str,
        overwrite: bool,
    ) -> Result<CopyResult, DomainError> {
        let paths = parse_non_empty_paths(raw_paths)?;
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot copy the root directory.".to_string(),
                ));
            }
        }
        let destination_dir = RelativeFilePath::parse(raw_destination_dir)?;
        let mut entries = self
            .mutations
            .copy(&paths, &destination_dir, overwrite)
            .await?;

        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(&mut entries).await?;

        Ok(CopyResult { entries })
    }

    pub async fn move_files(
        &self,
        raw_paths: &[String],
        raw_destination_dir: &str,
        overwrite: bool,
    ) -> Result<MoveResult, DomainError> {
        let paths = parse_non_empty_paths(raw_paths)?;
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot move a root folder.".to_string(),
                ));
            }
        }
        let destination_dir = RelativeFilePath::parse(raw_destination_dir)?;
        let moved = self
            .mutations
            .move_paths(&paths, &destination_dir, overwrite)
            .await?;

        let mut entries = Vec::with_capacity(moved.len());
        let mut mappings = Vec::new();
        for (old_rel, entry) in moved {
            let new_rel = RelativeFilePath::from_trusted(&entry.path);
            if old_rel != new_rel {
                mappings.push((old_rel, new_rel));
            }
            entries.push(entry);
        }

        let updated_share_count = if mappings.is_empty() {
            0
        } else {
            self.shares.remap_paths(&mappings).await?
        };

        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(&mut entries).await?;

        Ok(MoveResult {
            entries,
            updated_share_count,
        })
    }

    async fn enrich_share_counts(&self, entries: &mut [FileEntry]) -> Result<(), DomainError> {
        if entries.is_empty() {
            return Ok(());
        }
        let paths: Vec<String> = entries.iter().map(|e| e.path.clone()).collect();
        let counts = self
            .shares
            .count_active_by_paths(&paths, Utc::now())
            .await?;
        for entry in entries.iter_mut() {
            entry.active_share_count = counts.get(&entry.path).copied().unwrap_or(0);
        }
        Ok(())
    }
}

fn parse_non_empty_paths(raw_paths: &[String]) -> Result<Vec<RelativeFilePath>, DomainError> {
    if raw_paths.is_empty() {
        return Err(DomainError::ValidationError(
            "At least one path is required.".to_string(),
        ));
    }
    let mut seen = HashSet::new();
    let mut out = Vec::with_capacity(raw_paths.len());
    for raw in raw_paths {
        let parsed = RelativeFilePath::parse(raw)?;
        if seen.insert(parsed.as_str().to_string()) {
            out.push(parsed);
        }
    }
    Ok(out)
}

fn build_breadcrumbs(path: &RelativeFilePath) -> Vec<BreadcrumbItem> {
    let mut crumbs = vec![BreadcrumbItem {
        name: "Racine".to_string(),
        path: String::new(),
    }];

    if path.is_root() {
        return crumbs;
    }

    let mut acc = String::new();
    for segment in path.as_str().split('/') {
        if !acc.is_empty() {
            acc.push('/');
        }
        acc.push_str(segment);
        crumbs.push(BreadcrumbItem {
            name: segment.to_string(),
            path: acc.clone(),
        });
    }
    crumbs
}

fn sort_entries(entries: &mut [FileEntry], sort_by: SortBy, sort_order: SortOrder) {
    entries.sort_by(|a, b| {
        // Directories are ALWAYS grouped before files.
        match (a.is_directory, b.is_directory) {
            (true, false) => return Ordering::Less,
            (false, true) => return Ordering::Greater,
            _ => {}
        }

        let ord = match sort_by {
            SortBy::Name => a
                .name
                .to_ascii_lowercase()
                .cmp(&b.name.to_ascii_lowercase())
                .then_with(|| a.name.cmp(&b.name)),
            SortBy::Size => a
                .size_bytes
                .unwrap_or(0)
                .cmp(&b.size_bytes.unwrap_or(0))
                .then_with(|| {
                    a.name
                        .to_ascii_lowercase()
                        .cmp(&b.name.to_ascii_lowercase())
                }),
            SortBy::ModifiedAt => a.modified_at.cmp(&b.modified_at).then_with(|| {
                a.name
                    .to_ascii_lowercase()
                    .cmp(&b.name.to_ascii_lowercase())
            }),
        };

        match sort_order {
            SortOrder::Asc => ord,
            SortOrder::Desc => ord.reverse(),
        }
    });
}

#[cfg(test)]
mod tests;
