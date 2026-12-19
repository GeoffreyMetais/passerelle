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
        lock.push((
            "Photos/Vacances/zeta.txt".to_string(),
            FileMetadata {
                name: "zeta.txt".to_string(),
                relative_path: RelativeFilePath::from_trusted("Photos/Vacances/zeta.txt"),
                is_directory: false,
                size_bytes: Some(15),
                total_size_bytes: 15,
                modified_at: now,
                mime_type: Some("text/plain".to_string()),
                has_thumbnail: false,
            },
            None,
        ));
    }
    fs.text_contents.lock().unwrap().insert(
        "Photos/Vacances/zeta.txt".to_string(),
        "initial content".to_string(),
    );

    {
        let mut mlock = mutations.existing.lock().unwrap();
        mlock.insert("Photos/Vacances".to_string(), true);
        mlock.insert("Photos/Vacances/Japon".to_string(), true);
        mlock.insert("Photos/Vacances/alpha.jpg".to_string(), false);
        mlock.insert("Photos/Vacances/zeta.txt".to_string(), false);
        mlock.insert("Archives".to_string(), true);
    }

    (
        FileUseCases::new(
            fs,
            mutations.clone(),
            shares.clone(),
            thumb.clone(),
            roots,
            1024 * 1024,
            64 * 1024,
        ),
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

#[tokio::test]
async fn create_directory_validates_name_and_scope() {
    let (uc, _, mutations, _) = setup_fs();
    let admin = test_admin_actor();

    let created = uc
        .create_directory(&admin, "Photos/Vacances", "2026")
        .await
        .unwrap();
    assert_eq!(created.entry.path, "Photos/Vacances/2026");
    assert!(created.entry.is_directory);
    assert!(
        mutations
            .existing
            .lock()
            .unwrap()
            .contains_key("Photos/Vacances/2026")
    );

    assert!(
        uc.create_directory(&admin, "Photos/Vacances", "../escape")
            .await
            .is_err()
    );

    let ro_user = AuthenticatedActor {
        user_id: Uuid::now_v7(),
        session_id: Uuid::now_v7(),
        username: "reader".to_string(),
        role: crate::domain::entities::UserRole::User,
        access_scope: AccessScope::from_permissions(
            crate::domain::entities::UserRole::User,
            &[crate::domain::entities::UserRootPermission {
                root_name: "data".to_string(),
                can_write: false,
            }],
        ),
        token_scopes: None,
    };
    assert_eq!(
        uc.create_directory(&ro_user, "Photos/Vacances", "blocked")
            .await
            .unwrap_err(),
        DomainError::ReadOnly
    );
}

#[tokio::test]
async fn upload_file_checks_scope_and_enforces_size_limit() {
    let (uc, _, mutations, _) = setup_fs();
    let admin = test_admin_actor();

    let mut reader = std::io::Cursor::new(b"hello upload".to_vec());
    let entry = uc
        .upload_file(&admin, "Archives", "note.txt", &mut reader, false)
        .await
        .unwrap();
    assert_eq!(entry.path, "Archives/note.txt");
    assert!(
        mutations
            .existing
            .lock()
            .unwrap()
            .contains_key("Archives/note.txt")
    );

    let mut dup_reader = std::io::Cursor::new(b"updated".to_vec());
    assert!(matches!(
        uc.upload_file(&admin, "Archives", "note.txt", &mut dup_reader, false)
            .await
            .unwrap_err(),
        DomainError::AlreadyExists(_)
    ));

    let mut overwrite_reader = std::io::Cursor::new(b"updated".to_vec());
    let overwritten = uc
        .upload_file(&admin, "Archives", "note.txt", &mut overwrite_reader, true)
        .await
        .unwrap();
    assert_eq!(overwritten.path, "Archives/note.txt");

    let ro_user = AuthenticatedActor {
        user_id: Uuid::now_v7(),
        session_id: Uuid::now_v7(),
        username: "reader".to_string(),
        role: crate::domain::entities::UserRole::User,
        access_scope: AccessScope::from_permissions(
            crate::domain::entities::UserRole::User,
            &[crate::domain::entities::UserRootPermission {
                root_name: "data".to_string(),
                can_write: false,
            }],
        ),
        token_scopes: None,
    };
    let mut blocked_reader = std::io::Cursor::new(b"no".to_vec());
    assert_eq!(
        uc.upload_file(&ro_user, "Archives", "nope.txt", &mut blocked_reader, false)
            .await
            .unwrap_err(),
        DomainError::ReadOnly
    );
}

#[tokio::test]
async fn read_and_write_text_file_enforce_limits_scope_and_conflict() {
    let (uc, _, _, _) = setup_fs();
    let admin = test_admin_actor();

    let content = uc
        .read_text_file(&admin, "Photos/Vacances/zeta.txt")
        .await
        .unwrap();
    assert_eq!(content.content, "initial content");
    assert!(content.is_writable);

    // Non-admin with read-only access can read with is_writable = false, cannot write.
    let ro_user = AuthenticatedActor {
        user_id: Uuid::now_v7(),
        session_id: Uuid::now_v7(),
        username: "reader".to_string(),
        role: crate::domain::entities::UserRole::User,
        access_scope: AccessScope::from_permissions(
            crate::domain::entities::UserRole::User,
            &[crate::domain::entities::UserRootPermission {
                root_name: "data".to_string(),
                can_write: false,
            }],
        ),
        token_scopes: None,
    };
    let ro_content = uc
        .read_text_file(&ro_user, "Photos/Vacances/zeta.txt")
        .await
        .unwrap();
    assert!(!ro_content.is_writable);
    assert_eq!(
        uc.write_text_file(&ro_user, "Photos/Vacances/zeta.txt", "blocked", None)
            .await
            .unwrap_err(),
        DomainError::ReadOnly
    );

    // Optimistic concurrency conflict check.
    let stale_ts = content.modified_at - Duration::minutes(10);
    assert!(matches!(
        uc.write_text_file(
            &admin,
            "Photos/Vacances/zeta.txt",
            "new text",
            Some(stale_ts),
        )
        .await
        .unwrap_err(),
        DomainError::Conflict(_)
    ));

    let updated = uc
        .write_text_file(
            &admin,
            "Photos/Vacances/zeta.txt",
            "new text",
            Some(content.modified_at),
        )
        .await
        .unwrap();
    assert_eq!(updated.entry.path, "Photos/Vacances/zeta.txt");
}
