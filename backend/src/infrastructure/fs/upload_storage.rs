use crate::domain::errors::DomainError;
use crate::domain::ports::UploadStoragePort;
use async_trait::async_trait;
use std::path::{Path, PathBuf};
use tokio::fs::{self, File};
use tokio::io::{AsyncRead, AsyncReadExt, AsyncSeekExt, AsyncWriteExt};
use uuid::Uuid;

#[derive(Clone)]
pub struct LocalUploadStorage {
    state_dir: PathBuf,
}

impl LocalUploadStorage {
    pub fn new(state_dir: PathBuf) -> Self {
        Self { state_dir }
    }

    pub fn uploads_root(&self) -> PathBuf {
        self.state_dir.join("uploads")
    }

    pub fn share_dir(&self, share_id: Uuid) -> PathBuf {
        self.uploads_root().join(share_id.to_string())
    }
}

#[async_trait]
impl UploadStoragePort for LocalUploadStorage {
    async fn store_upload(
        &self,
        share_id: Uuid,
        filename: &str,
        stream: &mut (dyn AsyncRead + Unpin + Send),
        max_size_bytes: u64,
    ) -> Result<(PathBuf, u64), DomainError> {
        let sdir = self.share_dir(share_id);
        fs::create_dir_all(&sdir)
            .await
            .map_err(|e| DomainError::Internal(format!("Failed to create upload dir: {e}")))?;

        let safe_filename = Path::new(filename)
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("file");
        let file_path = sdir.join(safe_filename);

        let mut file = File::create(&file_path)
            .await
            .map_err(|e| DomainError::Internal(format!("Failed to create upload file: {e}")))?;

        let mut total_bytes = 0u64;
        let mut buffer = vec![0u8; 8192];

        loop {
            let n = stream
                .read(&mut buffer)
                .await
                .map_err(|e| DomainError::Internal(format!("Failed to read upload stream: {e}")))?;
            if n == 0 {
                break;
            }
            total_bytes += n as u64;
            if total_bytes > max_size_bytes {
                drop(file);
                let _ = fs::remove_dir_all(&sdir).await;
                return Err(DomainError::PayloadTooLarge);
            }
            file.write_all(&buffer[..n])
                .await
                .map_err(|e| DomainError::Internal(format!("Failed to write upload file: {e}")))?;
        }

        file.flush()
            .await
            .map_err(|e| DomainError::Internal(format!("Failed to flush upload file: {e}")))?;

        Ok((file_path, total_bytes))
    }

    async fn resolve_path(&self, share_id: Uuid, filename: &str) -> Result<PathBuf, DomainError> {
        let sdir = self.share_dir(share_id);
        let safe_filename = Path::new(filename)
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("file");
        let file_path = sdir.join(safe_filename);
        if !file_path.exists() {
            return Err(DomainError::NotFound);
        }
        Ok(file_path)
    }

    async fn delete_upload(&self, share_id: Uuid) -> Result<(), DomainError> {
        let sdir = self.share_dir(share_id);
        if sdir.exists() {
            fs::remove_dir_all(&sdir)
                .await
                .map_err(|e| DomainError::Internal(format!("Failed to remove upload dir: {e}")))?;
        }
        Ok(())
    }
}

/// A multipart file field spooled to a temporary file on disk so that large
/// uploads never buffer in memory. The temporary file is removed on drop.
#[derive(Debug)]
pub struct SpooledUpload {
    path: PathBuf,
    file: Option<File>,
}

impl SpooledUpload {
    pub fn path(&self) -> &Path {
        &self.path
    }

    /// Rewinds the spooled file so it can be streamed into final storage.
    pub async fn rewind(&mut self) -> Result<&mut File, DomainError> {
        let file = self
            .file
            .as_mut()
            .ok_or_else(|| DomainError::Internal("Spooled upload already consumed".to_string()))?;
        file.seek(std::io::SeekFrom::Start(0))
            .await
            .map_err(|e| DomainError::Internal(format!("Failed to rewind spooled upload: {e}")))?;
        Ok(file)
    }
}

impl Drop for SpooledUpload {
    fn drop(&mut self) {
        self.file.take();
        let _ = std::fs::remove_file(&self.path);
    }
}

/// Streams `reader` into a temporary file under `spool_dir`, enforcing
/// `max_size_bytes` while writing so oversized uploads are rejected with
/// `PayloadTooLarge` without ever being buffered in memory. No residue is
/// left on limit violation.
pub async fn spool_upload_stream(
    spool_dir: &Path,
    reader: &mut (dyn AsyncRead + Unpin + Send),
    max_size_bytes: u64,
) -> Result<SpooledUpload, DomainError> {
    fs::create_dir_all(spool_dir)
        .await
        .map_err(|e| DomainError::Internal(format!("Failed to create spool dir: {e}")))?;

    let path = spool_dir.join(format!(".spool-{}.tmp", Uuid::now_v7()));
    // Open read+write so the spooled file can be rewound and streamed into
    // final storage afterwards (File::create would be write-only).
    let mut file = fs::OpenOptions::new()
        .create(true)
        .truncate(true)
        .write(true)
        .read(true)
        .open(&path)
        .await
        .map_err(|e| DomainError::Internal(format!("Failed to create spool file: {e}")))?;

    let write_result: Result<(), DomainError> = async {
        let mut total_bytes = 0u64;
        let mut buffer = vec![0u8; 64 * 1024];
        loop {
            let n = reader
                .read(&mut buffer)
                .await
                .map_err(|e| DomainError::Internal(format!("Failed to read upload stream: {e}")))?;
            if n == 0 {
                break;
            }
            total_bytes += n as u64;
            if total_bytes > max_size_bytes {
                return Err(DomainError::PayloadTooLarge);
            }
            file.write_all(&buffer[..n])
                .await
                .map_err(|e| DomainError::Internal(format!("Failed to write spool file: {e}")))?;
        }
        file.flush()
            .await
            .map_err(|e| DomainError::Internal(format!("Failed to flush spool file: {e}")))?;
        Ok(())
    }
    .await;

    if let Err(err) = write_result {
        drop(file);
        let _ = fs::remove_file(&path).await;
        return Err(err);
    }

    Ok(SpooledUpload {
        path,
        file: Some(file),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::io::AsyncReadExt;

    #[tokio::test]
    async fn spool_streams_within_limit_rewinds_and_cleans_up_on_drop() {
        let dir = tempfile::TempDir::new().unwrap();
        let data = vec![0xAB; 100];
        let mut reader = std::io::Cursor::new(data.clone());

        let mut spool = spool_upload_stream(dir.path(), &mut reader, 1024)
            .await
            .unwrap();
        let path = spool.path().to_path_buf();
        assert!(path.exists());

        let file = spool.rewind().await.unwrap();
        let mut buf = Vec::new();
        file.read_to_end(&mut buf).await.unwrap();
        assert_eq!(buf, data);

        drop(spool);
        assert!(!path.exists(), "spool file must be removed on drop");
    }

    #[tokio::test]
    async fn spool_enforces_limit_during_streaming_and_leaves_no_residue() {
        let dir = tempfile::TempDir::new().unwrap();
        let data = vec![0xCD; 2048];
        let mut reader = std::io::Cursor::new(data);

        let err = spool_upload_stream(dir.path(), &mut reader, 1024)
            .await
            .unwrap_err();
        assert_eq!(err, DomainError::PayloadTooLarge);

        let residue = std::fs::read_dir(dir.path()).unwrap().count();
        assert_eq!(residue, 0, "no spool residue after limit violation");
    }
}
