use crate::domain::entities::RootFolder;
use crate::domain::errors::DomainError;
use crate::domain::ports::{RootFolderRepository, RootRegistryPort};
use crate::domain::value_objects::RootName;
use chrono::Utc;
use std::sync::Arc;
use uuid::Uuid;

#[derive(Clone)]
pub struct RootUseCases {
    repo: Arc<dyn RootFolderRepository>,
    registry: Arc<dyn RootRegistryPort>,
}

impl RootUseCases {
    pub fn new(repo: Arc<dyn RootFolderRepository>, registry: Arc<dyn RootRegistryPort>) -> Self {
        Self { repo, registry }
    }

    pub fn list_roots(&self) -> Vec<RootFolder> {
        self.registry.list_all_roots()
    }

    pub async fn add_root(
        &self,
        raw_name: Option<String>,
        raw_path: String,
    ) -> Result<RootFolder, DomainError> {
        let trimmed_path = raw_path.trim();
        if trimmed_path.is_empty() {
            return Err(DomainError::ValidationError(
                "Root folder path is required.".to_string(),
            ));
        }

        let canonical_path = self.registry.canonicalize_directory(trimmed_path)?;

        let effective_name = match raw_name.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            Some(explicit) => RootName::parse(explicit)?,
            None => {
                let fallback = canonical_path
                    .trim_end_matches(['/', '\\'])
                    .rsplit(['/', '\\'])
                    .next()
                    .filter(|s| !s.is_empty())
                    .unwrap_or("root");
                RootName::parse(fallback)?
            }
        };

        let existing = self.registry.list_all_roots();
        let name_lower = effective_name.as_str().to_ascii_lowercase();
        if existing
            .iter()
            .any(|r| r.name.as_str().to_ascii_lowercase() == name_lower || r.path == canonical_path)
        {
            return Err(DomainError::RootAlreadyExists);
        }

        let root = RootFolder {
            id: Some(Uuid::now_v7()),
            name: effective_name,
            path: canonical_path,
            is_static: false,
            created_at: Some(Utc::now()),
        };

        self.repo.create(&root).await?;
        let updated_dynamic = self.repo.list().await?;
        self.registry.set_dynamic_roots(updated_dynamic)?;

        Ok(root)
    }

    pub async fn delete_root(&self, id: Uuid) -> Result<(), DomainError> {
        let deleted = self.repo.delete(id).await?;
        if !deleted {
            return Err(DomainError::NotFound);
        }
        let updated_dynamic = self.repo.list().await?;
        self.registry.set_dynamic_roots(updated_dynamic)?;
        Ok(())
    }
}
