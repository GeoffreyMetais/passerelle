-- Migration for public file requests (dropboxes)
CREATE TABLE IF NOT EXISTS file_requests (
    id TEXT PRIMARY KEY NOT NULL,
    slug TEXT NOT NULL UNIQUE COLLATE NOCASE,
    title TEXT NOT NULL,
    description TEXT,
    destination_path TEXT NOT NULL,
    password_hash TEXT,
    expires_at TEXT,
    max_files INTEGER,
    uploaded_files_count INTEGER NOT NULL DEFAULT 0,
    max_file_size_bytes INTEGER,
    max_total_bytes INTEGER,
    uploaded_total_bytes INTEGER NOT NULL DEFAULT 0,
    allowed_extensions TEXT,
    is_revoked INTEGER NOT NULL DEFAULT 0,
    created_by_user_id TEXT REFERENCES users(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL,
    last_upload_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_file_requests_slug ON file_requests(slug);
CREATE INDEX IF NOT EXISTS idx_file_requests_owner ON file_requests(created_by_user_id);
