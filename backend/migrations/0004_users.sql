-- Multi-user accounts, per-user root permissions, and one-time user invitations
CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY NOT NULL,
    username TEXT NOT NULL UNIQUE COLLATE NOCASE,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL,
    is_active INTEGER NOT NULL DEFAULT 1,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_users_username ON users(username);

CREATE TABLE IF NOT EXISTS user_root_permissions (
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    root_name TEXT NOT NULL COLLATE NOCASE,
    can_write INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, root_name)
);

CREATE INDEX IF NOT EXISTS idx_user_root_permissions_user_id ON user_root_permissions(user_id);

CREATE TABLE IF NOT EXISTS user_invites (
    id TEXT PRIMARY KEY NOT NULL,
    token_hash TEXT NOT NULL UNIQUE,
    role TEXT NOT NULL,
    root_permissions_json TEXT NOT NULL DEFAULT '[]',
    created_by_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at TEXT NOT NULL,
    used_at TEXT,
    used_by_user_id TEXT REFERENCES users(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_user_invites_token_hash ON user_invites(token_hash);

ALTER TABLE api_sessions ADD COLUMN user_id TEXT REFERENCES users(id) ON DELETE CASCADE;
CREATE INDEX IF NOT EXISTS idx_api_sessions_user_id ON api_sessions(user_id);

ALTER TABLE share_links ADD COLUMN created_by_user_id TEXT REFERENCES users(id) ON DELETE CASCADE;
CREATE INDEX IF NOT EXISTS idx_share_links_created_by_user_id ON share_links(created_by_user_id);
