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
    assert_eq!(
        empty_scope.check_read(&RelativeFilePath::root(), &roots),
        Err(DomainError::Forbidden)
    );
}

fn sample_file_request() -> FileRequest {
    FileRequest {
        id: Uuid::now_v7(),
        slug: Slug::from_trusted("upload-slug"),
        title: "Upload Drop".to_string(),
        description: None,
        destination_path: RelativeFilePath::root(),
        password_hash: None,
        expires_at: None,
        max_files: None,
        uploaded_files_count: 0,
        max_file_size_bytes: None,
        max_total_bytes: None,
        uploaded_total_bytes: 0,
        allowed_extensions: Vec::new(),
        is_revoked: false,
        created_by_user_id: None,
        created_by_username: None,
        created_at: Utc::now(),
        last_upload_at: None,
    }
}

#[test]
fn file_request_has_password_reflects_password_hash() {
    let mut req = sample_file_request();
    assert!(!req.has_password());

    req.password_hash = Some("$argon2id$hash".to_string());
    assert!(req.has_password());
}

#[test]
fn file_request_active_when_not_revoked_not_expired_under_quota() {
    let now = Utc::now();
    let mut req = sample_file_request();
    req.expires_at = Some(now + Duration::hours(1));
    req.max_files = Some(5);
    req.uploaded_files_count = 4;
    req.max_total_bytes = Some(1024);
    req.uploaded_total_bytes = 512;

    assert!(!req.is_expired(now));
    assert!(!req.is_quota_reached());
    assert!(req.is_active(now));
    assert_eq!(req.verify_access(now), Ok(()));
}

#[test]
fn file_request_revoked_returns_share_revoked() {
    let now = Utc::now();
    let mut req = sample_file_request();
    req.is_revoked = true;

    assert!(!req.is_active(now));
    assert_eq!(req.verify_access(now), Err(DomainError::ShareRevoked));
}

#[test]
fn file_request_expired_returns_share_expired() {
    let now = Utc::now();
    let mut req = sample_file_request();
    req.expires_at = Some(now - Duration::seconds(1));

    assert!(req.is_expired(now));
    assert!(!req.is_active(now));
    assert_eq!(req.verify_access(now), Err(DomainError::ShareExpired));

    // Exact boundary timestamp is also expired
    req.expires_at = Some(now);
    assert!(req.is_expired(now));
    assert!(!req.is_active(now));
    assert_eq!(req.verify_access(now), Err(DomainError::ShareExpired));
}

#[test]
fn file_request_quota_reached_returns_quota_exceeded() {
    let now = Utc::now();

    let mut files_full = sample_file_request();
    files_full.max_files = Some(2);
    files_full.uploaded_files_count = 2;
    files_full.max_total_bytes = Some(1024);
    files_full.uploaded_total_bytes = 512;

    assert!(files_full.is_quota_reached());
    assert!(!files_full.is_active(now));
    assert_eq!(
        files_full.verify_access(now),
        Err(DomainError::QuotaExceeded)
    );

    let mut bytes_full = sample_file_request();
    bytes_full.max_files = Some(5);
    bytes_full.uploaded_files_count = 1;
    bytes_full.max_total_bytes = Some(1024);
    bytes_full.uploaded_total_bytes = 1024;

    assert!(bytes_full.is_quota_reached());
    assert!(!bytes_full.is_active(now));
    assert_eq!(
        bytes_full.verify_access(now),
        Err(DomainError::QuotaExceeded)
    );
}

#[test]
fn file_request_extension_allowlist_matches_case_insensitively() {
    let mut req = sample_file_request();
    assert!(req.is_extension_allowed("archive.tar.gz"));
    assert!(req.is_extension_allowed("README"));

    req.allowed_extensions = vec!["jpg".to_string(), "PDF".to_string()];
    assert!(req.is_extension_allowed("photo.JPG"));
    assert!(req.is_extension_allowed("doc.pdf"));
    assert!(!req.is_extension_allowed("script.sh"));
    assert!(!req.is_extension_allowed("README"));
}

