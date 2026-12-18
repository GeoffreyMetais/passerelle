//! SQLite FTS5-backed file search index stored in a dedicated `search_index.db` file.
//!
//! Keeps RSS memory usage constant regardless of the number of indexed files by
//! streaming filesystem scans directly into a SQLite transaction and querying via
//! an external-content FTS5 trigram index (with `INSTR` fallback for 1-2 char tokens).

use crate::domain::entities::{FileCategory, FileEntry};
use crate::domain::errors::DomainError;
use crate::domain::search::normalize_search_text;
use crate::infrastructure::fs::path_guard::PathGuard;
use crate::infrastructure::fs::{has_thumbnail_support, is_hidden_name};
use chrono::{DateTime, Utc};
use sqlx::sqlite::{SqliteConnectOptions, SqliteJournalMode, SqlitePoolOptions, SqliteSynchronous};
use sqlx::{QueryBuilder, Row, Sqlite, SqlitePool};
use std::path::Path;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::time::Duration;
use tokio::sync::mpsc;
use walkdir::WalkDir;

const STREAM_CHANNEL_CAPACITY: usize = 1024;
const META_KEY_READY: &str = "is_ready";
const META_KEY_ROOTS_FINGERPRINT: &str = "roots_fingerprint";

struct ScannedEntry {
    path: String,
    norm_path: String,
    norm_name: String,
    is_directory: bool,
    size_bytes: i64,
    modified_at_secs: i64,
    modified_at_nanos: i64,
    is_hidden: bool,
    is_writable: bool,
}

#[derive(Clone)]
pub(crate) struct SqliteSearchBackend {
    pool: SqlitePool,
    is_ready: Arc<AtomicBool>,
    roots_version: Arc<AtomicU64>,
}

impl SqliteSearchBackend {
    pub(crate) async fn new(guard: &PathGuard, state_dir: &Path) -> Result<Self, DomainError> {
        tokio::fs::create_dir_all(state_dir)
            .await
            .map_err(|e| DomainError::Internal(format!("Failed to create STATE_DIR: {e}")))?;

        let db_path = state_dir.join("search_index.db");

        let opts = SqliteConnectOptions::new()
            .filename(&db_path)
            .create_if_missing(true)
            .journal_mode(SqliteJournalMode::Wal)
            .synchronous(SqliteSynchronous::Normal)
            .busy_timeout(Duration::from_secs(5))
            .pragma("cache_size", "-2000")
            .pragma("temp_store", "FILE");

        let pool = SqlitePoolOptions::new()
            .max_connections(4)
            .connect_with(opts)
            .await
            .map_err(|e| DomainError::Internal(format!("Search SQLite connect error: {e}")))?;

        init_schema(&pool).await?;

        let current_fingerprint = compute_roots_fingerprint(guard)?;
        let persisted_ready = is_persisted_index_valid(&pool, &current_fingerprint).await?;
        let current_version = guard.roots_version();

        Ok(Self {
            pool,
            is_ready: Arc::new(AtomicBool::new(persisted_ready)),
            roots_version: Arc::new(AtomicU64::new(current_version)),
        })
    }

    pub(crate) fn status(&self) -> (bool, u64) {
        (
            self.is_ready.load(Ordering::Acquire),
            self.roots_version.load(Ordering::Acquire),
        )
    }

    pub(crate) fn invalidate(&self) {
        self.is_ready.store(false, Ordering::Release);
    }

