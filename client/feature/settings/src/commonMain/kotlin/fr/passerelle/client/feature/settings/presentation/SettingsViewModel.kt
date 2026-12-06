package fr.passerelle.client.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.usecase.AddRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.DeleteRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.LogoutUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.UpdateRootFolderUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val observeRootFoldersUseCase: ObserveRootFoldersUseCase,
    private val getRootFoldersUseCase: GetRootFoldersUseCase,
    private val addRootFolderUseCase: AddRootFolderUseCase,
    private val updateRootFolderUseCase: UpdateRootFolderUseCase,
    private val deleteRootFolderUseCase: DeleteRootFolderUseCase,
    private val logoutUseCase: LogoutUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SettingsUiEvent>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<SettingsUiEvent> = _events.asSharedFlow()

    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            observeRootFoldersUseCase().collect { roots ->
                _uiState.update { it.copy(rootFolders = roots) }
            }
        }
        refreshRoots()
    }

    fun refreshRoots() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingRoots = true, rootsError = null) }
            getRootFoldersUseCase()
                .onSuccess {
                    _uiState.update { it.copy(isLoadingRoots = false, rootsError = null) }
                }
                .onError { err ->
                    _uiState.update { it.copy(isLoadingRoots = false, rootsError = err.toSettingsUiError()) }
                }
        }
    }

    fun onNewRootNameChange(name: String) {
        _uiState.update { it.copy(newRootName = name, rootsError = null) }
    }

    fun onNewRootPathChange(path: String) {
        _uiState.update { it.copy(newRootPath = path, rootsError = null) }
    }

    fun onNewRootReadOnlyChange(readOnly: Boolean) {
        _uiState.update { it.copy(newRootReadOnly = readOnly, rootsError = null) }
    }

    fun addRoot() {
        val state = _uiState.value
        if (state.isSubmittingRoot) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingRoot = true, rootsError = null) }
            addRootFolderUseCase(
                name = state.newRootName.trim().takeIf { it.isNotEmpty() },
                path = state.newRootPath,
                isReadOnly = state.newRootReadOnly,
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isSubmittingRoot = false,
                        newRootName = "",
                        newRootPath = "",
                        newRootReadOnly = false,
                        rootsError = null,
                    )
                }
                _events.emit(SettingsUiEvent.RootAdded)
            }.onError { err ->
                _uiState.update {
                    it.copy(isSubmittingRoot = false, rootsError = err.toSettingsUiError())
                }
            }
        }
    }

    fun toggleRootReadOnly(root: RootFolder) {
        if (root.isStatic || root.isOsReadOnly) return
        val id = root.id ?: return
        if (id in _uiState.value.updatingRootIds || id in _uiState.value.deletingRootIds) return

        viewModelScope.launch {
            _uiState.update { it.copy(updatingRootIds = it.updatingRootIds + id) }
            updateRootFolderUseCase(id = id, isReadOnly = !root.isReadOnly)
                .onSuccess {
                    _uiState.update { it.copy(updatingRootIds = it.updatingRootIds - id) }
                    _events.emit(SettingsUiEvent.RootUpdated)
                }
                .onError { err ->
                    _uiState.update { it.copy(updatingRootIds = it.updatingRootIds - id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun requestDeleteRoot(root: RootFolder) {
        if (root.isStatic || root.id == null) return
        _uiState.update { it.copy(pendingDeleteRoot = root) }
    }

    fun dismissDeleteRoot() {
        _uiState.update { it.copy(pendingDeleteRoot = null) }
    }

    fun confirmDeleteRoot() {
        val target = _uiState.value.pendingDeleteRoot ?: return
        val id = target.id ?: return
        if (id in _uiState.value.deletingRootIds) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingDeleteRoot = null,
                    deletingRootIds = it.deletingRootIds + id,
                )
            }
            deleteRootFolderUseCase(id)
                .onSuccess {
                    _uiState.update { it.copy(deletingRootIds = it.deletingRootIds - id) }
                    _events.emit(SettingsUiEvent.RootDeleted)
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingRootIds = it.deletingRootIds - id) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }

    fun requestLogout() {
        _uiState.update { it.copy(isLogoutConfirmOpen = true) }
    }

    fun dismissLogout() {
        if (_uiState.value.isLoggingOut) return
        _uiState.update { it.copy(isLogoutConfirmOpen = false) }
    }

    fun confirmLogout() {
        if (_uiState.value.isLoggingOut) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoggingOut = true) }
            logoutUseCase()
                .onSuccess {
                    _uiState.update { it.copy(isLoggingOut = false, isLogoutConfirmOpen = false) }
                }
                .onError { err ->
                    _uiState.update { it.copy(isLoggingOut = false, isLogoutConfirmOpen = false) }
                    _events.emit(SettingsUiEvent.Error(err.toSettingsUiError()))
                }
        }
    }
}
