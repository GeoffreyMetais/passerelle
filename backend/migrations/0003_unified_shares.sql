-- Migration for unified share support (text shares, uploaded files, E2EE metadata)
ALTER TABLE share_links ADD COLUMN kind TEXT NOT NULL DEFAULT 'file';
ALTER TABLE share_links ADD COLUMN file_size_bytes INTEGER;
ALTER TABLE share_links ADD COLUMN mime_type TEXT;
ALTER TABLE share_links ADD COLUMN text_content TEXT;
ALTER TABLE share_links ADD COLUMN is_markdown INTEGER NOT NULL DEFAULT 0;
ALTER TABLE share_links ADD COLUMN is_encrypted INTEGER NOT NULL DEFAULT 0;
ALTER TABLE share_links ADD COLUMN encryption_mode TEXT;
ALTER TABLE share_links ADD COLUMN encryption_iv TEXT;
ALTER TABLE share_links ADD COLUMN encryption_salt TEXT;