    pub(crate) async fn rebuild(&self, guard: &PathGuard) -> Result<(), DomainError> {
        let target_version = guard.roots_version();
        let fingerprint = compute_roots_fingerprint(guard)?;

        let (tx, mut rx) = mpsc::channel::<ScannedEntry>(STREAM_CHANNEL_CAPACITY);
        let scan_guard = guard.clone();
        let scan_handle =
            tokio::task::spawn_blocking(move || stream_scan_all_roots(&scan_guard, tx));

        let mut db_tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("Search SQLite begin tx error: {e}")))?;

        sqlx::query("DELETE FROM search_entries")
            .execute(&mut *db_tx)
            .await
            .map_err(|e| DomainError::Internal(format!("Search SQLite clear error: {e}")))?;

        sqlx::query("INSERT INTO search_entries_fts(search_entries_fts) VALUES('delete-all')")
            .execute(&mut *db_tx)
            .await
            .map_err(|e| DomainError::Internal(format!("Search FTS5 clear error: {e}")))?;

        while let Some(entry) = rx.recv().await {
            sqlx::query(
                "INSERT INTO search_entries (
                    path, norm_path, norm_name, is_directory, size_bytes,
                    modified_at_secs, modified_at_nanos, is_hidden, is_writable
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            )
            .bind(&entry.path)
            .bind(&entry.norm_path)
            .bind(&entry.norm_name)
            .bind(i64::from(entry.is_directory))
            .bind(entry.size_bytes)
            .bind(entry.modified_at_secs)
            .bind(entry.modified_at_nanos)
            .bind(i64::from(entry.is_hidden))
            .bind(i64::from(entry.is_writable))
            .execute(&mut *db_tx)
            .await
            .map_err(|e| DomainError::Internal(format!("Search SQLite insert error: {e}")))?;
        }

        scan_handle
            .await
            .map_err(|e| DomainError::Internal(format!("spawn_blocking index error: {e}")))??;

        sqlx::query("INSERT INTO search_entries_fts(search_entries_fts) VALUES('rebuild')")
            .execute(&mut *db_tx)
            .await
            .map_err(|e| DomainError::Internal(format!("Search FTS5 rebuild error: {e}")))?;

        sqlx::query(
            "INSERT INTO index_meta (key, value) VALUES (?, '1')
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
        )
        .bind(META_KEY_READY)
        .execute(&mut *db_tx)
        .await
        .map_err(|e| DomainError::Internal(format!("Search meta update error: {e}")))?;

        sqlx::query(
            "INSERT INTO index_meta (key, value) VALUES (?, ?)
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
        )
        .bind(META_KEY_ROOTS_FINGERPRINT)
        .bind(&fingerprint)
        .execute(&mut *db_tx)
        .await
        .map_err(|e| DomainError::Internal(format!("Search meta fingerprint error: {e}")))?;

        db_tx
            .commit()
            .await
            .map_err(|e| DomainError::Internal(format!("Search SQLite commit error: {e}")))?;

        self.roots_version.store(target_version, Ordering::Release);
        self.is_ready.store(true, Ordering::Release);
        Ok(())
    }

    pub(crate) async fn search_matches(
        &self,
        base_prefix: &str,
        tokens: &[String],
        match_path: bool,
        show_hidden: bool,
        category: Option<FileCategory>,
    ) -> Result<Vec<FileEntry>, DomainError> {
        let target_col = if match_path { "norm_path" } else { "norm_name" };
        let fts_tokens: Vec<&str> = tokens
            .iter()
            .map(String::as_str)
            .filter(|t| t.chars().count() >= 3)
            .collect();

        let mut qb: QueryBuilder<'_, Sqlite> = if fts_tokens.is_empty() {
            QueryBuilder::new(
                "SELECT e.path, e.is_directory, e.size_bytes, e.modified_at_secs, e.modified_at_nanos, e.is_writable \
                 FROM search_entries e WHERE 1=1",
            )
        } else {
            let mut builder = QueryBuilder::new(
                "SELECT e.path, e.is_directory, e.size_bytes, e.modified_at_secs, e.modified_at_nanos, e.is_writable \
                 FROM search_entries e \
                 INNER JOIN search_entries_fts f ON f.rowid = e.id \
                 WHERE search_entries_fts MATCH ",
            );
            let fts_query = build_fts5_trigram_query(target_col, &fts_tokens);
            builder.push_bind(fts_query);
            builder
        };

        if !show_hidden {
            qb.push(" AND e.is_hidden = 0");
        }

        if !base_prefix.is_empty() {
            let prefix_with_slash = format!("{base_prefix}/");
            let upper_bound = increment_last_char(&prefix_with_slash);
            qb.push(" AND e.path >= ");
            qb.push_bind(prefix_with_slash);
            qb.push(" AND e.path < ");
            qb.push_bind(upper_bound);
        }

        if let Some(cat) = category {
            if cat == FileCategory::Folder {
                qb.push(" AND e.is_directory = 1");
            } else {
                qb.push(" AND e.is_directory = 0");
            }
        }

        // Verify every token with exact substring matching (covers <3-char tokens and any FTS5 edge case).
        for token in tokens {
            if match_path {
                qb.push(" AND INSTR(e.norm_path, ");
            } else {
                qb.push(" AND INSTR(e.norm_name, ");
            }
            qb.push_bind(token.as_str());
            qb.push(") > 0");
        }

        let rows = qb
            .build()
            .fetch_all(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("Search SQLite query error: {e}")))?;

        let mut matches = Vec::with_capacity(rows.len());
        for row in rows {
            let path: String = row
                .try_get("path")
                .map_err(|e| DomainError::Internal(format!("Search row path error: {e}")))?;
            let is_dir: i64 = row.try_get("is_directory").map_err(|e| {
                DomainError::Internal(format!("Search row is_directory error: {e}"))
            })?;
            let is_dir = is_dir != 0;
            let name = path.rsplit_once('/').map_or(path.as_str(), |(_, n)| n);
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

            let size_bytes_raw: i64 = row
                .try_get("size_bytes")
                .map_err(|e| DomainError::Internal(format!("Search row size error: {e}")))?;
            let secs: i64 = row
                .try_get("modified_at_secs")
                .map_err(|e| DomainError::Internal(format!("Search row mtime secs error: {e}")))?;
            let nanos: i64 = row
                .try_get("modified_at_nanos")
                .map_err(|e| DomainError::Internal(format!("Search row mtime nanos error: {e}")))?;
            let is_writable_raw: i64 = row
                .try_get("is_writable")
                .map_err(|e| DomainError::Internal(format!("Search row writable error: {e}")))?;

            let modified_at =
                DateTime::<Utc>::from_timestamp(secs, nanos.max(0) as u32).unwrap_or_else(Utc::now);

            let has_thumbnail = !is_dir && has_thumbnail_support(name);
            let name_owned = name.to_string();

            matches.push(FileEntry {
                name: name_owned,
                path,
                is_directory: is_dir,
                size_bytes: if is_dir {
                    None
                } else {
                    Some(size_bytes_raw.max(0) as u64)
                },
                modified_at,
                mime_type: mime_raw.map(ToString::to_string),
                has_thumbnail,
                active_share_count: 0,
                is_writable: is_writable_raw != 0,
            });
        }

        Ok(matches)
    }
}

