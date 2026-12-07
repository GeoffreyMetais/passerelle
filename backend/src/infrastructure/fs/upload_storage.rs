use crate::domain::errors::DomainError;
use crate::domain::ports::UploadStoragePort;
use async_trait::async_trait;
use std::path::{Path, PathBuf};
use tokio::fs::{self, File};
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWriteExt};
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
