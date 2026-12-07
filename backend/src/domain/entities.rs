use crate::domain::errors::DomainError;
use crate::domain::value_objects::{RelativeFilePath, Slug};
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub enum ShareKind {
    #[default]
    File,
    #[serde(rename = "uploadedFile")]
    UploadedFile,
    Text,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum EncryptionMode {
    #[serde(rename = "fragmentKey")]
    FragmentKey,
    Passphrase,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ShareLink {
    pub id: Uuid,
    pub slug: Slug,
    pub relative_path: RelativeFilePath,
    pub target_name: String,
    pub is_directory: bool,
    pub kind: ShareKind,
    pub file_size_bytes: Option<u64>,
    pub mime_type: Option<String>,
    pub text_content: Option<String>,
    pub is_markdown: bool,
    pub is_encrypted: bool,
    pub encryption_mode: Option<EncryptionMode>,
    pub encryption_iv: Option<String>,
    pub encryption_salt: Option<String>,
    pub password_hash: Option<String>,
    pub expires_at: Option<DateTime<Utc>>,
    pub max_downloads: Option<u64>,
    pub download_count: u64,
    pub is_revoked: bool,
    pub created_at: DateTime<Utc>,
    pub last_accessed_at: Option<DateTime<Utc>>,
}

impl Default for ShareLink {
    fn default() -> Self {
        Self {
            id: Uuid::now_v7(),
            slug: Slug::from_trusted("testslug"),
            relative_path: RelativeFilePath::from_trusted("test.txt"),
            target_name: "test.txt".to_string(),
            is_directory: false,
            kind: ShareKind::File,
            file_size_bytes: Some(100),
            mime_type: None,
            text_content: None,
            is_markdown: false,
            is_encrypted: false,
            encryption_mode: None,
            encryption_iv: None,
            encryption_salt: None,
            password_hash: None,
            expires_at: None,
            max_downloads: None,
            download_count: 0,
            is_revoked: false,
            created_at: Utc::now(),
            last_accessed_at: None,
        }
    }
}

impl ShareLink {
    pub fn has_password(&self) -> bool {
        self.password_hash.is_some()
    }

    pub fn is_expired(&self, now: DateTime<Utc>) -> bool {
        self.expires_at.is_some_and(|exp| now >= exp)
    }

    pub fn is_quota_reached(&self) -> bool {
        self.max_downloads
            .is_some_and(|max| self.download_count >= max)
    }

    pub fn is_active(&self, now: DateTime<Utc>) -> bool {
        !self.is_revoked && !self.is_expired(now) && !self.is_quota_reached()
    }

    pub fn verify_access(&self, now: DateTime<Utc>) -> Result<(), DomainError> {
        if self.is_revoked {
            return Err(DomainError::ShareRevoked);
        }
        if self.is_expired(now) {
            return Err(DomainError::ShareExpired);
        }
        if self.is_quota_reached() {
            return Err(DomainError::QuotaExceeded);
        }
        Ok(())
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AdminSession {
    pub id: Uuid,
    pub refresh_token_hash: String,
    pub device_name: String,
    pub expires_at: DateTime<Utc>,
    pub created_at: DateTime<Utc>,
}

impl AdminSession {
    pub fn is_expired(&self, now: DateTime<Utc>) -> bool {
        now >= self.expires_at
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum SortBy {
    #[default]
    Name,
    Size,
    ModifiedAt,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum SortOrder {
    #[default]
    Asc,
    Desc,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BreadcrumbItem {
    pub name: String,
    pub path: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FileEntry {
    pub name: String,
    pub path: String,
    pub is_directory: bool,
    pub size_bytes: Option<u64>,
    pub modified_at: DateTime<Utc>,
    pub mime_type: Option<String>,
    pub has_thumbnail: bool,
    pub active_share_count: u64,
    pub is_writable: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DirectoryListing {
    pub current_path: String,
    pub parent_path: Option<String>,
    pub is_writable: bool,
    pub breadcrumbs: Vec<BreadcrumbItem>,
    pub entries: Vec<FileEntry>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum FileCategory {
    Folder,
    Image,
    Video,
    Audio,
    Document,
    Archive,
}

impl FileCategory {
    pub fn matches(self, entry: &FileEntry) -> bool {
        if self == Self::Folder {
            return entry.is_directory;
        }
        if entry.is_directory {
            return false;
        }

        let ext = entry
            .name
            .rsplit_once('.')
            .map(|(_, e)| e.to_ascii_lowercase());
        let mime = entry.mime_type.as_deref().unwrap_or("");

        match self {
            Self::Folder => true,
            Self::Image => {
                mime.starts_with("image/")
                    || matches!(
                        ext.as_deref(),
                        Some(
                            "jpg"
                                | "jpeg"
                                | "png"
                                | "gif"
                                | "webp"
                                | "bmp"
                                | "svg"
                                | "heic"
                                | "heif"
                                | "avif"
                                | "tiff"
                                | "tif"
                                | "raw"
                                | "cr2"
                                | "nef"
                                | "dng"
                        )
                    )
            }
            Self::Video => {
                mime.starts_with("video/")
                    || matches!(
                        ext.as_deref(),
                        Some(
                            "mp4"
                                | "mkv"
                                | "avi"
                                | "mov"
                                | "wmv"
                                | "flv"
                                | "webm"
                                | "m4v"
                                | "mpeg"
                                | "mpg"
                                | "ts"
                                | "3gp"
                        )
                    )
            }
            Self::Audio => {
                mime.starts_with("audio/")
                    || matches!(
                        ext.as_deref(),
                        Some(
                            "mp3"
                                | "flac"
                                | "wav"
                                | "ogg"
                                | "oga"
                                | "m4a"
                                | "aac"
                                | "opus"
                                | "wma"
                                | "aiff"
                        )
                    )
            }
            Self::Archive => {
                matches!(
                    ext.as_deref(),
                    Some(
                        "zip"
                            | "tar"
                            | "gz"
                            | "tgz"
                            | "bz2"
                            | "xz"
                            | "7z"
                            | "rar"
                            | "zst"
                            | "lz4"
                            | "iso"
                    )
                ) || matches!(
                    mime,
                    "application/zip"
                        | "application/x-tar"
                        | "application/gzip"
                        | "application/x-7z-compressed"
                        | "application/vnd.rar"
                        | "application/x-rar-compressed"
                )
            }
            Self::Document => {
                mime.starts_with("text/")
                    || mime == "application/pdf"
                    || mime.contains("word")
                    || mime.contains("excel")
                    || mime.contains("powerpoint")
                    || mime.contains("opendocument")
                    || matches!(
                        ext.as_deref(),
                        Some(
                            "pdf"
                                | "txt"
                                | "md"
                                | "doc"
                                | "docx"
                                | "odt"
                                | "rtf"
                                | "xls"
                                | "xlsx"
                                | "ods"
                                | "csv"
                                | "ppt"
                                | "pptx"
                                | "odp"
                                | "epub"
                                | "json"
                                | "xml"
                                | "yaml"
                                | "yml"
                        )
                    )
            }
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SearchOptions {
    pub query: String,
    pub base_path: String,
    pub show_hidden: bool,
    pub category: Option<FileCategory>,
    pub sort_by: SortBy,
    pub sort_order: SortOrder,
    pub limit: Option<usize>,
    pub refresh: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchResult {
    pub query: String,
    pub results: Vec<FileEntry>,
    pub total_count: usize,
    pub truncated: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RootFolder {
    pub id: Option<Uuid>,
    pub name: crate::domain::value_objects::RootName,
    pub path: String,
    pub is_static: bool,
    pub is_read_only: bool,
    pub is_os_read_only: bool,
    pub created_at: Option<DateTime<Utc>>,
}

#[cfg(test)]
mod tests;