async fn init_schema(pool: &SqlitePool) -> Result<(), DomainError> {
    sqlx::query(
        "CREATE TABLE IF NOT EXISTS index_meta (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        )",
    )
    .execute(pool)
    .await
    .map_err(|e| DomainError::Internal(format!("Search SQLite schema meta error: {e}")))?;

    sqlx::query(
        "CREATE TABLE IF NOT EXISTS search_entries (
            id INTEGER PRIMARY KEY,
            path TEXT NOT NULL,
            norm_path TEXT NOT NULL,
            norm_name TEXT NOT NULL,
            is_directory INTEGER NOT NULL,
            size_bytes INTEGER NOT NULL,
            modified_at_secs INTEGER NOT NULL,
            modified_at_nanos INTEGER NOT NULL,
            is_hidden INTEGER NOT NULL,
            is_writable INTEGER NOT NULL
        )",
    )
    .execute(pool)
    .await
    .map_err(|e| DomainError::Internal(format!("Search SQLite schema entries error: {e}")))?;

    sqlx::query("CREATE INDEX IF NOT EXISTS idx_search_entries_path ON search_entries(path)")
        .execute(pool)
        .await
        .map_err(|e| {
            DomainError::Internal(format!("Search SQLite schema path index error: {e}"))
        })?;

    sqlx::query(
        "CREATE VIRTUAL TABLE IF NOT EXISTS search_entries_fts USING fts5(
            norm_name,
            norm_path,
            content='search_entries',
            content_rowid='id',
            tokenize='trigram'
        )",
    )
    .execute(pool)
    .await
    .map_err(|e| DomainError::Internal(format!("Search SQLite FTS5 schema error: {e}")))?;

    Ok(())
}

