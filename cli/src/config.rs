//! Persistent CLI configuration management (`~/.config/passerelle/config.toml`).

use crate::CliError;
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};

const APP_DIR: &str = "passerelle";
const CONFIG_FILE: &str = "config.toml";

/// Stored CLI credentials and server endpoint.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct CliConfig {
    pub url: String,
    pub token: String,
}

/// Resolves the default configuration file path using `XDG_CONFIG_HOME` or `$HOME/.config`.
pub fn resolve_config_path() -> Result<PathBuf, CliError> {
    if let Ok(xdg) = std::env::var("XDG_CONFIG_HOME")
        && !xdg.trim().is_empty()
    {
        return Ok(PathBuf::from(xdg).join(APP_DIR).join(CONFIG_FILE));
    }

    let home = std::env::var("HOME")
        .map_err(|_| CliError::Config("Neither XDG_CONFIG_HOME nor HOME is set.".to_string()))?;
    if home.trim().is_empty() {
        return Err(CliError::Config("HOME is empty.".to_string()));
    }

    Ok(PathBuf::from(home)
        .join(".config")
        .join(APP_DIR)
        .join(CONFIG_FILE))
}

/// Loads CLI configuration from a specific TOML file.
pub fn load_config_from(path: &Path) -> Result<CliConfig, CliError> {
    let raw = std::fs::read_to_string(path)?;
    let cfg: CliConfig = toml::from_str(&raw)?;
    Ok(cfg)
}

/// Saves CLI configuration to a specific TOML file with Unix mode `0600`.
pub fn save_config_to(path: &Path, config: &CliConfig) -> Result<(), CliError> {
    if let Some(parent) = path.parent()
        && !parent.as_os_str().is_empty()
    {
        std::fs::create_dir_all(parent)?;
    }

    let serialized = toml::to_string_pretty(config)?;

    #[cfg(unix)]
    {
        use std::io::Write;
        use std::os::unix::fs::{OpenOptionsExt, PermissionsExt};

        let mut file = std::fs::OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .mode(0o600)
            .open(path)?;
        file.write_all(serialized.as_bytes())?;
        // Ensure existing files with looser permissions are tightened to 0600.
        std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o600))?;
    }

    #[cfg(not(unix))]
    {
        std::fs::write(path, serialized)?;
    }

    Ok(())
}

/// Saves CLI configuration to the default config path.
pub fn save_config(config: &CliConfig) -> Result<PathBuf, CliError> {
    let path = resolve_config_path()?;
    save_config_to(&path, config)?;
    Ok(path)
}

/// Resolves effective CLI configuration by loading the config file (if present) and applying
/// `PASSERELLE_URL` and `PASSERELLE_TOKEN` environment variable overrides.
pub fn resolve_config(config_path: Option<&Path>) -> Result<CliConfig, CliError> {
    let path = match config_path {
        Some(p) => Some(p.to_path_buf()),
        None => resolve_config_path().ok(),
    };

    let stored = match path {
        Some(ref p) if p.exists() => Some(load_config_from(p)?),
        _ => None,
    };

    let env_url = non_empty_env("PASSERELLE_URL");
    let env_token = non_empty_env("PASSERELLE_TOKEN");

    let url = env_url
        .or_else(|| stored.as_ref().map(|c| c.url.clone()))
        .ok_or_else(|| {
            CliError::Config(
                "Missing server URL. Run `passerelle login --url <URL> --token <PAT>` or set PASSERELLE_URL."
                    .to_string(),
            )
        })?;
    let url = normalize_and_validate_url(&url)?;

    let token = env_token
        .or_else(|| stored.as_ref().map(|c| c.token.clone()))
        .ok_or_else(|| {
            CliError::Config(
                "Missing API token. Run `passerelle login --url <URL> --token <PAT>` or set PASSERELLE_TOKEN."
                    .to_string(),
            )
        })?;
    let token = validate_token(&token)?;

    Ok(CliConfig { url, token })
}

