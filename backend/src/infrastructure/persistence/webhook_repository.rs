use super::db::{fmt_dt, parse_dt};
use crate::domain::admin_ops::{Webhook, WebhookPatch, WebhookPreset, WebhookRepository};
use crate::domain::errors::DomainError;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use uuid::Uuid;

#[derive(FromRow)]
struct WebhookRow {
    id: String,
    name: String,
    preset: String,
    url: String,
    secret: Option<String>,
    events_json: String,
    is_enabled: i64,
    last_status: Option<i64>,
    last_error: Option<String>,
    last_triggered_at: Option<String>,
    created_at: String,
}

impl TryFrom<WebhookRow> for Webhook {
    type Error = DomainError;

    fn try_from(row: WebhookRow) -> Result<Self, Self::Error> {
        let id = Uuid::parse_str(&row.id)
            .map_err(|e| DomainError::Internal(format!("Invalid webhook UUID: {e}")))?;
        let preset = WebhookPreset::parse(&row.preset)
            .map_err(|e| DomainError::Internal(format!("Invalid webhook preset in DB: {e}")))?;
        let events: Vec<String> = serde_json::from_str(&row.events_json)
            .map_err(|e| DomainError::Internal(format!("Invalid webhook events JSON: {e}")))?;
        let last_status = row.last_status.and_then(|v| u16::try_from(v).ok());
        let last_triggered_at = row.last_triggered_at.as_deref().map(parse_dt).transpose()?;
        let created_at = parse_dt(&row.created_at)?;

        Ok(Webhook {
            id,
            name: row.name,
            preset,
            url: row.url,
            secret: row.secret,
            events,
            is_enabled: row.is_enabled != 0,
            last_status,
            last_error: row.last_error,
            last_triggered_at,
            created_at,
        })
    }
}

macro_rules! webhook_select_sql {
    ($suffix:literal) => {
        concat!(
            "SELECT id, name, preset, url, secret, events_json, is_enabled, \
             last_status, last_error, last_triggered_at, created_at \
             FROM webhooks ",
            $suffix
        )
    };
}

#[derive(Clone)]
pub struct SqliteWebhookRepository {
    pool: SqlitePool,
}

impl SqliteWebhookRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl WebhookRepository for SqliteWebhookRepository {
    async fn list(&self) -> Result<Vec<Webhook>, DomainError> {
        let rows: Vec<WebhookRow> =
            sqlx::query_as(webhook_select_sql!("ORDER BY created_at DESC, id DESC"))
                .fetch_all(&self.pool)
                .await
                .map_err(|e| DomainError::Internal(format!("SQLite webhook list error: {e}")))?;

        rows.into_iter().map(Webhook::try_from).collect()
    }

    async fn list_enabled_for_event(&self, event_type: &str) -> Result<Vec<Webhook>, DomainError> {
        let rows: Vec<WebhookRow> = sqlx::query_as(webhook_select_sql!(
            "WHERE is_enabled = 1 ORDER BY created_at ASC"
        ))
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite webhook query error: {e}")))?;

        let mut matching = Vec::new();
        for row in rows {
            let webhook = Webhook::try_from(row)?;
            if webhook
                .events
                .iter()
                .any(|ev| ev == "*" || ev == event_type)
            {
                matching.push(webhook);
            }
        }
        Ok(matching)
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<Webhook>, DomainError> {
        let row: Option<WebhookRow> = sqlx::query_as(webhook_select_sql!("WHERE id = ?"))
            .bind(id.to_string())
            .fetch_optional(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("SQLite webhook find error: {e}")))?;

        row.map(Webhook::try_from).transpose()
    }

    async fn create(&self, webhook: &Webhook) -> Result<(), DomainError> {
        let events_json = serde_json::to_string(&webhook.events)
            .map_err(|e| DomainError::Internal(format!("JSON error: {e}")))?;

        sqlx::query(
            r#"
            INSERT INTO webhooks (
                id, name, preset, url, secret, events_json, is_enabled,
                last_status, last_error, last_triggered_at, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(webhook.id.to_string())
        .bind(&webhook.name)
        .bind(webhook.preset.as_str())
        .bind(&webhook.url)
        .bind(&webhook.secret)
        .bind(events_json)
        .bind(i64::from(webhook.is_enabled))
        .bind(webhook.last_status.map(i64::from))
        .bind(&webhook.last_error)
        .bind(webhook.last_triggered_at.map(fmt_dt))
        .bind(fmt_dt(webhook.created_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite webhook insert error: {e}")))?;

        Ok(())
    }

    async fn update(&self, id: Uuid, patch: WebhookPatch) -> Result<Webhook, DomainError> {
        let mut current = self.find_by_id(id).await?.ok_or(DomainError::NotFound)?;

        if let Some(name) = patch.name {
            current.name = name;
        }
        if let Some(preset) = patch.preset {
            current.preset = preset;
        }
        if let Some(url) = patch.url {
            current.url = url;
        }
        if patch.clear_secret {
            current.secret = None;
        } else if let Some(secret) = patch.secret {
            current.secret = if secret.is_empty() {
                None
            } else {
                Some(secret)
            };
        }
        if let Some(events) = patch.events {
            current.events = events;
        }
        if let Some(is_enabled) = patch.is_enabled {
            current.is_enabled = is_enabled;
        }

        let events_json = serde_json::to_string(&current.events)
            .map_err(|e| DomainError::Internal(format!("JSON error: {e}")))?;

        sqlx::query(
            r#"
            UPDATE webhooks
            SET name = ?, preset = ?, url = ?, secret = ?, events_json = ?, is_enabled = ?
            WHERE id = ?
            "#,
        )
        .bind(&current.name)
        .bind(current.preset.as_str())
        .bind(&current.url)
        .bind(&current.secret)
        .bind(events_json)
        .bind(i64::from(current.is_enabled))
        .bind(id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite webhook update error: {e}")))?;

        Ok(current)
    }

    async fn record_delivery(
        &self,
        id: Uuid,
        status: Option<u16>,
        error: Option<&str>,
        triggered_at: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            UPDATE webhooks
            SET last_status = ?, last_error = ?, last_triggered_at = ?
            WHERE id = ?
            "#,
        )
        .bind(status.map(i64::from))
        .bind(error)
        .bind(fmt_dt(triggered_at))
        .bind(id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite webhook delivery update error: {e}")))?;

        Ok(())
    }

    async fn delete(&self, id: Uuid) -> Result<bool, DomainError> {
        let res = sqlx::query("DELETE FROM webhooks WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("SQLite webhook delete error: {e}")))?;
        Ok(res.rows_affected() > 0)
    }
}
