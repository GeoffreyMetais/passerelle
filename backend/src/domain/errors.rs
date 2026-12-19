use thiserror::Error;

/// Pure business errors of the Domain layer.
#[derive(Debug, Error, Clone, PartialEq, Eq)]
pub enum DomainError {
    #[error("Invalid credentials.")]
    InvalidCredentials,

    #[error("Authentication required.")]
    Unauthorized,

    #[error("Token expired.")]
    TokenExpired,

    #[error("Access forbidden.")]
    Forbidden,

    #[error("Forbidden or invalid path.")]
    ForbiddenPath,

    #[error("This root folder is read-only.")]
    ReadOnly,

    #[error("Resource not found.")]
    NotFound,

    #[error("Target already exists: {0}")]
    AlreadyExists(String),

    #[error("Conflict: {0}")]
    Conflict(String),

    #[error("Invalid operation: {0}")]
    InvalidOperation(String),

    #[error("This custom slug is already in use.")]
    SlugAlreadyExists,

    #[error("This slug is reserved by the system.")]
    ReservedSlug,

    #[error("Invalid slug: must contain 3 to 64 alphanumeric characters, '-' or '_'.")]
    InvalidSlug,

    #[error("A root folder with this name or path already exists.")]
    RootAlreadyExists,

    #[error("A user with this username already exists.")]
    UserAlreadyExists,

    #[error("Initial administrator setup has already been completed.")]
    SetupAlreadyCompleted,

    #[error("Invalid invitation token.")]
    InvalidInvite,

    #[error("This invitation has expired.")]
    InviteExpired,

    #[error("This invitation has already been used.")]
    InviteAlreadyUsed,

    #[error("This user account has been disabled.")]
    AccountDisabled,

    #[error("Cannot modify or remove the last active administrator.")]
    LastAdminProtected,

    #[error("Folder size exceeds the allowed limit for ZIP export.")]
    PayloadTooLarge,

    #[error("This share link has expired.")]
    ShareExpired,

    #[error("This share link has been revoked.")]
    ShareRevoked,

    #[error("The maximum download quota has been reached.")]
    QuotaExceeded,

    #[error("Invalid password.")]
    InvalidPassword,

    #[error("Invalid two-factor authentication code.")]
    InvalidTwoFactorCode,

    #[error("Two-factor authentication is required.")]
    TwoFactorRequired,

    #[error("Two-factor authentication challenge has expired.")]
    TwoFactorChallengeExpired,

    #[error("Security key not found.")]
    SecurityKeyNotFound,

    #[error("Invalid parameter: {0}")]
    ValidationError(String),

    #[error("Too many requests, please try again later.")]
    RateLimited,

    #[error("Internal error: {0}")]
    Internal(String),
}
