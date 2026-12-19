use crate::application::auth_use_cases::AuthenticatedActor;
use crate::domain::entities::{
    AccessScope, AccessTokenClaims, ApiToken, DirectoryListing, FileEntry, RootFolder, ShareLink,
    SortBy, SortOrder, TwoFactorTokenClaims, TwoFactorTokenKind, User, UserInvite, UserRole,
    UserSession, UserTotpConfig, UserTwoFactorSummary, WebAuthnChallenge, WebAuthnChallengePurpose,
    WebAuthnCredential,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    ApiTokenRepository, DirectoryContents, FileMetadata, FileMutationPort, FileSystemPort,
    InviteRepository, PasswordHasher, RootRegistryPort, SessionRepository, SharePatch,
    ShareRepository, ThumbnailPayload, ThumbnailPort, TokenService, TwoFactorRepository,
    UploadStoragePort, UserPatch, UserRepository,
};
use crate::domain::value_objects::{EntryName, RelativeFilePath, RootName, Slug};
use async_trait::async_trait;
use chrono::{DateTime, Duration, Utc};
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Mutex};
use uuid::Uuid;

pub fn test_admin_actor() -> AuthenticatedActor {
    AuthenticatedActor {
        session_id: Uuid::now_v7(),
        user_id: Uuid::now_v7(),
        username: "admin".to_string(),
        role: UserRole::Admin,
        access_scope: AccessScope::Admin,
        token_scopes: None,
    }
}

#[derive(Default)]
pub struct FakeShareRepository {
    pub shares: Mutex<Vec<ShareLink>>,
}

#[async_trait]
impl ShareRepository for FakeShareRepository {
    async fn create(&self, share: &ShareLink) -> Result<(), DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if shares
            .iter()
            .any(|s| s.slug.as_str().eq_ignore_ascii_case(share.slug.as_str()))
        {
            return Err(DomainError::SlugAlreadyExists);
        }
        shares.push(share.clone());
        Ok(())
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<ShareLink>, DomainError> {
        let shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(shares.iter().find(|s| s.id == id).cloned())
    }

    async fn find_by_slug(&self, slug: &Slug) -> Result<Option<ShareLink>, DomainError> {
        let shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(shares
            .iter()
            .find(|s| s.slug.as_str().eq_ignore_ascii_case(slug.as_str()))
            .cloned())
    }

    async fn list(
        &self,
        path_filter: Option<&RelativeFilePath>,
        owner_filter: Option<Uuid>,
        active_only: bool,
        now: DateTime<Utc>,
    ) -> Result<Vec<ShareLink>, DomainError> {
        let shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(shares
            .iter()
            .filter(|s| match path_filter {
                Some(p) => s.relative_path == *p,
                None => true,
            })
            .filter(|s| match owner_filter {
                Some(owner) => s.created_by_user_id == Some(owner),
                None => true,
            })
            .filter(|s| !active_only || s.is_active(now))
            .cloned()
            .collect())
    }

    async fn count_active_by_paths(
        &self,
        paths: &[String],
        owner_filter: Option<Uuid>,
        now: DateTime<Utc>,
    ) -> Result<HashMap<String, u64>, DomainError> {
        let set: HashSet<&str> = paths.iter().map(String::as_str).collect();
        let shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let mut counts = HashMap::new();
        for share in shares.iter() {
            if let Some(owner) = owner_filter
                && share.created_by_user_id != Some(owner)
            {
                continue;
            }
            if share.is_active(now) && set.contains(share.relative_path.as_str()) {
                *counts
                    .entry(share.relative_path.as_str().to_string())
                    .or_insert(0) += 1;
            }
        }
        Ok(counts)
    }

    async fn count_affected_active(
        &self,
        paths: &[RelativeFilePath],
        now: DateTime<Utc>,
    ) -> Result<u64, DomainError> {
        let shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let count = shares
            .iter()
            .filter(|share| {
                share.is_active(now)
                    && paths
                        .iter()
                        .any(|p| share.relative_path.is_same_or_descendant_of(p))
            })
            .count();
        Ok(count as u64)
    }

