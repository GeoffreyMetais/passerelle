use crate::domain::entities::RootFolder;
use crate::domain::errors::DomainError;
use crate::domain::ports::RootRegistryPort;
use crate::domain::value_objects::{RelativeFilePath, RootName};
use chrono::{DateTime, Utc};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, RwLock};
use uuid::Uuid;

#[derive(Debug, Clone)]
pub struct MountedRoot {
    pub id: Option<Uuid>,
    pub name: RootName,
    pub canonical_path: PathBuf,
    pub is_static: bool,
    pub configured_read_only: bool,
    pub is_os_read_only: bool,
    pub created_at: Option<DateTime<Utc>>,
}

impl MountedRoot {
    pub fn is_read_only(&self) -> bool {
        self.configured_read_only || self.is_os_read_only
    }

    pub fn is_writable(&self) -> bool {
        !self.is_read_only()
    }
}

#[derive(Debug, Clone)]
pub enum ResolvedTarget {
    VirtualRoot(Vec<MountedRoot>),
    Path {
        canonical_path: PathBuf,
        root_canonical: PathBuf,
        root_name: String,
        is_writable: bool,
        is_root_folder: bool,
    },
}

#[derive(Debug, Default)]
struct RootGuardState {
    static_roots: Vec<MountedRoot>,
    dynamic_roots: Vec<MountedRoot>,
}

impl RootGuardState {
    fn all_roots(&self) -> Vec<MountedRoot> {
        let mut all = Vec::with_capacity(self.static_roots.len() + self.dynamic_roots.len());
        all.extend(self.static_roots.iter().cloned());
        all.extend(self.dynamic_roots.iter().cloned());
        all
    }

    fn total_count(&self) -> usize {
        self.static_roots.len() + self.dynamic_roots.len()
    }
}

#[derive(Clone)]
pub struct PathGuard {
    state: Arc<RwLock<RootGuardState>>,
    roots_version: Arc<AtomicU64>,
}

impl PathGuard {
    pub fn new(data_dir: &Path) -> Result<Self, DomainError> {
        Self::from_static_roots(vec![(None, data_dir.to_path_buf(), false)])
    }

    pub fn from_static_roots(
        entries: Vec<(Option<String>, PathBuf, bool)>,
    ) -> Result<Self, DomainError> {
        if entries.is_empty() {
            return Err(DomainError::ValidationError(
                "At least one DATA_DIR must be configured.".to_string(),
            ));
        }

        let mut static_roots: Vec<MountedRoot> = Vec::with_capacity(entries.len());
        for (alias, raw_path, configured_read_only) in entries {
            let canonical_path = canonicalize_existing_dir(&raw_path)?;
            let name = match alias {
                Some(explicit) => RootName::parse(&explicit)?,
                None => derive_root_name(&canonical_path)?,
            };

            let name_lower = name.as_str().to_ascii_lowercase();
            if static_roots.iter().any(|r| {
                r.name.as_str().to_ascii_lowercase() == name_lower
                    || r.canonical_path == canonical_path
            }) {
                return Err(DomainError::RootAlreadyExists);
            }

            let is_os_read_only = is_path_os_read_only(&canonical_path);

            static_roots.push(MountedRoot {
                id: None,
                name,
                canonical_path,
                is_static: true,
                configured_read_only,
                is_os_read_only,
                created_at: None,
            });
        }

        Ok(Self {
            state: Arc::new(RwLock::new(RootGuardState {
                static_roots,
                dynamic_roots: Vec::new(),
            })),
            roots_version: Arc::new(AtomicU64::new(1)),
        })
    }

    pub fn roots_version(&self) -> u64 {
        self.roots_version.load(Ordering::Acquire)
    }

    pub fn all_mounted_roots(&self) -> Result<Vec<MountedRoot>, DomainError> {
        let state = self
            .state
            .read()
            .map_err(|_| DomainError::Internal("PathGuard lock poisoned".to_string()))?;
        Ok(state.all_roots())
    }

    pub fn is_virtual_root(&self) -> bool {
        self.state
            .read()
            .map(|s| s.total_count() > 1)
            .unwrap_or(false)
    }

