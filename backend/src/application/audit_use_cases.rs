use crate::domain::admin_ops::{
    AuditEvent, AuditIpMode, AuditQuery, AuditRepository, WebhookDeliveryEvent,
    WebhookDispatcherPort, anonymize_ip,
};
use crate::domain::errors::DomainError;
use chrono::{DateTime, Duration, Utc};
use serde::Serialize;
use serde_json::Value;
use std::net::IpAddr;
use std::sync::Arc;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuditEventDto {
    pub id: Uuid,
    pub created_at: DateTime<Utc>,
    pub event_type: String,
    pub actor_user_id: Option<Uuid>,
    pub actor_username: Option<String>,
    pub target_type: Option<String>,
    pub target_id: Option<String>,
    pub summary: String,
    pub ip_redacted: Option<String>,
    pub metadata: Option<Value>,
}

impl From<AuditEvent> for AuditEventDto {
    fn from(event: AuditEvent) -> Self {
        let metadata = event
            .metadata_json
            .as_deref()
            .and_then(|raw| serde_json::from_str::<Value>(raw).ok());
        Self {
            id: event.id,
            created_at: event.created_at,
            event_type: event.event_type,
            actor_user_id: event.actor_user_id,
            actor_username: event.actor_username,
            target_type: event.target_type,
            target_id: event.target_id,
            summary: event.summary,
            ip_redacted: event.ip_redacted,
            metadata,
        }
    }
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AuditPageDto {
    pub events: Vec<AuditEventDto>,
    pub next_cursor: Option<String>,
}

#[derive(Debug, Clone)]
pub struct AuditRecordInput {
    pub event_type: String,
    pub actor_user_id: Option<Uuid>,
    pub actor_username: Option<String>,
    pub target_type: Option<String>,
    pub target_id: Option<String>,
    pub summary: String,
    pub client_ip: Option<IpAddr>,
    pub metadata: Option<Value>,
}

#[derive(Clone)]
pub struct AuditUseCases {
    repo: Arc<dyn AuditRepository>,
    webhooks: Arc<dyn WebhookDispatcherPort>,
    ip_mode: AuditIpMode,
}

impl AuditUseCases {
    pub fn new(
        repo: Arc<dyn AuditRepository>,
        webhooks: Arc<dyn WebhookDispatcherPort>,
        ip_mode: AuditIpMode,
    ) -> Self {
        Self {
            repo,
            webhooks,
            ip_mode,
        }
    }

    /// Asynchronously persists an audit event and enqueues matching outgoing webhooks
    /// without blocking the caller's HTTP response.
    pub fn record_async(&self, input: AuditRecordInput) {
        let now = Utc::now();
        let ip_redacted = anonymize_ip(input.client_ip, self.ip_mode);
        let metadata_json = input
            .metadata
            .as_ref()
            .and_then(|v| serde_json::to_string(v).ok());

        let event = AuditEvent {
            id: Uuid::now_v7(),
            created_at: now,
            event_type: input.event_type.clone(),
            actor_user_id: input.actor_user_id,
            actor_username: input.actor_username.clone(),
            target_type: input.target_type.clone(),
            target_id: input.target_id.clone(),
            summary: input.summary.clone(),
            ip_redacted,
            metadata_json: metadata_json.clone(),
        };

        let webhook_event = WebhookDeliveryEvent {
            event_type: input.event_type,
            actor_username: input.actor_username,
            target_type: input.target_type,
            target_id: input.target_id,
            summary: input.summary,
            occurred_at: now,
            metadata_json,
        };
        self.webhooks.enqueue(webhook_event);

        let repo = self.repo.clone();
        tokio::spawn(async move {
            if let Err(err) = repo.record(&event).await {
                tracing::warn!(
                    error = %err,
                    event_type = %event.event_type,
                    "Failed to persist audit event"
                );
            }
        });
    }

    pub async fn query(&self, query: AuditQuery) -> Result<AuditPageDto, DomainError> {
        let page = self.repo.query(&query).await?;
        Ok(AuditPageDto {
            events: page.events.into_iter().map(AuditEventDto::from).collect(),
            next_cursor: page.next_cursor,
        })
    }

    pub async fn purge_older_than_days(&self, retention_days: u64) -> Result<u64, DomainError> {
        if retention_days == 0 {
            return Ok(0);
        }
        let days = i64::try_from(retention_days).unwrap_or(i64::MAX / 2);
        let cutoff = Utc::now() - Duration::days(days);
        self.repo.purge_older_than(cutoff).await
    }
}
