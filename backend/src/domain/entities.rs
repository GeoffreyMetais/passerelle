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
    Collection,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CollectionItem {
    pub relative_path: RelativeFilePath,
    pub display_name: String,
    pub is_directory: bool,
    pub sort_order: i32,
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
    pub allow_folder_browse: bool,
    pub collection_items: Vec<CollectionItem>,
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
    pub created_by_user_id: Option<Uuid>,
    pub created_by_username: Option<String>,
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
            allow_folder_browse: true,
            collection_items: Vec::new(),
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
            created_by_user_id: None,
            created_by_username: None,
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
pub struct FileRequest {
    pub id: Uuid,
    pub slug: Slug,
    pub title: String,
    pub description: Option<String>,
    pub destination_path: RelativeFilePath,
    pub password_hash: Option<String>,
    pub expires_at: Option<DateTime<Utc>>,
    pub max_files: Option<u64>,
    pub uploaded_files_count: u64,
    pub max_file_size_bytes: Option<u64>,
    pub max_total_bytes: Option<u64>,
    pub uploaded_total_bytes: u64,
    pub allowed_extensions: Vec<String>,
    pub is_revoked: bool,
    pub created_by_user_id: Option<Uuid>,
    pub created_by_username: Option<String>,
    pub created_at: DateTime<Utc>,
    pub last_upload_at: Option<DateTime<Utc>>,
}

impl FileRequest {
    pub fn has_password(&self) -> bool {
        self.password_hash.is_some()
    }

    pub fn is_expired(&self, now: DateTime<Utc>) -> bool {
        self.expires_at.is_some_and(|exp| now >= exp)
    }

    pub fn is_quota_reached(&self) -> bool {
        self.max_files
            .is_some_and(|max| self.uploaded_files_count >= max)
            || self
                .max_total_bytes
                .is_some_and(|max| self.uploaded_total_bytes >= max)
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

    pub fn is_extension_allowed(&self, filename: &str) -> bool {
        if self.allowed_extensions.is_empty() {
            return true;
        }
        let ext = filename
            .rsplit_once('.')
            .map(|(_, e)| e.to_ascii_lowercase())
            .unwrap_or_default();
        self.allowed_extensions
            .iter()
            .any(|allowed| allowed.eq_ignore_ascii_case(&ext))
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum UserRole {
    Admin,
    User,
}

impl UserRole {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Admin => "admin",
            Self::User => "user",
        }
    }

    pub fn parse(raw: &str) -> Result<Self, DomainError> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "admin" => Ok(Self::Admin),
            "user" => Ok(Self::User),
            other => Err(DomainError::ValidationError(format!(
                "Invalid user role '{other}'."
            ))),
        }
    }

    pub fn is_admin(self) -> bool {
        matches!(self, Self::Admin)
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserRootPermission {
    pub root_name: String,
    pub can_write: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct User {
    pub id: Uuid,
    pub username: crate::domain::value_objects::Username,
    pub password_hash: String,
    pub role: UserRole,
    pub is_active: bool,
    pub require_2fa: bool,
    pub root_permissions: Vec<UserRootPermission>,
    pub created_at: DateTime<Utc>,
    pub updated_at: DateTime<Utc>,
}

impl User {
    pub fn access_scope(&self) -> AccessScope {
        AccessScope::from_permissions(self.role, &self.root_permissions)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum TwoFactorTokenKind {
    Verify,
    Setup,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TwoFactorTokenClaims {
    pub jti: Uuid,
    pub user_id: Uuid,
    pub username: String,
    pub device_name: Option<String>,
    pub kind: TwoFactorTokenKind,
    pub expires_at: DateTime<Utc>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct UserTotpConfig {
    pub user_id: Uuid,
    pub secret_encrypted: String,
    pub is_enabled: bool,
    pub last_used_step: Option<i64>,
    pub created_at: DateTime<Utc>,
    pub confirmed_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct WebAuthnCredential {
    pub id: Uuid,
    pub user_id: Uuid,
    pub credential_id: String,
    pub name: String,
    pub public_key_cose: Vec<u8>,
    pub sign_count: u32,
    pub transports: Vec<String>,
    pub created_at: DateTime<Utc>,
    pub last_used_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum WebAuthnChallengePurpose {
    Register,
    Authenticate,
}

impl WebAuthnChallengePurpose {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Register => "register",
            Self::Authenticate => "authenticate",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct WebAuthnChallenge {
    pub id: Uuid,
    pub user_id: Uuid,
    pub purpose: WebAuthnChallengePurpose,
    pub challenge: String,
    pub rp_id: String,
    pub origin: String,
    pub expires_at: DateTime<Utc>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct UserTwoFactorSummary {
    pub totp_enabled: bool,
    pub security_key_count: u32,
    pub recovery_codes_remaining: u32,
}

impl UserTwoFactorSummary {
    pub fn is_enabled(self) -> bool {
        self.totp_enabled || self.security_key_count > 0
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct UserInvite {
    pub id: Uuid,
    pub token_hash: String,
    pub role: UserRole,
    pub root_permissions: Vec<UserRootPermission>,
    pub created_by_user_id: Uuid,
    pub expires_at: DateTime<Utc>,
    pub used_at: Option<DateTime<Utc>>,
    pub used_by_user_id: Option<Uuid>,
    pub created_at: DateTime<Utc>,
}

impl UserInvite {
    pub fn is_expired(&self, now: DateTime<Utc>) -> bool {
        now >= self.expires_at
    }

    pub fn is_used(&self) -> bool {
        self.used_at.is_some()
    }

    pub fn verify_usable(&self, now: DateTime<Utc>) -> Result<(), DomainError> {
        if self.is_used() {
            return Err(DomainError::InviteAlreadyUsed);
        }
        if self.is_expired(now) {
            return Err(DomainError::InviteExpired);
        }
        Ok(())
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct UserSession {
    pub id: Uuid,
    pub user_id: Uuid,
    pub refresh_token_hash: String,
    pub device_name: String,
    pub expires_at: DateTime<Utc>,
    pub created_at: DateTime<Utc>,
}

impl UserSession {
    pub fn is_expired(&self, now: DateTime<Utc>) -> bool {
        now >= self.expires_at
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AccessTokenClaims {
    pub session_id: Uuid,
    pub user_id: Uuid,
    pub username: String,
    pub role: UserRole,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum ApiTokenScope {
    #[serde(rename = "files:read")]
    FilesRead,
    #[serde(rename = "files:write")]
    FilesWrite,
    #[serde(rename = "shares:read")]
    SharesRead,
    #[serde(rename = "shares:write")]
    SharesWrite,
    #[serde(rename = "requests:write")]
    RequestsWrite,
}

impl ApiTokenScope {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::FilesRead => "files:read",
            Self::FilesWrite => "files:write",
            Self::SharesRead => "shares:read",
            Self::SharesWrite => "shares:write",
            Self::RequestsWrite => "requests:write",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ApiToken {
    pub id: Uuid,
    pub user_id: Uuid,
    pub name: String,
    pub token_prefix: String,
    pub token_hash: String,
    pub scopes: Vec<ApiTokenScope>,
    pub expires_at: Option<DateTime<Utc>>,
    pub last_used_at: Option<DateTime<Utc>>,
    pub created_at: DateTime<Utc>,
}

impl ApiToken {
    pub fn is_expired(&self, now: DateTime<Utc>) -> bool {
        self.expires_at.is_some_and(|exp| now >= exp)
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum AccessScope {
    Admin,
    Restricted(std::collections::HashMap<String, bool>),
}

impl AccessScope {
    pub fn from_permissions(role: UserRole, permissions: &[UserRootPermission]) -> Self {
        if role.is_admin() {
            return Self::Admin;
        }
        let map = permissions
            .iter()
            .map(|p| (p.root_name.to_ascii_lowercase(), p.can_write))
            .collect();
        Self::Restricted(map)
    }

    pub fn is_admin(&self) -> bool {
        matches!(self, Self::Admin)
    }

    pub fn can_read_root(&self, root_name: &str) -> bool {
        match self {
            Self::Admin => true,
            Self::Restricted(map) => map.contains_key(&root_name.to_ascii_lowercase()),
        }
    }

    pub fn can_write_root(&self, root_name: &str) -> bool {
        match self {
            Self::Admin => true,
            Self::Restricted(map) => map
                .get(&root_name.to_ascii_lowercase())
                .copied()
                .unwrap_or(false),
        }
    }

    pub fn resolve_root_name<'a>(
        path: &'a RelativeFilePath,
        all_roots: &'a [RootFolder],
    ) -> Option<&'a str> {
        if all_roots.len() == 1 {
            return Some(all_roots[0].name.as_str());
        }
        if path.is_root() {
            return None;
        }
        path.as_str().split('/').next()
    }

    pub fn check_read(
        &self,
        path: &RelativeFilePath,
        all_roots: &[RootFolder],
    ) -> Result<(), DomainError> {
        if self.is_admin() {
            return Ok(());
        }
        if path.is_root() && all_roots.len() > 1 {
            return Ok(());
        }
        let Some(root_name) = Self::resolve_root_name(path, all_roots) else {
            return Err(DomainError::Forbidden);
        };
        if self.can_read_root(root_name) {
            Ok(())
        } else {
            Err(DomainError::Forbidden)
        }
    }

    pub fn check_write(
        &self,
        path: &RelativeFilePath,
        all_roots: &[RootFolder],
    ) -> Result<(), DomainError> {
        if self.is_admin() {
            return Ok(());
        }
        let Some(root_name) = Self::resolve_root_name(path, all_roots) else {
            return Err(DomainError::ReadOnly);
        };
        if !self.can_read_root(root_name) {
            return Err(DomainError::Forbidden);
        }
        if self.can_write_root(root_name) {
            Ok(())
        } else {
            Err(DomainError::ReadOnly)
        }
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
        self.matches_parts(&entry.name, entry.is_directory, entry.mime_type.as_deref())
    }

    pub fn matches_parts(self, name: &str, is_directory: bool, mime_type: Option<&str>) -> bool {
        if self == Self::Folder {
            return is_directory;
        }
        if is_directory {
            return false;
        }

        let ext = name.rsplit_once('.').map(|(_, e)| e.to_ascii_lowercase());
        let mime = mime_type.unwrap_or("");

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
