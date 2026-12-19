use crate::domain::errors::DomainError;
use async_zip::tokio::write::ZipFileWriter;
use async_zip::{Compression, ZipEntryBuilder};
use futures::io::AsyncWriteExt as FuturesAsyncWriteExt;
use std::path::{Path, PathBuf};
use tokio::io::AsyncReadExt;
use tokio_util::io::ReaderStream;
use walkdir::WalkDir;

use super::{PathGuard, is_hidden_name};

/// Collects the file entries of a directory into a ZIP-ready list.
/// Fails on any traversal error so callers can return a proper HTTP error
/// instead of silently streaming an empty archive.
pub async fn collect_zip_entries(
    guard: &PathGuard,
    dir: &Path,
    root_folder_name: &str,
) -> Result<Vec<(PathBuf, String)>, DomainError> {
    let guard = guard.clone();
    let dir = dir.to_path_buf();
    let root_folder_name = root_folder_name.to_string();
    tokio::task::spawn_blocking(move || walk_zip_entries(&guard, &dir, &root_folder_name))
        .await
        .map_err(|e| DomainError::Internal(format!("ZIP directory listing join error: {e}")))?
}

fn walk_zip_entries(
    guard: &PathGuard,
    dir: &Path,
    root_folder_name: &str,
) -> Result<Vec<(PathBuf, String)>, DomainError> {
    let mut files = Vec::new();
    for entry in WalkDir::new(dir)
        .follow_links(false)
        .sort_by_file_name()
        .into_iter()
        .filter_entry(|e| {
            if e.depth() == 0 {
                return true;
            }
            let name = e.file_name().to_string_lossy();
            !is_hidden_name(&name) && guard.is_within_same_root(dir, e.path())
        })
    {
        let entry = entry.map_err(|e| {
            DomainError::Internal(format!(
                "ZIP directory listing failed under {}: {e}",
                dir.display()
            ))
        })?;
        if entry.file_type().is_file() {
            if let Ok(rel) = entry.path().strip_prefix(dir) {
                let rel_str = rel.to_string_lossy().replace('\\', "/");
                let archive_path = format!("{root_folder_name}/{rel_str}");
                files.push((entry.path().to_path_buf(), archive_path));
            }
        }
    }
    Ok(files)
}

/// Collects ZIP-ready entries for a heterogeneous collection of files and directories,
/// deduplicating colliding archive names cleanly while skipping hidden files and escaping symlinks.
pub async fn collect_collection_zip_entries(
    guard: &PathGuard,
    items: Vec<(crate::domain::value_objects::RelativeFilePath, String, bool)>,
) -> Result<Vec<(PathBuf, String)>, DomainError> {
    let guard = guard.clone();
    tokio::task::spawn_blocking(move || {
        let mut used_names = std::collections::HashSet::new();
        let mut files = Vec::new();
        for (rel, display_name, is_directory) in items {
            let abs = match guard.resolve(&rel) {
                Ok(p) => p,
                Err(_) => continue,
            };
            let unique_name = deduplicate_archive_name(&display_name, &mut used_names);
            if is_directory && abs.is_dir() {
                if let Ok(mut sub) = walk_zip_entries(&guard, &abs, &unique_name) {
                    files.append(&mut sub);
                }
            } else if abs.is_file() {
                files.push((abs, unique_name));
            }
        }
        Ok(files)
    })
    .await
    .map_err(|e| DomainError::Internal(format!("ZIP collection listing join error: {e}")))?
}

fn deduplicate_archive_name(raw: &str, used: &mut std::collections::HashSet<String>) -> String {
    let clean = raw.replace(['/', '\\'], "_");
    if used.insert(clean.to_ascii_lowercase()) {
        return clean;
    }
    let (stem, ext) = match clean.rsplit_once('.') {
        Some((s, e)) if !s.is_empty() => (s, Some(e)),
        _ => (clean.as_str(), None),
    };
    for i in 1..10_000u32 {
        let candidate = match ext {
            Some(e) => format!("{stem} ({i}).{e}"),
            None => format!("{stem} ({i})"),
        };
        if used.insert(candidate.to_ascii_lowercase()) {
            return candidate;
        }
    }
    clean
}

/// Generates a ZIP64 stream at constant memory (`Stored` mode, no temporary disk storage).
pub fn stream_directory_zip(
    files: Vec<(PathBuf, String)>,
) -> ReaderStream<tokio::io::DuplexStream> {
    let (writer_half, reader_half) = tokio::io::duplex(65536);

    tokio::spawn(async move {
        let mut zip_writer = ZipFileWriter::with_tokio(writer_half);

        let mut buffer = vec![0u8; 65536];
        for (abs_path, archive_rel_path) in files {
            let Ok(mut file) = tokio::fs::File::open(&abs_path).await else {
                continue;
            };
            let entry_builder = ZipEntryBuilder::new(archive_rel_path.into(), Compression::Stored);
            let Ok(mut entry_writer) = zip_writer.write_entry_stream(entry_builder).await else {
                break;
            };

            while let Ok(n) = file.read(&mut buffer).await {
                if n == 0 {
                    break;
                }
                if FuturesAsyncWriteExt::write_all(&mut entry_writer, &buffer[..n])
                    .await
                    .is_err()
                {
                    return;
                }
            }

            if entry_writer.close().await.is_err() {
                return;
            }
        }

        let _ = zip_writer.close().await;
    });

    ReaderStream::new(reader_half)
}

#[cfg(test)]
mod tests;
