use crate::domain::admin_ops::{
    Webhook, WebhookDeliveryEvent, WebhookDispatcherPort, WebhookPreset, WebhookRepository,
    WebhookTestResult,
};
use crate::domain::errors::DomainError;
use async_trait::async_trait;
use chrono::{SecondsFormat, Utc};
use hmac::{Hmac, KeyInit, Mac};
use reqwest::redirect::Policy;
use reqwest::{Client, Url};
use serde_json::{Value, json};
use sha2::Sha256;
use std::net::IpAddr;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::mpsc;

type HmacSha256 = Hmac<Sha256>;

const WEBHOOK_QUEUE_CAPACITY: usize = 256;
const WEBHOOK_TIMEOUT_SECS: u64 = 5;
const WEBHOOK_MAX_ATTEMPTS: usize = 2;
const WEBHOOK_RETRY_DELAY_MS: u64 = 200;

/// Returns `true` if `ip` belongs to a non-public range that must be blocked by SSRF protection.
pub fn is_blocked_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => {
            let o = v4.octets();
            let is_cgnat = o[0] == 100 && (o[1] & 0xC0) == 64;
            let is_this_network = o[0] == 0;
            v4.is_loopback()
                || v4.is_private()
                || v4.is_link_local()
                || v4.is_unspecified()
                || v4.is_multicast()
                || v4.is_broadcast()
                || is_cgnat
                || is_this_network
        }
        IpAddr::V6(v6) => {
            if let Some(mapped) = v6.to_ipv4_mapped() {
                return is_blocked_ip(IpAddr::V4(mapped));
            }
            let s = v6.segments();
            let is_ula = (s[0] & 0xfe00) == 0xfc00;
            let is_link_local = (s[0] & 0xffc0) == 0xfe80;
            v6.is_loopback() || v6.is_unspecified() || v6.is_multicast() || is_ula || is_link_local
        }
    }
}

/// Validates a webhook target URL against scheme rules and (unless allowed) SSRF IP restrictions.
pub async fn validate_webhook_url(
    raw_url: &str,
    allow_private_networks: bool,
) -> Result<Url, DomainError> {
    let trimmed = raw_url.trim();
    let parsed = Url::parse(trimmed)
        .map_err(|e| DomainError::ValidationError(format!("Invalid webhook URL: {e}")))?;

    match parsed.scheme() {
        "http" | "https" => {}
        other => {
            return Err(DomainError::ValidationError(format!(
                "Unsupported webhook URL scheme '{other}' (expected 'http' or 'https')."
            )));
        }
    }

    let host_raw = parsed.host_str().ok_or_else(|| {
        DomainError::ValidationError("Webhook URL must include a host.".to_string())
    })?;
    let host_clean = host_raw.trim_start_matches('[').trim_end_matches(']');
    if host_clean.is_empty() {
        return Err(DomainError::ValidationError(
            "Webhook URL host cannot be empty.".to_string(),
        ));
    }

    if allow_private_networks {
        return Ok(parsed);
    }

    let port = parsed.port_or_known_default().ok_or_else(|| {
        DomainError::ValidationError("Webhook URL has no valid port.".to_string())
    })?;

    // Check literal IP addresses directly without invoking DNS.
    if let Ok(ip) = host_clean.parse::<IpAddr>() {
        if is_blocked_ip(ip) {
            return Err(DomainError::ValidationError(
                "Webhook URL target IP is not allowed (private/reserved network).".to_string(),
            ));
        }
        return Ok(parsed);
    }

    let addrs = tokio::net::lookup_host((host_clean, port))
        .await
        .map_err(|e| {
            DomainError::ValidationError(format!(
                "Could not resolve webhook host '{host_clean}': {e}"
            ))
        })?;

    let mut resolved_any = false;
    for addr in addrs {
        resolved_any = true;
        if is_blocked_ip(addr.ip()) {
            return Err(DomainError::ValidationError(
                "Webhook URL resolves to a blocked private/reserved IP address.".to_string(),
            ));
        }
    }

    if !resolved_any {
        return Err(DomainError::ValidationError(format!(
            "Webhook host '{host_clean}' did not resolve to any IP address."
        )));
    }

    Ok(parsed)
}

