use crate::domain::entities::{
    AccessTokenClaims, FileEntry, ShareLink, TotpConfig, User, UserInvite, UserRole,
    UserRootPermission, UserSession,
};
use crate::domain::errors::DomainError;
use crate::domain::value_objects::{EntryName, RelativeFilePath, Slug};
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use std::collections::HashMap;
use uuid::Uuid;

#[derive(Debug, Clone)]
pub struct FileMetadata {
    pub name: String,
    pub relative_path: RelativeFilePath,
    pub is_directory: bool,
    pub size_bytes: Option<u64>,
    pub total_size_bytes: u64,
    pub modified_at: DateTime<Utc>,
    pub mime_type: Option<String>,
    pub has_thumbnail: bool,
}

#[derive(Debug, Clone)]
pub struct DirectoryContents {
    pub entries: Vec<FileEntry>,
    pub is_writable: bool,
}

#[derive(Debug, Clone)]
pub struct ThumbnailPayload {
    pub bytes: Vec<u8>,
    pub etag: String,
}

#[derive(Debug, Clone)]
pub struct SharePatch {
    pub is_revoked: Option<bool>,
    pub expires_at: Option<DateTime<Utc>>,
    pub clear_expiration: bool,
    pub max_downloads: Option<u64>,
    pub clear_max_downloads: bool,
    pub new_password_hash: Option<String>,
    pub clear_password: bool,
}

#[derive(Debug, Clone)]
pub struct UserPatch {
    pub role: Option<UserRole>,
    pub is_active: Option<bool>,
    pub root_permissions: Option<Vec<UserRootPermission>>,
}

