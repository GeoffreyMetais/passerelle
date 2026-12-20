//! Filesystem adapters: path guard, directory access, mutations, thumbnails, ZIP streaming.

mod local_fs;
mod mutations;
mod path_guard;
mod search_index;
mod sqlite_search_index;
mod storage_maintenance;
mod thumbnails;
mod upload_storage;
mod zip_stream;

pub use local_fs::LocalFileSystem;
pub use path_guard::PathGuard;
pub use search_index::SearchIndex;
pub use storage_maintenance::LocalStorageMaintenance;
pub use thumbnails::WebpThumbnailer;
pub use upload_storage::{LocalUploadStorage, SpooledUpload, spool_upload_stream};
pub use zip_stream::{collect_collection_zip_entries, collect_zip_entries, stream_directory_zip};

use std::path::Path;

const HIDDEN_SYSTEM_NAMES: &[&str] = &["@eaDir", "Thumbs.db", ".DS_Store", "#recycle"];
const THUMBNAIL_EXTS: &[&str] = &["jpg", "jpeg", "png", "webp", "gif"];

pub(crate) fn is_hidden_name(name: &str) -> bool {
    name.starts_with('.') || HIDDEN_SYSTEM_NAMES.contains(&name)
}

pub(crate) fn has_thumbnail_support(name: &str) -> bool {
    Path::new(name)
        .extension()
        .and_then(|e| e.to_str())
        .is_some_and(|ext| THUMBNAIL_EXTS.contains(&ext.to_ascii_lowercase().as_str()))
}
