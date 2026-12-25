use super::*;

#[test]
fn slug_accepts_valid_characters_and_length() {
    let slug = Slug::parse("vacances-ete_2026").expect("valid slug");
    assert_eq!(slug.as_str(), "vacances-ete_2026");

    let min = Slug::parse("abc").expect("min length 3");
    assert_eq!(min.as_str(), "abc");

    let max_str = "a".repeat(64);
    assert!(Slug::parse(&max_str).is_ok());
}

#[test]
fn slug_rejects_invalid_length_or_characters() {
    assert_eq!(Slug::parse("ab"), Err(DomainError::InvalidSlug));
    assert_eq!(Slug::parse(&"a".repeat(65)), Err(DomainError::InvalidSlug));
    assert_eq!(Slug::parse("bad slug"), Err(DomainError::InvalidSlug));
    assert_eq!(Slug::parse("bad/slug"), Err(DomainError::InvalidSlug));
    assert_eq!(Slug::parse("été-2026"), Err(DomainError::InvalidSlug));
}

#[test]
fn slug_rejects_reserved_words_case_insensitively() {
    for reserved in [
        "api",
        "API",
        "d",
        "D",
        "health",
        "HEALTH",
        "assets",
        "robots.txt",
        "favicon.ico",
    ] {
        let res = Slug::parse(reserved);
        assert!(
            matches!(
                res,
                Err(DomainError::ReservedSlug) | Err(DomainError::InvalidSlug)
            ),
            "Expected rejection for reserved slug {reserved}, got {res:?}"
        );
        // Explicitly ensure valid-charset reserved slugs return ReservedSlug
        if !reserved.contains('.') && reserved.len() >= 3 {
            assert_eq!(res, Err(DomainError::ReservedSlug), "for {reserved}");
        }
    }
    assert_eq!(Slug::parse("d"), Err(DomainError::ReservedSlug));
    assert_eq!(Slug::parse("D"), Err(DomainError::ReservedSlug));
    assert_eq!(Slug::parse("r"), Err(DomainError::ReservedSlug));
    assert_eq!(Slug::parse("R"), Err(DomainError::ReservedSlug));
}

#[test]
fn slug_generate_random_is_8_alnum_chars_and_valid() {
    for _ in 0..50 {
        let s = Slug::generate_random();
        assert_eq!(s.as_str().len(), 8);
        assert!(s.as_str().chars().all(|c| c.is_ascii_alphanumeric()));
        assert!(Slug::parse(s.as_str()).is_ok());
    }
}

#[test]
fn relative_path_normalizes_and_accepts_valid_paths() {
    assert_eq!(RelativeFilePath::parse("").unwrap().as_str(), "");
    assert_eq!(RelativeFilePath::parse("/").unwrap().as_str(), "");
    assert_eq!(
        RelativeFilePath::parse("Photos/Vacances/")
            .unwrap()
            .as_str(),
        "Photos/Vacances"
    );
    assert_eq!(
        RelativeFilePath::parse("Photos\\Vacances\\plage.jpg")
            .unwrap()
            .as_str(),
        "Photos/Vacances/plage.jpg"
    );
    assert_eq!(
        RelativeFilePath::parse("Photos//Vacances")
            .unwrap()
            .as_str(),
        "Photos/Vacances"
    );
}

#[test]
fn relative_path_rejects_traversal_and_null_bytes() {
    assert_eq!(
        RelativeFilePath::parse(".."),
        Err(DomainError::ForbiddenPath)
    );
    assert_eq!(
        RelativeFilePath::parse("../etc/passwd"),
        Err(DomainError::ForbiddenPath)
    );
    assert_eq!(
        RelativeFilePath::parse("Photos/../../secret"),
        Err(DomainError::ForbiddenPath)
    );
    assert_eq!(
        RelativeFilePath::parse("Photos/./secret"),
        Err(DomainError::ForbiddenPath)
    );
    assert_eq!(
        RelativeFilePath::parse("Photos\0/file.txt"),
        Err(DomainError::ForbiddenPath)
    );
}

