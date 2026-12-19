use crate::domain::admin_ops::{
    StorageCleanupRequest, StorageCleanupResult, StorageMaintenancePort, StorageStats,
};
use crate::domain::errors::DomainError;
use chrono::{Duration, Utc};
use std::sync::Arc;

#[derive(Clone)]
pub struct StorageUseCases {
    maintenance: Arc<dyn StorageMaintenancePort>,
}

impl StorageUseCases {
    pub fn new(maintenance: Arc<dyn StorageMaintenancePort>) -> Self {
        Self { maintenance }
    }

    pub async fn get_stats(&self) -> Result<StorageStats, DomainError> {
        self.maintenance.get_stats(Utc::now()).await
    }

    pub async fn cleanup(
        &self,
        req: &StorageCleanupRequest,
    ) -> Result<StorageCleanupResult, DomainError> {
        self.maintenance.cleanup(req, Utc::now()).await
    }

    pub async fn purge_expired_uploads_after_grace(
        &self,
        grace_days: u64,
    ) -> Result<StorageCleanupResult, DomainError> {
        let days = i64::try_from(grace_days).unwrap_or(i64::MAX / 2);
        let cutoff = Utc::now() - Duration::days(days);
        self.maintenance
            .purge_expired_uploads_older_than(cutoff)
            .await
    }
}