    async fn revoke_by_paths(&self, paths: &[RelativeFilePath]) -> Result<u64, DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let mut revoked = 0u64;
        for share in shares.iter_mut() {
            if !share.is_revoked
                && paths
                    .iter()
                    .any(|p| share.relative_path.is_same_or_descendant_of(p))
            {
                share.is_revoked = true;
                revoked += 1;
            }
        }
        Ok(revoked)
    }

    async fn remap_paths(
        &self,
        mappings: &[(RelativeFilePath, RelativeFilePath)],
    ) -> Result<u64, DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let mut updated = 0u64;
        for share in shares.iter_mut() {
            if share.is_revoked {
                continue;
            }
            for (old_prefix, new_prefix) in mappings {
                if let Some(new_rel) = share.relative_path.replace_prefix(old_prefix, new_prefix) {
                    if share.relative_path == *old_prefix
                        && let Some(name) = new_rel.file_name()
                    {
                        share.target_name = name.to_string();
                    }
                    share.relative_path = new_rel;
                    updated += 1;
                    break;
                }
            }
        }
        Ok(updated)
    }

    async fn assign_orphans_to_user(&self, user_id: Uuid) -> Result<u64, DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let mut count = 0u64;
        for share in shares.iter_mut() {
            if share.created_by_user_id.is_none() {
                share.created_by_user_id = Some(user_id);
                count += 1;
            }
        }
        Ok(count)
    }

    async fn delete_by_user(&self, user_id: Uuid) -> Result<u64, DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let before = shares.len();
        shares.retain(|s| s.created_by_user_id != Some(user_id));
        Ok((before - shares.len()) as u64)
    }

    async fn update(&self, id: Uuid, patch: SharePatch) -> Result<ShareLink, DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let share = shares
            .iter_mut()
            .find(|s| s.id == id)
            .ok_or(DomainError::NotFound)?;

        if let Some(revoked) = patch.is_revoked {
            share.is_revoked = revoked;
        }
        if patch.clear_expiration {
            share.expires_at = None;
        } else if let Some(exp) = patch.expires_at {
            share.expires_at = Some(exp);
        }
        if patch.clear_max_downloads {
            share.max_downloads = None;
        } else if let Some(max) = patch.max_downloads {
            share.max_downloads = Some(max);
        }
        if patch.clear_password {
            share.password_hash = None;
        } else if let Some(hash) = patch.new_password_hash {
            share.password_hash = Some(hash);
        }
        if let Some(allow_browse) = patch.allow_folder_browse {
            share.allow_folder_browse = allow_browse;
        }
        Ok(share.clone())
    }

    async fn delete(&self, id: Uuid) -> Result<(), DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let before = shares.len();
        shares.retain(|s| s.id != id);
        if shares.len() == before {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }

    async fn increment_download_atomic(
        &self,
        id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let mut shares = self
            .shares
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some(share) = shares.iter_mut().find(|s| s.id == id) else {
            return Ok(false);
        };
        if !share.is_active(now) {
            return Ok(false);
        }
        share.download_count += 1;
        share.last_accessed_at = Some(now);
        Ok(true)
    }
}

#[derive(Default)]
pub struct FakeSessionRepository {
    pub sessions: Mutex<Vec<UserSession>>,
}

