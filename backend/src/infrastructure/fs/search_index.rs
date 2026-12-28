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

const FLAG_IS_DIRECTORY: u8 = 1 << 0;
const FLAG_IS_HIDDEN: u8 = 1 << 1;
const FLAG_IS_WRITABLE: u8 = 1 << 2;

#[derive(Debug, Clone, Copy)]
struct CompactEntry {
    path_end: u32,
    norm_end: u32,
    size_bytes: u64,
    modified_at_secs: i64,
    modified_at_nanos: u32,
    flags: u8,
}

impl CompactEntry {
    fn is_directory(self) -> bool {
        (self.flags & FLAG_IS_DIRECTORY) != 0
    }

    fn is_hidden(self) -> bool {
        (self.flags & FLAG_IS_HIDDEN) != 0
    }

    fn is_writable(self) -> bool {
        (self.flags & FLAG_IS_WRITABLE) != 0
    }
}

/// Contiguous arena storage for indexed filesystem entries.
///
/// Packs all raw paths, normalized paths, and fixed-size metadata into three contiguous
/// buffers instead of allocating multiple heap `String`s per file, reducing RSS and
/// allowing the OS to immediately reclaim memory on swap or invalidation.
#[derive(Debug, Default)]
struct CompactIndex {
    entries: Vec<CompactEntry>,
    paths_buf: String,
    norm_paths_buf: String,
}

impl CompactIndex {
    fn push(
        &mut self,
        path: &str,
        is_directory: bool,
        size_bytes: u64,
        modified_at: DateTime<Utc>,
        is_hidden: bool,
        is_writable: bool,
    ) {
        let norm_path = normalize_search_text(path);
        let Ok(path_end) = u32::try_from(self.paths_buf.len().saturating_add(path.len())) else {
            return;
        };
        let Ok(norm_end) = u32::try_from(self.norm_paths_buf.len().saturating_add(norm_path.len()))
        else {
            return;
        };

        self.paths_buf.push_str(path);
        self.norm_paths_buf.push_str(&norm_path);

        let mut flags = 0u8;
        if is_directory {
            flags |= FLAG_IS_DIRECTORY;
        }
        if is_hidden {
            flags |= FLAG_IS_HIDDEN;
        }
        if is_writable {
            flags |= FLAG_IS_WRITABLE;
        }

        self.entries.push(CompactEntry {
            path_end,
            norm_end,
            size_bytes,
            modified_at_secs: modified_at.timestamp(),
            modified_at_nanos: modified_at.timestamp_subsec_nanos(),
            flags,
        });
    }

    fn shrink_to_fit(&mut self) {
        self.entries.shrink_to_fit();
        self.paths_buf.shrink_to_fit();
        self.norm_paths_buf.shrink_to_fit();
    }

    fn allocated_bytes(&self) -> usize {
        self.entries
            .capacity()
            .saturating_mul(std::mem::size_of::<CompactEntry>())
            .saturating_add(self.paths_buf.capacity())
            .saturating_add(self.norm_paths_buf.capacity())
    }

    fn search_matches(
        &self,
        base_prefix: &str,
        tokens: &[String],
        match_path: bool,
        show_hidden: bool,
        category: Option<FileCategory>,
    ) -> Vec<FileEntry> {
        let mut matches = Vec::new();
        let mut path_start = 0usize;
        let mut norm_start = 0usize;

        for &item in &self.entries {
            let path_end = item.path_end as usize;
            let norm_end = item.norm_end as usize;
            let path = self.paths_buf.get(path_start..path_end).unwrap_or("");
            let norm_path = self.norm_paths_buf.get(norm_start..norm_end).unwrap_or("");
            path_start = path_end;
            norm_start = norm_end;

            if !show_hidden && item.is_hidden() {
                continue;
            }
            if !is_under_base_path(path, base_prefix) {
                continue;
            }

            let norm_name = norm_path.rsplit_once('/').map_or(norm_path, |(_, n)| n);
            if !matches_normalized(norm_name, norm_path, tokens, match_path) {
                continue;
            }

            let name = path.rsplit_once('/').map_or(path, |(_, n)| n);
            let is_dir = item.is_directory();
            let mime_raw = if is_dir {
                None
            } else {
                mime_guess::from_path(name).first_raw()
            };

            if let Some(cat) = category
                && !cat.matches_parts(name, is_dir, mime_raw)
            {
                continue;
            }

            let modified_at =
                DateTime::<Utc>::from_timestamp(item.modified_at_secs, item.modified_at_nanos)
                    .unwrap_or_else(Utc::now);

            matches.push(FileEntry {
                name: name.to_string(),
                path: path.to_string(),
                is_directory: is_dir,
                size_bytes: if is_dir { None } else { Some(item.size_bytes) },
                modified_at,
                mime_type: mime_raw.map(ToString::to_string),
                has_thumbnail: !is_dir && has_thumbnail_support(name),
                active_share_count: 0,
                is_writable: item.is_writable(),
            });
        }

        matches
    }
}