    pub fn resolve_target(&self, rel: &RelativeFilePath) -> Result<ResolvedTarget, DomainError> {
        let roots = self
            .state
            .read()
            .map_err(|_| DomainError::Internal("PathGuard lock poisoned".to_string()))?
            .all_roots();

        if roots.is_empty() {
            return Err(DomainError::NotFound);
        }

        if roots.len() == 1 {
            let mounted = &roots[0];
            let root = &mounted.canonical_path;
            let joined = if rel.is_root() {
                root.clone()
            } else {
                root.join(rel.as_str())
            };
            let canonical_path = resolve_within_root(&joined, root)?;
            return Ok(ResolvedTarget::Path {
                canonical_path,
                root_canonical: root.clone(),
                root_name: mounted.name.as_str().to_string(),
                is_writable: mounted.is_writable(),
                is_root_folder: rel.is_root(),
            });
        }

        // Multi-root mode: virtual root at ""
        if rel.is_root() {
            return Ok(ResolvedTarget::VirtualRoot(roots));
        }

        let (root_segment, sub_rel) = match rel.as_str().split_once('/') {
            Some((head, tail)) => (head, tail),
            None => (rel.as_str(), ""),
        };

        let matched = roots
            .iter()
            .find(|r| r.name.as_str() == root_segment)
            .ok_or(DomainError::NotFound)?;

        let joined = if sub_rel.is_empty() {
            matched.canonical_path.clone()
        } else {
            matched.canonical_path.join(sub_rel)
        };
        let canonical_path = resolve_within_root(&joined, &matched.canonical_path)?;
        Ok(ResolvedTarget::Path {
            canonical_path,
            root_canonical: matched.canonical_path.clone(),
            root_name: matched.name.as_str().to_string(),
            is_writable: matched.is_writable(),
            is_root_folder: sub_rel.is_empty(),
        })
    }

    pub fn resolve(&self, rel: &RelativeFilePath) -> Result<PathBuf, DomainError> {
        match self.resolve_target(rel)? {
            ResolvedTarget::VirtualRoot(_) => Err(DomainError::ForbiddenPath),
            ResolvedTarget::Path { canonical_path, .. } => Ok(canonical_path),
        }
    }

    /// Resolves `target_rel` and ensures it is canonically identical to or strictly inside `base_rel`
    /// within the same mounted root. Blocks `..`, sibling escapes, and escaping symlinks.
    pub fn resolve_within_base(
        &self,
        base_rel: &RelativeFilePath,
        target_rel: &RelativeFilePath,
    ) -> Result<PathBuf, DomainError> {
        let base_target = self.resolve_target(base_rel)?;
        let item_target = self.resolve_target(target_rel)?;
        match (base_target, item_target) {
            (
                ResolvedTarget::Path {
                    canonical_path: base_canonical,
                    root_canonical: base_root,
                    ..
                },
                ResolvedTarget::Path {
                    canonical_path: item_canonical,
                    root_canonical: item_root,
                    ..
                },
            ) => {
                if base_root != item_root {
                    return Err(DomainError::ForbiddenPath);
                }
                if !item_canonical.starts_with(&base_canonical) {
                    return Err(DomainError::ForbiddenPath);
                }
                Ok(item_canonical)
            }
            _ => Err(DomainError::ForbiddenPath),
        }
    }

    pub fn is_within_specific_root(candidate: &Path, root_canonical: &Path) -> bool {
        std::fs::canonicalize(candidate)
            .map(|c| c.starts_with(root_canonical))
            .unwrap_or(false)
    }

    pub fn is_within_root(&self, candidate: &Path) -> bool {
        let Ok(canonical) = std::fs::canonicalize(candidate) else {
            return false;
        };
        let Ok(guard) = self.state.read() else {
            return false;
        };
        guard
            .static_roots
            .iter()
            .chain(guard.dynamic_roots.iter())
            .any(|r| canonical.starts_with(&r.canonical_path))
    }

    /// Checks whether `candidate` stays within the same mounted root that owns `base_dir`.
    pub fn is_within_same_root(&self, base_dir: &Path, candidate: &Path) -> bool {
        let Ok(base_canonical) = std::fs::canonicalize(base_dir) else {
            return false;
        };
        let Ok(cand_canonical) = std::fs::canonicalize(candidate) else {
            return false;
        };
        let Ok(guard) = self.state.read() else {
            return false;
        };
        guard
            .static_roots
            .iter()
            .chain(guard.dynamic_roots.iter())
            .find(|r| base_canonical.starts_with(&r.canonical_path))
            .is_some_and(|owner| cand_canonical.starts_with(&owner.canonical_path))
    }
}

impl RootRegistryPort for PathGuard {
    fn canonicalize_directory(&self, raw_path: &str) -> Result<String, DomainError> {
        let canonical =
            canonicalize_existing_dir(Path::new(raw_path)).map_err(|err| match err {
                DomainError::Internal(msg) => DomainError::ValidationError(msg),
                other => other,
            })?;
        Ok(canonical.to_string_lossy().to_string())
    }

    fn is_path_os_read_only(&self, canonical_path: &str) -> bool {
        is_path_os_read_only(Path::new(canonical_path))
    }

