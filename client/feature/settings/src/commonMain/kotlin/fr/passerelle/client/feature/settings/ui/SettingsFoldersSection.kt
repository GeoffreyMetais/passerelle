package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleIconBadge
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.roots_add_button
import fr.passerelle.client.core.designsystem.resources.roots_badge_static
import fr.passerelle.client.core.designsystem.resources.roots_delete_action
import fr.passerelle.client.core.designsystem.resources.roots_empty
import fr.passerelle.client.core.designsystem.resources.roots_field_name_label
import fr.passerelle.client.core.designsystem.resources.roots_field_name_placeholder
import fr.passerelle.client.core.designsystem.resources.roots_field_path_label
import fr.passerelle.client.core.designsystem.resources.roots_field_path_placeholder
import fr.passerelle.client.core.designsystem.resources.settings_root_os_readonly_badge
import fr.passerelle.client.core.designsystem.resources.settings_root_os_readonly_hint
import fr.passerelle.client.core.designsystem.resources.settings_root_readonly_label
import fr.passerelle.client.core.designsystem.resources.settings_root_readonly_toggle
import fr.passerelle.client.core.designsystem.resources.settings_root_readwrite_label
import fr.passerelle.client.core.designsystem.resources.settings_root_static_hint
import fr.passerelle.client.core.designsystem.resources.settings_roots_section_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_roots_section_title
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.RootFolder
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsFoldersCard(
    rootFolders: List<RootFolder>,
    isLoadingRoots: Boolean,
    updatingRootIds: Set<String>,
    deletingRootIds: Set<String>,
    newRootName: String,
    newRootPath: String,
    newRootReadOnly: Boolean,
    isSubmittingRoot: Boolean,
    rootsError: UiError?,
    onNewRootNameChange: (String) -> Unit,
    onNewRootPathChange: (String) -> Unit,
    onNewRootReadOnlyChange: (Boolean) -> Unit,
    onAddRoot: () -> Unit,
    onToggleRootReadOnly: (RootFolder) -> Unit,
    onRequestDeleteRoot: (RootFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = stringResource(Res.string.settings_roots_section_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.settings_roots_section_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isLoadingRoots) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (rootFolders.isEmpty() && !isLoadingRoots) {
                Text(
                    text = stringResource(Res.string.roots_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    rootFolders.forEach { root ->
                        val rootId = root.id
                        SettingsRootRow(
                            root = root,
                            isUpdating = rootId != null && rootId in updatingRootIds,
                            isDeleting = rootId != null && rootId in deletingRootIds,
                            onToggleReadOnly = { onToggleRootReadOnly(root) },
                            onRequestDelete = { onRequestDeleteRoot(root) },
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = newRootPath,
                    onValueChange = onNewRootPathChange,
                    label = { Text(stringResource(Res.string.roots_field_path_label)) },
                    placeholder = { Text(stringResource(Res.string.roots_field_path_placeholder)) },
                    singleLine = true,
                    enabled = !isSubmittingRoot,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newRootName,
                    onValueChange = onNewRootNameChange,
                    label = { Text(stringResource(Res.string.roots_field_name_label)) },
                    placeholder = { Text(stringResource(Res.string.roots_field_name_placeholder)) },
                    singleLine = true,
                    enabled = !isSubmittingRoot,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_root_readonly_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = newRootReadOnly,
                        onCheckedChange = onNewRootReadOnlyChange,
                        enabled = !isSubmittingRoot,
                        modifier = Modifier.pointerHoverIcon(
                            if (!isSubmittingRoot) PointerIcon.Hand else PointerIcon.Default,
                        ),
                    )
                }

                if (rootsError != null) {
                    Text(
                        text = rootsError.resolveMessage(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        onClick = onAddRoot,
                        enabled = !isSubmittingRoot && newRootPath.isNotBlank(),
                        modifier = Modifier.pointerHoverIcon(
                            if (!isSubmittingRoot && newRootPath.isNotBlank()) {
                                PointerIcon.Hand
                            } else {
                                PointerIcon.Default
                            },
                        ),
                    ) {
                        if (isSubmittingRoot) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = Spacing.xs),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = stringResource(Res.string.roots_add_button),
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsRootRow(
    root: RootFolder,
    isUpdating: Boolean,
    isDeleting: Boolean,
    onToggleReadOnly: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm + Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PasserelleIconBadge(
                icon = Icons.Default.Folder,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = root.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = root.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    if (root.isStatic) {
                        PasserelleStatusPill(
                            label = stringResource(Res.string.roots_badge_static),
                            tone = PasserelleStatusTone.NEUTRAL,
                        )
                    }
                    when {
                        root.isOsReadOnly -> {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_root_os_readonly_badge),
                                tone = PasserelleStatusTone.NEUTRAL,
                            )
                        }
                        root.isReadOnly -> {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_root_readonly_label),
                                tone = PasserelleStatusTone.NEUTRAL,
                                leadingDot = true,
                            )
                        }
                        else -> {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_root_readwrite_label),
                                tone = PasserelleStatusTone.ACTIVE,
                                leadingDot = true,
                            )
                        }
                    }
                }
                if (root.isStatic) {
                    Text(
                        text = stringResource(Res.string.settings_root_static_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (root.isOsReadOnly) {
                    Text(
                        text = stringResource(Res.string.settings_root_os_readonly_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!root.isStatic && root.id != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    val switchEnabled = !root.isOsReadOnly && !isUpdating && !isDeleting
                    val readOnlyToggleLabel = stringResource(Res.string.settings_root_readonly_toggle)
                    Switch(
                        checked = root.isReadOnly,
                        onCheckedChange = { onToggleReadOnly() },
                        enabled = switchEnabled,
                        modifier = Modifier
                            .semantics { contentDescription = readOnlyToggleLabel }
                            .pointerHoverIcon(
                                if (switchEnabled) PointerIcon.Hand else PointerIcon.Default,
                            ),
                    )
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(Spacing.sm)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(
                            onClick = onRequestDelete,
                            enabled = !isUpdating,
                            modifier = Modifier.pointerHoverIcon(
                                if (!isUpdating) PointerIcon.Hand else PointerIcon.Default,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(Res.string.roots_delete_action),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
