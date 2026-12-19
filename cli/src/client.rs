//! Async HTTP client for the Passerelle REST API and Unicode QR rendering.

use crate::CliError;
use qrcode::QrCode;
use qrcode::render::unicode::Dense1x2;
use reqwest::multipart::{Form, Part};
use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};
use std::path::Path;

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct BreadcrumbItem {
    pub name: String,
    pub path: String,
}

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct FileEntry {
    pub name: String,
    pub path: String,
    pub is_directory: bool,
    pub size_bytes: Option<u64>,
    pub modified_at: String,
    pub mime_type: Option<String>,
    #[serde(default)]
    pub has_thumbnail: bool,
    #[serde(default)]
    pub active_share_count: u64,
    #[serde(default)]
    pub is_writable: bool,
}

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DirectoryListing {
    pub current_path: String,
    pub parent_path: Option<String>,
    #[serde(default)]
    pub is_writable: bool,
    #[serde(default)]
    pub breadcrumbs: Vec<BreadcrumbItem>,
    #[serde(default)]
    pub entries: Vec<FileEntry>,
}

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct UploadFilesResult {
    pub entries: Vec<FileEntry>,
}

#[derive(Debug, Clone, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct CreateShareRequest {
    pub relative_path: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub custom_slug: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub password: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_in_seconds: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_downloads: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub allow_folder_browse: Option<bool>,
}

#[derive(Debug, Clone, Default)]
pub struct UploadShareOptions {
    pub custom_slug: Option<String>,
    pub password: Option<String>,
    pub expires_in_seconds: Option<i64>,
    pub max_downloads: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct CreateTextShareRequest {
    pub content: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub title: Option<String>,
    pub is_markdown: bool,
    pub is_encrypted: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub encryption_mode: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub encryption_iv: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub encryption_salt: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub custom_slug: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub password: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_in_seconds: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_downloads: Option<i64>,
}

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct ShareDto {
    pub id: String,
    pub slug: String,
    pub public_url: String,
    pub direct_download_url: String,
    pub target_name: String,
    pub relative_path: String,
    pub is_directory: bool,
    #[serde(default)]
    pub kind: String,
    #[serde(default)]
    pub allow_folder_browse: bool,
    #[serde(default)]
    pub collection_item_count: usize,
    pub file_size_bytes: Option<u64>,
    pub mime_type: Option<String>,
    #[serde(default)]
    pub is_markdown: bool,
    #[serde(default)]
    pub is_encrypted: bool,
    pub encryption_mode: Option<String>,
    pub encryption_iv: Option<String>,
    pub encryption_salt: Option<String>,
    #[serde(default)]
    pub has_password: bool,
    pub expires_at: Option<String>,
    pub max_downloads: Option<u64>,
    #[serde(default)]
    pub download_count: u64,
    #[serde(default)]
    pub is_revoked: bool,
    #[serde(default)]
    pub is_active: bool,
    pub created_at: String,
    pub last_accessed_at: Option<String>,
    pub created_by_username: Option<String>,
}

#[derive(Debug, Clone, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct CreateFileRequestPayload {
    pub destination_path: String,
    pub title: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub description: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub custom_slug: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub password: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_in_seconds: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_files: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_file_size_bytes: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_total_bytes: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub allowed_extensions: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct FileRequestDto {
    pub id: String,
    pub slug: String,
    pub public_url: String,
    pub title: String,
    pub description: Option<String>,
    pub destination_path: String,
    #[serde(default)]
    pub has_password: bool,
    pub expires_at: Option<String>,
    pub max_files: Option<u64>,
    #[serde(default)]
    pub uploaded_files_count: u64,
    pub max_file_size_bytes: Option<u64>,
    pub max_total_bytes: Option<u64>,
    #[serde(default)]
    pub uploaded_total_bytes: u64,
    #[serde(default)]
    pub allowed_extensions: Vec<String>,
    #[serde(default)]
    pub is_revoked: bool,
    #[serde(default)]
    pub is_active: bool,
    pub created_at: String,
    pub last_upload_at: Option<String>,
    pub created_by_username: Option<String>,
}

#[derive(Debug, Clone, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct RevealTextResponse {
    pub content: String,
    pub is_markdown: bool,
    pub is_encrypted: bool,
    pub encryption_mode: Option<String>,
    pub encryption_iv: Option<String>,
    pub encryption_salt: Option<String>,
}

