use super::PathGuard;
use crate::domain::errors::DomainError;
use crate::domain::ports::{ThumbnailPayload, ThumbnailPort};
use crate::domain::value_objects::RelativeFilePath;
use async_trait::async_trait;
use sha2::{Digest, Sha256};
use std::io::Cursor;
use std::path::{Path, PathBuf};

#[derive(Clone)]
pub struct WebpThumbnailer {
    guard: PathGuard,
    cache_dir: PathBuf,
}

impl WebpThumbnailer {
    pub async fn new(guard: PathGuard, state_dir: &Path) -> Result<Self, DomainError> {
        let cache_dir = state_dir.join("cache").join("thumbnails");
        tokio::fs::create_dir_all(&cache_dir).await.map_err(|e| {
            DomainError::Internal(format!("Failed to create cache/thumbnails: {e}"))
        })?;
        Ok(Self { guard, cache_dir })
    }
}

#[async_trait]
impl ThumbnailPort for WebpThumbnailer {
    async fn get_or_generate_webp(
        &self,
        path: &RelativeFilePath,
    ) -> Result<ThumbnailPayload, DomainError> {
        let guard = self.guard.clone();
        let cache_dir = self.cache_dir.clone();
        let rel = path.clone();

        tokio::task::spawn_blocking(move || {
            let source = guard.resolve(&rel)?;
            let meta = std::fs::metadata(&source).map_err(|_| DomainError::NotFound)?;
            if !meta.is_file() {
                return Err(DomainError::NotFound);
            }
            let mtime_nanos = meta
                .modified()
                .ok()
                .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|d| d.as_nanos())
                .unwrap_or(0);

            let mut hasher = Sha256::new();
            hasher.update(rel.as_str().as_bytes());
            hasher.update(b":");
            hasher.update(mtime_nanos.to_le_bytes());
            let hash_hex = hex::encode(hasher.finalize());
            let etag = format!("\"{hash_hex}\"");
            let cache_path = cache_dir.join(format!("{hash_hex}.webp"));

            if cache_path.exists() {
                if let Ok(bytes) = std::fs::read(&cache_path) {
                    return Ok(ThumbnailPayload { bytes, etag });
                }
            }

            let img = image::open(&source)
                .map_err(|e| DomainError::Internal(format!("Image decode error: {e}")))?;
            let resized = img.thumbnail(256, 256);

            let mut buf = Vec::new();
            let mut cursor = Cursor::new(&mut buf);
            resized
                .write_to(&mut cursor, image::ImageFormat::WebP)
                .map_err(|e| DomainError::Internal(format!("WebP encode error: {e}")))?;

            let _ = std::fs::write(&cache_path, &buf);

            Ok(ThumbnailPayload { bytes: buf, etag })
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking thumbnail error: {e}")))?
    }

    async fn invalidate_all(&self) -> Result<(), DomainError> {
        let cache_dir = self.cache_dir.clone();
        tokio::task::spawn_blocking(move || {
            let Ok(entries) = std::fs::read_dir(&cache_dir) else {
                return Ok(());
            };
            for entry in entries.flatten() {
                let path = entry.path();
                if path.extension().and_then(|e| e.to_str()) == Some("webp") {
                    let _ = std::fs::remove_file(path);
                }
            }
            Ok(())
        })
        .await
        .map_err(|e| DomainError::Internal(format!("spawn_blocking cache clear error: {e}")))?
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use image::{ImageBuffer, Rgb};
    use tempfile::TempDir;

    #[tokio::test]
    async fn invalidate_all_clears_cached_webp_thumbnails() {
        let data_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        let img = ImageBuffer::from_fn(32, 32, |x, y| Rgb([(x % 255) as u8, (y % 255) as u8, 64]));
        img.save(data_dir.path().join("pic.png")).unwrap();

        let guard = PathGuard::new(data_dir.path()).unwrap();
        let thumbnailer = WebpThumbnailer::new(guard, state_dir.path()).await.unwrap();
        let rel = RelativeFilePath::parse("pic.png").unwrap();

        let payload = thumbnailer.get_or_generate_webp(&rel).await.unwrap();
        assert!(!payload.bytes.is_empty());

        let cache_dir = state_dir.path().join("cache").join("thumbnails");
        let cached_count_before = std::fs::read_dir(&cache_dir).unwrap().count();
        assert_eq!(cached_count_before, 1);

        thumbnailer.invalidate_all().await.unwrap();
        let cached_count_after = std::fs::read_dir(&cache_dir).unwrap().count();
        assert_eq!(cached_count_after, 0);
    }
}
