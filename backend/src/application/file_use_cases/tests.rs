use super::*;
use crate::application::fakes::{
    FakeFileMutationPort, FakeFileSystem, FakeRootRegistry, FakeShareRepository, FakeThumbnailer,
    test_admin_actor,
};
use crate::domain::entities::ShareLink;
use crate::domain::value_objects::Slug;
use chrono::Duration;
use std::sync::atomic::Ordering;
use uuid::Uuid;

fn setup_fs() -> (
    FileUseCases,
    Arc<FakeShareRepository>,
    Arc<FakeFileMutationPort>,
    Arc<FakeThumbnailer>,
) {
    let now = Utc::now();
    let fs = Arc::new(FakeFileSystem::default());
    let mutations = Arc::new(FakeFileMutationPort::default());
    let shares = Arc::new(FakeShareRepository::default());
    let thumb = Arc::new(FakeThumbnailer::default());
    let roots = Arc::new(FakeRootRegistry::default());

    let entries = vec![
        FileEntry {
            name: "zeta.txt".to_string(),
            path: "Photos/Vacances/zeta.txt".to_string(),
            is_directory: false,
            size_bytes: Some(100),
            modified_at: now - Duration::hours(5),
            mime_type: Some("text/plain".to_string()),
            has_thumbnail: false,
            active_share_count: 0,
            is_writable: true,
        },
        FileEntry {
            name: "Japon".to_string(),
            path: "Photos/Vacances/Japon".to_string(),
            is_directory: true,
            size_bytes: None,
            modified_at: now - Duration::hours(1),
            mime_type: None,
            has_thumbnail: false,
            active_share_count: 0,
            is_writable: true,
        },
        FileEntry {
            name: "alpha.jpg".to_string(),
            path: "Photos/Vacances/alpha.jpg".to_string(),
            is_directory: false,
            size_bytes: Some(5000),
            modified_at: now,
            mime_type: Some("image/jpeg".to_string()),
            has_thumbnail: true,
            active_share_count: 0,
            is_writable: true,
        },
    ];

    {
        let mut lock = fs.entries.lock().unwrap();
        lock.push((
            "Photos/Vacances".to_string(),
            FileMetadata {
                name: "Vacances".to_string(),
                relative_path: RelativeFilePath::from_trusted("Photos/Vacances"),
                is_directory: true,
                size_bytes: None,
                total_size_bytes: 5100,
                modified_at: now,
                mime_type: None,
                has_thumbnail: false,
            },
            Some(entries),
        ));
        lock.push((
            "Photos/Vacances/alpha.jpg".to_string(),
            FileMetadata {
                name: "alpha.jpg".to_string(),
                relative_path: RelativeFilePath::from_trusted("Photos/Vacances/alpha.jpg"),
                is_directory: false,
                size_bytes: Some(5000),
                total_size_bytes: 5000,
                modified_at: now,
                mime_type: Some("image/jpeg".to_string()),
                has_thumbnail: true,
            },
            None,
        ));
    }

    {
        let mut mlock = mutations.existing.lock().unwrap();
        mlock.insert("Photos/Vacances".to_string(), true);
        mlock.insert("Photos/Vacances/Japon".to_string(), true);
        mlock.insert("Photos/Vacances/alpha.jpg".to_string(), false);
        mlock.insert("Photos/Vacances/zeta.txt".to_string(), false);
        mlock.insert("Archives".to_string(), true);
    }

    (
        FileUseCases::new(fs, mutations.clone(), shares.clone(), thumb.clone(), roots),
        shares,
        mutations,
        thumb,
    )
}

