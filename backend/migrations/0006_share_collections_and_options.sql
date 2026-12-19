-- Migration for enriched folder browsing options and multi-file collection shares
ALTER TABLE share_links ADD COLUMN allow_folder_browse INTEGER NOT NULL DEFAULT 1;

CREATE TABLE IF NOT EXISTS share_collection_items (
    share_id TEXT NOT NULL REFERENCES share_links(id) ON DELETE CASCADE,
    relative_path TEXT NOT NULL,
    display_name TEXT NOT NULL,
    is_directory INTEGER NOT NULL,
    sort_order INTEGER NOT NULL,
    PRIMARY KEY (share_id, relative_path)
);

CREATE INDEX IF NOT EXISTS idx_share_collection_items_share_id
    ON share_collection_items(share_id);
