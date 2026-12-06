use crate::domain::errors::DomainError;
use chrono::{DateTime, Utc};
use sqlx::SqlitePool;
use sqlx::sqlite::{SqliteConnectOptions, SqliteJournalMode, SqlitePoolOptions, SqliteSynchronous};
use std::path::Path;
use std::str::FromStr;
use std::time::Duration;

pub async fn init_sqlite_pool(state_dir: &Path) -> Result<SqlitePool, DomainError> {
    tokio::fs::create_dir_all(state_dir)
        .await
        .map_err(|e| DomainError::Internal(format!("Failed to create STATE_DIR: {e}")))?;

    let db_path = state_dir.join("passerelle.db");
    let db_url = format!("sqlite://{}", db_path.display());

    let opts = SqliteConnectOptions::from_str(&db_url)
        .map_err(|e| DomainError::Internal(format!("SQLite URL error: {e}")))?
        .create_if_missing(true)
        .journal_mode(SqliteJournalMode::Wal)
        .synchronous(SqliteSynchronous::Normal)
        .busy_timeout(Duration::from_secs(5))
        .foreign_keys(true);

    let pool = SqlitePoolOptions::new()
        .max_connections(8)
        .connect_with(opts)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite connect error: {e}")))?;

    sqlx::migrate!("./migrations")
        .run(&pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite migration error: {e}")))?;

    let has_is_read_only: i64 = sqlx::query_scalar(
        "SELECT COUNT(*) FROM pragma_table_info('root_folders') WHERE name = 'is_read_only'",
    )
    .fetch_one(&pool)
    .await
    .map_err(|e| DomainError::Internal(format!("SQLite schema inspection error: {e}")))?;

    if has_is_read_only == 0 {
        sqlx::query("ALTER TABLE root_folders ADD COLUMN is_read_only INTEGER NOT NULL DEFAULT 0")
            .execute(&pool)
            .await
            .map_err(|e| {
                DomainError::Internal(format!("SQLite root_folders column migration error: {e}"))
            })?;
    }

    Ok(pool)
}

pub(crate) fn fmt_dt(dt: DateTime<Utc>) -> String {
    dt.to_rfc3339()
}

pub(crate) fn parse_dt(s: &str) -> Result<DateTime<Utc>, DomainError> {
    DateTime::parse_from_rfc3339(s)
        .map(|dt| dt.with_timezone(&Utc))
        .map_err(|e| DomainError::Internal(format!("Invalid timestamp '{s}': {e}")))
}
