-- Migration for audit log events and outgoing webhooks

CREATE TABLE IF NOT EXISTS audit_events (
    id TEXT PRIMARY KEY NOT NULL,
    created_at TEXT NOT NULL,
    event_type TEXT NOT NULL,
    actor_user_id TEXT,
    actor_username TEXT,
    target_type TEXT,
    target_id TEXT,
    summary TEXT NOT NULL,
    ip_redacted TEXT,
    metadata_json TEXT
);

CREATE INDEX IF NOT EXISTS idx_audit_events_created_id
    ON audit_events (created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_audit_events_event_type
    ON audit_events (event_type);

CREATE TABLE IF NOT EXISTS webhooks (
    id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    preset TEXT NOT NULL,
    url TEXT NOT NULL,
    secret TEXT,
    events_json TEXT NOT NULL,
    is_enabled INTEGER NOT NULL DEFAULT 1,
    last_status INTEGER,
    last_error TEXT,
    last_triggered_at TEXT,
    created_at TEXT NOT NULL
);
