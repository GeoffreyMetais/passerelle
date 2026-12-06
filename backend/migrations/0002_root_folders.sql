-- Dynamic root folders managed by the administrator
CREATE TABLE IF NOT EXISTS root_folders (
    id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL UNIQUE COLLATE NOCASE,
    path TEXT NOT NULL UNIQUE,
    created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_root_folders_name ON root_folders(name);
