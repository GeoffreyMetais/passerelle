use crate::domain::admin_ops::{
    Webhook, WebhookDispatcherPort, WebhookPatch, WebhookPreset, WebhookRepository,
    WebhookTestResult,
};
use crate::domain::errors::DomainError;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WebhookDto {
    pub id: Uuid,
    pub name: String,
    pub preset: WebhookPreset,
    pub url: String,
    pub has_secret: bool,
    pub events: Vec<String>,
    pub is_enabled: bool,
    pub last_status: Option<u16>,
    pub last_error: Option<String>,
    pub last_triggered_at: Option<DateTime<Utc>>,
    pub created_at: DateTime<Utc>,
}

impl From<Webhook> for WebhookDto {
    fn from(w: Webhook) -> Self {
        let has_secret = w.secret.as_deref().is_some_and(|s| !s.is_empty());
        Self {
            id: w.id,
            name: w.name,
            preset: w.preset,
            url: w.url,
            has_secret,
            events: w.events,
            is_enabled: w.is_enabled,
            last_status: w.last_status,
            last_error: w.last_error,
            last_triggered_at: w.last_triggered_at,
            created_at: w.created_at,
        }
    }
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateWebhookCommand {
    pub name: String,
    pub preset: WebhookPreset,
    pub url: String,
    pub secret: Option<String>,
    pub events: Vec<String>,
    #[serde(default = "default_true")]
    pub is_enabled: bool,
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateWebhookCommand {
    pub name: Option<String>,
    pub preset: Option<WebhookPreset>,
    pub url: Option<String>,
    pub secret: Option<String>,
    #[serde(default)]
    pub clear_secret: bool,
    pub events: Option<Vec<String>>,
    pub is_enabled: Option<bool>,
}

fn validate_events(events: &[String]) -> Result<Vec<String>, DomainError> {
    let cleaned: Vec<String> = events
        .iter()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect();
    if cleaned.is_empty() {
        return Err(DomainError::ValidationError(
            "At least one webhook event type is required.".to_string(),
        ));
    }
    Ok(cleaned)
}

#[derive(Clone)]
pub struct WebhookUseCases {
    repo: Arc<dyn WebhookRepository>,
    dispatcher: Arc<dyn WebhookDispatcherPort>,
}

impl WebhookUseCases {
    pub fn new(
        repo: Arc<dyn WebhookRepository>,
        dispatcher: Arc<dyn WebhookDispatcherPort>,
    ) -> Self {
        Self { repo, dispatcher }
    }

    pub async fn list(&self) -> Result<Vec<WebhookDto>, DomainError> {
        let items = self.repo.list().await?;
        Ok(items.into_iter().map(WebhookDto::from).collect())
    }

    pub async fn create(&self, cmd: CreateWebhookCommand) -> Result<WebhookDto, DomainError> {
        let name = cmd.name.trim().to_string();
        if name.is_empty() {
            return Err(DomainError::ValidationError(
                "Webhook name cannot be empty.".to_string(),
            ));
        }
        let url = cmd.url.trim().to_string();
        self.dispatcher.validate_url(&url).await?;
        let events = validate_events(&cmd.events)?;
        let secret = cmd
            .secret
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());

        let webhook = Webhook {
            id: Uuid::now_v7(),
            name,
            preset: cmd.preset,
            url,
            secret,
            events,
            is_enabled: cmd.is_enabled,
            last_status: None,
            last_error: None,
            last_triggered_at: None,
            created_at: Utc::now(),
        };

        self.repo.create(&webhook).await?;
        Ok(WebhookDto::from(webhook))
    }

    pub async fn update(
        &self,
        id: Uuid,
        cmd: UpdateWebhookCommand,
    ) -> Result<WebhookDto, DomainError> {
        let name = match cmd.name {
            Some(n) => {
                let trimmed = n.trim().to_string();
                if trimmed.is_empty() {
                    return Err(DomainError::ValidationError(
                        "Webhook name cannot be empty.".to_string(),
                    ));
                }
                Some(trimmed)
            }
            None => None,
        };

        let url = match cmd.url {
            Some(u) => {
                let trimmed = u.trim().to_string();
                self.dispatcher.validate_url(&trimmed).await?;
                Some(trimmed)
            }
            None => None,
        };

        let events = match cmd.events {
            Some(evs) => Some(validate_events(&evs)?),
            None => None,
        };

        let patch = WebhookPatch {
            name,
            preset: cmd.preset,
            url,
            secret: cmd.secret.map(|s| s.trim().to_string()),
            clear_secret: cmd.clear_secret,
            events,
            is_enabled: cmd.is_enabled,
        };

        let updated = self.repo.update(id, patch).await?;
        Ok(WebhookDto::from(updated))
    }

    pub async fn delete(&self, id: Uuid) -> Result<(), DomainError> {
        let deleted = self.repo.delete(id).await?;
        if !deleted {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }

    pub async fn test_webhook(&self, id: Uuid) -> Result<WebhookTestResult, DomainError> {
        let webhook = self
            .repo
            .find_by_id(id)
            .await?
            .ok_or(DomainError::NotFound)?;
        self.dispatcher.send_test(&webhook).await
    }
}
