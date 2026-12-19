use clap::{Parser, Subcommand};
use passerelle_cli::CliError;
use passerelle_cli::client::{
    CreateFileRequestPayload, CreateShareRequest, CreateTextShareRequest, PasserelleClient,
    UploadShareOptions, render_qr_unicode,
};
use passerelle_cli::config::{CliConfig, resolve_config, save_config};
use passerelle_cli::crypto::{append_fragment_key, encrypt_fragment_key};
use passerelle_cli::duration::parse_duration_secs;
use std::io::Read;
use std::path::PathBuf;
use std::process::ExitCode;

#[derive(Debug, Parser)]
#[command(
    name = "passerelle",
    version,
    about = "Official CLI client for Passerelle"
)]
struct Cli {
    #[command(subcommand)]
    command: Commands,
}

#[derive(Debug, Subcommand)]
enum Commands {
    /// Save server URL and Personal Access Token to ~/.config/passerelle/config.toml (0600)
    Login {
        /// Base URL of the Passerelle server (e.g. https://share.example.com)
        #[arg(long)]
        url: String,
        /// Personal Access Token (pat_...)
        #[arg(long)]
        token: String,
    },
    /// List files and folders in a remote directory
    Ls {
        /// Remote relative path (defaults to root)
        #[arg(default_value = "")]
        path: String,
    },
    /// Upload a local file to a writable remote directory
    Upload {
        /// Local file path to upload
        local_file: PathBuf,
        /// Destination remote directory
        remote_dir: String,
        /// Overwrite existing file if it already exists
        #[arg(long)]
        overwrite: bool,
    },
    /// Share a remote path or upload & share a local file
    Share {
        /// Remote relative path (or local file path with --upload)
        target: String,
        /// Upload the local file directly as a transient share
        #[arg(long)]
        upload: bool,
        /// Time-to-live (e.g. 30m, 24h, 7d, 1w, or seconds)
        #[arg(long)]
        ttl: Option<String>,
        /// Maximum number of downloads before expiration
        #[arg(long)]
        max_downloads: Option<i64>,
        /// Optional password protection
        #[arg(long)]
        password: Option<String>,
        /// Custom slug for the share URL
        #[arg(long)]
        slug: Option<String>,
        /// Print a Unicode QR code in the terminal
        #[arg(long)]
        qr: bool,
    },
    /// Create a text or encrypted burn-after-reading paste share
    Paste {
        /// Text content (reads from stdin when omitted)
        text: Option<String>,
        /// Optional title shown on the share page
        #[arg(long)]
        title: Option<String>,
        /// Render content as Markdown
        #[arg(long)]
        markdown: bool,
        /// Burn after reading (sets maxDownloads = 1)
        #[arg(long)]
        burn: bool,
        /// Encrypt client-side with AES-256-GCM (#key= fragment never sent to server)
        #[arg(long)]
        e2ee: bool,
        /// Time-to-live (e.g. 30m, 24h, 7d, 1w, or seconds)
        #[arg(long)]
        ttl: Option<String>,
        /// Optional password protection
        #[arg(long)]
        password: Option<String>,
        /// Custom slug for the share URL
        #[arg(long)]
        slug: Option<String>,
        /// Print a Unicode QR code in the terminal
        #[arg(long)]
        qr: bool,
    },
    /// Manage public file requests (dropboxes)
    Request {
        #[command(subcommand)]
        action: RequestCommands,
    },
}

#[derive(Debug, Subcommand)]
enum RequestCommands {
    /// Create a new public upload dropbox targeting a writable directory
    Create {
        /// Remote writable destination directory
        remote_dir: String,
        /// Title displayed on the public deposit page
        #[arg(long)]
        title: String,
        /// Optional description displayed on the public deposit page
        #[arg(long)]
        description: Option<String>,
        /// Custom slug for the /r/<slug> URL
        #[arg(long)]
        slug: Option<String>,
        /// Optional password protection
        #[arg(long)]
        password: Option<String>,
        /// Time-to-live (e.g. 30m, 24h, 7d, 1w, or seconds)
        #[arg(long)]
        ttl: Option<String>,
        /// Maximum number of deposited files
        #[arg(long)]
        max_files: Option<i64>,
        /// Maximum size per deposited file in MiB
        #[arg(long)]
        max_file_size_mb: Option<i64>,
        /// Comma-separated allowed file extensions (e.g. pdf,png)
        #[arg(long, value_delimiter = ',')]
        ext: Option<Vec<String>>,
        /// Print a Unicode QR code in the terminal
        #[arg(long)]
        qr: bool,
    },
}

#[tokio::main]
async fn main() -> ExitCode {
    match run().await {
        Ok(()) => ExitCode::SUCCESS,
        Err(err) => {
            eprintln!("error: {}", passerelle_cli::format_error_chain(&err));
            ExitCode::FAILURE
        }
    }
}