async fn is_persisted_index_valid(
    pool: &SqlitePool,
    expected_fingerprint: &str,
) -> Result<bool, DomainError> {
    let ready: Option<String> = sqlx::query_scalar("SELECT value FROM index_meta WHERE key = ?")
        .bind(META_KEY_READY)
        .fetch_optional(pool)
        .await
        .map_err(|e| DomainError::Internal(format!("Search meta read error: {e}")))?;

    if ready.as_deref() != Some("1") {
        return Ok(false);
    }

    let fp: Option<String> = sqlx::query_scalar("SELECT value FROM index_meta WHERE key = ?")
        .bind(META_KEY_ROOTS_FINGERPRINT)
        .fetch_optional(pool)
        .await
        .map_err(|e| DomainError::Internal(format!("Search meta fingerprint read error: {e}")))?;

    Ok(fp.as_deref() == Some(expected_fingerprint))
}

fn compute_roots_fingerprint(guard: &PathGuard) -> Result<String, DomainError> {
    let roots = guard.all_mounted_roots()?;
    let mut parts = Vec::with_capacity(roots.len());
    for root in roots {
        parts.push(format!(
            "{}|{}|{}",
            root.name.as_str(),
            root.canonical_path.display(),
            u8::from(root.is_writable())
        ));
    }
    Ok(parts.join("\n"))
}

fn increment_last_char(s: &str) -> String {
    let mut chars: Vec<char> = s.chars().collect();
    if let Some(last) = chars.last_mut() {
        if let Some(next) = char::from_u32(*last as u32 + 1) {
            *last = next;
        }
    }
    chars.into_iter().collect()
}

fn build_fts5_trigram_query(column: &str, tokens: &[&str]) -> String {
    tokens
        .iter()
        .map(|token| {
            let escaped = token.replace('"', "\"\"");
            format!("{column} : \"{escaped}\"")
        })
        .collect::<Vec<_>>()
        .join(" AND ")
}

fn make_scanned_entry(
    path: String,
    is_directory: bool,
    size_bytes: u64,
    modified_at: DateTime<Utc>,
    is_hidden: bool,
    is_writable: bool,
) -> ScannedEntry {
    let norm_path = normalize_search_text(&path);
    let norm_name = norm_path
        .rsplit_once('/')
        .map_or(norm_path.as_str(), |(_, n)| n)
        .to_string();
    ScannedEntry {
        path,
        norm_path,
        norm_name,
        is_directory,
        size_bytes: i64::try_from(size_bytes).unwrap_or(i64::MAX),
        modified_at_secs: modified_at.timestamp(),
        modified_at_nanos: i64::from(modified_at.timestamp_subsec_nanos()),
        is_hidden,
        is_writable,
    }
}

fn stream_scan_all_roots(
    guard: &PathGuard,
    tx: mpsc::Sender<ScannedEntry>,
) -> Result<(), DomainError> {
    let roots = guard.all_mounted_roots()?;
    let is_virtual = roots.len() > 1;

    for root in roots {
        let is_writable = root.is_writable();
        let base_prefix = if is_virtual {
            let root_name = root.name.as_str().to_string();
            let modified_at = std::fs::metadata(&root.canonical_path)
                .ok()
                .and_then(|m| m.modified().ok())
                .map(DateTime::<Utc>::from)
                .unwrap_or_else(Utc::now);
            let entry = make_scanned_entry(
                root_name.clone(),
                true,
                0,
                modified_at,
                is_hidden_name(&root_name),
                is_writable,
            );
            if tx.blocking_send(entry).is_err() {
                return Ok(());
            }
            root_name
        } else {
            String::new()
        };

        let walker = WalkDir::new(&root.canonical_path)
            .follow_links(false)
            .into_iter();
        for item in walker.filter_entry(|e| {
            if e.depth() == 0 {
                return true;
            }
            PathGuard::is_within_specific_root(e.path(), &root.canonical_path)
        }) {
            let Ok(entry) = item else {
                continue;
            };
            if entry.depth() == 0 {
                continue;
            }
            let Ok(rel_from_start) = entry.path().strip_prefix(&root.canonical_path) else {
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
            let scanned = make_scanned_entry(
                full_rel,
                is_dir,
                size_bytes,
                modified_at,
                is_hidden,
                is_writable,
            );
            if tx.blocking_send(scanned).is_err() {
                return Ok(());
            }
        }
    }

    Ok(())
}