    fn list_all_roots(&self) -> Vec<RootFolder> {
        let Ok(guard) = self.state.read() else {
            return Vec::new();
        };
        guard
            .all_roots()
            .into_iter()
            .map(|r| {
                let is_read_only = r.is_read_only();
                RootFolder {
                    id: r.id,
                    name: r.name,
                    path: r.canonical_path.to_string_lossy().to_string(),
                    is_static: r.is_static,
                    is_read_only,
                    is_os_read_only: r.is_os_read_only,
                    created_at: r.created_at,
                }
            })
            .collect()
    }

    fn set_dynamic_roots(&self, roots: Vec<RootFolder>) -> Result<(), DomainError> {
        let mut mounted = Vec::with_capacity(roots.len());
        for root in roots {
            match canonicalize_existing_dir(Path::new(&root.path)) {
                Ok(canonical_path) => {
                    let is_os_read_only = is_path_os_read_only(&canonical_path);
                    mounted.push(MountedRoot {
                        id: root.id,
                        name: root.name,
                        canonical_path,
                        is_static: false,
                        configured_read_only: root.is_read_only,
                        is_os_read_only,
                        created_at: root.created_at,
                    });
                }
                Err(err) => {
                    tracing::warn!(
                        root = %root.name,
                        path = %root.path,
                        error = %err,
                        "Skipping inaccessible dynamic root folder"
                    );
                }
            }
        }

        let mut guard = self
            .state
            .write()
            .map_err(|_| DomainError::Internal("PathGuard lock poisoned".to_string()))?;
        guard.dynamic_roots = mounted;
        self.roots_version.fetch_add(1, Ordering::Release);
        Ok(())
    }
}

/// Checks whether the given directory path is read-only at the OS / mount level without writing to disk.
#[cfg(unix)]
pub fn is_path_os_read_only(path: &Path) -> bool {
    use std::ffi::CString;
    use std::mem::MaybeUninit;
    use std::os::unix::ffi::OsStrExt;

    let Ok(c_path) = CString::new(path.as_os_str().as_bytes()) else {
        return true;
    };

    // SAFETY: `c_path` is a valid NUL-terminated C string for the duration of this call.
    if unsafe { libc::access(c_path.as_ptr(), libc::W_OK) } != 0 {
        return true;
    }

    let mut stat = MaybeUninit::<libc::statvfs>::zeroed();
    // SAFETY: `c_path` is a valid NUL-terminated C string and `stat` points to valid writable memory.
    if unsafe { libc::statvfs(c_path.as_ptr(), stat.as_mut_ptr()) } == 0 {
        // SAFETY: `statvfs` succeeded and initialized `stat`.
        let initialized = unsafe { stat.assume_init() };
        return (initialized.f_flag & libc::ST_RDONLY) != 0;
    }

    // Fail closed: when the mount flags cannot be determined, treat the path as
    // read-only so mutation attempts are refused instead of being attempted.
    true
}

#[cfg(not(unix))]
pub fn is_path_os_read_only(path: &Path) -> bool {
    std::fs::metadata(path)
        .map(|m| m.permissions().readonly())
        .unwrap_or(true)
}

fn canonicalize_existing_dir(path: &Path) -> Result<PathBuf, DomainError> {
    let canonical = std::fs::canonicalize(path).map_err(|e| match e.kind() {
        std::io::ErrorKind::PermissionDenied => DomainError::ForbiddenPath,
        _ => DomainError::Internal(format!("DATA_DIR inaccessible ({}): {e}", path.display())),
    })?;
    if !canonical.is_dir() {
        return Err(DomainError::Internal(format!(
            "DATA_DIR is not a directory: {}",
            canonical.display()
        )));
    }
    Ok(canonical)
}

fn derive_root_name(canonical: &Path) -> Result<RootName, DomainError> {
    let raw = canonical
        .file_name()
        .map(|s| s.to_string_lossy().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "data".to_string());
    RootName::parse(&raw)
}

fn resolve_within_root(joined: &Path, canonical_root: &Path) -> Result<PathBuf, DomainError> {
    let canonical = match std::fs::canonicalize(joined) {
        Ok(p) => p,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
            return Err(DomainError::NotFound);
        }
        Err(e) if e.kind() == std::io::ErrorKind::PermissionDenied => {
            return Err(DomainError::ForbiddenPath);
        }
        Err(e) => {
            return Err(DomainError::Internal(format!(
                "Path canonicalize error: {e}"
            )));
        }
    };

    if !canonical.starts_with(canonical_root) {
        return Err(DomainError::ForbiddenPath);
    }
    Ok(canonical)
}

#[cfg(test)]
mod tests;
