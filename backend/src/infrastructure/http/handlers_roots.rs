use crate::domain::entities::{ApiTokenScope, RootFolder};
use crate::domain::errors::DomainError;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AdminOnly, AppState, AuthUser};
use axum::Json;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use serde::{Deserialize, Serialize};
use uuid::Uuid;

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RootsResponse {
    pub roots: Vec<RootFolder>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateRootRequest {
    pub name: Option<String>,
    pub path: String,
    #[serde(default)]
    pub is_read_only: bool,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateRootRequest {
    pub is_read_only: bool,
}

pub async fn list_roots(
    AuthUser(actor): AuthUser,
    State(state): State<AppState>,
) -> Result<Json<RootsResponse>, ApiError> {
    if !actor.role.is_admin() {
        return Err(ApiError(DomainError::Forbidden));
    }
    actor.require_scope(ApiTokenScope::FilesRead)?;
    let roots = state.roots.list_roots();
    Ok(Json(RootsResponse { roots }))
}

pub async fn add_root(
    _auth: AdminOnly,
    State(state): State<AppState>,
    Json(body): Json<CreateRootRequest>,
) -> Result<(StatusCode, Json<RootFolder>), ApiError> {
    let created = state
        .roots
        .add_root(body.name, body.path, body.is_read_only)
        .await?;
    Ok((StatusCode::CREATED, Json(created)))
}

pub async fn patch_root(
    _auth: AdminOnly,
    State(state): State<AppState>,
    Path(id): Path<Uuid>,
    Json(body): Json<UpdateRootRequest>,
) -> Result<Json<RootFolder>, ApiError> {
    let updated = state
        .roots
        .update_root_read_only(id, body.is_read_only)
        .await?;
    Ok(Json(updated))
}

pub async fn delete_root(
    _auth: AdminOnly,
    State(state): State<AppState>,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.roots.delete_root(id).await?;
    Ok(StatusCode::NO_CONTENT)
}