#[async_trait]
impl SessionRepository for FakeSessionRepository {
    async fn create(&self, session: &UserSession) -> Result<(), DomainError> {
        let mut sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        sessions.push(session.clone());
        Ok(())
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<UserSession>, DomainError> {
        let sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(sessions.iter().find(|s| s.id == id).cloned())
    }

    async fn find_by_token_hash(
        &self,
        token_hash: &str,
    ) -> Result<Option<UserSession>, DomainError> {
        let sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(sessions
            .iter()
            .find(|s| s.refresh_token_hash == token_hash)
            .cloned())
    }

    async fn list_by_user(
        &self,
        user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<Vec<UserSession>, DomainError> {
        let sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(sessions
            .iter()
            .filter(|s| s.user_id == user_id && !s.is_expired(now))
            .cloned()
            .collect())
    }

    async fn rotate_token(
        &self,
        id: Uuid,
        new_token_hash: &str,
        new_expires_at: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let mut sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let session = sessions
            .iter_mut()
            .find(|s| s.id == id)
            .ok_or(DomainError::Unauthorized)?;
        session.refresh_token_hash = new_token_hash.to_string();
        session.expires_at = new_expires_at;
        Ok(())
    }

    async fn delete_by_id(&self, id: Uuid) -> Result<(), DomainError> {
        let mut sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        sessions.retain(|s| s.id != id);
        Ok(())
    }

    async fn delete_by_user(&self, user_id: Uuid) -> Result<(), DomainError> {
        let mut sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        sessions.retain(|s| s.user_id != user_id);
        Ok(())
    }

    async fn delete_by_user_except(
        &self,
        user_id: Uuid,
        keep_session_id: Uuid,
    ) -> Result<(), DomainError> {
        let mut sessions = self
            .sessions
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        sessions.retain(|s| s.user_id != user_id || s.id == keep_session_id);
        Ok(())
    }
}

#[derive(Default)]
pub struct FakeApiTokenRepository {
    pub tokens: Mutex<Vec<ApiToken>>,
}

#[async_trait]
impl ApiTokenRepository for FakeApiTokenRepository {
    async fn create(&self, token: &ApiToken) -> Result<(), DomainError> {
        let mut tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        tokens.push(token.clone());
        Ok(())
    }

    async fn find_by_hash(&self, token_hash: &str) -> Result<Option<ApiToken>, DomainError> {
        let tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(tokens.iter().find(|t| t.token_hash == token_hash).cloned())
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<ApiToken>, DomainError> {
        let tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(tokens.iter().find(|t| t.id == id).cloned())
    }

    async fn list_by_user(&self, user_id: Uuid) -> Result<Vec<ApiToken>, DomainError> {
        let tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(tokens
            .iter()
            .filter(|t| t.user_id == user_id)
            .cloned()
            .collect())
    }

    async fn touch_last_used(&self, id: Uuid, now: DateTime<Utc>) -> Result<(), DomainError> {
        let mut tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if let Some(t) = tokens.iter_mut().find(|t| t.id == id) {
            t.last_used_at = Some(now);
        }
        Ok(())
    }

    async fn delete_by_id(&self, id: Uuid) -> Result<(), DomainError> {
        let mut tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        tokens.retain(|t| t.id != id);
        Ok(())
    }

    async fn delete_by_user(&self, user_id: Uuid) -> Result<(), DomainError> {
        let mut tokens = self
            .tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        tokens.retain(|t| t.user_id != user_id);
        Ok(())
    }
}

pub type FakeFsEntry = (String, FileMetadata, Option<Vec<FileEntry>>);

#[derive(Default)]
pub struct FakeFileSystem {
    pub entries: Mutex<Vec<FakeFsEntry>>,
    pub text_contents: Mutex<HashMap<String, String>>,
    pub read_only: Mutex<bool>,
}

#[async_trait]
impl FileSystemPort for FakeFileSystem {
    async fn list_directory(
        &self,
        path: &RelativeFilePath,
        _show_hidden: bool,
    ) -> Result<DirectoryContents, DomainError> {
        let is_writable = !*self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let entries = self
            .entries
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        for (p, meta, children) in entries.iter() {
            if p == path.as_str() {
                if !meta.is_directory {
                    return Err(DomainError::NotFound);
                }
                return Ok(DirectoryContents {
                    entries: children.clone().unwrap_or_default(),
                    is_writable,
                });
            }
        }
        Err(DomainError::NotFound)
    }

    async fn search(
        &self,
        _base_path: &RelativeFilePath,
        query: &str,
        _show_hidden: bool,
        category: Option<crate::domain::entities::FileCategory>,
        _refresh: bool,
    ) -> Result<Vec<FileEntry>, DomainError> {
        let entries = self
            .entries
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let mut out = Vec::new();
        for (_p, _meta, children) in entries.iter() {
            if let Some(list) = children {
                for item in list {
                    if let Some(cat) = category
                        && !cat.matches(item)
                    {
                        continue;
                    }
                    if crate::domain::search::matches_search_query(&item.name, &item.path, query) {
                        out.push(item.clone());
                    }
                }
            }
        }
        Ok(out)
    }

    async fn get_metadata(&self, path: &RelativeFilePath) -> Result<FileMetadata, DomainError> {
        let entries = self
            .entries
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        entries
            .iter()
            .find(|(p, _, _)| p == path.as_str())
            .map(|(_, m, _)| m.clone())
            .ok_or(DomainError::NotFound)
    }

    async fn read_text_file(
        &self,
        path: &RelativeFilePath,
        max_bytes: u64,
    ) -> Result<crate::domain::ports::FileTextContent, DomainError> {
        let is_writable = !*self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let entries = self
            .entries
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some((_, meta, _)) = entries.iter().find(|(p, _, _)| p == path.as_str()) else {
            return Err(DomainError::NotFound);
        };
        if meta.is_directory {
            return Err(DomainError::InvalidOperation(
                "Cannot read content of a directory.".to_string(),
            ));
        }
        let text_contents = self
            .text_contents
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let content = text_contents
            .get(path.as_str())
            .cloned()
            .unwrap_or_default();
        let size_bytes = content.len() as u64;
        if size_bytes > max_bytes {
            return Err(DomainError::PayloadTooLarge);
        }
        Ok(crate::domain::ports::FileTextContent {
            path: path.clone(),
            name: meta.name.clone(),
            content,
            size_bytes,
            modified_at: meta.modified_at,
            is_writable,
        })
    }
}

#[derive(Default)]
pub struct FakeFileMutationPort {
    pub read_only: Mutex<bool>,
    pub existing: Mutex<HashMap<String, bool>>, // path -> is_directory
}

impl FakeFileMutationPort {
    fn make_entry(&self, rel: &RelativeFilePath, is_directory: bool) -> FileEntry {
        FileEntry {
            name: rel.file_name().unwrap_or("").to_string(),
            path: rel.as_str().to_string(),
            is_directory,
            size_bytes: if is_directory { None } else { Some(128) },
            modified_at: Utc::now(),
            mime_type: if is_directory {
                None
            } else {
                Some("application/octet-stream".to_string())
            },
            has_thumbnail: false,
            active_share_count: 0,
            is_writable: true,
        }
    }
}

#[async_trait]
impl FileMutationPort for FakeFileMutationPort {
    async fn rename(
        &self,
        path: &RelativeFilePath,
        new_name: &EntryName,
        overwrite: bool,
    ) -> Result<(FileEntry, RelativeFilePath), DomainError> {
        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        if path.is_root() {
            return Err(DomainError::InvalidOperation(
                "Cannot rename root folder.".to_string(),
            ));
        }
        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some(&is_dir) = map.get(path.as_str()) else {
            return Err(DomainError::NotFound);
        };
        let parent = path.parent().unwrap_or_else(RelativeFilePath::root);
        let new_rel = parent.join_segment(new_name);
        if let Some(&target_is_dir) = map.get(new_rel.as_str()) {
            if !overwrite {
                return Err(DomainError::AlreadyExists(new_rel.as_str().to_string()));
            }
            if target_is_dir != is_dir {
                return Err(DomainError::InvalidOperation(
                    "Type mismatch on overwrite.".to_string(),
                ));
            }
        }
        map.remove(path.as_str());
        map.insert(new_rel.as_str().to_string(), is_dir);
        let entry = self.make_entry(&new_rel, is_dir);
        Ok((entry, new_rel))
    }

    async fn delete(&self, paths: &[RelativeFilePath]) -> Result<u64, DomainError> {
        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        for p in paths {
            if p.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot delete root folder.".to_string(),
                ));
            }
            if !map.contains_key(p.as_str()) {
                return Err(DomainError::NotFound);
            }
        }
        let mut count = 0u64;
        for p in paths {
            if map.remove(p.as_str()).is_some() {
                count += 1;
            }
        }
        Ok(count)
    }