fn build_payload(preset: WebhookPreset, event: &WebhookDeliveryEvent) -> Value {
    match preset {
        WebhookPreset::Generic => {
            let metadata = event
                .metadata_json
                .as_deref()
                .and_then(|raw| serde_json::from_str::<Value>(raw).ok());
            json!({
                "eventType": event.event_type,
                "actorUsername": event.actor_username,
                "targetType": event.target_type,
                "targetId": event.target_id,
                "summary": event.summary,
                "occurredAt": event.occurred_at.to_rfc3339_opts(SecondsFormat::Secs, true),
                "metadata": metadata,
            })
        }
        WebhookPreset::Ntfy => {
            json!({
                "title": format!("Passerelle — {}", event.event_type),
                "message": event.summary,
                "tags": ["bell"],
            })
        }
        WebhookPreset::Gotify => {
            json!({
                "title": format!("Passerelle — {}", event.event_type),
                "message": event.summary,
                "priority": 5,
            })
        }
        WebhookPreset::Discord => {
            json!({
                "content": format!("**[Passerelle · `{}`]** {}", event.event_type, event.summary),
            })
        }
    }
}

fn compute_hmac_signature(secret: &str, body: &[u8]) -> Result<String, DomainError> {
    let mut mac = HmacSha256::new_from_slice(secret.as_bytes())
        .map_err(|e| DomainError::Internal(format!("HMAC init error: {e}")))?;
    mac.update(body);
    let digest = mac.finalize().into_bytes();
    Ok(format!("sha256={}", hex::encode(digest)))
}

#[derive(Clone)]
pub struct AsyncWebhookDispatcher {
    tx: mpsc::Sender<WebhookDeliveryEvent>,
    client: Client,
    repo: Arc<dyn WebhookRepository>,
    allow_private_networks: bool,
}

impl AsyncWebhookDispatcher {
    pub fn new(
        repo: Arc<dyn WebhookRepository>,
        allow_private_networks: bool,
    ) -> Result<Self, DomainError> {
        let client = Client::builder()
            .redirect(Policy::none())
            .timeout(Duration::from_secs(WEBHOOK_TIMEOUT_SECS))
            .build()
            .map_err(|e| DomainError::Internal(format!("Failed to build HTTP client: {e}")))?;

        let (tx, rx) = mpsc::channel::<WebhookDeliveryEvent>(WEBHOOK_QUEUE_CAPACITY);
        let dispatcher = Self {
            tx,
            client: client.clone(),
            repo: repo.clone(),
            allow_private_networks,
        };

        tokio::spawn(run_worker(rx, client, repo, allow_private_networks));

        Ok(dispatcher)
    }

    async fn deliver_once(
        &self,
        webhook: &Webhook,
        event: &WebhookDeliveryEvent,
    ) -> WebhookTestResult {
        deliver_with_client(
            &self.client,
            &self.repo,
            self.allow_private_networks,
            webhook,
            event,
        )
        .await
    }
}

async fn run_worker(
    mut rx: mpsc::Receiver<WebhookDeliveryEvent>,
    client: Client,
    repo: Arc<dyn WebhookRepository>,
    allow_private_networks: bool,
) {
    while let Some(event) = rx.recv().await {
        let webhooks = match repo.list_enabled_for_event(&event.event_type).await {
            Ok(list) => list,
            Err(err) => {
                tracing::warn!(error = %err, event_type = %event.event_type, "Failed to load webhooks");
                continue;
            }
        };

        for webhook in webhooks {
            let _ =
                deliver_with_client(&client, &repo, allow_private_networks, &webhook, &event).await;
        }
    }
}

async fn deliver_with_client(
    client: &Client,
    repo: &Arc<dyn WebhookRepository>,
    allow_private_networks: bool,
    webhook: &Webhook,
    event: &WebhookDeliveryEvent,
) -> WebhookTestResult {
    let url = match validate_webhook_url(&webhook.url, allow_private_networks).await {
        Ok(u) => u,
        Err(err) => {
            let msg = err.to_string();
            let _ = repo
                .record_delivery(webhook.id, None, Some(&msg), Utc::now())
                .await;
            return WebhookTestResult {
                ok: false,
                status_code: None,
                error: Some(msg),
            };
        }
    };

    let payload = build_payload(webhook.preset, event);
    let body_bytes = match serde_json::to_vec(&payload) {
        Ok(b) => b,
        Err(err) => {
            let msg = format!("Payload serialization error: {err}");
            let _ = repo
                .record_delivery(webhook.id, None, Some(&msg), Utc::now())
                .await;
            return WebhookTestResult {
                ok: false,
                status_code: None,
                error: Some(msg),
            };
        }
    };

    let signature = if webhook.preset == WebhookPreset::Generic {
        match webhook.secret.as_deref().filter(|s| !s.is_empty()) {
            Some(secret) => match compute_hmac_signature(secret, &body_bytes) {
                Ok(sig) => Some(sig),
                Err(err) => {
                    let msg = err.to_string();
                    let _ = repo
                        .record_delivery(webhook.id, None, Some(&msg), Utc::now())
                        .await;
                    return WebhookTestResult {
                        ok: false,
                        status_code: None,
                        error: Some(msg),
                    };
                }
            },
            None => None,
        }
    } else {
        None
    };

    let mut last_status: Option<u16> = None;
    let mut last_error: Option<String> = None;

    for attempt in 0..WEBHOOK_MAX_ATTEMPTS {
        let mut req = client
            .post(url.clone())
            .header(reqwest::header::CONTENT_TYPE, "application/json")
            .body(body_bytes.clone());

        if let Some(ref sig) = signature {
            req = req.header("X-Passerelle-Signature", sig);
        }

        match req.send().await {
            Ok(resp) => {
                let code = resp.status().as_u16();
                last_status = Some(code);
                if resp.status().is_success() {
                    let _ = repo
                        .record_delivery(webhook.id, Some(code), None, Utc::now())
                        .await;
                    return WebhookTestResult {
                        ok: true,
                        status_code: Some(code),
                        error: None,
                    };
                }
                last_error = Some(format!("HTTP {code}"));
                if resp.status().is_client_error() {
                    break;
                }
            }
            Err(err) => {
                last_error = Some(err.to_string());
            }
        }

        if attempt + 1 < WEBHOOK_MAX_ATTEMPTS {
            tokio::time::sleep(Duration::from_millis(WEBHOOK_RETRY_DELAY_MS)).await;
        }
    }

    let _ = repo
        .record_delivery(webhook.id, last_status, last_error.as_deref(), Utc::now())
        .await;

    WebhookTestResult {
        ok: false,
        status_code: last_status,
        error: last_error,
    }
}

