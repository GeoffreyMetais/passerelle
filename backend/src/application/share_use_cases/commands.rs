use crate::domain::entities::{EncryptionMode, ShareKind, ShareLink};
use crate::domain::value_objects::RelativeFilePath;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

pub const UNLOCK_COOKIE_TTL_SECONDS: i64 = 3600;
pub const MAX_COLLECTION_ITEMS: usize = 200;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateShareCommand {
    pub relative_path: String,
    pub custom_slug: Option<String>,
    pub password: Option<String>,
    pub expires_in_seconds: Option<i64>,
    pub max_downloads: Option<i64>,
    #[serde(default)]
    pub allow_folder_browse: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateCollectionShareCommand {
    pub paths: Vec<String>,
    pub title: Option<String>,
    pub custom_slug: Option<String>,
    pub password: Option<String>,
    pub expires_in_seconds: Option<i64>,
    pub max_downloads: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateTextShareCommand {
    pub content: String,
    pub title: Option<String>,
    #[serde(default)]
    pub is_markdown: bool,
    #[serde(default)]
    pub is_encrypted: bool,
    pub encryption_mode: Option<EncryptionMode>,
    pub encryption_iv: Option<String>,
    pub encryption_salt: Option<String>,
    pub custom_slug: Option<String>,
    pub password: Option<String>,
    pub expires_in_seconds: Option<i64>,
    pub max_downloads: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateUploadedFileShareCommand {
    pub custom_slug: Option<String>,
    pub password: Option<String>,
    pub expires_in_seconds: Option<i64>,
    pub max_downloads: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateShareCommand {
    pub is_revoked: Option<bool>,
    pub expires_at: Option<DateTime<Utc>>,
    #[serde(default)]
    pub clear_expiration: bool,
    pub max_downloads: Option<i64>,
    #[serde(default)]
    pub clear_max_downloads: bool,
    pub new_password: Option<String>,
    #[serde(default)]
    pub clear_password: bool,
    pub allow_folder_browse: Option<bool>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct ShareDto {
    pub id: Uuid,
    pub slug: String,
    pub public_url: String,
    pub direct_download_url: String,
    pub target_name: String,
    pub relative_path: String,
    pub is_directory: bool,
    pub kind: ShareKind,
    pub allow_folder_browse: bool,
    pub collection_item_count: usize,
    pub file_size_bytes: Option<u64>,
    pub mime_type: Option<String>,
    pub is_markdown: bool,
    pub is_encrypted: bool,
    pub encryption_mode: Option<EncryptionMode>,
    pub encryption_iv: Option<String>,
    pub encryption_salt: Option<String>,
    pub has_password: bool,
    pub expires_at: Option<DateTime<Utc>>,
    pub max_downloads: Option<u64>,
    pub download_count: u64,
    pub is_revoked: bool,
    pub is_active: bool,
    pub created_at: DateTime<Utc>,
    pub last_accessed_at: Option<DateTime<Utc>>,
    pub created_by_username: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PublicShareStatus {
    Locked {
        share: ShareLink,
        total_size_bytes: u64,
    },
    Ready {
        share: ShareLink,
        total_size_bytes: u64,
    },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PublicPreviewKind {
    Image,
    Video,
    Audio,
    Pdf,
    Markdown,
    None,
}

impl PublicPreviewKind {
    pub fn from_mime_and_name(mime: Option<&str>, name: &str) -> Self {
        let m = mime.unwrap_or("").to_ascii_lowercase();
        let ext = name
            .rsplit_once('.')
            .map(|(_, e)| e.to_ascii_lowercase())
            .unwrap_or_default();
        if m.starts_with("image/")
            || matches!(
                ext.as_str(),
                "jpg" | "jpeg" | "png" | "gif" | "webp" | "avif" | "bmp"
            )
        {
            Self::Image
        } else if m.starts_with("video/") || matches!(ext.as_str(), "mp4" | "webm" | "mov" | "m4v")
        {
            Self::Video
        } else if m.starts_with("audio/")
            || matches!(ext.as_str(), "mp3" | "wav" | "ogg" | "oga" | "m4a" | "flac")
        {
            Self::Audio
        } else if m == "application/pdf" || ext == "pdf" {
            Self::Pdf
        } else if m == "text/markdown"
            || m == "text/x-markdown"
            || matches!(ext.as_str(), "md" | "markdown")
        {
            Self::Markdown
        } else {
            Self::None
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PublicEntryItem {
    pub name: String,
    /// Relative item path used in `?subpath=` / `/d/{slug}/item?path=` / `/d/{slug}/thumb?path=`.
    pub item_path: String,
    pub is_directory: bool,
    pub size_label: String,
    pub mime_type: String,
    pub preview_kind: PublicPreviewKind,
    pub has_thumbnail: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PublicBreadcrumb {
    pub label: String,
    pub subpath: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PublicResolvedItem {
    /// Base directory/item registered on the share (used for canonical double-boundary check).
    pub base_path: RelativeFilePath,
    /// Exact relative file path to serve.
    pub target_path: RelativeFilePath,
    pub filename: String,
    pub mime_type: Option<String>,
}

#[cfg(test)]
mod tests {
    use super::PublicPreviewKind;

    #[test]
    fn preview_kind_detects_markdown_by_extension_and_mime() {
        assert_eq!(
            PublicPreviewKind::from_mime_and_name(None, "README.md"),
            PublicPreviewKind::Markdown
        );
        assert_eq!(
            PublicPreviewKind::from_mime_and_name(Some("text/plain"), "notes.MARKDOWN"),
            PublicPreviewKind::Markdown
        );
        assert_eq!(
            PublicPreviewKind::from_mime_and_name(Some("text/markdown"), "doc"),
            PublicPreviewKind::Markdown
        );
        assert_eq!(
            PublicPreviewKind::from_mime_and_name(Some("text/x-markdown"), "doc"),
            PublicPreviewKind::Markdown
        );
        assert_eq!(
            PublicPreviewKind::from_mime_and_name(Some("text/plain"), "notes.txt"),
            PublicPreviewKind::None
        );
    }
}
