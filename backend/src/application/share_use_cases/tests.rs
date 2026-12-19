use super::*;
use crate::application::fakes::{
    FakeFileSystem, FakePasswordHasher, FakeRootRegistry, FakeShareRepository, FakeTokenService,
    FakeUploadStorage, test_admin_actor,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::FileMetadata;
use crate::domain::value_objects::RelativeFilePath;
use chrono::Utc;
use std::sync::Arc;

fn setup(max_zip: u64) -> (ShareUseCases, Arc<FakeShareRepository>, Arc<FakeFileSystem>) {
    let shares = Arc::new(FakeShareRepository::default());
    let fs = Arc::new(FakeFileSystem::default());
    let upload_storage = Arc::new(FakeUploadStorage);
    let roots = Arc::new(FakeRootRegistry::default());
    let hasher = Arc::new(FakePasswordHasher);
    let tokens = Arc::new(FakeTokenService::default());

    {
        let mut lock = fs.entries.lock().unwrap();
        lock.push((
            "Photos/Vacances".to_string(),
            FileMetadata {
                name: "Vacances".to_string(),
                relative_path: RelativeFilePath::from_trusted("Photos/Vacances"),
                is_directory: true,
                size_bytes: None,
                total_size_bytes: 5000,
                modified_at: Utc::now(),
                mime_type: None,
                has_thumbnail: false,
            },
            Some(vec![]),
        ));
        lock.push((
            "rapport.pdf".to_string(),
            FileMetadata {
                name: "rapport.pdf".to_string(),
                relative_path: RelativeFilePath::from_trusted("rapport.pdf"),
                is_directory: false,
                size_bytes: Some(1234),
                total_size_bytes: 1234,
                modified_at: Utc::now(),
                mime_type: Some("application/pdf".to_string()),
                has_thumbnail: false,
            },
            None,
        ));
    }

    let uc = ShareUseCases::new(
        shares.clone(),
        fs.clone(),
        upload_storage,
        roots,
        hasher,
        tokens,
        "https://s.domaine.fr".to_string(),
        max_zip,
        100_000_000,
        1_000_000,
    );
    (uc, shares, fs)
}

#[tokio::test]
async fn create_share_with_auto_slug_and_custom_slug() {
    let (uc, _, _) = setup(10_000_000);
    let admin = test_admin_actor();

    let auto_dto = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: None,
                password: None,
                expires_in_seconds: Some(3600),
                max_downloads: Some(5),
                allow_folder_browse: None,
            },
        )
        .await
        .unwrap();
    assert_eq!(auto_dto.slug.len(), 8);
    assert!(auto_dto.is_active);
    assert_eq!(auto_dto.max_downloads, Some(5));

    let custom_dto = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "Photos/Vacances".to_string(),
                custom_slug: Some("vacances-2026".to_string()),
                password: Some("topsecret".to_string()),
                expires_in_seconds: None,
                max_downloads: None,
                allow_folder_browse: Some(false),
            },
        )
        .await
        .unwrap();
    assert_eq!(custom_dto.slug, "vacances-2026");
    assert!(custom_dto.has_password);
    assert!(!custom_dto.allow_folder_browse);
    assert_eq!(custom_dto.public_url, "https://s.domaine.fr/vacances-2026");
    assert_eq!(
        custom_dto.direct_download_url,
        "https://s.domaine.fr/d/vacances-2026"
    );
}

#[tokio::test]
async fn create_share_rejects_oversized_directory_reserved_slug_and_duplicate_slug() {
    let (uc, _, _) = setup(1000); // 1000 bytes max, Vacances is 5000 bytes
    let admin = test_admin_actor();

    let err = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "Photos/Vacances".to_string(),
                custom_slug: None,
                password: None,
                expires_in_seconds: None,
                max_downloads: None,
                allow_folder_browse: None,
            },
        )
        .await
        .unwrap_err();
    assert_eq!(err, DomainError::PayloadTooLarge);

    let (uc2, _, _) = setup(10_000_000);
    assert_eq!(
        uc2.create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: Some("api".to_string()),
                password: None,
                expires_in_seconds: None,
                max_downloads: None,
                allow_folder_browse: None,
            }
        )
        .await
        .unwrap_err(),
        DomainError::ReservedSlug
    );

    uc2.create_share(
        &admin,
        CreateShareCommand {
            relative_path: "rapport.pdf".to_string(),
            custom_slug: Some("mon-doc".to_string()),
            password: None,
            expires_in_seconds: None,
            max_downloads: None,
            allow_folder_browse: None,
        },
    )
    .await
    .unwrap();

    assert_eq!(
        uc2.create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: Some("mon-doc".to_string()),
                password: None,
                expires_in_seconds: None,
                max_downloads: None,
                allow_folder_browse: None,
            }
        )
        .await
        .unwrap_err(),
        DomainError::SlugAlreadyExists
    );
}

