//! In-memory file search index with background refresh and strict per-root confinement.

use crate::domain::entities::{FileCategory, FileEntry};
use crate::domain::errors::DomainError;
use crate::domain::search::{matches_normalized, normalize_search_text, tokenize_query};
use crate::domain::value_objects::RelativeFilePath;
use crate::infrastructure::fs::path_guard::{PathGuard, ResolvedTarget};
use crate::infrastructure::fs::{has_thumbnail_support, is_hidden_name};
use chrono::{DateTime, Utc};
use std::path::Path;
use std::sync::{Arc, RwLock};
use std::time::Duration;
use walkdir::WalkDir;

#[derive(Debug, Clone)]
struct IndexedEntry {
    entry: FileEntry,
    is_hidden: bool,
    normalized_name: String,
    normalized_path: String,
}

#[derive(Debug, Default)]
struct IndexState {
    entries: Vec<IndexedEntry>,
    roots_version: u64,
    is_ready: bool,
}

#[derive(Clone)]
pub struct SearchIndex {
    guard: PathGuard,
    state: Arc<RwLock<IndexState>>,
    rebuild_lock: Arc<tokio::sync::Mutex<()>>,
}

impl SearchIndex {
    pub fn new(guard: PathGuard) -> Self {
        Self {
            guard,
            state: Arc::new(RwLock::new(IndexState::default())),
            rebuild_lock: Arc::new(tokio::sync::Mutex::new(())),
        }
    }

    /// Spawns a background task that performs an initial index build and periodically refreshes it.
    pub fn spawn_background_refresher(&self, interval: Duration) {
        let index = self.clone();
        tokio::spawn(async move {
            if let Err(err) = index.rebuild().await {
                tracing::warn!("Initial search index build failed: {err}");
            }
            if interval.is_zero() {
                return;
            }
            let mut ticker = tokio::time::interval(interval);
            // Skip the immediate first tick since we just built the index.
            ticker.tick().await;
            loop {
                ticker.tick().await;
                if let Err(err) = index.rebuild().await {
                    tracing::warn!("Periodic search index refresh failed: {err}");
                }
            }
        });
    }

    /// Invalidates the in-memory index so subsequent searches reflect recent filesystem mutations.
    pub fn invalidate(&self) {
        if let Ok(mut state) = self.state.write() {
            state.entries.clear();
            state.is_ready = false;
        }
    }

    /// Rebuilds the entire in-memory index across all currently mounted roots.
    pub async fn rebuild(&self) -> Result<(), DomainError> {
        let _lock = self.rebuild_lock.lock().await;
        let guard = self.guard.clone();
        let target_version = guard.roots_version();

        let built = tokio::task::spawn_blocking(move || scan_all_roots(&guard))
            .await
            .map_err(|e| DomainError::Internal(format!("spawn_blocking index error: {e}")))??;

        let mut state = self
            .state
            .write()
            .map_err(|_| DomainError::Internal("SearchIndex lock poisoned".to_string()))?;
        state.entries = built;
        state.roots_version = target_version;
        state.is_ready = true;
        Ok(())
    }

