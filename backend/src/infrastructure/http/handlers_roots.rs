use crate::domain::entities::RootFolder;
use crate::infrastructure::http::error::ApiError;
use crate::infrastructure::http::state::{AdminAuth, AppState};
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
}

pub async fn list_roots(
    _auth: AdminAuth,
    State(state): State<AppState>,
) -> Result<Json<RootsResponse>, ApiError> {
    let roots = state.roots.list_roots();
    Ok(Json(RootsResponse { roots }))
}

pub async fn add_root(
    _auth: AdminAuth,
    State(state): State<AppState>,
    Json(body): Json<CreateRootRequest>,
) -> Result<(StatusCode, Json<RootFolder>), ApiError> {
    let created = state.roots.add_root(body.name, body.path).await?;
    Ok((StatusCode::CREATED, Json(created)))
}

pub async fn delete_root(
    _auth: AdminAuth,
    State(state): State<AppState>,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ApiError> {
    state.roots.delete_root(id).await?;
    Ok(StatusCode::NO_CONTENT)
}