#[async_trait]
pub trait UserRepository: Send + Sync {
    async fn count(&self) -> Result<u64, DomainError>;
    async fn count_active_admins(&self) -> Result<u64, DomainError>;
    async fn find_by_id(&self, id: Uuid) -> Result<Option<User>, DomainError>;
    async fn find_by_username(&self, username: &str) -> Result<Option<User>, DomainError>;
    async fn list_all(&self) -> Result<Vec<User>, DomainError>;
    async fn create(&self, user: &User) -> Result<(), DomainError>;
    /// Atomically creates the first administrator only when 0 users exist in the database.
    async fn create_first_admin_atomic(&self, user: &User) -> Result<(), DomainError>;
    async fn update(
        &self,
        id: Uuid,
        patch: UserPatch,
        now: DateTime<Utc>,
    ) -> Result<User, DomainError>;
    async fn update_password(
        &self,
        id: Uuid,
        new_password_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn delete(&self, id: Uuid) -> Result<(), DomainError>;
}

#[async_trait]
pub trait InviteRepository: Send + Sync {
    async fn create(&self, invite: &UserInvite) -> Result<(), DomainError>;
    async fn find_by_token_hash(&self, token_hash: &str)
    -> Result<Option<UserInvite>, DomainError>;
    async fn list_pending(&self, now: DateTime<Utc>) -> Result<Vec<UserInvite>, DomainError>;
    async fn mark_used(
        &self,
        id: Uuid,
        used_by_user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;
    async fn delete(&self, id: Uuid) -> Result<bool, DomainError>;
}

#[async_trait]
pub trait ShareRepository: Send + Sync {
    async fn create(&self, share: &ShareLink) -> Result<(), DomainError>;
    async fn find_by_id(&self, id: Uuid) -> Result<Option<ShareLink>, DomainError>;
    async fn find_by_slug(&self, slug: &Slug) -> Result<Option<ShareLink>, DomainError>;
    async fn list(
        &self,
        path_filter: Option<&RelativeFilePath>,
        owner_filter: Option<Uuid>,
        active_only: bool,
        now: DateTime<Utc>,
    ) -> Result<Vec<ShareLink>, DomainError>;
    async fn count_active_by_paths(
        &self,
        paths: &[String],
        owner_filter: Option<Uuid>,
        now: DateTime<Utc>,
    ) -> Result<HashMap<String, u64>, DomainError>;
    async fn count_affected_active(
        &self,
        paths: &[RelativeFilePath],
        now: DateTime<Utc>,
    ) -> Result<u64, DomainError>;
    async fn revoke_by_paths(&self, paths: &[RelativeFilePath]) -> Result<u64, DomainError>;
    async fn remap_paths(
        &self,
        mappings: &[(RelativeFilePath, RelativeFilePath)],
    ) -> Result<u64, DomainError>;
    async fn assign_orphans_to_user(&self, user_id: Uuid) -> Result<u64, DomainError>;
    async fn delete_by_user(&self, user_id: Uuid) -> Result<u64, DomainError>;
    async fn update(&self, id: Uuid, patch: SharePatch) -> Result<ShareLink, DomainError>;
    async fn delete(&self, id: Uuid) -> Result<(), DomainError>;
    async fn increment_download_atomic(
        &self,
        id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;
}

#[async_trait]
pub trait SessionRepository: Send + Sync {
    async fn create(&self, session: &UserSession) -> Result<(), DomainError>;
    async fn find_by_id(&self, id: Uuid) -> Result<Option<UserSession>, DomainError>;
    async fn find_by_token_hash(
        &self,
        token_hash: &str,
    ) -> Result<Option<UserSession>, DomainError>;
    async fn list_by_user(
        &self,
        user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<Vec<UserSession>, DomainError>;
    async fn rotate_token(
        &self,
        id: Uuid,
        new_token_hash: &str,
        new_expires_at: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn delete_by_id(&self, id: Uuid) -> Result<(), DomainError>;
    async fn delete_by_user(&self, user_id: Uuid) -> Result<(), DomainError>;
    async fn delete_by_user_except(
        &self,
        user_id: Uuid,
        keep_session_id: Uuid,
    ) -> Result<(), DomainError>;
}

#[async_trait]
pub trait FileSystemPort: Send + Sync {
    async fn list_directory(
        &self,
        path: &RelativeFilePath,
        show_hidden: bool,
    ) -> Result<DirectoryContents, DomainError>;
    async fn search(
        &self,
        base_path: &RelativeFilePath,
        query: &str,
        show_hidden: bool,
        category: Option<crate::domain::entities::FileCategory>,
        refresh: bool,
    ) -> Result<Vec<FileEntry>, DomainError>;
    async fn get_metadata(&self, path: &RelativeFilePath) -> Result<FileMetadata, DomainError>;
}

#[async_trait]
pub trait FileMutationPort: Send + Sync {
    async fn rename(
        &self,
        path: &RelativeFilePath,
        new_name: &EntryName,
        overwrite: bool,
    ) -> Result<(FileEntry, RelativeFilePath), DomainError>;

    async fn delete(&self, paths: &[RelativeFilePath]) -> Result<u64, DomainError>;

    async fn copy(
        &self,
        paths: &[RelativeFilePath],
        destination_dir: &RelativeFilePath,
        overwrite: bool,
    ) -> Result<Vec<FileEntry>, DomainError>;

    async fn move_paths(
        &self,
        paths: &[RelativeFilePath],
        destination_dir: &RelativeFilePath,
        overwrite: bool,
    ) -> Result<Vec<(RelativeFilePath, FileEntry)>, DomainError>;
}

pub trait PasswordHasher: Send + Sync {
    fn hash_password(&self, password: &str) -> Result<String, DomainError>;
    fn verify_password(&self, password: &str, hash: &str) -> Result<bool, DomainError>;
}

pub trait TokenService: Send + Sync {
    fn issue_access_token(
        &self,
        session_id: Uuid,
        user_id: Uuid,
        username: &str,
        role: UserRole,
    ) -> Result<String, DomainError>;
    fn verify_access_token(&self, token: &str) -> Result<AccessTokenClaims, DomainError>;
    fn generate_refresh_token(&self) -> String;
    fn generate_invite_token(&self) -> String;
    fn hash_refresh_token(&self, token: &str) -> String;
    fn sign_unlock_cookie(&self, slug: &str, ttl_seconds: i64) -> Result<String, DomainError>;
    fn verify_unlock_cookie(&self, cookie_value: &str, expected_slug: &str) -> bool;
    fn sign_download_ticket(
        &self,
        relative_path: &str,
        ttl_seconds: i64,
    ) -> Result<String, DomainError>;
    fn verify_download_ticket(&self, ticket: &str, expected_path: &str) -> bool;
}

/// RFC 6238 TOTP operations (HMAC-SHA1, 6 digits, 30 s step) and recovery codes.
pub trait TotpService: Send + Sync {
    /// Generates a new random base32-encoded shared secret (160 bits).
    fn generate_secret(&self) -> String;
    /// Computes the TOTP code for a given time-step counter.
    fn totp_at_step(&self, secret_base32: &str, step: i64) -> Result<String, DomainError>;
    /// Current time-step counter (30 s period).
    fn current_step(&self, now: DateTime<Utc>) -> i64;
    /// Verifies a user-provided code against the secret, accepting `window` steps on each side.
    fn verify_totp(
        &self,
        secret_base32: &str,
        code: &str,
        step: i64,
        window: i64,
    ) -> Result<Option<i64>, DomainError>;
    fn generate_recovery_codes(&self, count: usize) -> Vec<String>;
    fn normalize_recovery_code(&self, code: &str) -> String;
    fn hash_recovery_code(&self, normalized_code: &str) -> String;
    /// Builds the `otpauth://` provisioning URI for authenticator apps.
    fn otpauth_url(&self, issuer: &str, account_name: &str, secret_base32: &str) -> String;
}

#[async_trait]
pub trait TotpRepository: Send + Sync {
    async fn get(&self, user_id: Uuid) -> Result<Option<TotpConfig>, DomainError>;
    /// Inserts or replaces the (pending) TOTP configuration of a user.
    async fn upsert(&self, config: &TotpConfig) -> Result<(), DomainError>;
    /// Marks the TOTP configuration as confirmed and records the accepted time-step.
    async fn confirm(
        &self,
        user_id: Uuid,
        accepted_step: i64,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn set_last_used_step(
        &self,
        user_id: Uuid,
        step: i64,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn delete(&self, user_id: Uuid) -> Result<(), DomainError>;
    /// Replaces all recovery codes of a user with freshly hashed ones.
    async fn replace_recovery_codes(
        &self,
        user_id: Uuid,
        code_hashes: &[String],
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    /// Marks a recovery code as used; returns false when unknown or already used.
    async fn consume_recovery_code(
        &self,
        user_id: Uuid,
        code_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;
    async fn count_unused_recovery_codes(
        &self,
        user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<u64, DomainError>;
}

#[async_trait]
pub trait ThumbnailPort: Send + Sync {
    async fn get_or_generate_webp(
        &self,
        path: &RelativeFilePath,
    ) -> Result<ThumbnailPayload, DomainError>;
    async fn invalidate_all(&self) -> Result<(), DomainError>;
}

#[async_trait]
pub trait RootFolderRepository: Send + Sync {
    async fn list(&self) -> Result<Vec<crate::domain::entities::RootFolder>, DomainError>;
    async fn find_by_id(
        &self,
        id: Uuid,
    ) -> Result<Option<crate::domain::entities::RootFolder>, DomainError>;
    async fn create(&self, root: &crate::domain::entities::RootFolder) -> Result<(), DomainError>;
    async fn update_read_only(&self, id: Uuid, is_read_only: bool) -> Result<bool, DomainError>;
    async fn delete(&self, id: Uuid) -> Result<bool, DomainError>;
}

pub trait RootRegistryPort: Send + Sync {
    fn canonicalize_directory(&self, raw_path: &str) -> Result<String, DomainError>;
    fn is_path_os_read_only(&self, canonical_path: &str) -> bool;
    fn list_all_roots(&self) -> Vec<crate::domain::entities::RootFolder>;
    fn set_dynamic_roots(
        &self,
        roots: Vec<crate::domain::entities::RootFolder>,
    ) -> Result<(), DomainError>;
}

#[async_trait]
pub trait UploadStoragePort: Send + Sync {
    async fn store_upload(
        &self,
        share_id: Uuid,
        filename: &str,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
    ) -> Result<(std::path::PathBuf, u64), DomainError>;
    async fn resolve_path(
        &self,
        share_id: Uuid,
        filename: &str,
    ) -> Result<std::path::PathBuf, DomainError>;
    async fn delete_upload(&self, share_id: Uuid) -> Result<(), DomainError>;
}