async fn run() -> Result<(), CliError> {
    let cli = Cli::parse();

    match cli.command {
        Commands::Login { url, token } => {
            let normalized_url = passerelle_cli::config::normalize_and_validate_url(&url)?;
            let validated_token = passerelle_cli::config::validate_token(&token)?;
            let effective_url =
                match passerelle_cli::client::discover_api_base_url(&normalized_url).await {
                    Some(api_url) if api_url != normalized_url => {
                        println!("Detected web frontend URL; using API endpoint {api_url}");
                        api_url
                    }
                    _ => normalized_url,
                };
            let cfg = CliConfig {
                url: effective_url,
                token: validated_token,
            };
            let path = save_config(&cfg)?;
            println!("Saved configuration to {}", path.display());
            Ok(())
        }
        Commands::Ls { path } => {
            let client = build_client()?;
            let listing = client.list_files(&path).await?;
            for entry in listing.entries {
                if entry.is_directory {
                    println!("DIR  {}/", entry.name);
                } else {
                    let size = entry.size_bytes.unwrap_or(0);
                    println!("FILE {} ({} B)", entry.name, size);
                }
            }
            Ok(())
        }
        Commands::Upload {
            local_file,
            remote_dir,
            overwrite,
        } => {
            let client = build_client()?;
            let res = client
                .upload_file(&local_file, &remote_dir, overwrite)
                .await?;
            for entry in res.entries {
                println!("Uploaded {}", entry.path);
            }
            Ok(())
        }
        Commands::Share {
            target,
            upload,
            ttl,
            max_downloads,
            password,
            slug,
            qr,
        } => {
            let client = build_client()?;
            let expires_in_seconds = parse_optional_ttl(ttl.as_deref())?;
            let share = if upload {
                client
                    .upload_and_share(
                        std::path::Path::new(&target),
                        &UploadShareOptions {
                            custom_slug: slug,
                            password,
                            expires_in_seconds,
                            max_downloads,
                        },
                    )
                    .await?
            } else {
                client
                    .create_share(&CreateShareRequest {
                        relative_path: target,
                        custom_slug: slug,
                        password,
                        expires_in_seconds,
                        max_downloads,
                        allow_folder_browse: None,
                    })
                    .await?
            };
            print_url_and_qr(&share.public_url, qr)
        }
        Commands::Paste {
            text,
            title,
            markdown,
            burn,
            e2ee,
            ttl,
            password,
            slug,
            qr,
        } => {
            let client = build_client()?;
            let expires_in_seconds = parse_optional_ttl(ttl.as_deref())?;
            let plaintext = match text {
                Some(t) => t,
                None => {
                    let mut buf = String::new();
                    std::io::stdin().read_to_string(&mut buf)?;
                    buf
                }
            };

            let (content, is_encrypted, encryption_mode, encryption_iv, fragment_key) = if e2ee {
                let enc = encrypt_fragment_key(&plaintext)?;
                (
                    enc.content,
                    true,
                    Some(enc.encryption_mode),
                    Some(enc.encryption_iv),
                    Some(enc.fragment_key),
                )
            } else {
                (plaintext, false, None, None, None)
            };

            let share = client
                .create_text_share(&CreateTextShareRequest {
                    content,
                    title,
                    is_markdown: markdown,
                    is_encrypted,
                    encryption_mode,
                    encryption_iv,
                    encryption_salt: None,
                    custom_slug: slug,
                    password,
                    expires_in_seconds,
                    max_downloads: if burn { Some(1) } else { None },
                })
                .await?;

            let url = match fragment_key {
                Some(ref key) => append_fragment_key(&share.public_url, key),
                None => share.public_url,
            };
            print_url_and_qr(&url, qr)
        }
        Commands::Request { action } => match action {
            RequestCommands::Create {
                remote_dir,
                title,
                description,
                slug,
                password,
                ttl,
                max_files,
                max_file_size_mb,
                ext,
                qr,
            } => {
                let client = build_client()?;
                let expires_in_seconds = parse_optional_ttl(ttl.as_deref())?;
                let max_file_size_bytes = match max_file_size_mb {
                    Some(mb) if mb <= 0 => {
                        return Err(CliError::Config(
                            "--max-file-size-mb must be strictly positive.".to_string(),
                        ));
                    }
                    Some(mb) => Some(mb.checked_mul(1024 * 1024).ok_or_else(|| {
                        CliError::Config("--max-file-size-mb overflows i64.".to_string())
                    })?),
                    None => None,
                };
                let allowed_extensions = ext.map(|list| {
                    list.into_iter()
                        .map(|s| s.trim().trim_start_matches('.').to_ascii_lowercase())
                        .filter(|s| !s.is_empty())
                        .collect::<Vec<_>>()
                });

                let req = client
                    .create_file_request(&CreateFileRequestPayload {
                        destination_path: remote_dir,
                        title,
                        description,
                        custom_slug: slug,
                        password,
                        expires_in_seconds,
                        max_files,
                        max_file_size_bytes,
                        max_total_bytes: None,
                        allowed_extensions,
                    })
                    .await?;
                print_url_and_qr(&req.public_url, qr)
            }
        },
    }
}

fn build_client() -> Result<PasserelleClient, CliError> {
    let cfg = resolve_config(None)?;
    PasserelleClient::new(cfg.url, cfg.token)
}

fn parse_optional_ttl(ttl: Option<&str>) -> Result<Option<i64>, CliError> {
    match ttl {
        Some(raw) => {
            let secs = parse_duration_secs(raw)?;
            let signed =
                i64::try_from(secs).map_err(|_| CliError::InvalidDuration(raw.to_string()))?;
            Ok(Some(signed))
        }
        None => Ok(None),
    }
}

fn print_url_and_qr(url: &str, show_qr: bool) -> Result<(), CliError> {
    println!("{url}");
    if show_qr {
        let qr = render_qr_unicode(url)?;
        println!("\n{qr}");
    }
    Ok(())
}
