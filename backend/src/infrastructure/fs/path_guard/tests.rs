use super::*;
use tempfile::TempDir;

#[test]
fn path_guard_blocks_traversal_and_escaping_symlinks() {
    let data_dir = TempDir::new().unwrap();
    let outside_dir = TempDir::new().unwrap();
    let secret_file = outside_dir.path().join("secret.txt");
    std::fs::write(&secret_file, "top-secret").unwrap();

    let inside_file = data_dir.path().join("ok.txt");
    std::fs::write(&inside_file, "hello").unwrap();

    #[cfg(unix)]
    std::os::unix::fs::symlink(&secret_file, data_dir.path().join("escape_link")).unwrap();

    let guard = PathGuard::new(data_dir.path()).unwrap();
    assert!(
        guard
            .resolve(&RelativeFilePath::parse("ok.txt").unwrap())
            .is_ok()
    );

    #[cfg(unix)]
    assert_eq!(
        guard.resolve(&RelativeFilePath::parse("escape_link").unwrap()),
        Err(DomainError::ForbiddenPath)
    );
}

#[test]
fn path_guard_supports_multiple_roots_and_blocks_cross_root_escape() {
    let root_a = TempDir::new().unwrap();
    let root_b = TempDir::new().unwrap();
    std::fs::write(root_a.path().join("a.txt"), "alpha").unwrap();
    std::fs::write(root_b.path().join("b.txt"), "beta").unwrap();

    #[cfg(unix)]
    std::os::unix::fs::symlink(
        root_b.path().join("b.txt"),
        root_a.path().join("cross_root_link"),
    )
    .unwrap();

    let guard = PathGuard::from_static_roots(vec![
        (
            Some("Photos".to_string()),
            root_a.path().to_path_buf(),
            false,
        ),
        (
            Some("Videos".to_string()),
            root_b.path().to_path_buf(),
            false,
        ),
    ])
    .unwrap();

    assert!(guard.is_virtual_root());
    assert_eq!(
        guard.resolve(&RelativeFilePath::root()),
        Err(DomainError::ForbiddenPath)
    );

    let resolved_a = guard
        .resolve(&RelativeFilePath::parse("Photos/a.txt").unwrap())
        .unwrap();
    assert_eq!(
        resolved_a,
        std::fs::canonicalize(root_a.path().join("a.txt")).unwrap()
    );

    let resolved_b = guard
        .resolve(&RelativeFilePath::parse("Videos/b.txt").unwrap())
        .unwrap();
    assert_eq!(
        resolved_b,
        std::fs::canonicalize(root_b.path().join("b.txt")).unwrap()
    );

    assert_eq!(
        guard.resolve(&RelativeFilePath::parse("Unknown/a.txt").unwrap()),
        Err(DomainError::NotFound)
    );

    #[cfg(unix)]
    assert_eq!(
        guard.resolve(&RelativeFilePath::parse("Photos/cross_root_link").unwrap()),
        Err(DomainError::ForbiddenPath)
    );
}

#[test]
fn path_guard_tracks_configured_and_os_read_only_flags() {
    let rw_dir = TempDir::new().unwrap();
    let ro_cfg_dir = TempDir::new().unwrap();

    let guard = PathGuard::from_static_roots(vec![
        (
            Some("RwRoot".to_string()),
            rw_dir.path().to_path_buf(),
            false,
        ),
        (
            Some("RoRoot".to_string()),
            ro_cfg_dir.path().to_path_buf(),
            true,
        ),
    ])
    .unwrap();

    let roots = guard.list_all_roots();
    assert_eq!(roots.len(), 2);
    assert!(!roots[0].is_read_only);
    assert!(!roots[0].is_os_read_only);
    assert!(roots[1].is_read_only);
    assert!(!roots[1].is_os_read_only);

    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let os_ro_dir = TempDir::new().unwrap();
        let ro_path = os_ro_dir.path().to_path_buf();
        std::fs::set_permissions(&ro_path, std::fs::Permissions::from_mode(0o555)).unwrap();

        // Only assert OS read-only when running as non-root where 0o555 actually denies write access.
        let can_write_probe = std::fs::write(ro_path.join(".probe"), b"x").is_ok();
        if !can_write_probe {
            assert!(is_path_os_read_only(&ro_path));
            let ro_guard = PathGuard::from_static_roots(vec![(
                Some("OsRo".to_string()),
                ro_path.clone(),
                false,
            )])
            .unwrap();
            let ro_roots = ro_guard.list_all_roots();
            assert!(ro_roots[0].is_os_read_only);
            assert!(ro_roots[0].is_read_only);
        }

        std::fs::set_permissions(&ro_path, std::fs::Permissions::from_mode(0o755)).unwrap();
    }
}

