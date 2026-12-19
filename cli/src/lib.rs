//! Official Rust CLI library for Passerelle.

pub mod client;
pub mod config;
pub mod crypto;
pub mod duration;

use thiserror::Error;

/// Typed errors returned across CLI modules.
#[derive(Debug, Error)]
pub enum CliError {
    #[error("Configuration error: {0}")]
    Config(String),

    #[error(
        "Invalid duration '{0}': expected a positive integer optionally followed by s, m, h, d, or w"
    )]
    InvalidDuration(String),

    #[error("Cryptography error: {0}")]
    Crypto(String),

    #[error("I/O error: {0}")]
    Io(#[from] std::io::Error),

    #[error("HTTP error: {0}")]
    Http(#[from] reqwest::Error),

    #[error("API error ({status} {code}): {message}")]
    Api {
        status: u16,
        code: String,
        message: String,
    },

    #[error("JSON serialization error: {0}")]
    Json(#[from] serde_json::Error),

    #[error("TOML serialization error: {0}")]
    TomlSerialize(#[from] toml::ser::Error),

    #[error("TOML parsing error: {0}")]
    TomlDeserialize(#[from] toml::de::Error),

    #[error("QR code error: {0}")]
    Qr(String),
}
