use super::path_guard::ResolvedTarget;
use super::search_index::{SearchIndex, build_file_entry};
use super::{PathGuard, has_thumbnail_support, is_hidden_name};
use crate::domain::entities::{FileCategory, FileEntry};
use crate::domain::errors::DomainError;
use crate::domain::ports::{DirectoryContents, FileMetadata, FileSystemPort};
use crate::domain::value_objects::RelativeFilePath;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use std::path::Path;
use walkdir::WalkDir;

#[derive(Clone)]
pub struct LocalFileSystem {
    guard: PathGuard,
    search_index: SearchIndex,
}

impl LocalFileSystem {
    pub fn new(guard: PathGuard) -> Self {
        let search_index = SearchIndex::new(guard.clone());
        Self::with_search_index(guard, search_index)
    }

    pub fn with_search_index(guard: PathGuard, search_index: SearchIndex) -> Self {
        Self {
            guard,
            search_index,
        }
    }

    pub fn guard(&self) -> &PathGuard {
        &self.guard
    }

    pub fn search_index(&self) -> &SearchIndex {
        &self.search_index
    }
}

#[async_trait]
impl FileSystemPort for LocalFileSystem {
    async fn list_directory(
        &self,
        path: &RelativeFilePath,
        show_hidden: bool,
    ) -> Result<DirectoryContents, DomainError> {
        let guard = self.guard.clone();
        let rel = path.clone();

        tokio::task::spawn_blocking(move || match guard.resolve_target(&rel)? {
            ResolvedTarget::VirtualRoot(roots) => {
                let mut out = Vec::with_capacity(roots.len());
                for root in roots {
                    let is_writable = root.is_writable();
                    let modified_at = std::fs::metadata(&root.canonical_path)
                        .ok()
                        .and_then(|m| m.modified().ok())
                        .map(DateTime::<Utc>::from)
                        .unwrap_or_else(Utc::now);
                    let name = root.name.as_str().to_string();
                    out.push(FileEntry {
                        name: name.clone(),
                        path: name,
                        is_directory: true,
                        size_bytes: None,
                        modified_at,
                        mime_type: None,
                        has_thumbnail: false,
                        active_share_count: 0,
                        is_writable,
                    });
                }
                Ok(DirectoryContents {
                    entries: out,
                    is_writable: false,
                })
            }
            ResolvedTarget::Path {
                canonical_path: target,
                root_canonical,
                is_writable,
                ..
            } => {
                let meta = std::fs::metadata(&target).map_err(|_| DomainError::NotFound)?;
                if !meta.is_dir() {
                    return Err(DomainError::NotFound);
                }

                let read_dir = std::fs::read_dir(&target)
                    .map_err(|e| DomainError::Internal(format!("read_dir error: {e}")))?;

                let mut out = Vec::new();
                for entry_res in read_dir {
                    let Ok(entry) = entry_res else {
                        continue;
                    };
                    let name = entry.file_name().to_string_lossy().to_string();
                    if !show_hidden && is_hidden_name(&name) {
                        continue;
                    }

                    // Ensure symlinks do not escape this root folder
                    let entry_path = entry.path();
                    if !PathGuard::is_within_specific_root(&entry_path, &root_canonical) {
                        continue;
                    }

                    let Ok(entry_meta) = std::fs::metadata(&entry_path) else {
                        continue;
                    };

                    let child_rel = if rel.is_root() {
                        name.clone()
                    } else {
                        format!("{}/{}", rel.as_str(), name)
                    };

                    out.push(build_file_entry(name, child_rel, &entry_meta, is_writable));
                }

                Ok(DirectoryContents {
                    entries: out,
                    is_writable,
                })
            }
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking error: {e}")))?
    }

    async fn search(
        &self,
        base_path: &RelativeFilePath,
        query: &str,
        show_hidden: bool,
        category: Option<FileCategory>,
        refresh: bool,
    ) -> Result<Vec<FileEntry>, DomainError> {
        self.search_index
            .search(base_path, query, show_hidden, category, refresh)
            .await
    }

    async fn get_metadata(&self, path: &RelativeFilePath) -> Result<FileMetadata, DomainError> {
        let guard = self.guard.clone();
        let rel = path.clone();

        tokio::task::spawn_blocking(move || match guard.resolve_target(&rel)? {
            ResolvedTarget::VirtualRoot(_) => Ok(FileMetadata {
                name: "Racine".to_string(),
                relative_path: rel,
                is_directory: true,
                size_bytes: None,
                total_size_bytes: 0,
                modified_at: Utc::now(),
                mime_type: None,
                has_thumbnail: false,
            }),
            ResolvedTarget::Path {
                canonical_path: target,
                root_canonical,
                ..
            } => {
                let meta = std::fs::metadata(&target).map_err(|_| DomainError::NotFound)?;
                let is_dir = meta.is_dir();
                let modified_at: DateTime<Utc> = meta
                    .modified()
                    .map(DateTime::<Utc>::from)
                    .unwrap_or_else(|_| Utc::now());

                let name = rel
                    .file_name()
                    .map(ToString::to_string)
                    .unwrap_or_else(|| "Racine".to_string());

                if is_dir {
                    let total_size = compute_dir_size(&root_canonical, &target);
                    Ok(FileMetadata {
                        name,
                        relative_path: rel,
                        is_directory: true,
                        size_bytes: None,
                        total_size_bytes: total_size,
                        modified_at,
                        mime_type: None,
                        has_thumbnail: false,
                    })
                } else {
                    let mime_type = mime_guess::from_path(&name)
                        .first_raw()
                        .map(ToString::to_string);
                    let has_thumbnail = has_thumbnail_support(&name);
                    Ok(FileMetadata {
                        name,
                        relative_path: rel,
                        is_directory: false,
                        size_bytes: Some(meta.len()),
                        total_size_bytes: meta.len(),
                        modified_at,
                        mime_type,
                        has_thumbnail,
                    })
                }
            }
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking metadata error: {e}")))?
    }

    async fn read_text_file(
        &self,
        path: &RelativeFilePath,
        max_bytes: u64,
    ) -> Result<crate::domain::ports::FileTextContent, DomainError> {
        let guard = self.guard.clone();
        let rel = path.clone();

        tokio::task::spawn_blocking(move || match guard.resolve_target(&rel)? {
            ResolvedTarget::VirtualRoot(_) => Err(DomainError::InvalidOperation(
                "Cannot read content of a directory.".to_string(),
            )),
            ResolvedTarget::Path {
                canonical_path: target,
                is_writable,
                ..
            } => {
                let meta = std::fs::metadata(&target).map_err(|_| DomainError::NotFound)?;
                if meta.is_dir() {
                    return Err(DomainError::InvalidOperation(
                        "Cannot read content of a directory.".to_string(),
                    ));
                }
                let size_bytes = meta.len();
                if size_bytes > max_bytes {
                    return Err(DomainError::PayloadTooLarge);
                }
                let bytes = std::fs::read(&target)
                    .map_err(|e| DomainError::Internal(format!("Failed to read file: {e}")))?;
                if (bytes.len() as u64) > max_bytes {
                    return Err(DomainError::PayloadTooLarge);
                }
                let content = String::from_utf8(bytes).map_err(|_| {
                    DomainError::InvalidOperation("File is not valid UTF-8 text.".to_string())
                })?;
                let content_len = content.len() as u64;
                let modified_at: DateTime<Utc> = meta
                    .modified()
                    .map(DateTime::<Utc>::from)
                    .unwrap_or_else(|_| Utc::now());
                let name = rel.file_name().unwrap_or("").to_string();
                Ok(crate::domain::ports::FileTextContent {
                    path: rel,
                    name,
                    content,
                    size_bytes: content_len,
                    modified_at,
                    is_writable,
                })
            }
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking read_text_file error: {e}")))?
    }
}

fn compute_dir_size(root_canonical: &Path, dir: &Path) -> u64 {
    let mut total = 0u64;
    for entry in WalkDir::new(dir)
        .follow_links(false)
        .into_iter()
        .filter_entry(|e| {
            if e.depth() == 0 {
                return true;
            }
            let name = e.file_name().to_string_lossy();
            !is_hidden_name(&name) && PathGuard::is_within_specific_root(e.path(), root_canonical)
        })
        .flatten()
    {
        if entry.file_type().is_file()
            && let Ok(m) = entry.metadata()
        {
            total = total.saturating_add(m.len());
        }
    }
    total
}