#[test]
fn mounted_roots_report_writability_and_virtual_root_state() {
    let static_dir = TempDir::new().unwrap();
    let dynamic_dir = TempDir::new().unwrap();

    let guard = PathGuard::from_static_roots(vec![(
        Some("RwRoot".to_string()),
        static_dir.path().to_path_buf(),
        false,
    )])
    .unwrap();

    assert_eq!(guard.roots_version(), 1);
    assert!(!guard.is_virtual_root());

    let initial_roots = guard.all_mounted_roots().unwrap();
    assert_eq!(initial_roots.len(), 1);
    assert_eq!(initial_roots[0].name.as_str(), "RwRoot");
    assert!(initial_roots[0].is_writable());

    match guard.resolve_target(&RelativeFilePath::root()).unwrap() {
        ResolvedTarget::Path {
            root_name,
            is_writable,
            ..
        } => {
            assert_eq!(root_name, "RwRoot");
            assert!(is_writable);
        }
        ResolvedTarget::VirtualRoot(_) => panic!("expected single mounted root path"),
    }

    guard
        .set_dynamic_roots(vec![RootFolder {
            id: None,
            name: RootName::parse("RoDyn").unwrap(),
            path: dynamic_dir.path().to_string_lossy().to_string(),
            is_static: false,
            is_read_only: true,
            is_os_read_only: false,
            created_at: None,
        }])
        .unwrap();

    assert_eq!(guard.roots_version(), 2);
    assert!(guard.is_virtual_root());

    let all_roots = guard.all_mounted_roots().unwrap();
    assert_eq!(all_roots.len(), 2);
    assert_eq!(all_roots[0].name.as_str(), "RwRoot");
    assert!(all_roots[0].is_writable());
    assert_eq!(all_roots[1].name.as_str(), "RoDyn");
    assert!(!all_roots[1].is_writable());

    match guard
        .resolve_target(&RelativeFilePath::parse("RoDyn").unwrap())
        .unwrap()
    {
        ResolvedTarget::Path {
            root_name,
            is_writable,
            ..
        } => {
            assert_eq!(root_name, "RoDyn");
            assert!(!is_writable);
        }
        ResolvedTarget::VirtualRoot(_) => panic!("expected dynamic root target"),
    }
}

#[test]
fn from_static_roots_rejects_duplicate_alias_or_duplicate_canonical_path() {
    let dir_a = TempDir::new().unwrap();
    let dir_b = TempDir::new().unwrap();

    let dup_alias = PathGuard::from_static_roots(vec![
        (Some("Media".to_string()), dir_a.path().to_path_buf(), false),
        (Some("media".to_string()), dir_b.path().to_path_buf(), false),
    ]);
    assert_eq!(dup_alias.err(), Some(DomainError::RootAlreadyExists));

    let dup_path = PathGuard::from_static_roots(vec![
        (Some("Alpha".to_string()), dir_a.path().to_path_buf(), false),
        (Some("Beta".to_string()), dir_a.path().to_path_buf(), false),
    ]);
    assert_eq!(dup_path.err(), Some(DomainError::RootAlreadyExists));
}

#[test]
fn resolve_within_base_allows_nested_paths_and_blocks_sibling_and_cross_root_escapes() {
    let root_a = TempDir::new().unwrap();
    let root_b = TempDir::new().unwrap();

    let base_dir = root_a.path().join("base");
    std::fs::create_dir_all(&base_dir).unwrap();
    let child_file = base_dir.join("child.txt");
    std::fs::write(&child_file, "inside").unwrap();
    std::fs::write(root_a.path().join("sibling.txt"), "sibling").unwrap();
    std::fs::write(root_b.path().join("other.txt"), "other").unwrap();

    let guard = PathGuard::from_static_roots(vec![
        (
            Some("RootA".to_string()),
            root_a.path().to_path_buf(),
            false,
        ),
        (
            Some("RootB".to_string()),
            root_b.path().to_path_buf(),
            false,
        ),
    ])
    .unwrap();

    let base_rel = RelativeFilePath::parse("RootA/base").unwrap();
    let child_rel = RelativeFilePath::parse("RootA/base/child.txt").unwrap();
    let resolved = guard.resolve_within_base(&base_rel, &child_rel).unwrap();
    assert_eq!(resolved, std::fs::canonicalize(&child_file).unwrap());

    let sibling_rel = RelativeFilePath::parse("RootA/sibling.txt").unwrap();
    assert_eq!(
        guard.resolve_within_base(&base_rel, &sibling_rel),
        Err(DomainError::ForbiddenPath)
    );

    let cross_root_rel = RelativeFilePath::parse("RootB/other.txt").unwrap();
    assert_eq!(
        guard.resolve_within_base(&base_rel, &cross_root_rel),
        Err(DomainError::ForbiddenPath)
    );
}

