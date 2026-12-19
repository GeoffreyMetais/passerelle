use crate::domain::entities::{ApiToken, ApiTokenScope};
use crate::domain::errors::DomainError;
use crate::domain::ports::{ApiTokenRepository, TokenService};
use chrono::{DateTime, Duration, Utc};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::sync::Arc;
use uuid::Uuid;

const MAX_TOKEN_NAME_LEN: usize = 100;
const TOKEN_PREFIX_LEN: usize = 12;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateApiTokenCommand {
    pub name: String,
    pub scopes: Vec<ApiTokenScope>,
    pub expires_in_seconds: Option<i64>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct ApiTokenDto {
    pub id: Uuid,
    pub name: String,
    pub token_prefix: String,
    pub scopes: Vec<ApiTokenScope>,
    pub expires_at: Option<DateTime<Utc>>,
    pub last_used_at: Option<DateTime<Utc>>,
    pub created_at: DateTime<Utc>,
}

impl From<ApiToken> for ApiTokenDto {
    fn from(t: ApiToken) -> Self {
        Self {
            id: t.id,
            name: t.name,
            token_prefix: t.token_prefix,
            scopes: t.scopes,
            expires_at: t.expires_at,
            last_used_at: t.last_used_at,
            created_at: t.created_at,
        }
    }
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct CreatedApiTokenDto {
    pub token: ApiTokenDto,
    pub secret: String,
}

#[derive(Clone)]
pub struct ApiTokenUseCases {
    api_token_repo: Arc<dyn ApiTokenRepository>,
    token_service: Arc<dyn TokenService>,
}

impl ApiTokenUseCases {
    pub fn new(
        api_token_repo: Arc<dyn ApiTokenRepository>,
        token_service: Arc<dyn TokenService>,
    ) -> Self {
        Self {
            api_token_repo,
            token_service,
        }
    }

    pub async fn create_token(
        &self,
        user_id: Uuid,
        cmd: CreateApiTokenCommand,
    ) -> Result<CreatedApiTokenDto, DomainError> {
        let name = cmd.name.trim();
        if name.is_empty() || name.chars().count() > MAX_TOKEN_NAME_LEN {
            return Err(DomainError::ValidationError(format!(
                "Token name must be between 1 and {MAX_TOKEN_NAME_LEN} characters."
            )));
        }

        let mut seen = HashSet::new();
        let mut scopes = Vec::with_capacity(cmd.scopes.len());
        for scope in cmd.scopes {
            if seen.insert(scope) {
                scopes.push(scope);
            }
        }
        if scopes.is_empty() {
            return Err(DomainError::ValidationError(
                "At least one scope is required.".to_string(),
            ));
        }

        let now = Utc::now();
        let expires_at = match cmd.expires_in_seconds {
            Some(secs) if secs <= 0 => {
                return Err(DomainError::ValidationError(
                    "expiresInSeconds must be strictly positive.".to_string(),
                ));
            }
            Some(secs) => Some(now + Duration::seconds(secs)),
            None => None,
        };

        let secret = self.token_service.generate_api_token();
        let token_prefix: String = secret.chars().take(TOKEN_PREFIX_LEN).collect();
        let token_hash = self.token_service.hash_refresh_token(&secret);

        let token = ApiToken {
            id: Uuid::now_v7(),
            user_id,
            name: name.to_string(),
            token_prefix,
            token_hash,
            scopes,
            expires_at,
            last_used_at: None,
            created_at: now,
        };
        self.api_token_repo.create(&token).await?;

        Ok(CreatedApiTokenDto {
            token: token.into(),
            secret,
        })
    }

    pub async fn list_tokens(&self, user_id: Uuid) -> Result<Vec<ApiTokenDto>, DomainError> {
        let tokens = self.api_token_repo.list_by_user(user_id).await?;
        Ok(tokens.into_iter().map(ApiTokenDto::from).collect())
    }

    pub async fn delete_token(&self, user_id: Uuid, token_id: Uuid) -> Result<(), DomainError> {
        let token = self
            .api_token_repo
            .find_by_id(token_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        if token.user_id != user_id {
            return Err(DomainError::Forbidden);
        }
        self.api_token_repo.delete_by_id(token_id).await
    }
}