#[test]
fn relative_path_parent_and_file_name() {
    let root = RelativeFilePath::root();
    assert!(root.is_root());
    assert_eq!(root.parent(), None);
    assert_eq!(root.file_name(), None);

    let top = RelativeFilePath::parse("Photos").unwrap();
    assert_eq!(top.parent(), Some(RelativeFilePath::root()));
    assert_eq!(top.file_name(), Some("Photos"));

    let nested = RelativeFilePath::parse("Photos/Vacances/plage.jpg").unwrap();
    assert_eq!(
        nested.parent().map(|p| p.as_str().to_string()),
        Some("Photos/Vacances".to_string())
    );
    assert_eq!(nested.file_name(), Some("plage.jpg"));
}

#[test]
fn entry_name_validates_single_segment_and_rejects_invalid_names() {
    assert_eq!(
        EntryName::parse("sunset.jpg").unwrap().as_str(),
        "sunset.jpg"
    );
    assert!(EntryName::parse("").is_err());
    assert!(EntryName::parse("   ").is_err());
    assert!(EntryName::parse(".").is_err());
    assert!(EntryName::parse("..").is_err());
    assert!(EntryName::parse("a/b").is_err());
    assert!(EntryName::parse("a\\b").is_err());
    assert!(EntryName::parse("a\0b").is_err());
}

#[test]
fn relative_path_join_and_prefix_helpers() {
    let dir = RelativeFilePath::parse("Photos/Holidays").unwrap();
    let name = EntryName::parse("beach.jpg").unwrap();
    let joined = dir.join_segment(&name);
    assert_eq!(joined.as_str(), "Photos/Holidays/beach.jpg");

    let root = RelativeFilePath::root();
    assert_eq!(root.join_segment(&name).as_str(), "beach.jpg");

    let other_dir = RelativeFilePath::parse("Photos/Holidays2").unwrap();
    assert!(joined.is_same_or_descendant_of(&dir));
    assert!(dir.is_same_or_descendant_of(&dir));
    assert!(!other_dir.is_same_or_descendant_of(&dir));

    let renamed_dir = RelativeFilePath::parse("Photos/Trips").unwrap();
    assert_eq!(
        joined.replace_prefix(&dir, &renamed_dir),
        Some(RelativeFilePath::from_trusted("Photos/Trips/beach.jpg"))
    );
    assert_eq!(
        dir.replace_prefix(&dir, &renamed_dir),
        Some(renamed_dir.clone())
    );
    assert_eq!(other_dir.replace_prefix(&dir, &renamed_dir), None);

    assert!(root.is_same_or_descendant_of(&root));
    assert!(joined.is_same_or_descendant_of(&root));
    assert_eq!(
        joined.replace_prefix(&root, &renamed_dir),
        Some(RelativeFilePath::from_trusted(
            "Photos/Trips/Photos/Holidays/beach.jpg"
        ))
    );
    assert_eq!(
        joined.replace_prefix(&dir, &root),
        Some(RelativeFilePath::from_trusted("beach.jpg"))
    );
}

#[test]
fn root_name_validates_bounds_characters_and_supports_display() {
    let trimmed = RootName::parse("  Media  ").expect("valid trimmed root name");
    assert_eq!(trimmed.as_str(), "Media");
    assert_eq!(trimmed.to_string(), "Media");

    let min = RootName::parse("A").expect("min length 1");
    assert_eq!(min.as_str(), "A");

    let max_str = "r".repeat(64);
    let max = RootName::parse(&max_str).expect("max length 64");
    assert_eq!(max.as_str(), max_str);

    for invalid in ["", "   ", &"r".repeat(65), ".", "..", "a/b", "a\\b", "a\0b"] {
        assert!(
            RootName::parse(invalid).is_err(),
            "Expected RootName::parse({invalid:?}) to fail"
        );
    }

    let trusted = RootName::from_trusted("Shared");
    assert_eq!(trusted.as_str(), "Shared");
    assert_eq!(format!("{trusted}"), "Shared");
}

#[test]
fn value_objects_display_matches_inner_string() {
    let slug = Slug::from_trusted("summer-2026");
    assert_eq!(slug.to_string(), "summer-2026");

    let path = RelativeFilePath::parse("Photos/trip.jpg").unwrap();
    assert_eq!(path.to_string(), "Photos/trip.jpg");
    assert_eq!(RelativeFilePath::root().to_string(), "");

    let entry = EntryName::parse("notes.md").unwrap();
    assert_eq!(entry.to_string(), "notes.md");

    let username = Username::from_trusted("alice_01");
    assert_eq!(username.to_string(), "alice_01");
}

