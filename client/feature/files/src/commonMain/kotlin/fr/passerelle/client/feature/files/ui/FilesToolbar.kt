package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.CollapsibleHeaderState
import fr.passerelle.client.core.designsystem.component.PasserelleCollapsibleSection
import fr.passerelle.client.core.designsystem.component.PasserelleFilterPill
import fr.passerelle.client.core.designsystem.component.PasserelleSearchBar
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleToolbarButton
import fr.passerelle.client.core.designsystem.component.TooltipIconButton
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_cancel_selection
import fr.passerelle.client.core.designsystem.resources.action_copy
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_move
import fr.passerelle.client.core.designsystem.resources.action_new_folder
import fr.passerelle.client.core.designsystem.resources.action_refresh
import fr.passerelle.client.core.designsystem.resources.action_upload_files
import fr.passerelle.client.core.designsystem.resources.action_select
import fr.passerelle.client.core.designsystem.resources.action_select_all
import fr.passerelle.client.core.designsystem.resources.action_share_selection
import fr.passerelle.client.core.designsystem.resources.files_clear_search
import fr.passerelle.client.core.designsystem.resources.files_item_count
import fr.passerelle.client.core.designsystem.resources.files_item_count_single
import fr.passerelle.client.core.designsystem.resources.files_search_category_all
import fr.passerelle.client.core.designsystem.resources.files_search_category_archive
import fr.passerelle.client.core.designsystem.resources.files_search_category_audio
import fr.passerelle.client.core.designsystem.resources.files_search_category_document
import fr.passerelle.client.core.designsystem.resources.files_search_category_folder
import fr.passerelle.client.core.designsystem.resources.files_search_category_image
import fr.passerelle.client.core.designsystem.resources.files_search_category_video
import fr.passerelle.client.core.designsystem.resources.files_search_placeholder_short
import fr.passerelle.client.core.designsystem.resources.files_search_results_count
import fr.passerelle.client.core.designsystem.resources.files_search_results_single
import fr.passerelle.client.core.designsystem.resources.files_search_results_truncated
import fr.passerelle.client.core.designsystem.resources.files_search_scope_all
import fr.passerelle.client.core.designsystem.resources.files_search_scope_current
import fr.passerelle.client.core.designsystem.resources.files_search_shortcut
import fr.passerelle.client.core.designsystem.resources.files_show_hidden
import fr.passerelle.client.core.designsystem.resources.files_sort_date
import fr.passerelle.client.core.designsystem.resources.files_sort_name
import fr.passerelle.client.core.designsystem.resources.files_sort_size
import fr.passerelle.client.core.designsystem.resources.files_view_grid
import fr.passerelle.client.core.designsystem.resources.files_view_list
import fr.passerelle.client.core.designsystem.resources.selection_count
import fr.passerelle.client.core.designsystem.resources.settings_root_readonly_label
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.FileCategory
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.feature.files.presentation.FilesUiState
import fr.passerelle.client.feature.files.presentation.FilesViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FilesHeaderToolbar(
    uiState: FilesUiState,
    isExpanded: Boolean,
    collapsibleState: CollapsibleHeaderState,
    searchFocusRequester: FocusRequester,
    onBreadcrumbClick: (Breadcrumb) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSearchCategorySelected: (FileCategory?) -> Unit = {},
    onToggleSearchScope: () -> Unit = {},
    onSortSelected: (SortOption) -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleShowHidden: () -> Unit,
    onRefresh: () -> Unit,
    onCreateFolder: () -> Unit = {},
    onUploadFiles: () -> Unit = {},
    onEnterSelectionMode: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onCopySelected: () -> Unit = {},
    onMoveSelected: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onShareSelected: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        if (uiState.isSelectionMode) {
            ContextualSelectionBar(
                selectedCount = uiState.selectedPaths.size,
                canCopy = uiState.canCopySelected,
                canMove = uiState.canMoveSelected,
                canDelete = uiState.canDeleteSelected,
                onSelectAll = onSelectAll,
                onShare = onShareSelected,
                onCopy = onCopySelected,
                onMove = onMoveSelected,
                onDelete = onDeleteSelected,
                onCancel = onClearSelection,
            )
        } else {
            PasserelleCollapsibleSection(state = collapsibleState) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = Spacing.md,
                            end = Spacing.md,
                            top = Spacing.sm + Spacing.xs,
                            bottom = Spacing.xs,
                        ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        PasserelleSearchBar(
                            query = uiState.searchQuery,
                            onQueryChange = onSearchQueryChanged,
                            placeholder = stringResource(Res.string.files_search_placeholder_short),
                            clearContentDescription = stringResource(Res.string.files_clear_search),
                            shortcutHint = if (isExpanded) stringResource(Res.string.files_search_shortcut) else null,
                            onClear = onClearSearch,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocusRequester),
                        )

                        if (uiState.isCurrentDirectoryWritable && !uiState.isSearchActive) {
                            PasserelleToolbarButton(
                                tooltipText = stringResource(Res.string.action_new_folder),
                                icon = Icons.Default.CreateNewFolder,
                                onClick = onCreateFolder,
                            )
                            PasserelleToolbarButton(
                                tooltipText = stringResource(Res.string.action_upload_files),
                                icon = Icons.Default.Upload,
                                onClick = onUploadFiles,
                            )
                        }

                        PasserelleToolbarButton(
                            tooltipText = stringResource(Res.string.action_select),
                            icon = Icons.Default.SelectAll,
                            enabled = uiState.entries.isNotEmpty(),
                            onClick = onEnterSelectionMode,
                        )

                        PasserelleToolbarButton(
                            tooltipText = if (uiState.viewMode == FilesViewMode.LIST) {
                                stringResource(Res.string.files_view_grid)
                            } else {
                                stringResource(Res.string.files_view_list)
                            },
                            icon = if (uiState.viewMode == FilesViewMode.LIST) {
                                Icons.Default.GridView
                            } else {
                                Icons.AutoMirrored.Filled.ViewList
                            },
                            onClick = onToggleViewMode,
                        )

                        PasserelleToolbarButton(
                            tooltipText = stringResource(Res.string.action_refresh),
                            icon = Icons.Default.Refresh,
                            onClick = onRefresh,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SortChip(
                            label = stringResource(Res.string.files_sort_name),
                            selected = uiState.sortOption == SortOption.NAME,
                            direction = uiState.sortDirection,
                            onClick = { onSortSelected(SortOption.NAME) },
                        )
                        SortChip(
                            label = stringResource(Res.string.files_sort_size),
                            selected = uiState.sortOption == SortOption.SIZE,
                            direction = uiState.sortDirection,
                            onClick = { onSortSelected(SortOption.SIZE) },
                        )
                        SortChip(
                            label = stringResource(Res.string.files_sort_date),
                            selected = uiState.sortOption == SortOption.MODIFIED_AT,
                            direction = uiState.sortDirection,
                            onClick = { onSortSelected(SortOption.MODIFIED_AT) },
                        )
                        PasserelleFilterPill(
                            label = stringResource(Res.string.files_show_hidden),
                            selected = uiState.showHidden,
                            onClick = onToggleShowHidden,
                            leadingIcon = if (uiState.showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        )
                    }

                    if (uiState.isSearchActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (uiState.currentPath.isNotEmpty()) {
                                PasserelleFilterPill(
                                    label = if (uiState.searchAllRoots) {
                                        stringResource(Res.string.files_search_scope_all)
                                    } else {
                                        stringResource(Res.string.files_search_scope_current)
                                    },
                                    selected = uiState.searchAllRoots,
                                    onClick = onToggleSearchScope,
                                    leadingIcon = Icons.Default.Folder,
                                )
                            }

                            PasserelleFilterPill(
                                label = stringResource(Res.string.files_search_category_all),
                                selected = uiState.searchCategory == null,
                                onClick = { onSearchCategorySelected(null) },
                            )
                            val categories = listOf(
                                FileCategory.FOLDER to stringResource(Res.string.files_search_category_folder),
                                FileCategory.IMAGE to stringResource(Res.string.files_search_category_image),
                                FileCategory.VIDEO to stringResource(Res.string.files_search_category_video),
                                FileCategory.AUDIO to stringResource(Res.string.files_search_category_audio),
                                FileCategory.DOCUMENT to stringResource(Res.string.files_search_category_document),
                                FileCategory.ARCHIVE to stringResource(Res.string.files_search_category_archive),
                            )
                            categories.forEach { (category, label) ->
                                PasserelleFilterPill(
                                    label = label,
                                    selected = uiState.searchCategory == category,
                                    onClick = {
                                        onSearchCategorySelected(
                                            if (uiState.searchCategory == category) null else category
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!uiState.isSearchActive) {
            val itemCountLabel = if (uiState.entries.size == 1) {
                stringResource(Res.string.files_item_count_single)
            } else {
                stringResource(Res.string.files_item_count, uiState.entries.size)
            }
            FilesBreadcrumbBar(
                breadcrumbs = uiState.breadcrumbs,
                itemCountLabel = itemCountLabel,
                showReadOnlyBadge = uiState.showReadOnlyDirectoryNotice,
                onBreadcrumbClick = onBreadcrumbClick,
            )
        } else {
            val resultsLabel = when {
                uiState.searchTruncated -> stringResource(
                    Res.string.files_search_results_truncated,
                    uiState.entries.size,
                    uiState.searchTotalCount,
                )
                uiState.searchTotalCount == 1 -> stringResource(Res.string.files_search_results_single)
                else -> stringResource(Res.string.files_search_results_count, uiState.searchTotalCount)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = resultsLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ContextualSelectionBar(
    selectedCount: Int,
    canCopy: Boolean,
    canMove: Boolean,
    canDelete: Boolean,
    onSelectAll: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TooltipIconButton(
                    tooltipText = stringResource(Res.string.action_cancel_selection),
                    icon = Icons.Default.Close,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = onCancel,
                )
                Text(
                    text = stringResource(Res.string.selection_count, selectedCount),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.xs),
                )
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onSelectAll,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Default.SelectAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(stringResource(Res.string.action_select_all))
                }
                TextButton(
                    onClick = onShare,
                    enabled = selectedCount > 0,
                    modifier = Modifier.pointerHoverIcon(
                        if (selectedCount > 0) PointerIcon.Hand else PointerIcon.Default
                    ),
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(stringResource(fr.passerelle.client.core.designsystem.resources.Res.string.action_share_selection))
                }
                TextButton(
                    onClick = onCopy,
                    enabled = canCopy,
                    modifier = Modifier.pointerHoverIcon(
                        if (canCopy) PointerIcon.Hand else PointerIcon.Default
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(stringResource(Res.string.action_copy))
                }
                TextButton(
                    onClick = onMove,
                    enabled = canMove,
                    modifier = Modifier.pointerHoverIcon(
                        if (canMove) PointerIcon.Hand else PointerIcon.Default
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(stringResource(Res.string.action_move))
                }
                TextButton(
                    onClick = onDelete,
                    enabled = canDelete,
                    modifier = Modifier.pointerHoverIcon(
                        if (canDelete) PointerIcon.Hand else PointerIcon.Default
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = if (canDelete) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        text = stringResource(Res.string.action_delete),
                        color = if (canDelete) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.38f)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Follows measured horizontal scroll limits and positions the breadcrumb bar at the end so the
 * current directory and its immediate parents remain visible.
 */
internal suspend fun followBreadcrumbEndScroll(
    maxScrollValues: Flow<Int>,
    scrollTo: suspend (Int) -> Unit,
) {
    maxScrollValues
        .filter { it in 0 until Int.MAX_VALUE }
        .distinctUntilChanged()
        .collectLatest { maxValue ->
            scrollTo(maxValue)
        }
}

@Composable
internal fun FilesBreadcrumbBar(
    breadcrumbs: List<Breadcrumb>,
    itemCountLabel: String,
    showReadOnlyBadge: Boolean = false,
    onBreadcrumbClick: (Breadcrumb) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()

    LaunchedEffect(breadcrumbs) {
        followBreadcrumbEndScroll(
            maxScrollValues = snapshotFlow { scrollState.maxValue },
            scrollTo = { target -> scrollState.scrollTo(target) },
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            breadcrumbs.forEachIndexed { index, crumb ->
                if (index > 0) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                TextButton(
                    onClick = { onBreadcrumbClick(crumb) },
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.xs),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(
                        text = crumb.name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        color = if (index == breadcrumbs.lastIndex) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.padding(start = Spacing.sm),
        ) {
            if (showReadOnlyBadge) {
                PasserelleStatusPill(
                    label = stringResource(Res.string.settings_root_readonly_label),
                    tone = PasserelleStatusTone.NEUTRAL,
                )
            }
            Text(
                text = itemCountLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SortChip(
    label: String,
    selected: Boolean,
    direction: SortDirection,
    onClick: () -> Unit,
) {
    PasserelleFilterPill(
        label = label,
        selected = selected,
        onClick = onClick,
        trailingIcon = if (selected) {
            if (direction == SortDirection.ASC) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward
        } else {
            null
        },
    )
}
