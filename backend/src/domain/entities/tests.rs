use super::*;
use chrono::Duration;

fn sample_share() -> ShareLink {
    let now = Utc::now();
    ShareLink {
        id: Uuid::now_v7(),
        slug: Slug::from_trusted("test-slug"),
        relative_path: RelativeFilePath::root(),
        target_name: "Vacances".to_string(),
        is_directory: true,
        password_hash: None,
        expires_at: None,
        max_downloads: None,
        download_count: 0,
        is_revoked: false,
        created_at: now,
        last_accessed_at: None,
        created_by_user_id: None,
        created_by_username: None,
        ..ShareLink::default()
    }
}

#[test]
fn share_link_active_when_not_revoked_not_expired_under_quota() {
    let now = Utc::now();
    let mut share = sample_share();
    share.expires_at = Some(now + Duration::hours(1));
    share.max_downloads = Some(5);
    share.download_count = 4;

    assert!(!share.is_expired(now));
    assert!(!share.is_quota_reached());
    assert!(share.is_active(now));
    assert_eq!(share.verify_access(now), Ok(()));
}

#[test]
fn share_link_revoked_returns_share_revoked() {
    let now = Utc::now();
    let mut share = sample_share();
    share.is_revoked = true;

    assert!(!share.is_active(now));
    assert_eq!(share.verify_access(now), Err(DomainError::ShareRevoked));
}

#[test]
fn share_link_expired_returns_share_expired() {
    let now = Utc::now();
    let mut share = sample_share();
    share.expires_at = Some(now - Duration::seconds(1));

    assert!(share.is_expired(now));
    assert!(!share.is_active(now));
    assert_eq!(share.verify_access(now), Err(DomainError::ShareExpired));

    // Exact boundary timestamp is also expired
    share.expires_at = Some(now);
    assert!(share.is_expired(now));
    assert_eq!(share.verify_access(now), Err(DomainError::ShareExpired));
}

#[test]
fn share_link_quota_reached_returns_quota_exceeded() {
    let now = Utc::now();
    let mut share = sample_share();
    share.max_downloads = Some(2);
    share.download_count = 2;

    assert!(share.is_quota_reached());
    assert!(!share.is_active(now));
    assert_eq!(share.verify_access(now), Err(DomainError::QuotaExceeded));
}

#[test]
fn access_scope_enforces_multi_root_read_and_write_permissions() {
    let roots = vec![
        RootFolder {
            id: None,
            name: crate::domain::value_objects::RootName::from_trusted("Photos"),
            path: "/data/photos".to_string(),
            is_static: true,
            is_read_only: false,
            is_os_read_only: false,
            created_at: None,
        },
        RootFolder {
            id: None,
            name: crate::domain::value_objects::RootName::from_trusted("Docs"),
            path: "/data/docs".to_string(),
            is_static: true,
            is_read_only: false,
            is_os_read_only: false,
            created_at: None,
        },
    ];

    let scope = AccessScope::from_permissions(
        UserRole::User,
        &[UserRootPermission {
            root_name: "photos".to_string(),
            can_write: false,
        }],
    );

    let photo_file = RelativeFilePath::parse("Photos/beach.jpg").unwrap();
    let doc_file = RelativeFilePath::parse("Docs/report.pdf").unwrap();

    assert_eq!(scope.check_read(&photo_file, &roots), Ok(()));
    assert_eq!(
        scope.check_write(&photo_file, &roots),
        Err(DomainError::ReadOnly)
    );
    assert_eq!(
        scope.check_read(&doc_file, &roots),
        Err(DomainError::Forbidden)
    );

    let admin_scope = AccessScope::Admin;
    assert_eq!(admin_scope.check_read(&doc_file, &roots), Ok(()));
    assert_eq!(admin_scope.check_write(&doc_file, &roots), Ok(()));
}

#[test]
fn access_scope_enforces_single_root_permissions() {
    let roots = vec![RootFolder {
        id: None,
        name: crate::domain::value_objects::RootName::from_trusted("data"),
        path: "/data".to_string(),
        is_static: true,
        is_read_only: false,
        is_os_read_only: false,
        created_at: None,
    }];

    let rw_scope = AccessScope::from_permissions(
        UserRole::User,
        &[UserRootPermission {
            root_name: "DATA".to_string(),
            can_write: true,
        }],
    );
    let empty_scope = AccessScope::from_permissions(UserRole::User, &[]);

    let file = RelativeFilePath::parse("Holidays/beach.jpg").unwrap();
    assert_eq!(rw_scope.check_read(&file, &roots), Ok(()));
    assert_eq!(rw_scope.check_write(&file, &roots), Ok(()));
    assert_eq!(
        empty_scope.check_read(&file, &roots),
        Err(DomainError::Forbidden)
    );
}