#[async_trait]
impl WebhookDispatcherPort for AsyncWebhookDispatcher {
    fn enqueue(&self, event: WebhookDeliveryEvent) {
        if let Err(err) = self.tx.try_send(event) {
            tracing::warn!(error = %err, "Webhook delivery queue full or closed; dropping event");
        }
    }

    async fn validate_url(&self, raw_url: &str) -> Result<(), DomainError> {
        validate_webhook_url(raw_url, self.allow_private_networks).await?;
        Ok(())
    }

    async fn send_test(&self, webhook: &Webhook) -> Result<WebhookTestResult, DomainError> {
        let test_event = WebhookDeliveryEvent {
            event_type: "webhook.test".to_string(),
            actor_username: None,
            target_type: Some("webhook".to_string()),
            target_id: Some(webhook.id.to_string()),
            summary: format!("Test notification for webhook '{}'", webhook.name),
            occurred_at: Utc::now(),
            metadata_json: None,
        };
        Ok(self.deliver_once(webhook, &test_event).await)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ssrf_blocks_private_loopback_link_local_cgnat_ula_multicast_unspecified() {
        let blocked = [
            "127.0.0.1",
            "127.0.0.42",
            "10.0.0.1",
            "172.16.5.4",
            "192.168.1.1",
            "169.254.169.254",
            "100.64.0.1",
            "100.127.255.254",
            "0.0.0.0",
            "224.0.0.1",
            "255.255.255.255",
            "::1",
            "::",
            "fc00::1",
            "fd12:3456::1",
            "fe80::1",
            "ff02::1",
            "::ffff:127.0.0.1",
            "::ffff:169.254.169.254",
        ];
        for raw in blocked {
            let ip: IpAddr = raw.parse().unwrap();
            assert!(is_blocked_ip(ip), "expected {raw} to be blocked");
        }

        let allowed = [
            "1.1.1.1",
            "8.8.8.8",
            "93.184.216.34",
            "203.0.113.10",
            "2606:4700:4700::1111",
        ];
        for raw in allowed {
            let ip: IpAddr = raw.parse().unwrap();
            assert!(!is_blocked_ip(ip), "expected {raw} to be allowed");
        }
    }

    #[tokio::test]
    async fn validate_webhook_url_enforces_scheme_and_ssrf_rules() {
        assert!(
            validate_webhook_url("ftp://example.com/hook", false)
                .await
                .is_err()
        );
        assert!(
            validate_webhook_url("file:///etc/passwd", false)
                .await
                .is_err()
        );
        assert!(
            validate_webhook_url("http://127.0.0.1:9999/hook", false)
                .await
                .is_err()
        );
        assert!(
            validate_webhook_url("http://169.254.169.254/latest/meta-data", false)
                .await
                .is_err()
        );
        assert!(
            validate_webhook_url("http://[::1]:8080/hook", false)
                .await
                .is_err()
        );
        assert!(
            validate_webhook_url("http://127.0.0.1:9999/hook", true)
                .await
                .is_ok()
        );
        assert!(
            validate_webhook_url("https://203.0.113.10/hook", false)
                .await
                .is_ok()
        );
    }
}
