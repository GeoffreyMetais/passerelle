use crate::application::auth_use_cases::AuthenticatedActor;
use crate::domain::entities::{
    AccessScope, ApiTokenScope, BreadcrumbItem, DirectoryListing, FileEntry, RootFolder,
    SearchOptions, SearchResult, SortBy, SortOrder,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    FileMetadata, FileMutationPort, FileSystemPort, FileTextContent, RootRegistryPort,
    ShareRepository, ThumbnailPayload, ThumbnailPort,
};
use crate::domain::value_objects::{EntryName, RelativeFilePath};
use chrono::{DateTime, Utc};
use serde::Serialize;
use std::cmp::Ordering;
use std::collections::HashSet;
use std::sync::Arc;
use tokio::io::AsyncRead;
use uuid::Uuid;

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

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct CreateDirectoryResult {
    pub entry: FileEntry,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct UploadFilesResult {
    pub entries: Vec<FileEntry>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct FileTextContentDto {
    pub path: String,
    pub name: String,
    pub content: String,
    pub size_bytes: u64,
    pub modified_at: DateTime<Utc>,
    pub is_writable: bool,
}

impl From<FileTextContent> for FileTextContentDto {
    fn from(value: FileTextContent) -> Self {
        Self {
            path: value.path.as_str().to_string(),
            name: value.name,
            content: value.content,
            size_bytes: value.size_bytes,
            modified_at: value.modified_at,
            is_writable: value.is_writable,
        }
    }
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WriteTextFileResult {
    pub entry: FileEntry,
}

#[derive(Clone)]
pub struct FileUseCases {
    fs: Arc<dyn FileSystemPort>,
    mutations: Arc<dyn FileMutationPort>,
    shares: Arc<dyn ShareRepository>,
    thumbnailer: Arc<dyn ThumbnailPort>,
    roots: Arc<dyn RootRegistryPort>,
    max_upload_size_bytes: u64,
    max_text_size_bytes: u64,
}

impl FileUseCases {
    pub fn new(
        fs: Arc<dyn FileSystemPort>,
        mutations: Arc<dyn FileMutationPort>,
        shares: Arc<dyn ShareRepository>,
        thumbnailer: Arc<dyn ThumbnailPort>,
        roots: Arc<dyn RootRegistryPort>,
        max_upload_size_bytes: u64,
        max_text_size_bytes: u64,
    ) -> Self {
        Self {
            fs,
            mutations,
            shares,
            thumbnailer,
            roots,
            max_upload_size_bytes,
            max_text_size_bytes,
        }
    }

    pub async fn list_directory(
        &self,
        actor: &AuthenticatedActor,
        raw_path: &str,
        sort_by: SortBy,
        sort_order: SortOrder,
        show_hidden: bool,
    ) -> Result<DirectoryListing, DomainError> {
        actor.require_scope(ApiTokenScope::FilesRead)?;
        let rel_path = RelativeFilePath::parse(raw_path)?;
        let all_roots = self.roots.list_all_roots();

        // Single-root mode with no permission returns an empty root listing instead of 403
        if rel_path.is_root()
            && all_roots.len() == 1
            && !actor.access_scope.can_read_root(all_roots[0].name.as_str())
        {
            return Ok(DirectoryListing {
                current_path: String::new(),
                parent_path: None,
                is_writable: false,
                breadcrumbs: build_breadcrumbs(&rel_path),
                entries: Vec::new(),
            });
        }

        actor.access_scope.check_read(&rel_path, &all_roots)?;

        let contents = self.fs.list_directory(&rel_path, show_hidden).await?;
        let mut entries = contents.entries;
        let mut listing_writable = contents.is_writable;

        if !actor.access_scope.is_admin() {
            if rel_path.is_root() && all_roots.len() > 1 {
                entries.retain(|e| actor.access_scope.can_read_root(&e.name));
                for entry in &mut entries {
                    entry.is_writable =
                        entry.is_writable && actor.access_scope.can_write_root(&entry.name);
                }
                listing_writable = false;
            } else if let Some(root_name) = AccessScope::resolve_root_name(&rel_path, &all_roots) {
                let user_can_write = actor.access_scope.can_write_root(root_name);
                listing_writable = listing_writable && user_can_write;
                for entry in &mut entries {
                    entry.is_writable = entry.is_writable && user_can_write;
                }
            }
        }

        self.enrich_share_counts(&mut entries, actor.owner_filter())
            .await?;
        sort_entries(&mut entries, sort_by, sort_order);

        let breadcrumbs = build_breadcrumbs(&rel_path);
        let parent_path = rel_path.parent().map(|p| p.as_str().to_string());

        Ok(DirectoryListing {
            current_path: rel_path.as_str().to_string(),
            parent_path,
            is_writable: listing_writable,
            breadcrumbs,
            entries,
        })
    }

    pub async fn search_files(
        &self,
        actor: &AuthenticatedActor,
        options: SearchOptions,
    ) -> Result<SearchResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesRead)?;
        let trimmed = options.query.trim();
        if trimmed.is_empty() {
            return Err(DomainError::ValidationError(
                "Search parameter 'q' is required.".to_string(),
            ));
        }

        let base_path = RelativeFilePath::parse(&options.base_path)?;
        let all_roots = self.roots.list_all_roots();

        if !actor.access_scope.is_admin() {
            if base_path.is_root() && all_roots.len() == 1 {
                if !actor.access_scope.can_read_root(all_roots[0].name.as_str()) {
                    return Ok(SearchResult {
                        query: trimmed.to_string(),
                        results: Vec::new(),
                        total_count: 0,
                        truncated: false,
                    });
                }
            } else {
                actor.access_scope.check_read(&base_path, &all_roots)?;
            }
        }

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

        if !actor.access_scope.is_admin() {
            filter_entries_by_scope(&mut results, &actor.access_scope, &all_roots);
        }

        let total_count = results.len();
        sort_entries(&mut results, options.sort_by, options.sort_order);
        let truncated = total_count > limit;
        results.truncate(limit);
        self.enrich_share_counts(&mut results, actor.owner_filter())
            .await?;

        Ok(SearchResult {
            query: trimmed.to_string(),
            results,
            total_count,
            truncated,
        })
    }

    pub async fn get_thumbnail(
        &self,
        actor: &AuthenticatedActor,
        raw_path: &str,
    ) -> Result<ThumbnailPayload, DomainError> {
        actor.require_scope(ApiTokenScope::FilesRead)?;
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::NotFound);
        }
        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_read(&rel_path, &all_roots)?;

        let meta = self.fs.get_metadata(&rel_path).await?;
        if meta.is_directory || !meta.has_thumbnail {
            return Err(DomainError::NotFound);
        }
        self.thumbnailer.get_or_generate_webp(&rel_path).await
    }

    pub async fn resolve_download(
        &self,
        actor: Option<&AuthenticatedActor>,
        raw_path: &str,
    ) -> Result<FileMetadata, DomainError> {
        if let Some(a) = actor {
            a.require_scope(ApiTokenScope::FilesRead)?;
        }
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::NotFound);
        }
        if let Some(a) = actor {
            let all_roots = self.roots.list_all_roots();
            a.access_scope.check_read(&rel_path, &all_roots)?;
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
        actor: &AuthenticatedActor,
        raw_path: &str,
        raw_new_name: &str,
        overwrite: bool,
    ) -> Result<RenameResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::InvalidOperation(
                "Cannot rename a root folder.".to_string(),
            ));
        }
        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_write(&rel_path, &all_roots)?;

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
        self.enrich_share_counts(std::slice::from_mut(&mut entry), actor.owner_filter())
            .await?;

        Ok(RenameResult {
            entry,
            updated_share_count,
        })
    }

    pub async fn delete_preview(
        &self,
        actor: &AuthenticatedActor,
        raw_paths: &[String],
    ) -> Result<DeletePreviewResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let paths = parse_non_empty_paths(raw_paths)?;
        let all_roots = self.roots.list_all_roots();
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot delete a root folder.".to_string(),
                ));
            }
            actor.access_scope.check_write(p, &all_roots)?;
        }
        let affected_share_count = self
            .shares
            .count_affected_active(&paths, Utc::now())
            .await?;
        Ok(DeletePreviewResult {
            affected_share_count,
        })
    }

    pub async fn delete_files(
        &self,
        actor: &AuthenticatedActor,
        raw_paths: &[String],
    ) -> Result<DeleteResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let paths = parse_non_empty_paths(raw_paths)?;
        let all_roots = self.roots.list_all_roots();
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot delete a root folder.".to_string(),
                ));
            }
            actor.access_scope.check_write(p, &all_roots)?;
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
        actor: &AuthenticatedActor,
        raw_paths: &[String],
        raw_destination_dir: &str,
        overwrite: bool,
    ) -> Result<CopyResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let paths = parse_non_empty_paths(raw_paths)?;
        let all_roots = self.roots.list_all_roots();
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot copy the root directory.".to_string(),
                ));
            }
            actor.access_scope.check_read(p, &all_roots)?;
        }
        let destination_dir = RelativeFilePath::parse(raw_destination_dir)?;
        actor
            .access_scope
            .check_write(&destination_dir, &all_roots)?;

        let mut entries = self
            .mutations
            .copy(&paths, &destination_dir, overwrite)
            .await?;

        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(&mut entries, actor.owner_filter())
            .await?;

        Ok(CopyResult { entries })
    }

    pub async fn move_files(
        &self,
        actor: &AuthenticatedActor,
        raw_paths: &[String],
        raw_destination_dir: &str,
        overwrite: bool,
    ) -> Result<MoveResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let paths = parse_non_empty_paths(raw_paths)?;
        let all_roots = self.roots.list_all_roots();
        for p in &paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot move a root folder.".to_string(),
                ));
            }
            actor.access_scope.check_write(p, &all_roots)?;
        }
        let destination_dir = RelativeFilePath::parse(raw_destination_dir)?;
        actor
            .access_scope
            .check_write(&destination_dir, &all_roots)?;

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
        self.enrich_share_counts(&mut entries, actor.owner_filter())
            .await?;

        Ok(MoveResult {
            entries,
            updated_share_count,
        })
    }

    pub async fn create_directory(
        &self,
        actor: &AuthenticatedActor,
        raw_parent_path: &str,
        raw_name: &str,
    ) -> Result<CreateDirectoryResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let parent_dir = RelativeFilePath::parse(raw_parent_path)?;
        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_write(&parent_dir, &all_roots)?;

        let name = EntryName::parse(raw_name)?;
        let mut entry = self.mutations.create_directory(&parent_dir, &name).await?;
        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(std::slice::from_mut(&mut entry), actor.owner_filter())
            .await?;

        Ok(CreateDirectoryResult { entry })
    }

    pub fn check_upload_destination(
        &self,
        actor: &AuthenticatedActor,
        raw_destination_dir: &str,
    ) -> Result<RelativeFilePath, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let destination_dir = RelativeFilePath::parse(raw_destination_dir)?;
        let all_roots = self.roots.list_all_roots();
        actor
            .access_scope
            .check_write(&destination_dir, &all_roots)?;
        Ok(destination_dir)
    }

    pub async fn upload_file(
        &self,
        actor: &AuthenticatedActor,
        raw_destination_dir: &str,
        raw_filename: &str,
        stream: &mut (dyn AsyncRead + Unpin + Send),
        overwrite: bool,
    ) -> Result<FileEntry, DomainError> {
        let destination_dir = self.check_upload_destination(actor, raw_destination_dir)?;
        let name = EntryName::parse(raw_filename)?;
        let mut entry = self
            .mutations
            .write_uploaded_file(
                &destination_dir,
                &name,
                stream,
                self.max_upload_size_bytes,
                overwrite,
            )
            .await?;
        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(std::slice::from_mut(&mut entry), actor.owner_filter())
            .await?;
        Ok(entry)
    }

    pub async fn read_text_file(
        &self,
        actor: &AuthenticatedActor,
        raw_path: &str,
    ) -> Result<FileTextContentDto, DomainError> {
        actor.require_scope(ApiTokenScope::FilesRead)?;
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::InvalidOperation(
                "Cannot read content of the root directory.".to_string(),
            ));
        }
        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_read(&rel_path, &all_roots)?;

        let mut content = self
            .fs
            .read_text_file(&rel_path, self.max_text_size_bytes)
            .await?;
        if !actor.access_scope.is_admin() {
            let can_write = AccessScope::resolve_root_name(&rel_path, &all_roots)
                .map(|root| actor.access_scope.can_write_root(root))
                .unwrap_or(false);
            content.is_writable = content.is_writable && can_write;
        }
        Ok(content.into())
    }

    pub async fn write_text_file(
        &self,
        actor: &AuthenticatedActor,
        raw_path: &str,
        content: &str,
        expected_modified_at: Option<DateTime<Utc>>,
    ) -> Result<WriteTextFileResult, DomainError> {
        actor.require_scope(ApiTokenScope::FilesWrite)?;
        let rel_path = RelativeFilePath::parse(raw_path)?;
        if rel_path.is_root() {
            return Err(DomainError::InvalidOperation(
                "Cannot edit the root directory.".to_string(),
            ));
        }
        let all_roots = self.roots.list_all_roots();
        actor.access_scope.check_write(&rel_path, &all_roots)?;

        if (content.len() as u64) > self.max_text_size_bytes {
            return Err(DomainError::PayloadTooLarge);
        }

        let mut entry = self
            .mutations
            .write_text_file(&rel_path, content, expected_modified_at)
            .await?;
        self.thumbnailer.invalidate_all().await?;
        self.enrich_share_counts(std::slice::from_mut(&mut entry), actor.owner_filter())
            .await?;
        Ok(WriteTextFileResult { entry })
    }

    async fn enrich_share_counts(
        &self,
        entries: &mut [FileEntry],
        owner_filter: Option<Uuid>,
    ) -> Result<(), DomainError> {
        if entries.is_empty() {
            return Ok(());
        }
        let paths: Vec<String> = entries.iter().map(|e| e.path.clone()).collect();
        let counts = self
            .shares
            .count_active_by_paths(&paths, owner_filter, Utc::now())
            .await?;
        for entry in entries.iter_mut() {
            entry.active_share_count = counts.get(&entry.path).copied().unwrap_or(0);
        }
        Ok(())
    }
}

fn filter_entries_by_scope(
    entries: &mut Vec<FileEntry>,
    scope: &AccessScope,
    all_roots: &[RootFolder],
) {
    entries.retain_mut(|entry| {
        let rel = RelativeFilePath::from_trusted(&entry.path);
        let Some(root_name) = AccessScope::resolve_root_name(&rel, all_roots) else {
            return false;
        };
        if !scope.can_read_root(root_name) {
            return false;
        }
        entry.is_writable = entry.is_writable && scope.can_write_root(root_name);
        true
    });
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