    async fn copy(
        &self,
        paths: &[RelativeFilePath],
        destination_dir: &RelativeFilePath,
        overwrite: bool,
    ) -> Result<Vec<FileEntry>, DomainError> {
        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if !destination_dir.is_root()
            && !map.get(destination_dir.as_str()).copied().unwrap_or(false)
        {
            return Err(DomainError::InvalidOperation(
                "Destination must be an existing directory.".to_string(),
            ));
        }
        let mut out = Vec::new();
        for src in paths {
            let Some(&is_dir) = map.get(src.as_str()) else {
                return Err(DomainError::NotFound);
            };
            if is_dir && destination_dir.is_same_or_descendant_of(src) {
                return Err(DomainError::InvalidOperation(
                    "Cannot copy directory into itself.".to_string(),
                ));
            }
            let name = EntryName::parse(src.file_name().unwrap_or(""))?;
            let target = destination_dir.join_segment(&name);
            if let Some(&target_is_dir) = map.get(target.as_str()) {
                if !overwrite {
                    return Err(DomainError::AlreadyExists(target.as_str().to_string()));
                }
                if target_is_dir != is_dir {
                    return Err(DomainError::InvalidOperation(
                        "Type mismatch on overwrite.".to_string(),
                    ));
                }
            }
            map.insert(target.as_str().to_string(), is_dir);
            out.push(self.make_entry(&target, is_dir));
        }
        Ok(out)
    }

    async fn move_paths(
        &self,
        paths: &[RelativeFilePath],
        destination_dir: &RelativeFilePath,
        overwrite: bool,
    ) -> Result<Vec<(RelativeFilePath, FileEntry)>, DomainError> {
        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let mut out = Vec::new();
        for src in paths {
            if src.is_root() {
                return Err(DomainError::InvalidOperation(
                    "Cannot move root folder.".to_string(),
                ));
            }
            let Some(&is_dir) = map.get(src.as_str()) else {
                return Err(DomainError::NotFound);
            };
            if is_dir && destination_dir.is_same_or_descendant_of(src) {
                return Err(DomainError::InvalidOperation(
                    "Cannot move directory into itself.".to_string(),
                ));
            }
            let name = EntryName::parse(src.file_name().unwrap_or(""))?;
            let target = destination_dir.join_segment(&name);
            if let Some(&target_is_dir) = map.get(target.as_str()) {
                if !overwrite {
                    return Err(DomainError::AlreadyExists(target.as_str().to_string()));
                }
                if target_is_dir != is_dir {
                    return Err(DomainError::InvalidOperation(
                        "Type mismatch on overwrite.".to_string(),
                    ));
                }
            }
            map.remove(src.as_str());
            map.insert(target.as_str().to_string(), is_dir);
            out.push((src.clone(), self.make_entry(&target, is_dir)));
        }
        Ok(out)
    }

    async fn create_directory(
        &self,
        parent_dir: &RelativeFilePath,
        name: &EntryName,
    ) -> Result<FileEntry, DomainError> {
        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if !parent_dir.is_root() && !map.get(parent_dir.as_str()).copied().unwrap_or(false) {
            return Err(DomainError::InvalidOperation(
                "Parent path must be an existing directory.".to_string(),
            ));
        }
        let target = parent_dir.join_segment(name);
        if map.contains_key(target.as_str()) {
            return Err(DomainError::AlreadyExists(target.as_str().to_string()));
        }
        map.insert(target.as_str().to_string(), true);
        Ok(self.make_entry(&target, true))
    }

    async fn write_uploaded_file(
        &self,
        destination_dir: &RelativeFilePath,
        name: &EntryName,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
        overwrite: bool,
    ) -> Result<FileEntry, DomainError> {
        use tokio::io::AsyncReadExt;

        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        let target = destination_dir.join_segment(name);
        {
            let map = self
                .existing
                .lock()
                .map_err(|e| DomainError::Internal(e.to_string()))?;
            if !destination_dir.is_root()
                && !map.get(destination_dir.as_str()).copied().unwrap_or(false)
            {
                return Err(DomainError::InvalidOperation(
                    "Destination must be an existing directory.".to_string(),
                ));
            }
            if let Some(&is_dir) = map.get(target.as_str()) {
                if is_dir {
                    return Err(DomainError::InvalidOperation(
                        "Cannot overwrite a directory.".to_string(),
                    ));
                }
                if !overwrite {
                    return Err(DomainError::AlreadyExists(target.as_str().to_string()));
                }
            }
        }

        let mut total = 0u64;
        let mut buf = [0u8; 4096];
        loop {
            let n = stream
                .read(&mut buf)
                .await
                .map_err(|e| DomainError::Internal(e.to_string()))?;
            if n == 0 {
                break;
            }
            total = total.saturating_add(n as u64);
            if total > max_size_bytes {
                return Err(DomainError::PayloadTooLarge);
            }
        }

        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        map.insert(target.as_str().to_string(), false);
        let mut entry = self.make_entry(&target, false);
        entry.size_bytes = Some(total);
        Ok(entry)
    }

