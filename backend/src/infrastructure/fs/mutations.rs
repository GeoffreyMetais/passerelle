//! Filesystem mutation adapter implementing `FileMutationPort` with strict `PathGuard` confinement.

use super::LocalFileSystem;
use super::path_guard::{PathGuard, ResolvedTarget};
use super::search_index::build_file_entry;
use crate::domain::entities::FileEntry;
use crate::domain::errors::DomainError;
use crate::domain::ports::FileMutationPort;
use crate::domain::value_objects::{EntryName, RelativeFilePath};
use async_trait::async_trait;
use std::collections::HashSet;
use std::io::ErrorKind;
use std::path::{Path, PathBuf};
use walkdir::WalkDir;

struct PlannedTransfer {
    src_rel: RelativeFilePath,
    src_abs: PathBuf,
    src_root: PathBuf,
    src_is_dir: bool,
    dest_abs: PathBuf,
    dest_rel: RelativeFilePath,
    name: String,
    target_exists: bool,
}

#[async_trait]
impl FileMutationPort for LocalFileSystem {
    async fn rename(
        &self,
        path: &RelativeFilePath,
        new_name: &EntryName,
        overwrite: bool,
    ) -> Result<(FileEntry, RelativeFilePath), DomainError> {
        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let rel = path.clone();
        let new_name = new_name.clone();

        tokio::task::spawn_blocking(move || {
            let (src_abs, _root_canonical) = match guard.resolve_target(&rel)? {
                ResolvedTarget::VirtualRoot(_)
                | ResolvedTarget::Path {
                    is_root_folder: true,
                    ..
                } => {
                    return Err(DomainError::InvalidOperation(
                        "Cannot rename a root folder.".to_string(),
                    ));
                }
                ResolvedTarget::Path {
                    is_writable: false, ..
                } => {
                    return Err(DomainError::ReadOnly);
                }
                ResolvedTarget::Path {
                    canonical_path,
                    root_canonical,
                    is_writable: true,
                    is_root_folder: false,
                    ..
                } => (canonical_path, root_canonical),
            };

            let src_meta =
                std::fs::symlink_metadata(&src_abs).map_err(|_| DomainError::NotFound)?;
            let src_is_dir = src_meta.is_dir();

            let Some(parent_abs) = src_abs.parent() else {
                return Err(DomainError::InvalidOperation(
                    "Cannot rename a root folder.".to_string(),
                ));
            };
            let dest_abs = parent_abs.join(new_name.as_str());
            let parent_rel = rel.parent().unwrap_or_else(RelativeFilePath::root);
            let new_rel = parent_rel.join_segment(&new_name);

            if src_abs == dest_abs {
                if !overwrite {
                    return Err(DomainError::AlreadyExists(new_rel.as_str().to_string()));
                }
                let meta = std::fs::metadata(&src_abs).map_err(|_| DomainError::NotFound)?;
                let entry = build_file_entry(
                    new_name.as_str().to_string(),
                    new_rel.as_str().to_string(),
                    &meta,
                    true,
                );
                return Ok((entry, new_rel));
            }

            match std::fs::symlink_metadata(&dest_abs) {
                Ok(dest_meta) => {
                    if !overwrite {
                        return Err(DomainError::AlreadyExists(new_rel.as_str().to_string()));
                    }
                    if dest_meta.is_dir() != src_is_dir {
                        return Err(DomainError::InvalidOperation(
                            "Cannot overwrite across different entry types.".to_string(),
                        ));
                    }
                    if src_is_dir {
                        std::fs::remove_dir_all(&dest_abs).map_err(|e| {
                            map_io_mutation_error("Failed to replace existing directory", e)
                        })?;
                    }
                }
                Err(e) if e.kind() == ErrorKind::NotFound => {}
                Err(e) => {
                    return Err(map_io_mutation_error("Failed to inspect target path", e));
                }
            }

            std::fs::rename(&src_abs, &dest_abs)
                .map_err(|e| map_io_mutation_error("Failed to rename item", e))?;

            search_index.invalidate();

            let meta = std::fs::metadata(&dest_abs)
                .map_err(|e| map_io_mutation_error("Failed to read renamed item metadata", e))?;
            let entry = build_file_entry(
                new_name.as_str().to_string(),
                new_rel.as_str().to_string(),
                &meta,
                true,
            );
            Ok((entry, new_rel))
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking rename error: {e}")))?
    }

    async fn delete(&self, paths: &[RelativeFilePath]) -> Result<u64, DomainError> {
        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let paths = paths.to_vec();

        tokio::task::spawn_blocking(move || {
            let mut resolved: Vec<(RelativeFilePath, PathBuf)> = Vec::with_capacity(paths.len());
            for rel in &paths {
                match guard.resolve_target(rel)? {
                    ResolvedTarget::VirtualRoot(_)
                    | ResolvedTarget::Path {
                        is_root_folder: true,
                        ..
                    } => {
                        return Err(DomainError::InvalidOperation(
                            "Cannot delete a root folder.".to_string(),
                        ));
                    }
                    ResolvedTarget::Path {
                        is_writable: false, ..
                    } => {
                        return Err(DomainError::ReadOnly);
                    }
                    ResolvedTarget::Path {
                        canonical_path,
                        is_writable: true,
                        is_root_folder: false,
                        ..
                    } => {
                        resolved.push((rel.clone(), canonical_path));
                    }
                }
            }

            // Skip descendants already covered by a parent directory in the same batch.
            let mut top_targets: Vec<PathBuf> = Vec::with_capacity(resolved.len());
            for (i, (rel, abs)) in resolved.iter().enumerate() {
                let covered_by_ancestor = resolved
                    .iter()
                    .enumerate()
                    .any(|(j, (other_rel, _))| i != j && rel.is_same_or_descendant_of(other_rel));
                if !covered_by_ancestor {
                    top_targets.push(abs.clone());
                }
            }

            let mut deleted_count = 0u64;
            for abs in top_targets {
                let meta = std::fs::symlink_metadata(&abs).map_err(|_| DomainError::NotFound)?;
                if meta.is_dir() {
                    std::fs::remove_dir_all(&abs)
                        .map_err(|e| map_io_mutation_error("Failed to delete directory", e))?;
                } else {
                    std::fs::remove_file(&abs)
                        .map_err(|e| map_io_mutation_error("Failed to delete file", e))?;
                }
                deleted_count += 1;
            }

            search_index.invalidate();
            Ok(deleted_count)
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking delete error: {e}")))?
    }

    async fn copy(
        &self,
        paths: &[RelativeFilePath],
        destination_dir: &RelativeFilePath,
        overwrite: bool,
    ) -> Result<Vec<FileEntry>, DomainError> {
        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let paths = paths.to_vec();
        let destination_dir = destination_dir.clone();

        tokio::task::spawn_blocking(move || {
            let plan = plan_transfers(&guard, &paths, &destination_dir, overwrite, false)?;
            let mut out = Vec::with_capacity(plan.len());

            for item in plan {
                if item.target_exists && item.src_is_dir {
                    std::fs::remove_dir_all(&item.dest_abs).map_err(|e| {
                        map_io_mutation_error("Failed to replace existing directory", e)
                    })?;
                }

                if item.src_is_dir {
                    copy_dir_recursive(&item.src_abs, &item.src_root, &item.dest_abs)?;
                } else {
                    std::fs::copy(&item.src_abs, &item.dest_abs)
                        .map_err(|e| map_io_mutation_error("Failed to copy file", e))?;
                }

                let meta = std::fs::metadata(&item.dest_abs)
                    .map_err(|e| map_io_mutation_error("Failed to read copied item metadata", e))?;
                out.push(build_file_entry(
                    item.name,
                    item.dest_rel.as_str().to_string(),
                    &meta,
                    true,
                ));
            }

            search_index.invalidate();
            Ok(out)
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking copy error: {e}")))?
    }

    async fn move_paths(
        &self,
        paths: &[RelativeFilePath],
        destination_dir: &RelativeFilePath,
        overwrite: bool,
    ) -> Result<Vec<(RelativeFilePath, FileEntry)>, DomainError> {
        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let paths = paths.to_vec();
        let destination_dir = destination_dir.clone();

        tokio::task::spawn_blocking(move || {
            let plan = plan_transfers(&guard, &paths, &destination_dir, overwrite, true)?;
            let mut out = Vec::with_capacity(plan.len());

            for item in plan {
                if item.target_exists && item.src_is_dir {
                    std::fs::remove_dir_all(&item.dest_abs).map_err(|e| {
                        map_io_mutation_error("Failed to replace existing directory", e)
                    })?;
                }

                match std::fs::rename(&item.src_abs, &item.dest_abs) {
                    Ok(()) => {}
                    Err(err) if is_cross_device_error(&err) => {
                        if item.src_is_dir {
                            copy_dir_recursive(&item.src_abs, &item.src_root, &item.dest_abs)?;
                            std::fs::remove_dir_all(&item.src_abs).map_err(|e| {
                                map_io_mutation_error(
                                    "Failed to remove source directory after cross-device move",
                                    e,
                                )
                            })?;
                        } else {
                            std::fs::copy(&item.src_abs, &item.dest_abs).map_err(|e| {
                                map_io_mutation_error(
                                    "Failed to copy file during cross-device move",
                                    e,
                                )
                            })?;
                            std::fs::remove_file(&item.src_abs).map_err(|e| {
                                map_io_mutation_error(
                                    "Failed to remove source file after cross-device move",
                                    e,
                                )
                            })?;
                        }
                    }
                    Err(err) => {
                        return Err(map_io_mutation_error("Failed to move item", err));
                    }
                }

                let meta = std::fs::metadata(&item.dest_abs)
                    .map_err(|e| map_io_mutation_error("Failed to read moved item metadata", e))?;
                let entry =
                    build_file_entry(item.name, item.dest_rel.as_str().to_string(), &meta, true);
                out.push((item.src_rel, entry));
            }

            search_index.invalidate();
            Ok(out)
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking move error: {e}")))?
    }

    async fn create_directory(
        &self,
        parent_dir: &RelativeFilePath,
        name: &EntryName,
    ) -> Result<FileEntry, DomainError> {
        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let parent_dir = parent_dir.clone();
        let name = name.clone();

        tokio::task::spawn_blocking(move || {
            let parent_abs = match guard.resolve_target(&parent_dir)? {
                ResolvedTarget::VirtualRoot(_) => return Err(DomainError::ReadOnly),
                ResolvedTarget::Path {
                    is_writable: false, ..
                } => return Err(DomainError::ReadOnly),
                ResolvedTarget::Path {
                    canonical_path,
                    is_writable: true,
                    ..
                } => canonical_path,
            };

            let parent_meta = std::fs::metadata(&parent_abs).map_err(|_| DomainError::NotFound)?;
            if !parent_meta.is_dir() {
                return Err(DomainError::InvalidOperation(
                    "Parent path must be an existing directory.".to_string(),
                ));
            }

            let target_abs = parent_abs.join(name.as_str());
            let target_rel = parent_dir.join_segment(&name);

            if std::fs::symlink_metadata(&target_abs).is_ok() {
                return Err(DomainError::AlreadyExists(target_rel.as_str().to_string()));
            }

            std::fs::create_dir(&target_abs).map_err(|e| {
                if e.kind() == ErrorKind::AlreadyExists {
                    DomainError::AlreadyExists(target_rel.as_str().to_string())
                } else {
                    map_io_mutation_error("Failed to create directory", e)
                }
            })?;

            search_index.invalidate();

            let meta = std::fs::metadata(&target_abs)
                .map_err(|e| map_io_mutation_error("Failed to read created directory", e))?;
            Ok(build_file_entry(
                name.as_str().to_string(),
                target_rel.as_str().to_string(),
                &meta,
                true,
            ))
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking mkdir error: {e}")))?
    }

    async fn write_uploaded_file(
        &self,
        destination_dir: &RelativeFilePath,
        name: &EntryName,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
        overwrite: bool,
    ) -> Result<FileEntry, DomainError> {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};

        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let destination_dir = destination_dir.clone();
        let name = name.clone();

        let (dest_abs, target_abs, target_rel) = {
            let guard = guard.clone();
            let destination_dir = destination_dir.clone();
            let name = name.clone();
            tokio::task::spawn_blocking(move || {
                let dest_abs = match guard.resolve_target(&destination_dir)? {
                    ResolvedTarget::VirtualRoot(_) => return Err(DomainError::ReadOnly),
                    ResolvedTarget::Path {
                        is_writable: false, ..
                    } => return Err(DomainError::ReadOnly),
                    ResolvedTarget::Path {
                        canonical_path,
                        is_writable: true,
                        ..
                    } => canonical_path,
                };

                let dest_meta = std::fs::metadata(&dest_abs).map_err(|_| DomainError::NotFound)?;
                if !dest_meta.is_dir() {
                    return Err(DomainError::InvalidOperation(
                        "Destination must be an existing directory.".to_string(),
                    ));
                }

                let target_abs = dest_abs.join(name.as_str());
                let target_rel = destination_dir.join_segment(&name);

                match std::fs::symlink_metadata(&target_abs) {
                    Ok(meta) => {
                        if meta.file_type().is_symlink() {
                            return Err(DomainError::InvalidOperation(
                                "Cannot overwrite a symbolic link.".to_string(),
                            ));
                        }
                        if meta.is_dir() {
                            return Err(DomainError::InvalidOperation(
                                "Cannot overwrite a directory with an uploaded file.".to_string(),
                            ));
                        }
                        if !overwrite {
                            return Err(DomainError::AlreadyExists(
                                target_rel.as_str().to_string(),
                            ));
                        }
                    }
                    Err(e) if e.kind() == ErrorKind::NotFound => {}
                    Err(e) => {
                        return Err(map_io_mutation_error(
                            "Failed to inspect upload destination",
                            e,
                        ));
                    }
                }

                Ok((dest_abs, target_abs, target_rel))
            })
            .await
            .map_err(|e| {
                DomainError::Internal(format!("spawn_blocking upload preflight error: {e}"))
            })??
        };

        let tmp_name = format!(".passerelle-upload-{}.tmp", uuid::Uuid::now_v7());
        let tmp_path = dest_abs.join(tmp_name);
        let mut temp_guard = AsyncTempFileGuard::new(tmp_path.clone());

        let mut tmp_file = tokio::fs::OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&tmp_path)
            .await
            .map_err(|e| map_io_mutation_error("Failed to create temporary upload file", e))?;

        let mut total_bytes = 0u64;
        let mut buf = vec![0u8; 64 * 1024];
        loop {
            let n = stream
                .read(&mut buf)
                .await
                .map_err(|e| DomainError::Internal(format!("Failed to read upload stream: {e}")))?;
            if n == 0 {
                break;
            }
            total_bytes = total_bytes.saturating_add(n as u64);
            if total_bytes > max_size_bytes {
                drop(tmp_file);
                let _ = tokio::fs::remove_file(&tmp_path).await;
                temp_guard.disarm();
                return Err(DomainError::PayloadTooLarge);
            }
            tmp_file
                .write_all(&buf[..n])
                .await
                .map_err(|e| map_io_mutation_error("Failed to write upload file", e))?;
        }

        tmp_file
            .flush()
            .await
            .map_err(|e| map_io_mutation_error("Failed to flush upload file", e))?;
        drop(tmp_file);

        // Re-check target right before atomic rename when overwrite is disabled.
        let entry = tokio::task::spawn_blocking(move || {
            if !overwrite && std::fs::symlink_metadata(&target_abs).is_ok() {
                return Err(DomainError::AlreadyExists(target_rel.as_str().to_string()));
            }
            std::fs::rename(&tmp_path, &target_abs)
                .map_err(|e| map_io_mutation_error("Failed to finalize uploaded file", e))?;

            search_index.invalidate();

            let meta = std::fs::metadata(&target_abs)
                .map_err(|e| map_io_mutation_error("Failed to read uploaded file metadata", e))?;
            Ok(build_file_entry(
                name.as_str().to_string(),
                target_rel.as_str().to_string(),
                &meta,
                true,
            ))
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking upload finalize error: {e}")))?;

        if entry.is_ok() {
            temp_guard.disarm();
        }
        entry
    }

    async fn write_text_file(
        &self,
        path: &RelativeFilePath,
        content: &str,
        expected_modified_at: Option<chrono::DateTime<chrono::Utc>>,
    ) -> Result<FileEntry, DomainError> {
        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let rel = path.clone();
        let content = content.to_string();

        tokio::task::spawn_blocking(move || {
            let Some(file_name) = rel.file_name() else {
                return Err(DomainError::InvalidOperation(
                    "Cannot edit a root folder.".to_string(),
                ));
            };
            let parent_rel = rel.parent().unwrap_or_else(RelativeFilePath::root);
            let parent_abs = match guard.resolve_target(&parent_rel)? {
                ResolvedTarget::VirtualRoot(_) => {
                    return Err(DomainError::InvalidOperation(
                        "Cannot edit a root folder.".to_string(),
                    ));
                }
                ResolvedTarget::Path {
                    is_writable: false, ..
                } => return Err(DomainError::ReadOnly),
                ResolvedTarget::Path {
                    canonical_path,
                    is_writable: true,
                    ..
                } => canonical_path,
            };

            let target_abs = parent_abs.join(file_name);
            let link_meta =
                std::fs::symlink_metadata(&target_abs).map_err(|_| DomainError::NotFound)?;
            if link_meta.file_type().is_symlink() {
                return Err(DomainError::InvalidOperation(
                    "Cannot edit a symbolic link.".to_string(),
                ));
            }
            if link_meta.is_dir() {
                return Err(DomainError::InvalidOperation(
                    "Cannot edit a directory.".to_string(),
                ));
            }
            // Confirm canonical path stays within the configured root.
            let _ = guard.resolve_target(&rel)?;

            if let Some(expected) = expected_modified_at {
                let current_modified = link_meta
                    .modified()
                    .map(chrono::DateTime::<chrono::Utc>::from)
                    .map_err(|e| {
                        DomainError::Internal(format!("Failed to read modification time: {e}"))
                    })?;
                if current_modified.timestamp_millis() != expected.timestamp_millis() {
                    return Err(DomainError::Conflict(
                        "File was modified since it was opened.".to_string(),
                    ));
                }
            }

            let tmp_path =
                parent_abs.join(format!(".passerelle-edit-{}.tmp", uuid::Uuid::now_v7()));
            let mut temp_guard = AsyncTempFileGuard::new(tmp_path.clone());

            {
                use std::io::Write;
                let mut file = std::fs::OpenOptions::new()
                    .write(true)
                    .create_new(true)
                    .open(&tmp_path)
                    .map_err(|e| {
                        map_io_mutation_error("Failed to create temporary edit file", e)
                    })?;
                file.write_all(content.as_bytes())
                    .map_err(|e| map_io_mutation_error("Failed to write temporary edit file", e))?;
                file.flush()
                    .map_err(|e| map_io_mutation_error("Failed to flush temporary edit file", e))?;
            }

            std::fs::rename(&tmp_path, &target_abs)
                .map_err(|e| map_io_mutation_error("Failed to replace edited file", e))?;
            temp_guard.disarm();

            search_index.invalidate();

            let meta = std::fs::metadata(&target_abs)
                .map_err(|e| map_io_mutation_error("Failed to read edited file metadata", e))?;
            let name = rel.file_name().unwrap_or("").to_string();
            Ok(build_file_entry(
                name,
                rel.as_str().to_string(),
                &meta,
                true,
            ))
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking write_text_file error: {e}")))?
    }

    async fn write_unique_uploaded_file(
        &self,
        destination_dir: &RelativeFilePath,
        preferred_name: &str,
        stream: &mut (dyn tokio::io::AsyncRead + Unpin + Send),
        max_size_bytes: u64,
    ) -> Result<(String, u64), DomainError> {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};

        let guard = self.guard().clone();
        let search_index = self.search_index().clone();
        let destination_dir = destination_dir.clone();
        let preferred_name = preferred_name.to_string();

        let dest_abs = {
            let guard = guard.clone();
            let destination_dir = destination_dir.clone();
            tokio::task::spawn_blocking(move || {
                let dest_abs = match guard.resolve_target(&destination_dir)? {
                    ResolvedTarget::VirtualRoot(_) => return Err(DomainError::ReadOnly),
                    ResolvedTarget::Path {
                        is_writable: false, ..
                    } => return Err(DomainError::ReadOnly),
                    ResolvedTarget::Path {
                        canonical_path,
                        is_writable: true,
                        ..
                    } => canonical_path,
                };
                let dest_meta = std::fs::metadata(&dest_abs).map_err(|_| DomainError::NotFound)?;
                if !dest_meta.is_dir() {
                    return Err(DomainError::InvalidOperation(
                        "Destination must be an existing directory.".to_string(),
                    ));
                }
                Ok(dest_abs)
            })
            .await
            .map_err(|e| {
                DomainError::Internal(format!("spawn_blocking deposit preflight error: {e}"))
            })??
        };

        let tmp_name = format!(".passerelle-upload-{}.tmp", uuid::Uuid::now_v7());
        let tmp_path = dest_abs.join(tmp_name);
        let mut temp_guard = AsyncTempFileGuard::new(tmp_path.clone());

        let mut tmp_file = tokio::fs::OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&tmp_path)
            .await
            .map_err(|e| map_io_mutation_error("Failed to create temporary deposit file", e))?;

        let mut total_bytes = 0u64;
        let mut buf = vec![0u8; 64 * 1024];
        loop {
            let n = stream.read(&mut buf).await.map_err(|e| {
                DomainError::Internal(format!("Failed to read deposit stream: {e}"))
            })?;
            if n == 0 {
                break;
            }
            total_bytes = total_bytes.saturating_add(n as u64);
            if total_bytes > max_size_bytes {
                drop(tmp_file);
                let _ = tokio::fs::remove_file(&tmp_path).await;
                temp_guard.disarm();
                return Err(DomainError::PayloadTooLarge);
            }
            tmp_file
                .write_all(&buf[..n])
                .await
                .map_err(|e| map_io_mutation_error("Failed to write deposit file", e))?;
        }

        tmp_file
            .flush()
            .await
            .map_err(|e| map_io_mutation_error("Failed to flush deposit file", e))?;
        drop(tmp_file);

        let result = tokio::task::spawn_blocking(move || {
            let (stem, ext) = split_filename_stem_ext(&preferred_name);
            let mut stored_name: Option<String> = None;

            for idx in 0..10_000u32 {
                let candidate_name = if idx == 0 {
                    preferred_name.clone()
                } else {
                    match ext {
                        Some(e) => format!("{stem} ({idx}).{e}"),
                        None => format!("{stem} ({idx})"),
                    }
                };
                let candidate_path = dest_abs.join(&candidate_name);
                match std::fs::hard_link(&tmp_path, &candidate_path) {
                    Ok(()) => {
                        stored_name = Some(candidate_name);
                        break;
                    }
                    Err(e) if e.kind() == ErrorKind::AlreadyExists => continue,
                    Err(e) => {
                        return Err(map_io_mutation_error(
                            "Failed to finalize deposited file",
                            e,
                        ));
                    }
                }
            }

            let Some(final_name) = stored_name else {
                return Err(DomainError::Conflict(
                    "Unable to allocate a unique filename.".to_string(),
                ));
            };
            let _ = std::fs::remove_file(&tmp_path);
            search_index.invalidate();
            Ok((final_name, total_bytes))
        })
        .await
        .map_err(|e| {
            DomainError::Internal(format!("spawn_blocking deposit finalize error: {e}"))
        })?;

        if result.is_ok() {
            temp_guard.disarm();
        }
        result
    }
}

fn split_filename_stem_ext(name: &str) -> (&str, Option<&str>) {
    match name.rsplit_once('.') {
        Some((stem, ext)) if !stem.is_empty() && !ext.is_empty() => (stem, Some(ext)),
        _ => (name, None),
    }
}

struct AsyncTempFileGuard {
    path: Option<PathBuf>,
}

impl AsyncTempFileGuard {
    fn new(path: PathBuf) -> Self {
        Self { path: Some(path) }
    }

    fn disarm(&mut self) {
        self.path = None;
    }
}

impl Drop for AsyncTempFileGuard {
    fn drop(&mut self) {
        if let Some(path) = self.path.take() {
            let _ = std::fs::remove_file(path);
        }
    }
}

fn plan_transfers(
    guard: &PathGuard,
    paths: &[RelativeFilePath],
    destination_dir: &RelativeFilePath,
    overwrite: bool,
    require_source_writable: bool,
) -> Result<Vec<PlannedTransfer>, DomainError> {
    let dest_abs = match guard.resolve_target(destination_dir)? {
        ResolvedTarget::VirtualRoot(_) => return Err(DomainError::ReadOnly),
        ResolvedTarget::Path {
            is_writable: false, ..
        } => return Err(DomainError::ReadOnly),
        ResolvedTarget::Path {
            canonical_path,
            is_writable: true,
            ..
        } => canonical_path,
    };

    let dest_meta = std::fs::metadata(&dest_abs).map_err(|_| DomainError::NotFound)?;
    if !dest_meta.is_dir() {
        return Err(DomainError::InvalidOperation(
            "Destination must be an existing directory.".to_string(),
        ));
    }

    if require_source_writable {
        for (i, rel) in paths.iter().enumerate() {
            if paths
                .iter()
                .enumerate()
                .any(|(j, other)| i != j && rel.is_same_or_descendant_of(other))
            {
                return Err(DomainError::InvalidOperation(
                    "Cannot move overlapping parent and child paths in the same operation."
                        .to_string(),
                ));
            }
        }
    }

    let mut seen_names = HashSet::with_capacity(paths.len());
    let mut plan = Vec::with_capacity(paths.len());

    for src_rel in paths {
        if src_rel.is_root() {
            return Err(DomainError::InvalidOperation(
                "Cannot copy or move the root directory.".to_string(),
            ));
        }

        let (src_abs, src_root) = match guard.resolve_target(src_rel)? {
            ResolvedTarget::VirtualRoot(_) => {
                return Err(DomainError::InvalidOperation(
                    "Cannot copy or move the virtual root.".to_string(),
                ));
            }
            ResolvedTarget::Path {
                is_root_folder: true,
                ..
            } if require_source_writable => {
                return Err(DomainError::InvalidOperation(
                    "Cannot move a root folder.".to_string(),
                ));
            }
            ResolvedTarget::Path {
                is_writable: false, ..
            } if require_source_writable => {
                return Err(DomainError::ReadOnly);
            }
            ResolvedTarget::Path {
                canonical_path,
                root_canonical,
                ..
            } => (canonical_path, root_canonical),
        };

        let src_meta = std::fs::metadata(&src_abs).map_err(|_| DomainError::NotFound)?;
        let src_is_dir = src_meta.is_dir();

        if src_is_dir && dest_abs.starts_with(&src_abs) {
            return Err(DomainError::InvalidOperation(
                "Cannot copy or move a directory into itself or its descendant.".to_string(),
            ));
        }

        let raw_name = src_rel.file_name().ok_or_else(|| {
            DomainError::InvalidOperation("Source path has no file name.".to_string())
        })?;
        let name = EntryName::parse(raw_name)?;
        if !seen_names.insert(name.as_str().to_string()) {
            return Err(DomainError::InvalidOperation(format!(
                "Multiple items map to the same destination name '{}'.",
                name.as_str()
            )));
        }

        let target_abs = dest_abs.join(name.as_str());
        let target_rel = destination_dir.join_segment(&name);

        if target_abs == src_abs {
            return Err(DomainError::InvalidOperation(
                "Source and destination are identical.".to_string(),
            ));
        }

        let target_exists = match std::fs::symlink_metadata(&target_abs) {
            Ok(target_meta) => {
                if !overwrite {
                    return Err(DomainError::AlreadyExists(target_rel.as_str().to_string()));
                }
                if target_meta.is_dir() != src_is_dir {
                    return Err(DomainError::InvalidOperation(
                        "Cannot overwrite across different entry types.".to_string(),
                    ));
                }
                true
            }
            Err(e) if e.kind() == ErrorKind::NotFound => false,
            Err(e) => {
                return Err(map_io_mutation_error(
                    "Failed to inspect destination path",
                    e,
                ));
            }
        };

        plan.push(PlannedTransfer {
            src_rel: src_rel.clone(),
            src_abs,
            src_root,
            src_is_dir,
            dest_abs: target_abs,
            dest_rel: target_rel,
            name: name.as_str().to_string(),
            target_exists,
        });
    }

    Ok(plan)
}

fn copy_dir_recursive(src_dir: &Path, src_root: &Path, dest_dir: &Path) -> Result<(), DomainError> {
    std::fs::create_dir_all(dest_dir)
        .map_err(|e| map_io_mutation_error("Failed to create destination directory", e))?;

    for item in WalkDir::new(src_dir).follow_links(false).into_iter() {
        let entry = item.map_err(|e| {
            DomainError::Internal(format!(
                "Failed to traverse source directory {}: {e}",
                src_dir.display()
            ))
        })?;

        if entry.depth() == 0 {
            continue;
        }

        // Skip symlinks pointing outside the source root.
        if entry.file_type().is_symlink()
            && !PathGuard::is_within_specific_root(entry.path(), src_root)
        {
            continue;
        }

        let Ok(rel) = entry.path().strip_prefix(src_dir) else {
            continue;
        };
        let target = dest_dir.join(rel);

        if entry.file_type().is_dir() {
            std::fs::create_dir_all(&target)
                .map_err(|e| map_io_mutation_error("Failed to create subdirectory", e))?;
        } else if entry.file_type().is_file() {
            std::fs::copy(entry.path(), &target)
                .map_err(|e| map_io_mutation_error("Failed to copy file", e))?;
        } else if entry.file_type().is_symlink() {
            // In-root symlink: copy file content if target is a file; skip directory symlinks to prevent cycles.
            if let Ok(target_meta) = std::fs::metadata(entry.path())
                && target_meta.is_file()
            {
                std::fs::copy(entry.path(), &target)
                    .map_err(|e| map_io_mutation_error("Failed to copy symlinked file", e))?;
            }
        }
    }

    Ok(())
}

fn is_cross_device_error(err: &std::io::Error) -> bool {
    if err.kind() == ErrorKind::CrossesDevices {
        return true;
    }
    #[cfg(unix)]
    {
        err.raw_os_error() == Some(libc::EXDEV)
    }
    #[cfg(not(unix))]
    {
        false
    }
}

fn map_io_mutation_error(context: &str, err: std::io::Error) -> DomainError {
    if err.kind() == ErrorKind::ReadOnlyFilesystem || err.kind() == ErrorKind::PermissionDenied {
        return DomainError::ReadOnly;
    }
    #[cfg(unix)]
    if matches!(
        err.raw_os_error(),
        Some(libc::EROFS | libc::EACCES | libc::EPERM)
    ) {
        return DomainError::ReadOnly;
    }
    DomainError::Internal(format!("{context}: {err}"))
}