#[test]
fn path_containment_helpers_enforce_root_boundaries() {
    let static_dir = TempDir::new().unwrap();
    let dynamic_dir = TempDir::new().unwrap();
    let outside_dir = TempDir::new().unwrap();

    let static_file = static_dir.path().join("static.txt");
    let dynamic_file = dynamic_dir.path().join("dynamic.txt");
    let outside_file = outside_dir.path().join("outside.txt");
    std::fs::write(&static_file, "s").unwrap();
    std::fs::write(&dynamic_file, "d").unwrap();
    std::fs::write(&outside_file, "o").unwrap();

    let guard = PathGuard::from_static_roots(vec![(
        Some("StaticRoot".to_string()),
        static_dir.path().to_path_buf(),
        false,
    )])
    .unwrap();
    guard
        .set_dynamic_roots(vec![RootFolder {
            id: None,
            name: RootName::parse("DynRoot").unwrap(),
            path: dynamic_dir.path().to_string_lossy().to_string(),
            is_static: false,
            is_read_only: false,
            is_os_read_only: false,
            created_at: None,
        }])
        .unwrap();

    let canonical_static = std::fs::canonicalize(static_dir.path()).unwrap();
    assert!(PathGuard::is_within_specific_root(
        &static_file,
        &canonical_static
    ));
    assert!(!PathGuard::is_within_specific_root(
        &outside_file,
        &canonical_static
    ));

    assert!(guard.is_within_root(&static_file));
    assert!(guard.is_within_root(&dynamic_file));
    assert!(!guard.is_within_root(&outside_file));

    assert!(guard.is_within_same_root(static_dir.path(), &static_file));
    assert!(!guard.is_within_same_root(static_dir.path(), &dynamic_file));
    assert!(!guard.is_within_same_root(static_dir.path(), &outside_file));
    assert!(!guard.is_within_same_root(outside_dir.path(), &outside_file));
}

#[test]
fn root_registry_port_canonicalizes_directories_and_checks_os_read_only() {
    let rw_dir = TempDir::new().unwrap();
    let guard = PathGuard::new(rw_dir.path()).unwrap();

    let raw_str = rw_dir.path().to_str().unwrap();
    let canonical = RootRegistryPort::canonicalize_directory(&guard, raw_str).unwrap();
    assert_eq!(
        canonical,
        std::fs::canonicalize(rw_dir.path())
            .unwrap()
            .to_string_lossy()
    );

    let missing_dir = rw_dir.path().join("does_not_exist");
    let err = RootRegistryPort::canonicalize_directory(&guard, missing_dir.to_str().unwrap());
    assert!(matches!(err, Err(DomainError::ValidationError(_))));

    assert!(!RootRegistryPort::is_path_os_read_only(&guard, raw_str));
    assert!(RootRegistryPort::is_path_os_read_only(
        &guard,
        missing_dir.to_str().unwrap()
    ));
}

#[test]
fn resolve_distinguishes_not_found_from_non_directory_errors() {
    let data_dir = TempDir::new().unwrap();
    let regular_file = data_dir.path().join("file.txt");
    std::fs::write(&regular_file, "content").unwrap();

    let guard = PathGuard::new(data_dir.path()).unwrap();

    assert_eq!(
        guard.resolve(&RelativeFilePath::parse("missing.txt").unwrap()),
        Err(DomainError::NotFound)
    );

    let not_a_dir_err = guard.resolve(&RelativeFilePath::parse("file.txt/child").unwrap());
    assert!(matches!(not_a_dir_err, Err(DomainError::Internal(_))));
}

#[cfg(unix)]
#[test]
fn resolve_and_canonicalize_existing_dir_map_permission_denied_to_forbidden_path() {
    use std::os::unix::fs::PermissionsExt;

    let data_dir = TempDir::new().unwrap();
    let no_access = data_dir.path().join("no_access");
    std::fs::create_dir(&no_access).unwrap();
    std::fs::write(no_access.join("secret.txt"), "hidden").unwrap();

    let guard = PathGuard::new(data_dir.path()).unwrap();

    std::fs::set_permissions(&no_access, std::fs::Permissions::from_mode(0o000)).unwrap();

    // Only assert PermissionDenied mapping when running as non-root where mode 0o000 denies access.
    if std::fs::read_dir(&no_access).is_err() {
        let resolve_res = guard.resolve(&RelativeFilePath::parse("no_access/secret.txt").unwrap());
        let canon_res = canonicalize_existing_dir(&no_access.join("sub"));

        std::fs::set_permissions(&no_access, std::fs::Permissions::from_mode(0o755)).unwrap();

        assert_eq!(resolve_res, Err(DomainError::ForbiddenPath));
        assert_eq!(canon_res, Err(DomainError::ForbiddenPath));
    } else {
        std::fs::set_permissions(&no_access, std::fs::Permissions::from_mode(0o755)).unwrap();
    }
}