#[derive(Debug, Deserialize)]
struct ApiErrorBody {
    code: String,
    message: String,
}

/// Async REST client authenticated with a Passerelle Bearer token (PAT or JWT).
#[derive(Debug, Clone)]
pub struct PasserelleClient {
    http: reqwest::Client,
    base_url: String,
    token: String,
}

impl PasserelleClient {
    pub fn new(base_url: impl Into<String>, token: impl Into<String>) -> Result<Self, CliError> {
        let base_url = crate::config::normalize_and_validate_url(&base_url.into())?;
        let token = crate::config::validate_token(&token.into())?;
        let http = reqwest::Client::builder().build()?;
        Ok(Self {
            http,
            base_url,
            token,
        })
    }

    pub async fn list_files(&self, path: &str) -> Result<DirectoryListing, CliError> {
        let req = self
            .http
            .get(format!("{}/api/v1/files", self.base_url))
            .bearer_auth(&self.token)
            .query(&[("path", path)]);
        self.send_json(req).await
    }

    pub async fn upload_file(
        &self,
        local_path: &Path,
        remote_dir: &str,
        overwrite: bool,
    ) -> Result<UploadFilesResult, CliError> {
        let (filename, bytes) = read_local_file(local_path).await?;
        let file_part = Part::bytes(bytes).file_name(filename);

        // Backend processes multipart fields in order; send metadata before `file`.
        let form = Form::new()
            .text("destinationDir", remote_dir.to_string())
            .text("overwrite", if overwrite { "true" } else { "false" })
            .part("file", file_part);

        let req = self
            .http
            .post(format!("{}/api/v1/files/upload", self.base_url))
            .bearer_auth(&self.token)
            .multipart(form);
        self.send_json(req).await
    }

    pub async fn create_share(&self, payload: &CreateShareRequest) -> Result<ShareDto, CliError> {
        let req = self
            .http
            .post(format!("{}/api/v1/shares", self.base_url))
            .bearer_auth(&self.token)
            .json(payload);
        self.send_json(req).await
    }

    pub async fn upload_and_share(
        &self,
        local_path: &Path,
        opts: &UploadShareOptions,
    ) -> Result<ShareDto, CliError> {
        let (filename, bytes) = read_local_file(local_path).await?;
        let mut form = Form::new();

        if let Some(ref slug) = opts.custom_slug {
            form = form.text("customSlug", slug.clone());
        }
        if let Some(ref password) = opts.password {
            form = form.text("password", password.clone());
        }
        if let Some(ttl) = opts.expires_in_seconds {
            form = form.text("expiresInSeconds", ttl.to_string());
        }
        if let Some(max) = opts.max_downloads {
            form = form.text("maxDownloads", max.to_string());
        }

        let file_part = Part::bytes(bytes).file_name(filename);
        form = form.part("file", file_part);

        let req = self
            .http
            .post(format!("{}/api/v1/shares/upload", self.base_url))
            .bearer_auth(&self.token)
            .multipart(form);
        self.send_json(req).await
    }

    pub async fn create_text_share(
        &self,
        payload: &CreateTextShareRequest,
    ) -> Result<ShareDto, CliError> {
        let req = self
            .http
            .post(format!("{}/api/v1/shares/text", self.base_url))
            .bearer_auth(&self.token)
            .json(payload);
        self.send_json(req).await
    }

    pub async fn create_file_request(
        &self,
        payload: &CreateFileRequestPayload,
    ) -> Result<FileRequestDto, CliError> {
        let req = self
            .http
            .post(format!("{}/api/v1/requests", self.base_url))
            .bearer_auth(&self.token)
            .json(payload);
        self.send_json(req).await
    }

    pub async fn reveal_text(&self, slug: &str) -> Result<RevealTextResponse, CliError> {
        let req = self.http.post(format!("{}/{slug}/reveal", self.base_url));
        self.send_json(req).await
    }

