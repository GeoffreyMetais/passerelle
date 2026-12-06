package fr.passerelle.client.feature.settings.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.RootFolder

data class SettingsUiState(
    val rootFolders: List<RootFolder> = emptyList(),
    val isLoadingRoots: Boolean = false,
    val isSubmittingRoot: Boolean = false,
    val updatingRootIds: Set<String> = emptySet(),
    val deletingRootIds: Set<String> = emptySet(),
    val newRootName: String = "",
    val newRootPath: String = "",
    val newRootReadOnly: Boolean = false,
    val rootsError: UiError? = null,
    val pendingDeleteRoot: RootFolder? = null,
    val isLogoutConfirmOpen: Boolean = false,
    val isLoggingOut: Boolean = false,
)

sealed interface SettingsUiEvent {
    data object RootAdded : SettingsUiEvent
    data object RootUpdated : SettingsUiEvent
    data object RootDeleted : SettingsUiEvent
    data class Error(val error: UiError) : SettingsUiEvent
}

internal fun AppError.toSettingsUiError(): UiError = when (this) {
    AppError.Unauthorized, AppError.TokenExpired -> UiError(ErrorMessageKey.UNAUTHORIZED)
    AppError.ForbiddenPath -> UiError(ErrorMessageKey.FORBIDDEN_PATH)
    is AppError.ReadOnly -> UiError(ErrorMessageKey.READ_ONLY)
    AppError.NotFound -> UiError(ErrorMessageKey.NOT_FOUND)
    is AppError.InvalidOperation -> UiError(ErrorMessageKey.INVALID_OPERATION)
    AppError.RootAlreadyExists -> UiError(ErrorMessageKey.ROOT_ALREADY_EXISTS)
    AppError.RateLimited -> UiError(ErrorMessageKey.RATE_LIMITED)
    AppError.NetworkError -> UiError(ErrorMessageKey.NETWORK_ERROR)
    AppError.TimeoutError -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    is AppError.ServerError -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode)
    is AppError.ValidationError -> if (field == "path") {
        UiError(ErrorMessageKey.REQUIRED_FIELDS)
    } else {
        UiError(ErrorMessageKey.GENERIC)
    }
    else -> UiError(ErrorMessageKey.GENERIC)
}