#[test]
fn username_accepts_valid_and_rejects_invalid() {
    assert_eq!(Username::parse("alice").unwrap().as_str(), "alice");
    assert_eq!(
        Username::parse("  john.doe_99-a  ").unwrap().as_str(),
        "john.doe_99-a"
    );
    assert!(Username::parse("ab").is_err());
    assert!(Username::parse(&"a".repeat(33)).is_err());
    assert!(Username::parse("bad user").is_err());
    assert!(Username::parse("alice@home").is_err());
    assert!(Username::parse("   ").is_err());
}

#[test]
fn password_policy_enforces_length_bounds() {
    assert!(validate_password("12345678").is_ok());
    assert!(validate_password(&"x".repeat(128)).is_ok());
    assert!(validate_password("1234567").is_err());
    assert!(validate_password("").is_err());
    assert!(validate_password(&"x".repeat(129)).is_err());
}

#[test]
fn sanitize_deposit_filename_strips_paths_blocks_hidden_and_truncates() {
    assert_eq!(
        sanitize_deposit_filename("../../dir\\report.pdf").unwrap(),
        "report.pdf"
    );
    assert!(sanitize_deposit_filename(".htaccess").is_err());
    assert!(sanitize_deposit_filename("..").is_err());
    assert!(sanitize_deposit_filename("   ").is_err());
    let long = format!("{}.txt", "a".repeat(260));
    let sanitized = sanitize_deposit_filename(&long).unwrap();
    assert!(sanitized.len() <= MAX_DEPOSIT_FILENAME_LEN);
    assert!(sanitized.ends_with(".txt"));
}

#[test]
fn sanitize_deposit_filename_handles_control_chars_exact_length_extensions_and_utf8() {
    assert_eq!(sanitize_deposit_filename("a\x01b.txt").unwrap(), "ab.txt");

    let exact = "a".repeat(MAX_DEPOSIT_FILENAME_LEN);
    assert_eq!(sanitize_deposit_filename(&exact).unwrap(), exact);

    let overlong_no_ext = "a".repeat(MAX_DEPOSIT_FILENAME_LEN + 25);
    assert_eq!(
        sanitize_deposit_filename(&overlong_no_ext).unwrap(),
        "a".repeat(MAX_DEPOSIT_FILENAME_LEN)
    );

    let ext_16 = "x".repeat(16);
    let overlong_ext_16 = format!("{}.{}", "a".repeat(MAX_DEPOSIT_FILENAME_LEN), ext_16);
    let sanitized_ext_16 = sanitize_deposit_filename(&overlong_ext_16).unwrap();
    assert_eq!(sanitized_ext_16.len(), MAX_DEPOSIT_FILENAME_LEN);
    assert!(sanitized_ext_16.ends_with(&format!(".{ext_16}")));

    let ext_17 = "x".repeat(17);
    let overlong_ext_17 = format!("{}.{}", "a".repeat(MAX_DEPOSIT_FILENAME_LEN), ext_17);
    let sanitized_ext_17 = sanitize_deposit_filename(&overlong_ext_17).unwrap();
    assert_eq!(sanitized_ext_17, "a".repeat(MAX_DEPOSIT_FILENAME_LEN));

    let utf8_even = "é".repeat(150);
    let sanitized_utf8_even = sanitize_deposit_filename(&utf8_even).unwrap();
    assert!(sanitized_utf8_even.len() <= MAX_DEPOSIT_FILENAME_LEN);
    assert_eq!(sanitized_utf8_even, "é".repeat(100));

    let utf8_odd_boundary = format!("a{}", "é".repeat(150));
    let sanitized_utf8_odd = sanitize_deposit_filename(&utf8_odd_boundary).unwrap();
    assert!(sanitized_utf8_odd.len() <= MAX_DEPOSIT_FILENAME_LEN);
    assert_eq!(sanitized_utf8_odd, format!("a{}", "é".repeat(99)));
}