/// Validates and normalizes the Passerelle base server URL.
/// Requires an explicit `http://` or `https://` scheme and a host.
pub fn normalize_and_validate_url(raw: &str) -> Result<String, CliError> {
    let trimmed = raw.trim().trim_end_matches('/');
    if trimmed.is_empty() {
        return Err(CliError::Config("Server URL cannot be empty.".to_string()));
    }
    if !(trimmed.starts_with("http://") || trimmed.starts_with("https://")) {
        return Err(CliError::Config(format!(
            "Invalid server URL '{trimmed}': must start with http:// or https:// (e.g. https://share.example.com)."
        )));
    }
    let parsed = reqwest::Url::parse(trimmed).map_err(|e| {
        CliError::Config(format!(
            "Invalid server URL '{trimmed}': {e} (expected e.g. https://share.example.com)."
        ))
    })?;
    if !matches!(parsed.scheme(), "http" | "https") || !parsed.has_host() {
        return Err(CliError::Config(format!(
            "Invalid server URL '{trimmed}': must be a valid http:// or https:// URL with a host."
        )));
    }
    Ok(trimmed.to_string())
}

/// Validates that an API token can safely be sent in an HTTP `Authorization: Bearer` header.
pub fn validate_token(raw: &str) -> Result<String, CliError> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err(CliError::Config("API token cannot be empty.".to_string()));
    }
    if trimmed.contains('…') {
        return Err(CliError::Config(
            "API token looks like a truncated prefix (contains '…'). Paste the full secret shown once when creating the token."
                .to_string(),
        ));
    }
    if trimmed.chars().any(|c| c.is_whitespace() || c.is_control()) {
        return Err(CliError::Config(
            "API token cannot contain whitespace or control characters.".to_string(),
        ));
    }
    if !trimmed.is_ascii() {
        return Err(CliError::Config(
            "API token must contain only ASCII characters.".to_string(),
        ));
    }
    let header_value = format!("Bearer {trimmed}");
    reqwest::header::HeaderValue::from_str(&header_value).map_err(|e| {
        CliError::Config(format!(
            "API token contains characters invalid in an HTTP Authorization header: {e}."
        ))
    })?;
    Ok(trimmed.to_string())
}

fn non_empty_env(key: &str) -> Option<String> {
    std::env::var(key).ok().filter(|v| !v.trim().is_empty())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn url_validation_rejects_schemeless_unsupported_and_hostless_urls() {
        for bad in [
            "share.example.com",
            "192.168.1.10:8080",
            "localhost:8080",
            "ftp://example.com",
            "https://",
            "   ",
        ] {
            let err =
                normalize_and_validate_url(bad).expect_err(&format!("expected err for {bad}"));
            match err {
                CliError::Config(msg) => {
                    assert!(
                        msg.contains("http://")
                            || msg.contains("https://")
                            || msg.contains("empty"),
                        "unexpected message for {bad}: {msg}"
                    );
                }
                other => panic!("expected CliError::Config for {bad}, got {other:?}"),
            }
        }
    }

    #[test]
    fn url_validation_accepts_and_normalizes_valid_http_and_https_urls() {
        assert_eq!(
            normalize_and_validate_url("  https://s.domaine.fr/  ").unwrap(),
            "https://s.domaine.fr"
        );
        assert_eq!(
            normalize_and_validate_url("http://192.168.1.10:8080/passerelle-api/").unwrap(),
            "http://192.168.1.10:8080/passerelle-api"
        );
    }

    #[test]
    fn token_validation_rejects_empty_whitespace_non_ascii_and_truncated_ellipsis() {
        assert!(matches!(validate_token("   "), Err(CliError::Config(_))));
        assert!(matches!(
            validate_token("pat_abc def"),
            Err(CliError::Config(_))
        ));
        assert!(matches!(
            validate_token("pat_abc\ndef"),
            Err(CliError::Config(_))
        ));
        assert!(matches!(
            validate_token("pat_café"),
            Err(CliError::Config(_))
        ));

        let err = validate_token("pat_a1b2c3d4…").expect_err("truncated ellipsis must fail");
        match err {
            CliError::Config(msg) => assert!(
                msg.to_ascii_lowercase().contains("truncat"),
                "expected truncated hint, got: {msg}"
            ),
            other => panic!("expected CliError::Config, got {other:?}"),
        }

        assert_eq!(
            validate_token("  pat_valid_123  ").unwrap(),
            "pat_valid_123"
        );
    }
}