#[test]
fn share_link_has_password_reflects_password_hash() {
    let mut share = sample_share();
    assert!(!share.has_password());

    share.password_hash = Some("$argon2id$hash".to_string());
    assert!(share.has_password());
}

#[test]
fn user_role_as_str_parse_and_is_admin() {
    assert_eq!(UserRole::Admin.as_str(), "admin");
    assert_eq!(UserRole::User.as_str(), "user");

    assert_eq!(UserRole::parse(" ADMIN "), Ok(UserRole::Admin));
    assert_eq!(UserRole::parse("user"), Ok(UserRole::User));
    assert!(matches!(
        UserRole::parse("guest"),
        Err(DomainError::ValidationError(_))
    ));

    assert!(UserRole::Admin.is_admin());
    assert!(!UserRole::User.is_admin());
}

#[test]
fn user_access_scope_respects_role_and_root_permissions() {
    let now = Utc::now();
    let permissions = vec![UserRootPermission {
        root_name: "Photos".to_string(),
        can_write: true,
    }];

    let admin = User {
        id: Uuid::now_v7(),
        username: crate::domain::value_objects::Username::from_trusted("admin"),
        password_hash: "$argon2id$hash".to_string(),
        role: UserRole::Admin,
        is_active: true,
        require_2fa: false,
        root_permissions: permissions.clone(),
        created_at: now,
        updated_at: now,
    };
    assert_eq!(admin.access_scope(), AccessScope::Admin);

    let user = User {
        id: Uuid::now_v7(),
        username: crate::domain::value_objects::Username::from_trusted("alice"),
        password_hash: "$argon2id$hash".to_string(),
        role: UserRole::User,
        is_active: true,
        require_2fa: false,
        root_permissions: permissions,
        created_at: now,
        updated_at: now,
    };
    let scope = user.access_scope();
    assert!(!scope.is_admin());
    assert!(scope.can_read_root("photos"));
    assert!(scope.can_write_root("photos"));
    assert!(!scope.can_read_root("docs"));
}

#[test]
fn webauthn_challenge_purpose_as_str() {
    assert_eq!(WebAuthnChallengePurpose::Register.as_str(), "register");
    assert_eq!(
        WebAuthnChallengePurpose::Authenticate.as_str(),
        "authenticate"
    );
}

#[test]
fn user_two_factor_summary_is_enabled_checks_totp_or_security_keys() {
    assert!(
        !UserTwoFactorSummary {
            totp_enabled: false,
            security_key_count: 0,
            recovery_codes_remaining: 5,
        }
        .is_enabled()
    );

    assert!(
        UserTwoFactorSummary {
            totp_enabled: true,
            security_key_count: 0,
            recovery_codes_remaining: 0,
        }
        .is_enabled()
    );

    assert!(
        UserTwoFactorSummary {
            totp_enabled: false,
            security_key_count: 1,
            recovery_codes_remaining: 0,
        }
        .is_enabled()
    );
}

fn sample_invite(now: DateTime<Utc>) -> UserInvite {
    UserInvite {
        id: Uuid::now_v7(),
        token_hash: "invite-hash".to_string(),
        role: UserRole::User,
        root_permissions: Vec::new(),
        created_by_user_id: Uuid::now_v7(),
        expires_at: now + Duration::hours(1),
        used_at: None,
        used_by_user_id: None,
        created_at: now,
    }
}

