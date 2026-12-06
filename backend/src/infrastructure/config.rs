use crate::domain::errors::DomainError;
use crate::domain::value_objects::RootName;
use std::net::SocketAddr;
use std::path::PathBuf;

pub const DEFAULT_MAX_ZIP_SIZE_BYTES: u64 = 10_737_418_240; // 10 GiB
pub const DEFAULT_SEARCH_INDEX_REFRESH_SECS: u64 = 300; // 5 minutes

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DataDirConfig {
    pub name: Option<String>,
    pub path: PathBuf,
    pub is_read_only: bool,
}

#[derive(Debug, Clone)]
pub struct Config {
    pub bind_addr: SocketAddr,
    pub data_dirs: Vec<DataDirConfig>,
    pub state_dir: PathBuf,
    pub admin_username: String,
    pub admin_password: String,
    pub jwt_secret: String,
    pub public_base_url: String,
    pub base_path: String,
    pub allowed_origins: Vec<String>,
    pub max_zip_size_bytes: u64,
    pub search_index_refresh_secs: u64,
}

fn split_mode_suffix(raw: &str) -> (&str, bool) {
    let trimmed = raw.trim();
    if trimmed.len() >= 3 {
        let suffix = &trimmed[trimmed.len() - 3..];
        if suffix.eq_ignore_ascii_case(":ro") {
            return (trimmed[..trimmed.len() - 3].trim(), true);
        }
        if suffix.eq_ignore_ascii_case(":rw") {
            return (trimmed[..trimmed.len() - 3].trim(), false);
        }
    }
    (trimmed, false)
}

pub fn parse_data_dirs(raw: &str) -> Result<Vec<DataDirConfig>, DomainError> {
    let mut entries = Vec::new();
    for item in raw.split(',') {
        let trimmed = item.trim();
        if trimmed.is_empty() {
            continue;
        }
        let (name, path_str, is_read_only) = match trimmed.split_once('=') {
            Some((alias_raw, path_raw)) => {
                let alias = RootName::parse(alias_raw)?;
                let (p, ro) = split_mode_suffix(path_raw);
                if p.is_empty() {
                    return Err(DomainError::ValidationError(format!(
                        "Empty path in DATA_DIRS entry '{trimmed}'."
                    )));
                }
                (Some(alias.as_str().to_string()), p, ro)
            }
            None => {
                let (p, ro) = split_mode_suffix(trimmed);
                if p.is_empty() {
                    return Err(DomainError::ValidationError(format!(
                        "Empty path in DATA_DIRS entry '{trimmed}'."
                    )));
                }
                (None, p, ro)
            }
        };
        entries.push(DataDirConfig {
            name,
            path: PathBuf::from(path_str),
            is_read_only,
        });
    }

    if entries.is_empty() {
        return Err(DomainError::ValidationError(
            "DATA_DIRS must contain at least one directory.".to_string(),
        ));
    }

    Ok(entries)
}

pub fn normalize_base_path(raw: &str) -> String {
    let trimmed = raw.trim().trim_matches('/');
    if trimmed.is_empty() {
        String::new()
    } else {
        format!("/{trimmed}")
    }
}

pub fn extract_url_path_prefix(public_base_url: &str) -> String {
    let trimmed = public_base_url.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    let after_scheme = match trimmed.split_once("://") {
        Some((_, rest)) => rest,
        None => trimmed,
    };
    let raw_path = match after_scheme.find('/') {
        Some(idx) => &after_scheme[idx..],
        None => return String::new(),
    };
    let without_query = raw_path.split(['?', '#']).next().unwrap_or("");
    normalize_base_path(without_query)
}

pub fn normalize_origin(raw: &str) -> String {
    let trimmed = raw.trim();
    if let Some((scheme, rest)) = trimmed.split_once("://") {
        let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
        if authority.is_empty() {
            String::new()
        } else {
            format!("{scheme}://{authority}")
        }
    } else {
        trimmed.trim_end_matches('/').to_string()
    }
}

impl Config {
    pub fn from_env() -> Result<Self, DomainError> {
        let bind_raw = std::env::var("BIND_ADDR").unwrap_or_else(|_| "0.0.0.0:8080".to_string());
        let bind_addr: SocketAddr = bind_raw.parse().map_err(|e| {
            DomainError::ValidationError(format!("Invalid BIND_ADDR '{bind_raw}': {e}"))
        })?;

        let data_dirs = match std::env::var("DATA_DIRS") {
            Ok(raw) if !raw.trim().is_empty() => parse_data_dirs(&raw)?,
            _ => {
                let single = PathBuf::from(
                    std::env::var("DATA_DIR").unwrap_or_else(|_| "/data".to_string()),
                );
                vec![DataDirConfig {
                    name: None,
                    path: single,
                    is_read_only: false,
                }]
            }
        };

        let state_dir = PathBuf::from(
            std::env::var("STATE_DIR").unwrap_or_else(|_| "/var/lib/passerelle".to_string()),
        );
        let admin_username =
            std::env::var("ADMIN_USERNAME").unwrap_or_else(|_| "admin".to_string());

        let admin_password = std::env::var("ADMIN_PASSWORD")
            .ok()
            .filter(|s| !s.is_empty())
            .ok_or_else(|| {
                DomainError::ValidationError(
                    "The ADMIN_PASSWORD environment variable is mandatory.".to_string(),
                )
            })?;

        let jwt_secret = std::env::var("JWT_SECRET")
            .ok()
            .filter(|s| s.len() >= 16)
            .ok_or_else(|| {
                DomainError::ValidationError(
                    "The JWT_SECRET environment variable is mandatory (min 16 characters)."
                        .to_string(),
                )
            })?;

        let public_base_url = std::env::var("PUBLIC_BASE_URL")
            .unwrap_or_else(|_| "http://localhost:8080".to_string())
            .trim()
            .trim_end_matches('/')
            .to_string();

        let raw_base_path = std::env::var("API_BASE_PATH")
            .or_else(|_| std::env::var("BASE_PATH"))
            .unwrap_or_default();
        let base_path = normalize_base_path(&raw_base_path);

        let allowed_origins = std::env::var("ALLOWED_ORIGINS")
            .unwrap_or_else(|_| "http://localhost:3000,http://localhost:8080".to_string())
            .split(',')
            .map(normalize_origin)
            .filter(|s| !s.is_empty())
            .collect();

        let max_zip_size_bytes = match std::env::var("MAX_ZIP_SIZE_BYTES") {
            Ok(v) => v.parse::<u64>().map_err(|e| {
                DomainError::ValidationError(format!("Invalid MAX_ZIP_SIZE_BYTES '{v}': {e}"))
            })?,
            Err(_) => DEFAULT_MAX_ZIP_SIZE_BYTES,
        };

        let search_index_refresh_secs = match std::env::var("SEARCH_INDEX_REFRESH_SECS") {
            Ok(v) => v.parse::<u64>().map_err(|e| {
                DomainError::ValidationError(format!(
                    "Invalid SEARCH_INDEX_REFRESH_SECS '{v}': {e}"
                ))
            })?,
            Err(_) => DEFAULT_SEARCH_INDEX_REFRESH_SECS,
        };

        Ok(Self {
            bind_addr,
            data_dirs,
            state_dir,
            admin_username,
            admin_password,
            jwt_secret,
            public_base_url,
            base_path,
            allowed_origins,
            max_zip_size_bytes,
            search_index_refresh_secs,
        })
    }
}

#[cfg(test)]
mod tests;