#[tokio::test]
async fn unlock_and_quota_and_range_continuation() {
    let (uc, _, _) = setup(10_000_000);
    let admin = test_admin_actor();
    let dto = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: Some("secret-doc".to_string()),
                password: Some("pass123".to_string()),
                expires_in_seconds: None,
                max_downloads: Some(1),
                allow_folder_browse: None,
            },
        )
        .await
        .unwrap();

    // Locked initially
    assert!(matches!(
        uc.get_public_share_info("secret-doc", None).await.unwrap(),
        PublicShareStatus::Locked { .. }
    ));

    // Wrong password fails
    assert_eq!(
        uc.unlock_share("secret-doc", "wrong").await.unwrap_err(),
        DomainError::InvalidPassword
    );

    // Correct password yields valid cookie
    let cookie = uc.unlock_share("secret-doc", "pass123").await.unwrap();
    assert!(matches!(
        uc.get_public_share_info("secret-doc", Some(&cookie))
            .await
            .unwrap(),
        PublicShareStatus::Ready { .. }
    ));

    // First download succeeds (increments count to 1)
    uc.prepare_public_download("secret-doc", Some(&cookie), None, false)
        .await
        .unwrap();

    // Range continuation would fail verify_access only if quota already reached,
    // so test range continuation BEFORE reaching max_downloads on another link:
    let _ = dto;
    let _ = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: Some("range-doc".to_string()),
                password: None,
                expires_in_seconds: None,
                max_downloads: Some(1),
                allow_folder_browse: None,
            },
        )
        .await
        .unwrap();
    // With max_downloads set, a range request is NOT exempt: it consumes quota
    // (fail-closed, so a `Range` header cannot bypass the quota).
    uc.prepare_public_download("range-doc", None, None, true)
        .await
        .unwrap();
    // Quota is now exhausted: any further download fails with QuotaExceeded
    assert_eq!(
        uc.prepare_public_download("range-doc", None, None, false)
            .await
            .unwrap_err(),
        DomainError::QuotaExceeded
    );

    // Without a quota, range continuations keep not double-counting.
    let _ = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: Some("range-doc-unlimited".to_string()),
                password: None,
                expires_in_seconds: None,
                max_downloads: None,
                allow_folder_browse: None,
            },
        )
        .await
        .unwrap();
    uc.prepare_public_download("range-doc-unlimited", None, None, false)
        .await
        .unwrap();
    uc.prepare_public_download("range-doc-unlimited", None, None, true)
        .await
        .unwrap();
    uc.prepare_public_download("range-doc-unlimited", None, None, false)
        .await
        .unwrap();
}

#[tokio::test]
async fn update_share_clears_fields_and_generates_qr_svg() {
    let (uc, _, _) = setup(10_000_000);
    let admin = test_admin_actor();
    let dto = uc
        .create_share(
            &admin,
            CreateShareCommand {
                relative_path: "rapport.pdf".to_string(),
                custom_slug: Some("qr-test".to_string()),
                password: Some("pwd".to_string()),
                expires_in_seconds: Some(600),
                max_downloads: Some(10),
                allow_folder_browse: Some(true),
            },
        )
        .await
        .unwrap();

    let patched = uc
        .update_share(
            &admin,
            dto.id,
            UpdateShareCommand {
                is_revoked: Some(true),
                expires_at: None,
                clear_expiration: true,
                max_downloads: None,
                clear_max_downloads: true,
                new_password: None,
                clear_password: true,
                allow_folder_browse: Some(false),
            },
        )
        .await
        .unwrap();
    assert!(patched.is_revoked);
    assert!(!patched.is_active);
    assert!(patched.expires_at.is_none());
    assert!(patched.max_downloads.is_none());
    assert!(!patched.has_password);
    assert!(!patched.allow_folder_browse);

    let svg = uc.generate_qr_svg(&admin, dto.id).await.unwrap();
    assert!(svg.contains("<svg"));
    assert!(svg.contains("</svg>"));
}

#[tokio::test]
async fn create_collection_share_deduplicates_paths_and_checks_quota() {
    let (uc, _, _) = setup(10_000);
    let admin = test_admin_actor();

    let dto = uc
        .create_collection_share(
            &admin,
            CreateCollectionShareCommand {
                paths: vec![
                    "Photos/Vacances".to_string(),
                    "rapport.pdf".to_string(),
                    "rapport.pdf".to_string(),
                ],
                title: Some("Bundle".to_string()),
                custom_slug: Some("bundle-1".to_string()),
                password: None,
                expires_in_seconds: None,
                max_downloads: None,
            },
        )
        .await
        .unwrap();
    assert_eq!(dto.kind, crate::domain::entities::ShareKind::Collection);
    assert_eq!(dto.collection_item_count, 2);
    assert_eq!(dto.target_name, "Bundle");
    assert_eq!(dto.file_size_bytes, Some(6234));

    let err = uc
        .create_collection_share(
            &admin,
            CreateCollectionShareCommand {
                paths: vec![],
                title: None,
                custom_slug: None,
                password: None,
                expires_in_seconds: None,
                max_downloads: None,
            },
        )
        .await
        .unwrap_err();
    assert!(matches!(err, DomainError::ValidationError(_)));
}