#[test]
fn user_invite_usability_and_expiration_checks() {
    let now = Utc::now();

    let usable = sample_invite(now);
    assert!(!usable.is_used());
    assert!(!usable.is_expired(now));
    assert_eq!(usable.verify_usable(now), Ok(()));

    let mut used = sample_invite(now);
    used.used_at = Some(now);
    assert!(used.is_used());
    assert_eq!(used.verify_usable(now), Err(DomainError::InviteAlreadyUsed));

    let mut expired_past = sample_invite(now);
    expired_past.expires_at = now - Duration::seconds(1);
    assert!(expired_past.is_expired(now));
    assert_eq!(
        expired_past.verify_usable(now),
        Err(DomainError::InviteExpired)
    );

    // Exact boundary timestamp is also expired
    let mut expired_exact = sample_invite(now);
    expired_exact.expires_at = now;
    assert!(expired_exact.is_expired(now));
    assert_eq!(
        expired_exact.verify_usable(now),
        Err(DomainError::InviteExpired)
    );
}

#[test]
fn user_session_is_expired_checks_timestamp_boundary() {
    let now = Utc::now();
    let mut session = UserSession {
        id: Uuid::now_v7(),
        user_id: Uuid::now_v7(),
        refresh_token_hash: "refresh-hash".to_string(),
        device_name: "Browser".to_string(),
        expires_at: now + Duration::hours(1),
        created_at: now,
    };

    assert!(!session.is_expired(now));

    session.expires_at = now - Duration::seconds(1);
    assert!(session.is_expired(now));

    // Exact boundary timestamp is also expired
    session.expires_at = now;
    assert!(session.is_expired(now));
}

#[test]
fn api_token_scope_as_str_returns_expected_identifiers() {
    assert_eq!(ApiTokenScope::FilesRead.as_str(), "files:read");
    assert_eq!(ApiTokenScope::FilesWrite.as_str(), "files:write");
    assert_eq!(ApiTokenScope::SharesRead.as_str(), "shares:read");
    assert_eq!(ApiTokenScope::SharesWrite.as_str(), "shares:write");
    assert_eq!(ApiTokenScope::RequestsWrite.as_str(), "requests:write");
}

#[test]
fn api_token_is_expired_checks_optional_expiration() {
    let now = Utc::now();
    let mut token = ApiToken {
        id: Uuid::now_v7(),
        user_id: Uuid::now_v7(),
        name: "CI Token".to_string(),
        token_prefix: "psrl_1234".to_string(),
        token_hash: "token-hash".to_string(),
        scopes: vec![ApiTokenScope::FilesRead],
        expires_at: None,
        last_used_at: None,
        created_at: now,
    };

    assert!(!token.is_expired(now));

    token.expires_at = Some(now + Duration::hours(1));
    assert!(!token.is_expired(now));

    token.expires_at = Some(now - Duration::seconds(1));
    assert!(token.is_expired(now));

    // Exact boundary timestamp is also expired
    token.expires_at = Some(now);
    assert!(token.is_expired(now));
}

#[test]
fn access_scope_edge_cases_and_case_insensitive_root_checks() {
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

    let admin_scope = AccessScope::Admin;
    assert!(admin_scope.is_admin());
    assert!(admin_scope.can_read_root("Anything"));
    assert!(admin_scope.can_write_root("Anything"));

    let restricted_scope = AccessScope::from_permissions(
        UserRole::User,
        &[
            UserRootPermission {
                root_name: "PhOtOs".to_string(),
                can_write: false,
            },
            UserRootPermission {
                root_name: "dOcS".to_string(),
                can_write: true,
            },
        ],
    );
    assert!(!restricted_scope.is_admin());
    assert!(restricted_scope.can_read_root("photos"));
    assert!(restricted_scope.can_read_root("PHOTOS"));
    assert!(!restricted_scope.can_write_root("PHOTOS"));
    assert!(restricted_scope.can_write_root("DOCS"));
    assert!(!restricted_scope.can_read_root("other"));
    assert!(!restricted_scope.can_write_root("other"));

    let virtual_root = RelativeFilePath::root();
    assert_eq!(AccessScope::resolve_root_name(&virtual_root, &roots), None);
    assert_eq!(restricted_scope.check_read(&virtual_root, &roots), Ok(()));
    assert_eq!(
        restricted_scope.check_write(&virtual_root, &roots),
        Err(DomainError::ReadOnly)
    );

    let forbidden_file = RelativeFilePath::parse("Other/secret.txt").unwrap();
    assert_eq!(
        restricted_scope.check_write(&forbidden_file, &roots),
        Err(DomainError::Forbidden)
    );
}

