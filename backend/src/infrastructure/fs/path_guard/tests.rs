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
