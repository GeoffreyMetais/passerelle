//! Outgoing notification and webhook delivery adapters.

mod webhook_dispatcher;

pub use webhook_dispatcher::{AsyncWebhookDispatcher, is_blocked_ip, validate_webhook_url};
