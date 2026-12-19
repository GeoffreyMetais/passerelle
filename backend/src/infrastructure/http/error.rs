use crate::domain::errors::DomainError;
use axum::Json;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use serde::Serialize;

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ApiErrorBody {
    pub code: &'static str,
    pub message: String,
}

#[derive(Debug)]
pub struct ApiError(pub DomainError);

impl From<DomainError> for ApiError {
    fn from(err: DomainError) -> Self {
        Self(err)
    }
}

impl ApiError {
    pub fn status_and_code(&self) -> (StatusCode, &'static str) {
        match &self.0 {
            DomainError::InvalidCredentials => (StatusCode::UNAUTHORIZED, "INVALID_CREDENTIALS"),
            DomainError::Unauthorized => (StatusCode::UNAUTHORIZED, "UNAUTHORIZED"),
            DomainError::TokenExpired => (StatusCode::UNAUTHORIZED, "TOKEN_EXPIRED"),
            DomainError::Forbidden => (StatusCode::FORBIDDEN, "FORBIDDEN"),
            DomainError::ForbiddenPath => (StatusCode::FORBIDDEN, "FORBIDDEN_PATH"),
            DomainError::ReadOnly => (StatusCode::FORBIDDEN, "READ_ONLY"),
            DomainError::NotFound => (StatusCode::NOT_FOUND, "NOT_FOUND"),
            DomainError::AlreadyExists(_) => (StatusCode::CONFLICT, "ALREADY_EXISTS"),
            DomainError::Conflict(_) => (StatusCode::CONFLICT, "CONFLICT"),
            DomainError::InvalidOperation(_) => (StatusCode::BAD_REQUEST, "INVALID_OPERATION"),
            DomainError::SlugAlreadyExists => (StatusCode::CONFLICT, "SLUG_ALREADY_EXISTS"),
            DomainError::ReservedSlug => (StatusCode::BAD_REQUEST, "RESERVED_SLUG"),
            DomainError::InvalidSlug => (StatusCode::BAD_REQUEST, "RESERVED_SLUG"),
            DomainError::RootAlreadyExists => (StatusCode::CONFLICT, "ROOT_ALREADY_EXISTS"),
            DomainError::UserAlreadyExists => (StatusCode::CONFLICT, "USER_ALREADY_EXISTS"),
            DomainError::SetupAlreadyCompleted => (StatusCode::CONFLICT, "SETUP_ALREADY_COMPLETED"),
            DomainError::InvalidInvite => (StatusCode::BAD_REQUEST, "INVALID_INVITE"),
            DomainError::InviteExpired => (StatusCode::GONE, "INVITE_EXPIRED"),
            DomainError::InviteAlreadyUsed => (StatusCode::GONE, "INVITE_ALREADY_USED"),
            DomainError::AccountDisabled => (StatusCode::FORBIDDEN, "ACCOUNT_DISABLED"),
            DomainError::LastAdminProtected => (StatusCode::CONFLICT, "LAST_ADMIN_PROTECTED"),
            DomainError::PayloadTooLarge => (StatusCode::PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE"),
            DomainError::ShareExpired => (StatusCode::GONE, "SHARE_EXPIRED"),
            DomainError::ShareRevoked => (StatusCode::GONE, "SHARE_REVOKED"),
            DomainError::QuotaExceeded => (StatusCode::GONE, "QUOTA_EXCEEDED"),
            DomainError::InvalidPassword => (StatusCode::UNAUTHORIZED, "INVALID_PASSWORD"),
            DomainError::InvalidTwoFactorCode => {
                (StatusCode::UNAUTHORIZED, "INVALID_TWO_FACTOR_CODE")
            }
            DomainError::TwoFactorRequired => (StatusCode::FORBIDDEN, "TWO_FACTOR_REQUIRED"),
            DomainError::TwoFactorChallengeExpired => {
                (StatusCode::UNAUTHORIZED, "TWO_FACTOR_CHALLENGE_EXPIRED")
            }
            DomainError::SecurityKeyNotFound => (StatusCode::NOT_FOUND, "SECURITY_KEY_NOT_FOUND"),
            DomainError::ValidationError(_) => (StatusCode::BAD_REQUEST, "VALIDATION_ERROR"),
            DomainError::RateLimited => (StatusCode::TOO_MANY_REQUESTS, "RATE_LIMITED"),
            DomainError::Internal(_) => (StatusCode::INTERNAL_SERVER_ERROR, "INTERNAL_ERROR"),
        }
    }
}

impl IntoResponse for ApiError {
    fn into_response(self) -> Response {
        let (status, code) = self.status_and_code();
        let message = match &self.0 {
            DomainError::ReadOnly => "Ce dossier racine est en lecture seule.".to_string(),
            DomainError::Forbidden => {
                "Vous n'avez pas l'autorisation pour cette action.".to_string()
            }
            DomainError::AccountDisabled => "Ce compte utilisateur a été désactivé.".to_string(),
            DomainError::UserAlreadyExists => {
                "Un utilisateur portant ce nom existe déjà.".to_string()
            }
            DomainError::SetupAlreadyCompleted => {
                "La configuration initiale de l'administrateur a déjà été effectuée.".to_string()
            }
            DomainError::InvalidInvite => "Lien d'invitation invalide.".to_string(),
            DomainError::InviteExpired => "Ce lien d'invitation a expiré.".to_string(),
            DomainError::InviteAlreadyUsed => {
                "Ce lien d'invitation a déjà été utilisé.".to_string()
            }
            DomainError::LastAdminProtected => {
                "Impossible de modifier ou supprimer le dernier administrateur actif.".to_string()
            }
            DomainError::InvalidTwoFactorCode => {
                "Code de vérification à deux facteurs invalide.".to_string()
            }
            DomainError::TwoFactorRequired => {
                "L'authentification à deux facteurs est requise.".to_string()
            }
            DomainError::TwoFactorChallengeExpired => {
                "La session de vérification 2FA a expiré. Veuillez vous reconnecter.".to_string()
            }
            DomainError::SecurityKeyNotFound => "Clé de sécurité introuvable.".to_string(),
            DomainError::AlreadyExists(_) => {
                "Un élément portant ce nom existe déjà à cet emplacement.".to_string()
            }
            DomainError::Conflict(_) => {
                "Ce fichier a été modifié depuis son ouverture. Rechargez-le avant d'enregistrer."
                    .to_string()
            }
            DomainError::InvalidOperation(detail) => format!("Opération invalide : {detail}"),
            DomainError::Internal(detail) => {
                tracing::error!(error = %detail, "Internal backend error");
                "Une erreur interne est survenue.".to_string()
            }
            other => other.to_string(),
        };
        (status, Json(ApiErrorBody { code, message })).into_response()
    }
}
