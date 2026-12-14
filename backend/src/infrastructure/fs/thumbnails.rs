use super::PathGuard;
use crate::domain::errors::DomainError;
use crate::domain::ports::{ThumbnailPayload, ThumbnailPort};
use crate::domain::value_objects::RelativeFilePath;
use async_trait::async_trait;
use sha2::{Digest, Sha256};
use std::io::Cursor;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use tokio::sync::Semaphore;

/// Maximum number of full-resolution images decoded in parallel for thumbnail generation.
/// Bounds peak uncompressed pixel-buffer RAM when multiple thumbnails are requested at once.
pub const DEFAULT_MAX_CONCURRENT_THUMBNAIL_DECODES: usize = 2;

enum CacheLookup {
    Hit(ThumbnailPayload),
    Miss {
        source: PathBuf,
        cache_path: PathBuf,
        etag: String,
    },
}

#[derive(Clone)]
pub struct WebpThumbnailer {
    guard: PathGuard,
    cache_dir: PathBuf,
    decode_semaphore: Arc<Semaphore>,
}

impl WebpThumbnailer {
    pub async fn new(guard: PathGuard, state_dir: &Path) -> Result<Self, DomainError> {
        Self::with_max_concurrent_decodes(
            guard,
            state_dir,
            DEFAULT_MAX_CONCURRENT_THUMBNAIL_DECODES,
        )
        .await
    }

    pub async fn with_max_concurrent_decodes(
        guard: PathGuard,
        state_dir: &Path,
        max_concurrent_decodes: usize,
    ) -> Result<Self, DomainError> {
        let cache_dir = state_dir.join("cache").join("thumbnails");
        tokio::fs::create_dir_all(&cache_dir).await.map_err(|e| {
            DomainError::Internal(format!("Failed to create cache/thumbnails: {e}"))
        })?;
        let permits = max_concurrent_decodes.max(1);
        Ok(Self {
            guard,
            cache_dir,
            decode_semaphore: Arc::new(Semaphore::new(permits)),
        })
    }

    pub fn available_decode_permits(&self) -> usize {
        self.decode_semaphore.available_permits()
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

        // Fast path: resolve metadata and serve cached WebP without consuming a decode permit.
        let lookup = tokio::task::spawn_blocking(move || -> Result<CacheLookup, DomainError> {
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

            if cache_path.exists()
                && let Ok(bytes) = std::fs::read(&cache_path)
            {
                return Ok(CacheLookup::Hit(ThumbnailPayload { bytes, etag }));
            }

            Ok(CacheLookup::Miss {
                source,
                cache_path,
                etag,
            })
        })
        .await
        .map_err(|e| {
            DomainError::Internal(format!("spawn_blocking thumbnail lookup error: {e}"))
        })??;

        let (source, cache_path, etag) = match lookup {
            CacheLookup::Hit(payload) => return Ok(payload),
            CacheLookup::Miss {
                source,
                cache_path,
                etag,
            } => (source, cache_path, etag),
        };

        let permit = self
            .decode_semaphore
            .clone()
            .acquire_owned()
            .await
            .map_err(|e| {
                DomainError::Internal(format!("Thumbnail decode semaphore closed: {e}"))
            })?;

        tokio::task::spawn_blocking(move || {
            let _permit = permit;
            // Re-check disk cache in case another concurrent request just generated this thumbnail.
            if cache_path.exists()
                && let Ok(bytes) = std::fs::read(&cache_path)
            {
                return Ok(ThumbnailPayload { bytes, etag });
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

    #[tokio::test]
    async fn webp_thumbnailer_bounds_concurrent_decodes_and_releases_permits() {
        let data_dir = TempDir::new().unwrap();
        let state_dir = TempDir::new().unwrap();

        let img = ImageBuffer::from_fn(32, 32, |x, y| Rgb([(x % 255) as u8, (y % 255) as u8, 64]));
        img.save(data_dir.path().join("a.png")).unwrap();
        img.save(data_dir.path().join("b.png")).unwrap();

        let guard = PathGuard::new(data_dir.path()).unwrap();
        let thumbnailer = WebpThumbnailer::with_max_concurrent_decodes(guard, state_dir.path(), 1)
            .await
            .unwrap();
        assert_eq!(thumbnailer.available_decode_permits(), 1);

        let rel_a = RelativeFilePath::parse("a.png").unwrap();
        let rel_b = RelativeFilePath::parse("b.png").unwrap();
        let (res_a, res_b) = tokio::join!(
            thumbnailer.get_or_generate_webp(&rel_a),
            thumbnailer.get_or_generate_webp(&rel_b),
        );
        assert!(!res_a.unwrap().bytes.is_empty());
        assert!(!res_b.unwrap().bytes.is_empty());
        assert_eq!(thumbnailer.available_decode_permits(), 1);
    }
}