#[tokio::test]
async fn list_directory_groups_folders_first_builds_breadcrumbs_and_enriches_shares() {
    let (uc, shares, _, _) = setup_fs();
    let admin = test_admin_actor();
    shares
        .create(&ShareLink {
            id: Uuid::now_v7(),
            slug: Slug::from_trusted("japon-2026"),
            relative_path: RelativeFilePath::from_trusted("Photos/Vacances/Japon"),
            target_name: "Japon".to_string(),
            is_directory: true,
            password_hash: None,
            expires_at: None,
            max_downloads: None,
            download_count: 0,
            is_revoked: false,
            created_at: Utc::now(),
            last_accessed_at: None,
            created_by_user_id: Some(admin.user_id),
            created_by_username: Some(admin.username.clone()),
            ..ShareLink::default()
        })
        .await
        .unwrap();

    let listing = uc
        .list_directory(
            &admin,
            "Photos/Vacances",
            SortBy::Name,
            SortOrder::Desc,
            false,
        )
        .await
        .unwrap();

    assert_eq!(listing.current_path, "Photos/Vacances");
    assert_eq!(listing.parent_path.as_deref(), Some("Photos"));
    assert!(listing.is_writable);
    assert_eq!(listing.breadcrumbs.len(), 3);
    assert_eq!(listing.breadcrumbs[0].name, "Racine");
    assert_eq!(listing.breadcrumbs[1].path, "Photos");
    assert_eq!(listing.breadcrumbs[2].path, "Photos/Vacances");

    // Folder "Japon" stays first even in Desc order!
    assert_eq!(listing.entries[0].name, "Japon");
    assert_eq!(listing.entries[0].active_share_count, 1);
    assert_eq!(listing.entries[1].name, "zeta.txt");
    assert_eq!(listing.entries[2].name, "alpha.jpg");
}

#[tokio::test]
async fn search_files_rejects_empty_query_and_returns_matches() {
    let (uc, _, _, _) = setup_fs();
    let admin = test_admin_actor();
    assert_eq!(
        uc.search_files(
            &admin,
            SearchOptions {
                query: "   ".to_string(),
                base_path: String::new(),
                show_hidden: false,
                category: None,
                sort_by: SortBy::Name,
                sort_order: SortOrder::Asc,
                limit: None,
                refresh: false,
            }
        )
        .await,
        Err(DomainError::ValidationError(
            "Search parameter 'q' is required.".to_string()
        ))
    );

    let res = uc
        .search_files(
            &admin,
            SearchOptions {
                query: "ALPHA".to_string(),
                base_path: String::new(),
                show_hidden: false,
                category: Some(crate::domain::entities::FileCategory::Image),
                sort_by: SortBy::Name,
                sort_order: SortOrder::Asc,
                limit: Some(10),
                refresh: false,
            },
        )
        .await
        .unwrap();
    assert_eq!(res.total_count, 1);
    assert!(!res.truncated);
    assert_eq!(res.results.len(), 1);
    assert_eq!(res.results[0].name, "alpha.jpg");
}

#[tokio::test]
async fn thumbnail_only_allowed_for_supported_files() {
    let (uc, _, _, _) = setup_fs();
    let admin = test_admin_actor();
    assert_eq!(
        uc.get_thumbnail(&admin, "Photos/Vacances")
            .await
            .unwrap_err(),
        DomainError::NotFound
    );
    let payload = uc
        .get_thumbnail(&admin, "Photos/Vacances/alpha.jpg")
        .await
        .unwrap();
    assert!(!payload.bytes.is_empty());
}

#[tokio::test]
async fn mutations_sync_shares_and_invalidate_thumbnails() {
    let (uc, shares, _, thumb) = setup_fs();
    let admin = test_admin_actor();
    shares
        .create(&ShareLink {
            id: Uuid::now_v7(),
            slug: Slug::from_trusted("vacances-link"),
            relative_path: RelativeFilePath::from_trusted("Photos/Vacances"),
            target_name: "Vacances".to_string(),
            is_directory: true,
            password_hash: None,
            expires_at: None,
            max_downloads: None,
            download_count: 0,
            is_revoked: false,
            created_at: Utc::now(),
            last_accessed_at: None,
            created_by_user_id: Some(admin.user_id),
            created_by_username: Some(admin.username.clone()),
            ..ShareLink::default()
        })
        .await
        .unwrap();

    let renamed = uc
        .rename_file(&admin, "Photos/Vacances", "Trips", false)
        .await
        .unwrap();
    assert_eq!(renamed.entry.path, "Photos/Trips");
    assert_eq!(renamed.updated_share_count, 1);
    assert_eq!(thumb.invalidations.load(Ordering::Relaxed), 1);

    let preview = uc
        .delete_preview(&admin, &["Photos/Trips".to_string()])
        .await
        .unwrap();
    assert_eq!(preview.affected_share_count, 1);

    let deleted = uc
        .delete_files(&admin, &["Photos/Trips".to_string()])
        .await
        .unwrap();
    assert_eq!(deleted.deleted_count, 1);
    assert_eq!(deleted.revoked_share_count, 1);
    assert_eq!(thumb.invalidations.load(Ordering::Relaxed), 2);
}