    async fn send_json<T: DeserializeOwned>(
        &self,
        req: reqwest::RequestBuilder,
    ) -> Result<T, CliError> {
        let resp = req.send().await?;
        let url = resp.url().to_string();
        let status = resp.status();
        let content_type = resp
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("")
            .to_string();

        if status.is_success() {
            let text = resp.text().await?;
            if looks_like_html(&content_type, &text) {
                return Err(CliError::Config(format!(
                    "Server returned HTML instead of JSON from '{url}'. Check that your configured URL points to the Passerelle API endpoint (e.g. https://host/passerelle-api), not the web frontend."
                )));
            }
            return serde_json::from_str::<T>(&text).map_err(|e| CliError::Decode {
                status: status.as_u16(),
                url,
                message: format!("{e} — response preview: {}", preview_body(&text, 200)),
            });
        }

        let text = resp.text().await.unwrap_or_default();
        if let Ok(err) = serde_json::from_str::<ApiErrorBody>(&text) {
            return Err(CliError::Api {
                status: status.as_u16(),
                code: err.code,
                message: err.message,
            });
        }

        let mut message = text;
        if status == reqwest::StatusCode::PAYLOAD_TOO_LARGE
            && message.to_ascii_lowercase().contains("nginx")
        {
            message.push_str(
                " — Hint: increase or disable Nginx's body limit with 'client_max_body_size 0;' inside your API location block.",
            );
        }

        Err(CliError::Api {
            status: status.as_u16(),
            code: status.canonical_reason().unwrap_or("ERROR").to_string(),
            message,
        })
    }
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct PublicWebConfig {
    api_base_url: Option<String>,
}

/// Best-effort discovery of the API base URL from a Passerelle web frontend's `/config.json`.
/// Returns `None` on network errors, non-success statuses, or invalid payloads.
pub async fn discover_api_base_url(url: &str) -> Option<String> {
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(3))
        .build()
        .ok()?;
    let config_url = format!("{}/config.json", url.trim_end_matches('/'));
    let resp = client.get(config_url).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let cfg: PublicWebConfig = resp.json().await.ok()?;
    let raw = cfg.api_base_url?;
    crate::config::normalize_and_validate_url(&raw).ok()
}

fn looks_like_html(content_type: &str, text: &str) -> bool {
    if content_type.to_ascii_lowercase().contains("text/html") {
        return true;
    }
    let prefix: String = text
        .trim_start()
        .chars()
        .take(15)
        .collect::<String>()
        .to_ascii_lowercase();
    prefix.starts_with("<!doctype") || prefix.starts_with("<html")
}

fn preview_body(text: &str, max_chars: usize) -> String {
    let collapsed = text.split_whitespace().collect::<Vec<_>>().join(" ");
    let mut chars = collapsed.chars();
    let preview: String = chars.by_ref().take(max_chars).collect();
    if chars.next().is_some() {
        format!("{preview}...")
    } else {
        preview
    }
}

async fn read_local_file(local_path: &Path) -> Result<(String, Vec<u8>), CliError> {
    let filename = local_path
        .file_name()
        .and_then(|n| n.to_str())
        .filter(|n| !n.is_empty())
        .ok_or_else(|| {
            CliError::Config(format!(
                "Cannot determine UTF-8 filename for '{}'.",
                local_path.display()
            ))
        })?
        .to_string();
    let bytes = tokio::fs::read(local_path).await?;
    Ok((filename, bytes))
}

/// Renders a URL as a compact Unicode QR code using half-block characters (`Dense1x2`).
pub fn render_qr_unicode(url: &str) -> Result<String, CliError> {
    let code = QrCode::new(url.as_bytes()).map_err(|e| CliError::Qr(e.to_string()))?;
    let rendered = code
        .render::<Dense1x2>()
        .dark_color(Dense1x2::Light)
        .light_color(Dense1x2::Dark)
        .build();
    Ok(rendered)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn client_new_rejects_invalid_url_and_token_with_config_error() {
        let bad_url = PasserelleClient::new("share.example.com", "pat_valid_123")
            .expect_err("schemeless URL should fail");
        assert!(matches!(bad_url, CliError::Config(_)), "got {bad_url:?}");

        let bad_tok = PasserelleClient::new("https://share.example.com", "pat_a1b2c3d4…")
            .expect_err("truncated token should fail");
        assert!(matches!(bad_tok, CliError::Config(_)), "got {bad_tok:?}");
    }
}
