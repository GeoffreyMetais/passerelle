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
        .map(|s| s.trim().trim_end_matches('/').to_string())
        .filter(|s| !s.is_empty())
        .ok_or_else(|| {
            CliError::Config(
                "Missing server URL. Run `passerelle login --url <URL> --token <PAT>` or set PASSERELLE_URL."
                    .to_string(),
            )
        })?;

    let token = env_token
        .or_else(|| stored.as_ref().map(|c| c.token.clone()))
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .ok_or_else(|| {
            CliError::Config(
                "Missing API token. Run `passerelle login --url <URL> --token <PAT>` or set PASSERELLE_TOKEN."
                    .to_string(),
            )
        })?;

    Ok(CliConfig { url, token })
}

fn non_empty_env(key: &str) -> Option<String> {
    std::env::var(key).ok().filter(|v| !v.trim().is_empty())
}
