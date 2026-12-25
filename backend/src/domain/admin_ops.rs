use crate::domain::errors::DomainError;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use std::net::{IpAddr, Ipv6Addr};
use uuid::Uuid;

/// Controls how client IP addresses are recorded in the audit log.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum AuditIpMode {
    #[default]
    Anonymized,
    Full,
    Off,
}

impl AuditIpMode {
    pub fn parse(raw: &str) -> Result<Self, DomainError> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "" | "anonymized" => Ok(Self::Anonymized),
            "full" => Ok(Self::Full),
            "off" | "none" | "disabled" => Ok(Self::Off),
            other => Err(DomainError::ValidationError(format!(
                "Invalid AUDIT_IP_MODE '{other}' (expected 'anonymized', 'full', or 'off')."
            ))),
        }
    }
}

/// Anonymizes or omits a client IP address according to the configured [`AuditIpMode`].
///
/// - `Anonymized`: masks IPv4 addresses to `/24` (`a.b.c.0`) and IPv6 addresses to `/48`.
/// - `Full`: preserves the full address.
/// - `Off`: always returns `None`.
pub fn anonymize_ip(ip: Option<IpAddr>, mode: AuditIpMode) -> Option<String> {
    let addr = ip?;
    match mode {
        AuditIpMode::Off => None,
        AuditIpMode::Full => Some(addr.to_string()),
        AuditIpMode::Anonymized => match addr {
            IpAddr::V4(v4) => {
                let [a, b, c, _] = v4.octets();
                Some(format!("{a}.{b}.{c}.0"))
            }
            IpAddr::V6(v6) => {
                if let Some(mapped) = v6.to_ipv4_mapped() {
                    let [a, b, c, _] = mapped.octets();
                    Some(format!("{a}.{b}.{c}.0"))
                } else {
                    let s = v6.segments();
                    Some(Ipv6Addr::new(s[0], s[1], s[2], 0, 0, 0, 0, 0).to_string())
                }
            }
        },
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AuditEvent {
    pub id: Uuid,
    pub created_at: DateTime<Utc>,
    pub event_type: String,
    pub actor_user_id: Option<Uuid>,
    pub actor_username: Option<String>,
    pub target_type: Option<String>,
    pub target_id: Option<String>,
    pub summary: String,
    pub ip_redacted: Option<String>,
    pub metadata_json: Option<String>,
}

#[derive(Debug, Clone, Default)]
pub struct AuditQuery {
    pub event_type: Option<String>,
    pub actor: Option<String>,
    pub limit: u32,
    pub cursor: Option<String>,
}

#[derive(Debug, Clone)]
pub struct AuditPage {
    pub events: Vec<AuditEvent>,
    pub next_cursor: Option<String>,
}

#[async_trait]
pub trait AuditRepository: Send + Sync {
    async fn record(&self, event: &AuditEvent) -> Result<(), DomainError>;
    async fn query(&self, query: &AuditQuery) -> Result<AuditPage, DomainError>;
    async fn purge_older_than(&self, cutoff: DateTime<Utc>) -> Result<u64, DomainError>;
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum WebhookPreset {
    Generic,
    Ntfy,
    Gotify,
    Discord,
}

impl WebhookPreset {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Generic => "generic",
            Self::Ntfy => "ntfy",
            Self::Gotify => "gotify",
            Self::Discord => "discord",
        }
    }

    pub fn parse(raw: &str) -> Result<Self, DomainError> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "generic" => Ok(Self::Generic),
            "ntfy" => Ok(Self::Ntfy),
            "gotify" => Ok(Self::Gotify),
            "discord" => Ok(Self::Discord),
            other => Err(DomainError::ValidationError(format!(
                "Invalid webhook preset '{other}' (expected 'generic', 'ntfy', 'gotify', or 'discord')."
            ))),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Webhook {
    pub id: Uuid,
    pub name: String,
    pub preset: WebhookPreset,
    pub url: String,
    pub secret: Option<String>,
    pub events: Vec<String>,
    pub is_enabled: bool,
    pub last_status: Option<u16>,
    pub last_error: Option<String>,
    pub last_triggered_at: Option<DateTime<Utc>>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Default)]
pub struct WebhookPatch {
    pub name: Option<String>,
    pub preset: Option<WebhookPreset>,
    pub url: Option<String>,
    pub secret: Option<String>,
    pub clear_secret: bool,
    pub events: Option<Vec<String>>,
    pub is_enabled: Option<bool>,
}

#[derive(Debug, Clone)]
pub struct WebhookDeliveryEvent {
    pub event_type: String,
    pub actor_username: Option<String>,
    pub target_type: Option<String>,
    pub target_id: Option<String>,
    pub summary: String,
    pub occurred_at: DateTime<Utc>,
    pub metadata_json: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WebhookTestResult {
    pub ok: bool,
    pub status_code: Option<u16>,
    pub error: Option<String>,
}

#[async_trait]
pub trait WebhookRepository: Send + Sync {
    async fn list(&self) -> Result<Vec<Webhook>, DomainError>;
    async fn list_enabled_for_event(&self, event_type: &str) -> Result<Vec<Webhook>, DomainError>;
    async fn find_by_id(&self, id: Uuid) -> Result<Option<Webhook>, DomainError>;
    async fn create(&self, webhook: &Webhook) -> Result<(), DomainError>;
    async fn update(&self, id: Uuid, patch: WebhookPatch) -> Result<Webhook, DomainError>;
    async fn record_delivery(
        &self,
        id: Uuid,
        status: Option<u16>,
        error: Option<&str>,
        triggered_at: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn delete(&self, id: Uuid) -> Result<bool, DomainError>;
}

#[async_trait]
pub trait WebhookDispatcherPort: Send + Sync {
    fn enqueue(&self, event: WebhookDeliveryEvent);
    async fn validate_url(&self, raw_url: &str) -> Result<(), DomainError>;
    async fn send_test(&self, webhook: &Webhook) -> Result<WebhookTestResult, DomainError>;
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StorageStats {
    pub db_bytes: u64,
    pub uploads_bytes: u64,
    pub thumbnails_bytes: u64,
    pub expired_or_revoked_shares_count: u64,
    pub orphan_uploads_count: u64,
    pub orphan_uploads_bytes: u64,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StorageCleanupRequest {
    #[serde(default)]
    pub purge_expired_shares: bool,
    #[serde(default)]
    pub purge_orphan_uploads: bool,
    #[serde(default)]
    pub clear_thumbnail_cache: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StorageCleanupResult {
    pub freed_bytes: u64,
    pub removed_items: u64,
}

#[async_trait]
pub trait StorageMaintenancePort: Send + Sync {
    async fn get_stats(&self, now: DateTime<Utc>) -> Result<StorageStats, DomainError>;
    async fn cleanup(
        &self,
        req: &StorageCleanupRequest,
        now: DateTime<Utc>,
    ) -> Result<StorageCleanupResult, DomainError>;
    async fn purge_expired_uploads_older_than(
        &self,
        cutoff: DateTime<Utc>,
    ) -> Result<StorageCleanupResult, DomainError>;
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::Ipv4Addr;

    #[test]
    fn anonymize_ip_masks_ipv4_and_ipv6_according_to_mode() {
        let v4 = Some(IpAddr::V4(Ipv4Addr::new(203, 0, 113, 42)));
        assert_eq!(
            anonymize_ip(v4, AuditIpMode::Anonymized).as_deref(),
            Some("203.0.113.0")
        );
        assert_eq!(
            anonymize_ip(v4, AuditIpMode::Full).as_deref(),
            Some("203.0.113.42")
        );
        assert_eq!(anonymize_ip(v4, AuditIpMode::Off), None);
        assert_eq!(anonymize_ip(None, AuditIpMode::Anonymized), None);

        let v6: IpAddr = "2001:db8:abcd:1234::5678".parse().unwrap();
        assert_eq!(
            anonymize_ip(Some(v6), AuditIpMode::Anonymized).as_deref(),
            Some("2001:db8:abcd::")
        );

        let mapped: IpAddr = "::ffff:203.0.113.99".parse().unwrap();
        assert_eq!(
            anonymize_ip(Some(mapped), AuditIpMode::Anonymized).as_deref(),
            Some("203.0.113.0")
        );
    }

    #[test]
    fn parses_audit_ip_mode_and_webhook_preset() {
        assert_eq!(AuditIpMode::parse("").unwrap(), AuditIpMode::Anonymized);
        assert_eq!(AuditIpMode::parse("FULL").unwrap(), AuditIpMode::Full);
        assert_eq!(AuditIpMode::parse("off").unwrap(), AuditIpMode::Off);
        assert!(AuditIpMode::parse("invalid").is_err());

        assert_eq!(
            WebhookPreset::parse("generic").unwrap(),
            WebhookPreset::Generic
        );
        assert_eq!(WebhookPreset::parse("NTFY").unwrap(), WebhookPreset::Ntfy);
        assert_eq!(
            WebhookPreset::parse("gotify").unwrap(),
            WebhookPreset::Gotify
        );
        assert_eq!(
            WebhookPreset::parse("discord").unwrap(),
            WebhookPreset::Discord
        );
        assert!(WebhookPreset::parse("slack").is_err());

        assert_eq!(WebhookPreset::Generic.as_str(), "generic");
        assert_eq!(WebhookPreset::Ntfy.as_str(), "ntfy");
        assert_eq!(WebhookPreset::Gotify.as_str(), "gotify");
        assert_eq!(WebhookPreset::Discord.as_str(), "discord");
    }
}
