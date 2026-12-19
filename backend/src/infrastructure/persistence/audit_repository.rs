use super::db::parse_dt;
use crate::domain::admin_ops::{AuditEvent, AuditPage, AuditQuery, AuditRepository};
use crate::domain::errors::DomainError;
use async_trait::async_trait;
use chrono::{DateTime, SecondsFormat, Utc};
use sqlx::{FromRow, QueryBuilder, Sqlite, SqlitePool};
use uuid::Uuid;

const DEFAULT_AUDIT_LIMIT: u32 = 50;
const MAX_AUDIT_LIMIT: u32 = 200;

fn fmt_audit_dt(dt: DateTime<Utc>) -> String {
    dt.to_rfc3339_opts(SecondsFormat::Micros, true)
}

fn parse_cursor(raw: &str) -> Result<(String, String), DomainError> {
    let Some((ts, id)) = raw.split_once('|') else {
        return Err(DomainError::ValidationError(
            "Invalid audit cursor format.".to_string(),
        ));
    };
    let parsed_ts = parse_dt(ts).map_err(|_| {
        DomainError::ValidationError("Invalid timestamp in audit cursor.".to_string())
    })?;
    let parsed_id = Uuid::parse_str(id)
        .map_err(|_| DomainError::ValidationError("Invalid UUID in audit cursor.".to_string()))?;
    Ok((fmt_audit_dt(parsed_ts), parsed_id.to_string()))
}

#[derive(FromRow)]
struct AuditEventRow {
    id: String,
    created_at: String,
    event_type: String,
    actor_user_id: Option<String>,
    actor_username: Option<String>,
    target_type: Option<String>,
    target_id: Option<String>,
    summary: String,
    ip_redacted: Option<String>,
    metadata_json: Option<String>,
}

impl TryFrom<AuditEventRow> for AuditEvent {
    type Error = DomainError;

    fn try_from(row: AuditEventRow) -> Result<Self, Self::Error> {
        let id = Uuid::parse_str(&row.id)
            .map_err(|e| DomainError::Internal(format!("Invalid audit event UUID: {e}")))?;
        let created_at = parse_dt(&row.created_at)?;
        let actor_user_id = row
            .actor_user_id
            .as_deref()
            .map(Uuid::parse_str)
            .transpose()
            .map_err(|e| DomainError::Internal(format!("Invalid audit actor UUID: {e}")))?;

        Ok(AuditEvent {
            id,
            created_at,
            event_type: row.event_type,
            actor_user_id,
            actor_username: row.actor_username,
            target_type: row.target_type,
            target_id: row.target_id,
            summary: row.summary,
            ip_redacted: row.ip_redacted,
            metadata_json: row.metadata_json,
        })
    }
}

#[derive(Clone)]
pub struct SqliteAuditRepository {
    pool: SqlitePool,
}

impl SqliteAuditRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl AuditRepository for SqliteAuditRepository {
    async fn record(&self, event: &AuditEvent) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            INSERT INTO audit_events (
                id, created_at, event_type, actor_user_id, actor_username,
                target_type, target_id, summary, ip_redacted, metadata_json
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(event.id.to_string())
        .bind(fmt_audit_dt(event.created_at))
        .bind(&event.event_type)
        .bind(event.actor_user_id.map(|id| id.to_string()))
        .bind(&event.actor_username)
        .bind(&event.target_type)
        .bind(&event.target_id)
        .bind(&event.summary)
        .bind(&event.ip_redacted)
        .bind(&event.metadata_json)
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite audit insert error: {e}")))?;

        Ok(())
    }

    async fn query(&self, query: &AuditQuery) -> Result<AuditPage, DomainError> {
        let limit = if query.limit == 0 {
            DEFAULT_AUDIT_LIMIT
        } else {
            query.limit.clamp(1, MAX_AUDIT_LIMIT)
        };
        let fetch_limit = i64::from(limit) + 1;

        let mut qb: QueryBuilder<'_, Sqlite> = QueryBuilder::new(
            "SELECT id, created_at, event_type, actor_user_id, actor_username, \
             target_type, target_id, summary, ip_redacted, metadata_json \
             FROM audit_events WHERE 1=1",
        );

        if let Some(event_type) = query.event_type.as_deref().filter(|s| !s.trim().is_empty()) {
            qb.push(" AND event_type = ");
            qb.push_bind(event_type.trim());
        }

        if let Some(actor) = query.actor.as_deref().filter(|s| !s.trim().is_empty()) {
            qb.push(" AND actor_username = ");
            qb.push_bind(actor.trim());
        }

        if let Some(raw_cursor) = query.cursor.as_deref().filter(|s| !s.trim().is_empty()) {
            let (ts, id) = parse_cursor(raw_cursor.trim())?;
            qb.push(" AND (created_at < ");
            qb.push_bind(ts.clone());
            qb.push(" OR (created_at = ");
            qb.push_bind(ts);
            qb.push(" AND id < ");
            qb.push_bind(id);
            qb.push("))");
        }

        qb.push(" ORDER BY created_at DESC, id DESC LIMIT ");
        qb.push_bind(fetch_limit);

        let rows: Vec<AuditEventRow> = qb
            .build_query_as()
            .fetch_all(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("SQLite audit query error: {e}")))?;

        let has_more = rows.len() > limit as usize;
        let mut events: Vec<AuditEvent> = rows
            .into_iter()
            .take(limit as usize)
            .map(AuditEvent::try_from)
            .collect::<Result<_, _>>()?;

        let next_cursor = if has_more {
            events
                .last()
                .map(|last| format!("{}|{}", fmt_audit_dt(last.created_at), last.id))
        } else {
            None
        };

        // Preserve order as returned (newest first).
        events.shrink_to_fit();

        Ok(AuditPage {
            events,
            next_cursor,
        })
    }

    async fn purge_older_than(&self, cutoff: DateTime<Utc>) -> Result<u64, DomainError> {
        let res = sqlx::query("DELETE FROM audit_events WHERE created_at < ?")
            .bind(fmt_audit_dt(cutoff))
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("SQLite audit purge error: {e}")))?;
        Ok(res.rows_affected())
    }
}