#[test]
fn file_category_matches_and_matches_parts() {
    let now = Utc::now();
    let dir_entry = FileEntry {
        name: "photo.jpg".to_string(),
        path: "photo.jpg".to_string(),
        is_directory: true,
        size_bytes: None,
        modified_at: now,
        mime_type: Some("image/jpeg".to_string()),
        has_thumbnail: false,
        active_share_count: 0,
        is_writable: false,
    };
    let image_entry = FileEntry {
        name: "holiday.png".to_string(),
        path: "holiday.png".to_string(),
        is_directory: false,
        size_bytes: Some(42),
        modified_at: now,
        mime_type: None,
        has_thumbnail: true,
        active_share_count: 0,
        is_writable: true,
    };

    assert!(FileCategory::Folder.matches(&dir_entry));
    assert!(!FileCategory::Folder.matches(&image_entry));
    assert!(FileCategory::Image.matches(&image_entry));
    assert!(!FileCategory::Image.matches(&dir_entry));

    // Directory matching rules
    assert!(FileCategory::Folder.matches_parts("Albums", true, None));
    assert!(!FileCategory::Folder.matches_parts("file.txt", false, Some("text/plain")));
    for category in [
        FileCategory::Image,
        FileCategory::Video,
        FileCategory::Audio,
        FileCategory::Archive,
        FileCategory::Document,
    ] {
        assert!(!category.matches_parts("photo.jpg", true, Some("image/jpeg")));
    }

    // Image
    assert!(FileCategory::Image.matches_parts("blob", false, Some("image/webp")));
    assert!(FileCategory::Image.matches_parts("photo.JPG", false, None));
    assert!(!FileCategory::Image.matches_parts("doc.pdf", false, Some("application/pdf")));

    // Video
    assert!(FileCategory::Video.matches_parts("stream", false, Some("video/webm")));
    assert!(FileCategory::Video.matches_parts("movie.MKV", false, None));
    assert!(!FileCategory::Video.matches_parts("song.mp3", false, Some("audio/mpeg")));

    // Audio
    assert!(FileCategory::Audio.matches_parts("stream", false, Some("audio/ogg")));
    assert!(FileCategory::Audio.matches_parts("track.FLAC", false, None));
    assert!(!FileCategory::Audio.matches_parts("movie.mp4", false, Some("video/mp4")));

    // Archive
    assert!(FileCategory::Archive.matches_parts("blob", false, Some("application/zip")));
    assert!(FileCategory::Archive.matches_parts("backup.TAR", false, None));
    assert!(!FileCategory::Archive.matches_parts("notes.txt", false, Some("text/plain")));

    // Document
    assert!(FileCategory::Document.matches_parts("readme", false, Some("text/plain")));
    assert!(FileCategory::Document.matches_parts("file", false, Some("application/pdf")));
    assert!(FileCategory::Document.matches_parts("blob", false, Some("application/msword")));
    assert!(FileCategory::Document.matches_parts("blob", false, Some("application/vnd.ms-excel")));
    assert!(FileCategory::Document.matches_parts(
        "blob",
        false,
        Some("application/vnd.ms-powerpoint")
    ));
    assert!(FileCategory::Document.matches_parts(
        "blob",
        false,
        Some("application/vnd.oasis.opendocument.text")
    ));
    assert!(FileCategory::Document.matches_parts("report.DOCX", false, None));
    assert!(!FileCategory::Document.matches_parts("photo.png", false, Some("image/png")));
}