    async fn write_text_file(
        &self,
        path: &RelativeFilePath,
        content: &str,
        expected_modified_at: Option<DateTime<Utc>>,
    ) -> Result<FileEntry, DomainError> {
        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }
        let map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some(&is_dir) = map.get(path.as_str()) else {
            return Err(DomainError::NotFound);
        };
        if is_dir {
            return Err(DomainError::InvalidOperation(
                "Cannot edit a directory.".to_string(),
            ));
        }
        if let Some(expected) = expected_modified_at {
            // Tests store a fixed timestamp in FakeFileSystem; reject if expected is far from now.
            let diff_secs = (Utc::now() - expected).num_seconds().abs();
            if diff_secs > 60 {
                return Err(DomainError::Conflict(
                    "File was modified concurrently.".to_string(),
                ));
            }
        }
        let mut entry = self.make_entry(path, false);
        entry.size_bytes = Some(content.len() as u64);
        Ok(entry)
    }

    async fn write_unique_uploaded_file(
        &self,
        destination_dir: &RelativeFilePath,
        preferred_name: &str,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
    ) -> Result<(String, u64), DomainError> {
        use tokio::io::AsyncReadExt;

        if *self
            .read_only
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?
        {
            return Err(DomainError::ReadOnly);
        }

        let mut total = 0u64;
        let mut buf = [0u8; 4096];
        loop {
            let n = stream
                .read(&mut buf)
                .await
                .map_err(|e| DomainError::Internal(e.to_string()))?;
            if n == 0 {
                break;
            }
            total = total.saturating_add(n as u64);
            if total > max_size_bytes {
                return Err(DomainError::PayloadTooLarge);
            }
        }

        let mut map = self
            .existing
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let (stem, ext) = match preferred_name.rsplit_once('.') {
            Some((s, e)) if !s.is_empty() && !e.is_empty() => (s, Some(e)),
            _ => (preferred_name, None),
        };
        for idx in 0..10_000u32 {
            let candidate = if idx == 0 {
                preferred_name.to_string()
            } else {
                match ext {
                    Some(e) => format!("{stem} ({idx}).{e}"),
                    None => format!("{stem} ({idx})"),
                }
            };
            let full = if destination_dir.is_root() {
                candidate.clone()
            } else {
                format!("{}/{}", destination_dir.as_str(), candidate)
            };
            if let std::collections::hash_map::Entry::Vacant(e) = map.entry(full) {
                e.insert(false);
                return Ok((candidate, total));
            }
        }
        Err(DomainError::Conflict(
            "Unable to allocate unique fake filename.".to_string(),
        ))
    }
}

pub struct FakePasswordHasher;

impl PasswordHasher for FakePasswordHasher {
    fn hash_password(&self, password: &str) -> Result<String, DomainError> {
        Ok(format!("fakehash:{password}"))
    }

    fn verify_password(&self, password: &str, hash: &str) -> Result<bool, DomainError> {
        Ok(hash == format!("fakehash:{password}"))
    }
}

#[derive(Default)]
pub struct FakeTokenService {
    pub counter: Mutex<u64>,
}

impl TokenService for FakeTokenService {
    fn issue_access_token(
        &self,
        session_id: Uuid,
        user_id: Uuid,
        username: &str,
        role: UserRole,
    ) -> Result<String, DomainError> {
        Ok(format!(
            "access:{session_id}:{user_id}:{username}:{}",
            role.as_str()
        ))
    }

    fn verify_access_token(&self, token: &str) -> Result<AccessTokenClaims, DomainError> {
        let parts: Vec<&str> = token.split(':').collect();
        if parts.len() == 5 && parts[0] == "access" {
            let session_id = Uuid::parse_str(parts[1]).map_err(|_| DomainError::Unauthorized)?;
            let user_id = Uuid::parse_str(parts[2]).map_err(|_| DomainError::Unauthorized)?;
            let role = UserRole::parse(parts[4]).map_err(|_| DomainError::Unauthorized)?;
            return Ok(AccessTokenClaims {
                session_id,
                user_id,
                username: parts[3].to_string(),
                role,
            });
        }
        Err(DomainError::Unauthorized)
    }

    fn issue_two_factor_token(
        &self,
        user_id: Uuid,
        username: &str,
        device_name: Option<&str>,
        kind: TwoFactorTokenKind,
        ttl_seconds: i64,
    ) -> Result<String, DomainError> {
        let k = match kind {
            TwoFactorTokenKind::Verify => "verify",
            TwoFactorTokenKind::Setup => "setup",
        };
        let jti = Uuid::now_v7();
        let exp = (Utc::now() + Duration::seconds(ttl_seconds)).timestamp();
        Ok(format!(
            "2fa:{k}:{jti}:{exp}:{user_id}:{username}:{}",
            device_name.unwrap_or("")
        ))
    }

    fn verify_two_factor_token(
        &self,
        token: &str,
        expected_kind: TwoFactorTokenKind,
    ) -> Result<TwoFactorTokenClaims, DomainError> {
        let parts: Vec<&str> = token.splitn(7, ':').collect();
        let exp_k = match expected_kind {
            TwoFactorTokenKind::Verify => "verify",
            TwoFactorTokenKind::Setup => "setup",
        };
        if parts.len() == 7 && parts[0] == "2fa" && parts[1] == exp_k {
            let jti =
                Uuid::parse_str(parts[2]).map_err(|_| DomainError::TwoFactorChallengeExpired)?;
            let exp_ts = parts[3]
                .parse::<i64>()
                .map_err(|_| DomainError::TwoFactorChallengeExpired)?;
            let expires_at = DateTime::from_timestamp(exp_ts, 0)
                .ok_or(DomainError::TwoFactorChallengeExpired)?;
            let user_id =
                Uuid::parse_str(parts[4]).map_err(|_| DomainError::TwoFactorChallengeExpired)?;
            return Ok(TwoFactorTokenClaims {
                jti,
                user_id,
                username: parts[5].to_string(),
                device_name: if parts[6].is_empty() {
                    None
                } else {
                    Some(parts[6].to_string())
                },
                kind: expected_kind,
                expires_at,
            });
        }
        Err(DomainError::TwoFactorChallengeExpired)
    }

    fn generate_refresh_token(&self) -> String {
        let mut c = self.counter.lock().unwrap_or_else(|e| e.into_inner());
        *c += 1;
        format!("rt_fake_{}", *c)
    }

    fn generate_invite_token(&self) -> String {
        let mut c = self.counter.lock().unwrap_or_else(|e| e.into_inner());
        *c += 1;
        format!("inv_fake_{}", *c)
    }

    fn generate_api_token(&self) -> String {
        let mut c = self.counter.lock().unwrap_or_else(|e| e.into_inner());
        *c += 1;
        format!("pat_fake_{:016x}", *c)
    }

