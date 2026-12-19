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

    #[error("Unexpected response ({status}) from {url}: {message}")]
    Decode {
        status: u16,
        url: String,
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

/// Formats an error along with any nested `source()` causes so opaque errors (such as
/// `reqwest` "builder error") expose their underlying reason.
pub fn format_error_chain(err: &dyn std::error::Error) -> String {
    let mut out = err.to_string();
    let mut source = err.source();
    while let Some(cause) = source {
        out.push_str(&format!(": {cause}"));
        source = cause.source();
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[derive(Debug, Error)]
    #[error("outer failure")]
    struct OuterErr(#[source] InnerErr);

    #[derive(Debug, Error)]
    #[error("inner root cause")]
    struct InnerErr;

    #[test]
    fn format_error_chain_includes_nested_sources() {
        let err = OuterErr(InnerErr);
        let formatted = format_error_chain(&err);
        assert!(formatted.contains("outer failure"), "got: {formatted}");
        assert!(formatted.contains("inner root cause"), "got: {formatted}");
    }
}
