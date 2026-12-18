use super::*;

#[test]
fn normalize_base_path_handles_root_slashes_and_whitespace() {
    assert_eq!(normalize_base_path(""), "");
    assert_eq!(normalize_base_path("/"), "");
    assert_eq!(normalize_base_path("///"), "");
    assert_eq!(normalize_base_path("   "), "");
    assert_eq!(normalize_base_path(" / "), "");
    assert_eq!(normalize_base_path("passerelle-api"), "/passerelle-api");
    assert_eq!(normalize_base_path("/passerelle-api"), "/passerelle-api");
    assert_eq!(normalize_base_path("/passerelle-api/"), "/passerelle-api");
    assert_eq!(normalize_base_path("  /nested/api/// "), "/nested/api");
}

#[test]
fn extract_url_path_prefix_extracts_path_without_trailing_slash() {
    assert_eq!(
        extract_url_path_prefix("https://partage.exemple.fr/passerelle-api"),
        "/passerelle-api"
    );
    assert_eq!(
        extract_url_path_prefix("https://partage.exemple.fr/passerelle-api/"),
        "/passerelle-api"
    );
    assert_eq!(
        extract_url_path_prefix("https://partage.exemple.fr/a/b/"),
        "/a/b"
    );
    assert_eq!(extract_url_path_prefix("https://s.domaine.fr"), "");
    assert_eq!(extract_url_path_prefix("http://localhost:8080/"), "");
    assert_eq!(extract_url_path_prefix(""), "");
}

#[test]
fn normalize_origin_strips_path_and_trailing_slashes() {
    assert_eq!(
        normalize_origin("https://partage.exemple.fr/passerelle/"),
        "https://partage.exemple.fr"
    );
    assert_eq!(
        normalize_origin("https://partage.exemple.fr/"),
        "https://partage.exemple.fr"
    );
    assert_eq!(
        normalize_origin("http://localhost:3000"),
        "http://localhost:3000"
    );
}

#[test]
fn parse_data_dirs_supports_aliases_plain_paths_and_validation() {
    let parsed = parse_data_dirs("Photos=/mnt/nas/photos, /mnt/nas/videos , Docs=/srv/docs/")
        .expect("should parse valid DATA_DIRS");
    assert_eq!(parsed.len(), 3);
    assert_eq!(parsed[0].name.as_deref(), Some("Photos"));
    assert_eq!(parsed[0].path, PathBuf::from("/mnt/nas/photos"));
    assert!(!parsed[0].is_read_only);
    assert_eq!(parsed[1].name, None);
    assert_eq!(parsed[1].path, PathBuf::from("/mnt/nas/videos"));
    assert!(!parsed[1].is_read_only);
    assert_eq!(parsed[2].name.as_deref(), Some("Docs"));
    assert_eq!(parsed[2].path, PathBuf::from("/srv/docs/"));
    assert!(!parsed[2].is_read_only);

    assert!(parse_data_dirs("   ,  ").is_err());
    assert!(parse_data_dirs("Bad/Name=/tmp").is_err());
    assert!(parse_data_dirs("EmptyPath=").is_err());
}

#[test]
fn parse_data_dirs_supports_ro_and_rw_suffixes() {
    let parsed = parse_data_dirs(
        "Photos=/mnt/nas/photos:ro, Docs=/mnt/nas/docs:rw, /mnt/nas/archive:ro, /mnt/nas/default",
    )
    .expect("should parse :ro and :rw suffixes");

    assert_eq!(parsed.len(), 4);
    assert_eq!(parsed[0].name.as_deref(), Some("Photos"));
    assert_eq!(parsed[0].path, PathBuf::from("/mnt/nas/photos"));
    assert!(parsed[0].is_read_only);

    assert_eq!(parsed[1].name.as_deref(), Some("Docs"));
    assert_eq!(parsed[1].path, PathBuf::from("/mnt/nas/docs"));
    assert!(!parsed[1].is_read_only);

    assert_eq!(parsed[2].name, None);
    assert_eq!(parsed[2].path, PathBuf::from("/mnt/nas/archive"));
    assert!(parsed[2].is_read_only);

    assert_eq!(parsed[3].name, None);
    assert_eq!(parsed[3].path, PathBuf::from("/mnt/nas/default"));
    assert!(!parsed[3].is_read_only);

    assert!(parse_data_dirs(":ro").is_err());
    assert!(parse_data_dirs("Photos=:ro").is_err());
}

#[test]
fn parse_search_index_mode_accepts_memory_and_sqlite_and_rejects_unknown() {
    assert_eq!(
        parse_search_index_mode("").unwrap(),
        SearchIndexMode::Memory
    );
    assert_eq!(
        parse_search_index_mode("memory").unwrap(),
        SearchIndexMode::Memory
    );
    assert_eq!(
        parse_search_index_mode("  SQLITE ").unwrap(),
        SearchIndexMode::Sqlite
    );
    assert!(parse_search_index_mode("elastic").is_err());
}
