use crate::domain::entities::{
    AccessTokenClaims, FileEntry, ShareLink, TwoFactorTokenClaims, TwoFactorTokenKind, User,
    UserInvite, UserRole, UserRootPermission, UserSession, UserTotpConfig, UserTwoFactorSummary,
    WebAuthnChallenge, WebAuthnChallengePurpose, WebAuthnCredential,
};
use crate::domain::errors::DomainError;
use crate::domain::value_objects::{EntryName, RelativeFilePath, Slug};
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use std::collections::{HashMap, HashSet};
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

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct FileTextContent {
    pub path: RelativeFilePath,
    pub name: String,
    pub content: String,
    pub size_bytes: u64,
    pub modified_at: DateTime<Utc>,
    pub is_writable: bool,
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
    pub allow_folder_browse: Option<bool>,
}

#[derive(Debug, Clone)]
pub struct UserPatch {
    pub role: Option<UserRole>,
    pub is_active: Option<bool>,
    pub require_2fa: Option<bool>,
    pub root_permissions: Option<Vec<UserRootPermission>>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VerifiedRegistrationData {
    pub credential_id: String,
    pub public_key_cose: Vec<u8>,
    pub sign_count: u32,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VerifiedAssertionData {
    pub new_sign_count: u32,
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
pub trait TwoFactorRepository: Send + Sync {
    async fn get_totp(&self, user_id: Uuid) -> Result<Option<UserTotpConfig>, DomainError>;
    async fn upsert_pending_totp(&self, config: &UserTotpConfig) -> Result<(), DomainError>;
    /// Atomically transitions a pending TOTP configuration (`is_enabled = 0`) to enabled.
    /// Returns `Ok(true)` if the transition occurred, or `Ok(false)` if already enabled or missing.
    async fn enable_totp(
        &self,
        user_id: Uuid,
        last_used_step: i64,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;
    /// Atomically advances `last_used_step` only if it is NULL or strictly less than `step`.
    async fn update_totp_last_used_step(
        &self,
        user_id: Uuid,
        step: i64,
    ) -> Result<bool, DomainError>;
    async fn delete_totp(&self, user_id: Uuid) -> Result<(), DomainError>;

    async fn replace_recovery_codes(
        &self,
        user_id: Uuid,
        code_hashes: &[String],
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn count_unused_recovery_codes(&self, user_id: Uuid) -> Result<u32, DomainError>;
    async fn consume_recovery_code(
        &self,
        user_id: Uuid,
        code_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;
    async fn delete_recovery_codes(&self, user_id: Uuid) -> Result<(), DomainError>;

    async fn list_webauthn_credentials(
        &self,
        user_id: Uuid,
    ) -> Result<Vec<WebAuthnCredential>, DomainError>;
    async fn find_webauthn_by_credential_id(
        &self,
        user_id: Uuid,
        credential_id: &str,
    ) -> Result<Option<WebAuthnCredential>, DomainError>;
    async fn create_webauthn_credential(
        &self,
        credential: &WebAuthnCredential,
    ) -> Result<(), DomainError>;
    async fn update_webauthn_usage(
        &self,
        id: Uuid,
        new_sign_count: u32,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
    async fn delete_webauthn_credential(
        &self,
        user_id: Uuid,
        id: Uuid,
    ) -> Result<bool, DomainError>;

    async fn create_webauthn_challenge(
        &self,
        challenge: &WebAuthnChallenge,
    ) -> Result<(), DomainError>;
    async fn consume_webauthn_challenge(
        &self,
        id: Uuid,
        user_id: Uuid,
        purpose: WebAuthnChallengePurpose,
        now: DateTime<Utc>,
    ) -> Result<Option<WebAuthnChallenge>, DomainError>;

    /// Returns whether a 2FA challenge/setup JWT (`jti`) has already been consumed.
    async fn is_two_factor_token_consumed(&self, jti: Uuid) -> Result<bool, DomainError>;
    /// Atomically marks a 2FA challenge/setup JWT (`jti`) as consumed.
    /// Returns `Ok(true)` if newly consumed, or `Ok(false)` if already consumed.
    async fn consume_two_factor_token(
        &self,
        jti: Uuid,
        expires_at: DateTime<Utc>,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;

    async fn reset_all_for_user(&self, user_id: Uuid) -> Result<(), DomainError>;
    async fn get_summary(&self, user_id: Uuid) -> Result<UserTwoFactorSummary, DomainError>;
    async fn list_enabled_user_ids(&self) -> Result<HashSet<Uuid>, DomainError>;

    async fn get_global_require_2fa(&self) -> Result<bool, DomainError>;
    async fn set_global_require_2fa(
        &self,
        enabled: bool,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError>;
}

pub trait TwoFactorCryptoPort: Send + Sync {
    fn generate_totp_secret(&self) -> Result<(String, String), DomainError>;
    fn build_otpauth_uri(&self, username: &str, base32_secret: &str) -> String;
    fn render_qr_svg(&self, otpauth_uri: &str) -> Result<String, DomainError>;
    fn verify_totp_code(
        &self,
        encrypted_secret: &str,
        code: &str,
        unix_timestamp: i64,
        last_used_step: Option<i64>,
    ) -> Result<Option<i64>, DomainError>;
    fn generate_recovery_codes(&self, user_id: Uuid, count: usize) -> Vec<(String, String)>;
    fn hash_recovery_code(&self, user_id: Uuid, raw_code: &str) -> String;
    fn generate_webauthn_challenge(&self) -> String;
    fn resolve_rp_id_and_origin(
        &self,
        origin_header: Option<&str>,
    ) -> Result<(String, String), DomainError>;
    fn verify_webauthn_registration(
        &self,
        expected_challenge: &str,
        expected_origin: &str,
        expected_rp_id: &str,
        client_data_json_b64: &str,
        attestation_object_b64: &str,
    ) -> Result<VerifiedRegistrationData, DomainError>;
    #[allow(clippy::too_many_arguments)]
    fn verify_webauthn_assertion(
        &self,
        expected_challenge: &str,
        expected_origin: &str,
        expected_rp_id: &str,
        stored_public_key_cose: &[u8],
        stored_sign_count: u32,
        client_data_json_b64: &str,
        authenticator_data_b64: &str,
        signature_b64: &str,
    ) -> Result<VerifiedAssertionData, DomainError>;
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
pub trait ApiTokenRepository: Send + Sync {
    async fn create(&self, token: &crate::domain::entities::ApiToken) -> Result<(), DomainError>;
    async fn find_by_hash(
        &self,
        token_hash: &str,
    ) -> Result<Option<crate::domain::entities::ApiToken>, DomainError>;
    async fn find_by_id(
        &self,
        id: Uuid,
    ) -> Result<Option<crate::domain::entities::ApiToken>, DomainError>;
    async fn list_by_user(
        &self,
        user_id: Uuid,
    ) -> Result<Vec<crate::domain::entities::ApiToken>, DomainError>;
    async fn touch_last_used(&self, id: Uuid, now: DateTime<Utc>) -> Result<(), DomainError>;
    async fn delete_by_id(&self, id: Uuid) -> Result<(), DomainError>;
    async fn delete_by_user(&self, user_id: Uuid) -> Result<(), DomainError>;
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
    async fn read_text_file(
        &self,
        path: &RelativeFilePath,
        max_bytes: u64,
    ) -> Result<FileTextContent, DomainError>;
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

    async fn create_directory(
        &self,
        parent_dir: &RelativeFilePath,
        name: &EntryName,
    ) -> Result<FileEntry, DomainError>;

    async fn write_uploaded_file(
        &self,
        destination_dir: &RelativeFilePath,
        name: &EntryName,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
        overwrite: bool,
    ) -> Result<FileEntry, DomainError>;

    async fn write_text_file(
        &self,
        path: &RelativeFilePath,
        content: &str,
        expected_modified_at: Option<DateTime<Utc>>,
    ) -> Result<FileEntry, DomainError>;

    /// Streams an untrusted deposit file to a writable `:rw` directory without EVER overwriting
    /// existing files (auto-renames collisions to `stem (1).ext`, `stem (2).ext`, ...).
    /// Returns `(stored_filename, bytes_written)`.
    async fn write_unique_uploaded_file(
        &self,
        destination_dir: &RelativeFilePath,
        preferred_name: &str,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
    ) -> Result<(String, u64), DomainError>;
}

#[derive(Debug, Clone, Default)]
pub struct FileRequestPatch {
    pub title: Option<String>,
    pub description: Option<String>,
    pub clear_description: bool,
    pub is_revoked: Option<bool>,
    pub expires_at: Option<DateTime<Utc>>,
    pub clear_expiration: bool,
    pub max_files: Option<u64>,
    pub clear_max_files: bool,
    pub max_file_size_bytes: Option<u64>,
    pub clear_max_file_size_bytes: bool,
    pub max_total_bytes: Option<u64>,
    pub clear_max_total_bytes: bool,
    pub allowed_extensions: Option<Vec<String>>,
    pub clear_allowed_extensions: bool,
    pub new_password_hash: Option<String>,
    pub clear_password: bool,
}

#[async_trait]
pub trait FileRequestRepository: Send + Sync {
    async fn create(&self, req: &crate::domain::entities::FileRequest) -> Result<(), DomainError>;
    async fn find_by_id(
        &self,
        id: Uuid,
    ) -> Result<Option<crate::domain::entities::FileRequest>, DomainError>;
    async fn find_by_slug(
        &self,
        slug: &Slug,
    ) -> Result<Option<crate::domain::entities::FileRequest>, DomainError>;
    async fn list(
        &self,
        owner_filter: Option<Uuid>,
    ) -> Result<Vec<crate::domain::entities::FileRequest>, DomainError>;
    async fn update(
        &self,
        id: Uuid,
        patch: FileRequestPatch,
    ) -> Result<crate::domain::entities::FileRequest, DomainError>;
    async fn delete(&self, id: Uuid) -> Result<(), DomainError>;
    /// Atomically increments `uploaded_files_count` by 1 and `uploaded_total_bytes` by `size_bytes`
    /// only when the request is active and within `max_files` and `max_total_bytes`.
    async fn record_upload_atomic(
        &self,
        id: Uuid,
        size_bytes: u64,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError>;
    /// Rolls back a reserved upload quota increment if writing to disk fails afterwards.
    async fn rollback_upload_atomic(&self, id: Uuid, size_bytes: u64) -> Result<(), DomainError>;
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
    fn issue_two_factor_token(
        &self,
        user_id: Uuid,
        username: &str,
        device_name: Option<&str>,
        kind: TwoFactorTokenKind,
        ttl_seconds: i64,
    ) -> Result<String, DomainError>;
    fn verify_two_factor_token(
        &self,
        token: &str,
        expected_kind: TwoFactorTokenKind,
    ) -> Result<TwoFactorTokenClaims, DomainError>;
    fn generate_refresh_token(&self) -> String;
    fn generate_invite_token(&self) -> String;
    fn generate_api_token(&self) -> String;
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