    /// Searches indexed entries under `base_path`, rebuilding if forced or if roots changed,
    /// or falling back to a live WalkDir scan if the initial build has not finished yet.
    pub async fn search(
        &self,
        base_path: &RelativeFilePath,
        query: &str,
        show_hidden: bool,
        category: Option<FileCategory>,
        refresh: bool,
    ) -> Result<Vec<FileEntry>, DomainError> {
        // Validate that non-root base_path exists and is a directory (consistent with API contract).
        if !base_path.is_root() {
            let guard = self.guard.clone();
            let rel = base_path.clone();
            tokio::task::spawn_blocking(move || match guard.resolve_target(&rel)? {
                ResolvedTarget::VirtualRoot(_) => Ok(()),
                ResolvedTarget::Path { canonical_path, .. } => {
                    let meta =
                        std::fs::metadata(&canonical_path).map_err(|_| DomainError::NotFound)?;
                    if !meta.is_dir() {
                        return Err(DomainError::NotFound);
                    }
                    Ok(())
                }
            })
            .await
            .map_err(|e| DomainError::Internal(format!("spawn_blocking validate error: {e}")))??;
        }

        let current_roots_version = self.guard.roots_version();
        let (is_ready, indexed_version) = {
            let state = self
                .state
                .read()
                .map_err(|_| DomainError::Internal("SearchIndex lock poisoned".to_string()))?;
            (state.is_ready, state.roots_version)
        };

        if refresh || (is_ready && indexed_version != current_roots_version) {
            self.rebuild().await?;
        }

        let (tokens, match_path) = tokenize_query(query);
        if tokens.is_empty() {
            return Ok(Vec::new());
        }

        // Fast path: serve directly from the in-memory index.
        let from_index = {
            let state = self
                .state
                .read()
                .map_err(|_| DomainError::Internal("SearchIndex lock poisoned".to_string()))?;
            if state.is_ready && state.roots_version == self.guard.roots_version() {
                let prefix = base_path.as_str();
                let mut matches = Vec::new();
                for item in &state.entries {
                    if !show_hidden && item.is_hidden {
                        continue;
                    }
                    if !is_under_base_path(&item.entry.path, prefix) {
                        continue;
                    }
                    if let Some(cat) = category
                        && !cat.matches(&item.entry)
                    {
                        continue;
                    }
                    if matches_normalized(
                        &item.normalized_name,
                        &item.normalized_path,
                        &tokens,
                        match_path,
                    ) {
                        matches.push(item.entry.clone());
                    }
                }
                Some(matches)
            } else {
                None
            }
        };

        if let Some(results) = from_index {
            return Ok(results);
        }

        // Fallback while initial background index is still building: live WalkDir scan.
        let guard = self.guard.clone();
        let rel = base_path.clone();
        tokio::task::spawn_blocking(move || {
            live_walkdir_search(&guard, &rel, &tokens, match_path, show_hidden, category)
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking fallback search error: {e}")))?
    }
}

fn is_under_base_path(entry_path: &str, base_prefix: &str) -> bool {
    if base_prefix.is_empty() {
        return true;
    }
    entry_path
        .strip_prefix(base_prefix)
        .is_some_and(|rest| rest.starts_with('/'))
}

fn scan_all_roots(guard: &PathGuard) -> Result<Vec<IndexedEntry>, DomainError> {
    let roots = guard.all_mounted_roots()?;
    let is_virtual = roots.len() > 1;
    let mut entries = Vec::new();

    for root in roots {
        let is_writable = root.is_writable();
        let base_prefix = if is_virtual {
            let root_name = root.name.as_str().to_string();
            let modified_at = std::fs::metadata(&root.canonical_path)
                .ok()
                .and_then(|m| m.modified().ok())
                .map(DateTime::<Utc>::from)
                .unwrap_or_else(Utc::now);
            let root_entry = FileEntry {
                name: root_name.clone(),
                path: root_name.clone(),
                is_directory: true,
                size_bytes: None,
                modified_at,
                mime_type: None,
                has_thumbnail: false,
                active_share_count: 0,
                is_writable,
            };
            entries.push(IndexedEntry {
                normalized_name: normalize_search_text(&root_entry.name),
                normalized_path: normalize_search_text(&root_entry.path),
                is_hidden: is_hidden_name(&root_entry.name),
                entry: root_entry,
            });
            root_name
        } else {
            String::new()
        };

        index_directory_tree(
            &root.canonical_path,
            &root.canonical_path,
            &base_prefix,
            is_writable,
            &mut entries,
        );
    }

    Ok(entries)
}

fn index_directory_tree(
    start_dir: &Path,
    root_canonical: &Path,
    base_prefix: &str,
    is_writable: bool,
    out: &mut Vec<IndexedEntry>,
) {
    let walker = WalkDir::new(start_dir).follow_links(false).into_iter();
    for item in walker.filter_entry(|e| {
        if e.depth() == 0 {
            return true;
        }
        PathGuard::is_within_specific_root(e.path(), root_canonical)
    }) {
        let Ok(entry) = item else {
            continue;
        };
        if entry.depth() == 0 {
            continue;
        }
        let Ok(rel_from_start) = entry.path().strip_prefix(start_dir) else {
            continue;
        };
        let rel_sub = rel_from_start.to_string_lossy().replace('\\', "/");
        let is_hidden = rel_sub.split('/').any(is_hidden_name);
        let full_rel = if base_prefix.is_empty() {
            rel_sub
        } else {
            format!("{base_prefix}/{rel_sub}")
        };
        let Ok(meta) = entry.metadata() else {
            continue;
        };
        let name = entry.file_name().to_string_lossy().to_string();
        let file_entry = build_file_entry(name, full_rel, &meta, is_writable);
        out.push(IndexedEntry {
            normalized_name: normalize_search_text(&file_entry.name),
            normalized_path: normalize_search_text(&file_entry.path),
            is_hidden,
            entry: file_entry,
        });
    }
}

fn live_walkdir_search(
    guard: &PathGuard,
    base_path: &RelativeFilePath,
    tokens: &[String],
    match_path: bool,
    show_hidden: bool,
    category: Option<FileCategory>,
) -> Result<Vec<FileEntry>, DomainError> {
    let mut results = Vec::new();
    match guard.resolve_target(base_path)? {
        ResolvedTarget::VirtualRoot(roots) => {
            for root in roots {
                let is_writable = root.is_writable();
                let root_name = root.name.as_str().to_string();
                let modified_at = std::fs::metadata(&root.canonical_path)
                    .ok()
                    .and_then(|m| m.modified().ok())
                    .map(DateTime::<Utc>::from)
                    .unwrap_or_else(Utc::now);
                let root_entry = FileEntry {
                    name: root_name.clone(),
                    path: root_name.clone(),
                    is_directory: true,
                    size_bytes: None,
                    modified_at,
                    mime_type: None,
                    has_thumbnail: false,
                    active_share_count: 0,
                    is_writable,
                };
                if category.is_none_or(|c| c.matches(&root_entry))
                    && matches_normalized(
                        &normalize_search_text(&root_entry.name),
                        &normalize_search_text(&root_entry.path),
                        tokens,
                        match_path,
                    )
                {
                    results.push(root_entry);
                }
                walk_and_match(
                    &root.canonical_path,
                    &root.canonical_path,
                    &root_name,
                    is_writable,
                    tokens,
                    match_path,
                    show_hidden,
                    category,
                    &mut results,
                );
            }
            Ok(results)
        }
        ResolvedTarget::Path {
            canonical_path: start_dir,
            root_canonical,
            is_writable,
            ..
        } => {
            walk_and_match(
                &start_dir,
                &root_canonical,
                base_path.as_str(),
                is_writable,
                tokens,
                match_path,
                show_hidden,
                category,
                &mut results,
            );
            Ok(results)
        }
    }
}

#[allow(clippy::too_many_arguments)]
fn walk_and_match(
    start_dir: &Path,
    root_canonical: &Path,
    base_prefix: &str,
    is_writable: bool,
    tokens: &[String],
    match_path: bool,
    show_hidden: bool,
    category: Option<FileCategory>,
    results: &mut Vec<FileEntry>,
) {
    let walker = WalkDir::new(start_dir).follow_links(false).into_iter();
    for item in walker.filter_entry(|e| {
        if e.depth() == 0 {
            return true;
        }
        let name = e.file_name().to_string_lossy();
        if !show_hidden && is_hidden_name(&name) {
            return false;
        }
        PathGuard::is_within_specific_root(e.path(), root_canonical)
    }) {
        let Ok(entry) = item else {
            continue;
        };
        if entry.depth() == 0 {
            continue;
        }
        let Ok(rel_from_start) = entry.path().strip_prefix(start_dir) else {
            continue;
        };
        let rel_sub = rel_from_start.to_string_lossy().replace('\\', "/");
        let full_rel = if base_prefix.is_empty() {
            rel_sub
        } else {
            format!("{base_prefix}/{rel_sub}")
        };
        let Ok(meta) = entry.metadata() else {
            continue;
        };
        let name = entry.file_name().to_string_lossy().to_string();
        let file_entry = build_file_entry(name, full_rel, &meta, is_writable);
        if let Some(cat) = category
            && !cat.matches(&file_entry)
        {
            continue;
        }
        let norm_name = normalize_search_text(&file_entry.name);
        let norm_path = normalize_search_text(&file_entry.path);
        if matches_normalized(&norm_name, &norm_path, tokens, match_path) {
            results.push(file_entry);
        }
    }
}

pub(crate) fn build_file_entry(
    name: String,
    path: String,
    meta: &std::fs::Metadata,
    is_writable: bool,
) -> FileEntry {
    let is_dir = meta.is_dir();
    let modified_at = meta
        .modified()
        .map(DateTime::<Utc>::from)
        .unwrap_or_else(|_| Utc::now());

    if is_dir {
        FileEntry {
            name,
            path,
            is_directory: true,
            size_bytes: None,
            modified_at,
            mime_type: None,
            has_thumbnail: false,
            active_share_count: 0,
            is_writable,
        }
    } else {
        let mime_type = mime_guess::from_path(&name)
            .first_raw()
            .map(ToString::to_string);
        let has_thumbnail = has_thumbnail_support(&name);
        FileEntry {
            name,
            path,
            is_directory: false,
            size_bytes: Some(meta.len()),
            modified_at,
            mime_type,
            has_thumbnail,
            active_share_count: 0,
            is_writable,
        }
    }
}