    fn hash_refresh_token(&self, token: &str) -> String {
        let mut hasher = Sha256::new();
        hasher.update(token.as_bytes());
        hex::encode(hasher.finalize())
    }

    fn sign_unlock_cookie(&self, slug: &str, _ttl_seconds: i64) -> Result<String, DomainError> {
        Ok(format!("cookie:{slug}"))
    }

    fn verify_unlock_cookie(&self, cookie_value: &str, expected_slug: &str) -> bool {
        cookie_value == format!("cookie:{expected_slug}")
    }

    fn sign_download_ticket(
        &self,
        relative_path: &str,
        _ttl_seconds: i64,
    ) -> Result<String, DomainError> {
        Ok(format!("ticket:{relative_path}"))
    }

    fn verify_download_ticket(&self, ticket: &str, expected_path: &str) -> bool {
        ticket == format!("ticket:{expected_path}")
    }
}

#[derive(Default)]
pub struct FakeUserRepository {
    pub users: Mutex<Vec<User>>,
}

#[async_trait]
impl UserRepository for FakeUserRepository {
    async fn count(&self) -> Result<u64, DomainError> {
        let users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(users.len() as u64)
    }

    async fn count_active_admins(&self) -> Result<u64, DomainError> {
        let users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(users
            .iter()
            .filter(|u| u.role.is_admin() && u.is_active)
            .count() as u64)
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<User>, DomainError> {
        let users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(users.iter().find(|u| u.id == id).cloned())
    }

    async fn find_by_username(&self, username: &str) -> Result<Option<User>, DomainError> {
        let users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(users
            .iter()
            .find(|u| u.username.as_str().eq_ignore_ascii_case(username))
            .cloned())
    }

    async fn list_all(&self) -> Result<Vec<User>, DomainError> {
        let users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(users.clone())
    }

    async fn create(&self, user: &User) -> Result<(), DomainError> {
        let mut users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if users.iter().any(|u| {
            u.username
                .as_str()
                .eq_ignore_ascii_case(user.username.as_str())
        }) {
            return Err(DomainError::UserAlreadyExists);
        }
        users.push(user.clone());
        Ok(())
    }

    async fn create_first_admin_atomic(&self, user: &User) -> Result<(), DomainError> {
        let mut users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if !users.is_empty() {
            return Err(DomainError::SetupAlreadyCompleted);
        }
        users.push(user.clone());
        Ok(())
    }

    async fn update(
        &self,
        id: Uuid,
        patch: UserPatch,
        now: DateTime<Utc>,
    ) -> Result<User, DomainError> {
        let mut users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let user = users
            .iter_mut()
            .find(|u| u.id == id)
            .ok_or(DomainError::NotFound)?;
        if let Some(role) = patch.role {
            user.role = role;
        }
        if let Some(is_active) = patch.is_active {
            user.is_active = is_active;
        }
        if let Some(require_2fa) = patch.require_2fa {
            user.require_2fa = require_2fa;
        }
        if let Some(perms) = patch.root_permissions {
            user.root_permissions = perms;
        }
        user.updated_at = now;
        Ok(user.clone())
    }

    async fn update_password(
        &self,
        id: Uuid,
        new_password_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let mut users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let user = users
            .iter_mut()
            .find(|u| u.id == id)
            .ok_or(DomainError::NotFound)?;
        user.password_hash = new_password_hash.to_string();
        user.updated_at = now;
        Ok(())
    }

    async fn delete(&self, id: Uuid) -> Result<(), DomainError> {
        let mut users = self
            .users
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let before = users.len();
        users.retain(|u| u.id != id);
        if users.len() == before {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }
}

#[allow(dead_code)]
#[derive(Default)]
pub struct FakeInviteRepository {
    pub invites: Mutex<Vec<UserInvite>>,
}

#[async_trait]
impl InviteRepository for FakeInviteRepository {
    async fn create(&self, invite: &UserInvite) -> Result<(), DomainError> {
        let mut invites = self
            .invites
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        invites.push(invite.clone());
        Ok(())
    }

    async fn find_by_token_hash(
        &self,
        token_hash: &str,
    ) -> Result<Option<UserInvite>, DomainError> {
        let invites = self
            .invites
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(invites.iter().find(|i| i.token_hash == token_hash).cloned())
    }

    async fn list_pending(&self, now: DateTime<Utc>) -> Result<Vec<UserInvite>, DomainError> {
        let invites = self
            .invites
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(invites
            .iter()
            .filter(|i| !i.is_used() && !i.is_expired(now))
            .cloned()
            .collect())
    }

    async fn mark_used(
        &self,
        id: Uuid,
        used_by_user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let mut invites = self
            .invites
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some(inv) = invites.iter_mut().find(|i| i.id == id) else {
            return Ok(false);
        };
        if inv.is_used() || inv.is_expired(now) {
            return Ok(false);
        }
        inv.used_at = Some(now);
        inv.used_by_user_id = Some(used_by_user_id);
        Ok(true)
    }

    async fn delete(&self, id: Uuid) -> Result<bool, DomainError> {
        let mut invites = self
            .invites
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let before = invites.len();
        invites.retain(|i| i.id != id);
        Ok(invites.len() < before)
    }
}

pub struct FakeRootRegistry {
    pub roots: Mutex<Vec<RootFolder>>,
}

impl Default for FakeRootRegistry {
    fn default() -> Self {
        Self {
            roots: Mutex::new(vec![RootFolder {
                id: None,
                name: RootName::from_trusted("data"),
                path: "/data".to_string(),
                is_static: true,
                is_read_only: false,
                is_os_read_only: false,
                created_at: None,
            }]),
        }
    }
}

impl RootRegistryPort for FakeRootRegistry {
    fn canonicalize_directory(&self, raw_path: &str) -> Result<String, DomainError> {
        Ok(raw_path.to_string())
    }

    fn is_path_os_read_only(&self, _canonical_path: &str) -> bool {
        false
    }

    fn list_all_roots(&self) -> Vec<RootFolder> {
        self.roots.lock().map(|r| r.clone()).unwrap_or_default()
    }

    fn set_dynamic_roots(&self, roots: Vec<RootFolder>) -> Result<(), DomainError> {
        let mut guard = self
            .roots
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        *guard = roots;
        Ok(())
    }
}

#[derive(Default)]
pub struct FakeThumbnailer {
    pub invalidations: AtomicUsize,
}

#[async_trait]
impl ThumbnailPort for FakeThumbnailer {
    async fn get_or_generate_webp(
        &self,
        path: &RelativeFilePath,
    ) -> Result<ThumbnailPayload, DomainError> {
        Ok(ThumbnailPayload {
            bytes: format!("webp:{}", path.as_str()).into_bytes(),
            etag: format!("\"etag-{}\"", path.as_str()),
        })
    }

    async fn invalidate_all(&self) -> Result<(), DomainError> {
        self.invalidations.fetch_add(1, Ordering::Relaxed);
        Ok(())
    }
}

// Re-export helpers to avoid unused warnings in test module
#[allow(dead_code)]
fn _keep_types_used(
    _: Arc<FakeShareRepository>,
    _: DirectoryListing,
    _: SortBy,
    _: SortOrder,
    _: Duration,
) {
}

#[derive(Default, Clone)]
pub struct FakeUploadStorage;

#[async_trait]
impl UploadStoragePort for FakeUploadStorage {
    async fn store_upload(
        &self,
        share_id: Uuid,
        filename: &str,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        _max_size_bytes: u64,
    ) -> Result<(std::path::PathBuf, u64), DomainError> {
        let mut buf = Vec::new();
        tokio::io::AsyncReadExt::read_to_end(stream, &mut buf)
            .await
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let size = buf.len() as u64;
        let path = std::env::temp_dir().join(format!("fake_upload_{share_id}_{filename}"));
        tokio::fs::write(&path, &buf)
            .await
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok((path, size))
    }

    async fn resolve_path(
        &self,
        share_id: Uuid,
        filename: &str,
    ) -> Result<std::path::PathBuf, DomainError> {
        Ok(std::env::temp_dir().join(format!("fake_upload_{share_id}_{filename}")))
    }

    async fn delete_upload(&self, share_id: Uuid) -> Result<(), DomainError> {
        let _ = share_id;
        Ok(())
    }
}

#[derive(Default)]
pub struct FakeTwoFactorRepository {
    pub totps: Mutex<HashMap<Uuid, UserTotpConfig>>,
    pub recovery_codes: Mutex<HashMap<Uuid, Vec<(String, bool)>>>,
    pub webauthn_creds: Mutex<Vec<WebAuthnCredential>>,
    pub challenges: Mutex<Vec<WebAuthnChallenge>>,
    pub consumed_tokens: Mutex<HashMap<Uuid, DateTime<Utc>>>,
    pub global_require_2fa: Mutex<bool>,
}

#[async_trait]
impl TwoFactorRepository for FakeTwoFactorRepository {
    async fn get_totp(&self, user_id: Uuid) -> Result<Option<UserTotpConfig>, DomainError> {
        let map = self
            .totps
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(map.get(&user_id).cloned())
    }

    async fn upsert_pending_totp(&self, config: &UserTotpConfig) -> Result<(), DomainError> {
        let mut map = self
            .totps
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        map.insert(config.user_id, config.clone());
        Ok(())
    }

    async fn enable_totp(
        &self,
        user_id: Uuid,
        last_used_step: i64,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let mut map = self
            .totps
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some(entry) = map.get_mut(&user_id) else {
            return Ok(false);
        };
        if entry.is_enabled {
            return Ok(false);
        }
        entry.is_enabled = true;
        entry.last_used_step = Some(last_used_step);
        entry.confirmed_at = Some(now);
        Ok(true)
    }

    async fn update_totp_last_used_step(
        &self,
        user_id: Uuid,
        step: i64,
    ) -> Result<bool, DomainError> {
        let mut map = self
            .totps
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let Some(entry) = map.get_mut(&user_id) else {
            return Ok(false);
        };
        if !entry.is_enabled || entry.last_used_step.is_some_and(|last| step <= last) {
            return Ok(false);
        }
        entry.last_used_step = Some(step);
        Ok(true)
    }

    async fn delete_totp(&self, user_id: Uuid) -> Result<(), DomainError> {
        let mut map = self
            .totps
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        map.remove(&user_id);
        Ok(())
    }

    async fn replace_recovery_codes(
        &self,
        user_id: Uuid,
        code_hashes: &[String],
        _now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let mut map = self
            .recovery_codes
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        map.insert(
            user_id,
            code_hashes.iter().map(|h| (h.clone(), false)).collect(),
        );
        Ok(())
    }

    async fn count_unused_recovery_codes(&self, user_id: Uuid) -> Result<u32, DomainError> {
        let map = self
            .recovery_codes
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(map
            .get(&user_id)
            .map(|v| v.iter().filter(|(_, used)| !used).count() as u32)
            .unwrap_or(0))
    }

    async fn consume_recovery_code(
        &self,
        user_id: Uuid,
        code_hash: &str,
        _now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let mut map = self
            .recovery_codes
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if let Some(list) = map.get_mut(&user_id) {
            for (h, used) in list.iter_mut() {
                if !*used && h == code_hash {
                    *used = true;
                    return Ok(true);
                }
            }
        }
        Ok(false)
    }

    async fn delete_recovery_codes(&self, user_id: Uuid) -> Result<(), DomainError> {
        let mut map = self
            .recovery_codes
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        map.remove(&user_id);
        Ok(())
    }

    async fn list_webauthn_credentials(
        &self,
        user_id: Uuid,
    ) -> Result<Vec<WebAuthnCredential>, DomainError> {
        let creds = self
            .webauthn_creds
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(creds
            .iter()
            .filter(|c| c.user_id == user_id)
            .cloned()
            .collect())
    }

    async fn find_webauthn_by_credential_id(
        &self,
        user_id: Uuid,
        credential_id: &str,
    ) -> Result<Option<WebAuthnCredential>, DomainError> {
        let creds = self
            .webauthn_creds
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(creds
            .iter()
            .find(|c| c.user_id == user_id && c.credential_id == credential_id)
            .cloned())
    }

    async fn create_webauthn_credential(
        &self,
        credential: &WebAuthnCredential,
    ) -> Result<(), DomainError> {
        let mut creds = self
            .webauthn_creds
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if creds
            .iter()
            .any(|c| c.credential_id == credential.credential_id)
        {
            return Err(DomainError::AlreadyExists(
                "Duplicate credential".to_string(),
            ));
        }
        creds.push(credential.clone());
        Ok(())
    }

    async fn update_webauthn_usage(
        &self,
        id: Uuid,
        new_sign_count: u32,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let mut creds = self
            .webauthn_creds
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        if let Some(c) = creds.iter_mut().find(|c| c.id == id) {
            c.sign_count = new_sign_count;
            c.last_used_at = Some(now);
        }
        Ok(())
    }

    async fn delete_webauthn_credential(
        &self,
        user_id: Uuid,
        id: Uuid,
    ) -> Result<bool, DomainError> {
        let mut creds = self
            .webauthn_creds
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let before = creds.len();
        creds.retain(|c| !(c.id == id && c.user_id == user_id));
        Ok(creds.len() < before)
    }

    async fn create_webauthn_challenge(
        &self,
        challenge: &WebAuthnChallenge,
    ) -> Result<(), DomainError> {
        let mut list = self
            .challenges
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        list.retain(|c| c.expires_at >= challenge.created_at);
        list.push(challenge.clone());
        Ok(())
    }

    async fn consume_webauthn_challenge(
        &self,
        id: Uuid,
        user_id: Uuid,
        purpose: WebAuthnChallengePurpose,
        now: DateTime<Utc>,
    ) -> Result<Option<WebAuthnChallenge>, DomainError> {
        let mut list = self
            .challenges
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        let pos = list
            .iter()
            .position(|c| c.id == id && c.user_id == user_id && c.purpose == purpose);
        let Some(idx) = pos else {
            return Ok(None);
        };
        let item = list.remove(idx);
        if now >= item.expires_at {
            return Ok(None);
        }
        Ok(Some(item))
    }

    async fn is_two_factor_token_consumed(&self, jti: Uuid) -> Result<bool, DomainError> {
        let map = self
            .consumed_tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(map.contains_key(&jti))
    }

    async fn consume_two_factor_token(
        &self,
        jti: Uuid,
        expires_at: DateTime<Utc>,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let mut map = self
            .consumed_tokens
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        map.retain(|_, exp| *exp >= now);
        if map.contains_key(&jti) {
            return Ok(false);
        }
        map.insert(jti, expires_at);
        Ok(true)
    }

    async fn reset_all_for_user(&self, user_id: Uuid) -> Result<(), DomainError> {
        self.delete_totp(user_id).await?;
        self.delete_recovery_codes(user_id).await?;
        let mut creds = self
            .webauthn_creds
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        creds.retain(|c| c.user_id != user_id);
        let mut ch = self
            .challenges
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        ch.retain(|c| c.user_id != user_id);
        Ok(())
    }

    async fn get_summary(&self, user_id: Uuid) -> Result<UserTwoFactorSummary, DomainError> {
        let totp_enabled = self.get_totp(user_id).await?.is_some_and(|t| t.is_enabled);
        let security_key_count = self.list_webauthn_credentials(user_id).await?.len() as u32;
        let recovery_codes_remaining = self.count_unused_recovery_codes(user_id).await?;
        Ok(UserTwoFactorSummary {
            totp_enabled,
            security_key_count,
            recovery_codes_remaining,
        })
    }

    async fn list_enabled_user_ids(&self) -> Result<HashSet<Uuid>, DomainError> {
        let mut ids = HashSet::new();
        {
            let totps = self
                .totps
                .lock()
                .map_err(|e| DomainError::Internal(e.to_string()))?;
            for (uid, cfg) in totps.iter() {
                if cfg.is_enabled {
                    ids.insert(*uid);
                }
            }
        }
        {
            let creds = self
                .webauthn_creds
                .lock()
                .map_err(|e| DomainError::Internal(e.to_string()))?;
            for c in creds.iter() {
                ids.insert(c.user_id);
            }
        }
        Ok(ids)
    }

    async fn get_global_require_2fa(&self) -> Result<bool, DomainError> {
        let guard = self
            .global_require_2fa
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        Ok(*guard)
    }

    async fn set_global_require_2fa(
        &self,
        enabled: bool,
        _now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let mut guard = self
            .global_require_2fa
            .lock()
            .map_err(|e| DomainError::Internal(e.to_string()))?;
        *guard = enabled;
        Ok(())
    }
}