#[derive(Debug, Default)]
struct IndexState {
    index: CompactIndex,
    roots_version: u64,
    is_ready: bool,
}

#[derive(Clone)]
enum SearchIndexBackend {
    Memory(Arc<RwLock<IndexState>>),
    Sqlite(super::sqlite_search_index::SqliteSearchBackend),
}

#[derive(Clone)]
pub struct SearchIndex {
    guard: PathGuard,
    backend: SearchIndexBackend,
    rebuild_lock: Arc<tokio::sync::Mutex<()>>,
}

impl SearchIndex {
    pub fn new(guard: PathGuard) -> Self {
        Self {
            guard,
            backend: SearchIndexBackend::Memory(Arc::new(RwLock::new(IndexState::default()))),
            rebuild_lock: Arc::new(tokio::sync::Mutex::new(())),
        }
    }

    pub async fn new_sqlite(guard: PathGuard, state_dir: &Path) -> Result<Self, DomainError> {
        let sqlite =
            super::sqlite_search_index::SqliteSearchBackend::new(&guard, state_dir).await?;
        Ok(Self {
            guard,
            backend: SearchIndexBackend::Sqlite(sqlite),
            rebuild_lock: Arc::new(tokio::sync::Mutex::new(())),
        })
    }

    /// Returns the total heap capacity currently allocated by the in-memory index buffers.
    pub fn allocated_bytes(&self) -> usize {
        match &self.backend {
            SearchIndexBackend::Memory(state) => {
                state.read().map(|s| s.index.allocated_bytes()).unwrap_or(0)
            }
            SearchIndexBackend::Sqlite(_) => 0,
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

    /// Invalidates the search index and immediately frees any in-memory buffers.
    pub fn invalidate(&self) {
        match &self.backend {
            SearchIndexBackend::Memory(state) => {
                let old_index = if let Ok(mut s) = state.write() {
                    s.is_ready = false;
                    Some(std::mem::take(&mut s.index))
                } else {
                    None
                };
                drop(old_index);
            }
            SearchIndexBackend::Sqlite(sqlite) => {
                sqlite.invalidate();
            }
        }
    }

    /// Rebuilds the entire search index across all currently mounted roots.
    pub async fn rebuild(&self) -> Result<(), DomainError> {
        let _lock = self.rebuild_lock.lock().await;
        match &self.backend {
            SearchIndexBackend::Memory(state) => {
                let guard = self.guard.clone();
                let target_version = guard.roots_version();

                let built = tokio::task::spawn_blocking(move || scan_all_roots(&guard))
                    .await
                    .map_err(|e| {
                        DomainError::Internal(format!("spawn_blocking index error: {e}"))
                    })??;

                let old_index = {
                    let mut s = state.write().map_err(|_| {
                        DomainError::Internal("SearchIndex lock poisoned".to_string())
                    })?;
                    s.roots_version = target_version;
                    s.is_ready = true;
                    std::mem::replace(&mut s.index, built)
                };
                // Drop old contiguous buffers outside the write lock so pages can be unmapped immediately.
                drop(old_index);
                Ok(())
            }
            SearchIndexBackend::Sqlite(sqlite) => sqlite.rebuild(&self.guard).await,
        }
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
        let (is_ready, indexed_version) = match &self.backend {
            SearchIndexBackend::Memory(state) => {
                let s = state
                    .read()
                    .map_err(|_| DomainError::Internal("SearchIndex lock poisoned".to_string()))?;
                (s.is_ready, s.roots_version)
            }
            SearchIndexBackend::Sqlite(sqlite) => sqlite.status(),
        };

        if refresh || (is_ready && indexed_version != current_roots_version) {
            self.rebuild().await?;
        }

        let (tokens, match_path) = tokenize_query(query);
        if tokens.is_empty() {
            return Ok(Vec::new());
        }

        // Fast path: serve directly from the configured search index backend.
        let from_index = match &self.backend {
            SearchIndexBackend::Memory(state) => {
                let s = state
                    .read()
                    .map_err(|_| DomainError::Internal("SearchIndex lock poisoned".to_string()))?;
                if s.is_ready && s.roots_version == self.guard.roots_version() {
                    Some(s.index.search_matches(
                        base_path.as_str(),
                        &tokens,
                        match_path,
                        show_hidden,
                        category,
                    ))
                } else {
                    None
                }
            }
            SearchIndexBackend::Sqlite(sqlite) => {
                let (ready, version) = sqlite.status();
                if ready && version == self.guard.roots_version() {
                    Some(
                        sqlite
                            .search_matches(
                                base_path.as_str(),
                                &tokens,
                                match_path,
                                show_hidden,
                                category,
                            )
                            .await?,
                    )
                } else {
                    None
                }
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

fn scan_all_roots(guard: &PathGuard) -> Result<CompactIndex, DomainError> {
    let roots = guard.all_mounted_roots()?;
    let is_virtual = roots.len() > 1;
    let mut index = CompactIndex::default();

    for root in roots {
        let is_writable = root.is_writable();
        let base_prefix = if is_virtual {
            let root_name = root.name.as_str().to_string();
            let modified_at = std::fs::metadata(&root.canonical_path)
                .ok()
                .and_then(|m| m.modified().ok())
                .map(DateTime::<Utc>::from)
                .unwrap_or_else(Utc::now);
            index.push(
                &root_name,
                true,
                0,
                modified_at,
                is_hidden_name(&root_name),
                is_writable,
            );
            root_name
        } else {
            String::new()
        };

        index_directory_tree(
            &root.canonical_path,
            &root.canonical_path,
            &base_prefix,
            is_writable,
            &mut index,
        );
    }

    index.shrink_to_fit();
    Ok(index)
}

fn index_directory_tree(
    start_dir: &Path,
    root_canonical: &Path,
    base_prefix: &str,
    is_writable: bool,
    out: &mut CompactIndex,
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
        let is_dir = meta.is_dir();
        let modified_at = meta
            .modified()
            .map(DateTime::<Utc>::from)
            .unwrap_or_else(|_| Utc::now());
        let size_bytes = if is_dir { 0 } else { meta.len() };
        out.push(
            &full_rel,
            is_dir,
            size_bytes,
            modified_at,
            is_hidden,
            is_writable,
        );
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
        let Ok(meta) = std::fs::symlink_metadata(entry.path()) else {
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

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::TempDir;

    #[tokio::test]
    async fn invalidate_releases_allocated_memory_and_rebuild_restores_search() {
        let data_dir = TempDir::new().unwrap();
        let nested = data_dir.path().join("Photos").join("Été 2025");
        std::fs::create_dir_all(&nested).unwrap();
        std::fs::write(nested.join("Plage_Été.jpg"), vec![0u8; 2048]).unwrap();
        std::fs::write(nested.join(".secret.jpg"), vec![0u8; 512]).unwrap();

        let guard = PathGuard::new(data_dir.path()).unwrap();
        let index = SearchIndex::new(guard);
        index.rebuild().await.unwrap();

        assert!(index.allocated_bytes() > 0);

        let root = RelativeFilePath::root();
        let visible = index
            .search(&root, "plage ete", false, Some(FileCategory::Image), false)
            .await
            .unwrap();
        assert_eq!(visible.len(), 1);
        assert_eq!(visible[0].name, "Plage_Été.jpg");
        assert_eq!(visible[0].path, "Photos/Été 2025/Plage_Été.jpg");
        assert_eq!(visible[0].size_bytes, Some(2048));
        assert!(visible[0].has_thumbnail);
        assert_eq!(visible[0].mime_type.as_deref(), Some("image/jpeg"));

        // Hidden files excluded when show_hidden = false, included when show_hidden = true
        let hidden_excluded = index
            .search(&root, "secret", false, None, false)
            .await
            .unwrap();
        assert!(hidden_excluded.is_empty());

        let hidden_included = index
            .search(&root, "secret", true, None, false)
            .await
            .unwrap();
        assert_eq!(hidden_included.len(), 1);

        // Path-based search with '/'
        let by_path = index
            .search(&root, "photos/ete plage", false, None, false)
            .await
            .unwrap();
        assert_eq!(by_path.len(), 1);

        // Invalidate must free allocated buffers (0 bytes retained)
        index.invalidate();
        assert_eq!(index.allocated_bytes(), 0);
    }

    #[tokio::test]
    async fn sqlite_search_index_supports_full_search_short_tokens_and_persistence() {
        let data_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();
        let nested = data_dir.path().join("Photos").join("Été 2025");
        std::fs::create_dir_all(&nested).unwrap();
        std::fs::write(nested.join("Plage_Été.jpg"), vec![0u8; 2048]).unwrap();
        std::fs::write(nested.join("cv.pdf"), vec![0u8; 1024]).unwrap();
        std::fs::write(nested.join(".secret.jpg"), vec![0u8; 512]).unwrap();

        let guard = PathGuard::new(data_dir.path()).unwrap();
        let index = SearchIndex::new_sqlite(guard.clone(), state_dir.path())
            .await
            .unwrap();
        index.rebuild().await.unwrap();

        // SQLite index holds 0 in-memory arena bytes
        assert_eq!(index.allocated_bytes(), 0);
        assert!(state_dir.path().join("search_index.db").exists());

        let root = RelativeFilePath::root();
        let visible = index
            .search(&root, "plage ete", false, Some(FileCategory::Image), false)
            .await
            .unwrap();
        assert_eq!(visible.len(), 1);
        assert_eq!(visible[0].name, "Plage_Été.jpg");
        assert_eq!(visible[0].size_bytes, Some(2048));
        assert!(visible[0].has_thumbnail);

        // Short (<3 chars) token fallback
        let short = index
            .search(&root, "cv", false, Some(FileCategory::Document), false)
            .await
            .unwrap();
        assert_eq!(short.len(), 1);
        assert_eq!(short[0].name, "cv.pdf");

        // Path search with '/' and base_path scoping
        let sub = RelativeFilePath::parse("Photos").unwrap();
        let by_path = index
            .search(&sub, "photos/ete plage", false, None, false)
            .await
            .unwrap();
        assert_eq!(by_path.len(), 1);

        // Hidden file filtering
        assert!(
            index
                .search(&root, "secret", false, None, false)
                .await
                .unwrap()
                .is_empty()
        );
        assert_eq!(
            index
                .search(&root, "secret", true, None, false)
                .await
                .unwrap()
                .len(),
            1
        );

        // Reopening a fresh SQLite index on the same state_dir serves persisted entries immediately
        let reopened = SearchIndex::new_sqlite(guard, state_dir.path())
            .await
            .unwrap();
        let persisted = reopened
            .search(&root, "plage ete", false, None, false)
            .await
            .unwrap();
        assert_eq!(persisted.len(), 1);
        assert_eq!(persisted[0].name, "Plage_Été.jpg");

        // Refresh picks up new files on disk
        std::fs::write(nested.join("soleil_été.txt"), b"sun").unwrap();
        let refreshed = reopened
            .search(&root, "soleil", false, None, true)
            .await
            .unwrap();
        assert_eq!(refreshed.len(), 1);
        assert_eq!(refreshed[0].name, "soleil_été.txt");
    }
}
