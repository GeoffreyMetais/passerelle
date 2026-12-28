use super::*;
use std::io::{Cursor, Read};
use tempfile::TempDir;

#[tokio::test]
async fn stream_directory_zip_produces_valid_archive_excluding_hidden_files() {
    let data_dir = TempDir::new().unwrap();
    let target = data_dir.path().join("Vacances");
    let sub = target.join("Japon");
    std::fs::create_dir_all(&sub).unwrap();
    std::fs::write(target.join("notes.txt"), b"Hello Japan").unwrap();
    std::fs::write(sub.join("kyoto.txt"), b"Kyoto shrine").unwrap();
    std::fs::write(target.join(".DS_Store"), b"ignored").unwrap();
    std::fs::create_dir_all(target.join("@eaDir")).unwrap();
    std::fs::write(target.join("@eaDir").join("thumb"), b"ignored").unwrap();

    let guard = PathGuard::new(data_dir.path()).unwrap();
    let files = collect_zip_entries(&guard, &target, "Vacances")
        .await
        .unwrap();
    let mut stream = stream_directory_zip(files);

    use futures::StreamExt;
    let mut zip_bytes = Vec::new();
    while let Some(chunk) = stream.next().await {
        zip_bytes.extend_from_slice(&chunk.unwrap());
    }

    let reader = Cursor::new(zip_bytes);
    let mut archive = zip::ZipArchive::new(reader).unwrap();
    assert_eq!(archive.len(), 2);

    let mut names = Vec::new();
    for i in 0..archive.len() {
        let mut file = archive.by_index(i).unwrap();
        let mut content = String::new();
        file.read_to_string(&mut content).unwrap();
        names.push((file.name().unwrap().into_owned(), content));
    }
    names.sort_by(|a, b| a.0.cmp(&b.0));

    assert_eq!(
        names,
        vec![
            (
                "Vacances/Japon/kyoto.txt".to_string(),
                "Kyoto shrine".to_string()
            ),
            ("Vacances/notes.txt".to_string(), "Hello Japan".to_string()),
        ]
    );
}

#[cfg(unix)]
#[tokio::test]
async fn collect_zip_entries_fails_on_unreadable_directory_instead_of_streaming_empty_zip() {
    let data_dir = TempDir::new().unwrap();
    let target = data_dir.path().join("Archive");
    std::fs::create_dir_all(&target).unwrap();
    std::fs::write(target.join("a.txt"), b"a").unwrap();

    let blocked = target.join("Blocked");
    std::fs::create_dir_all(&blocked).unwrap();
    std::fs::write(blocked.join("b.txt"), b"b").unwrap();
    use std::os::unix::fs::PermissionsExt;
    let mut perms = std::fs::metadata(&blocked).unwrap().permissions();
    perms.set_mode(0o000);

    // A root process can read 0o000 directories; the unreadability cannot be simulated
    if std::fs::read_dir(&blocked).is_ok() {
        std::fs::set_permissions(&blocked, std::fs::Permissions::from_mode(0o755)).unwrap();
        return;
    }

    let guard = PathGuard::new(data_dir.path()).unwrap();
    let result = collect_zip_entries(&guard, &target, "Archive").await;

    std::fs::set_permissions(&blocked, std::fs::Permissions::from_mode(0o755)).unwrap();
    assert!(
        result.is_err(),
        "unreadable subdirectory must fail the listing"
    );
}
