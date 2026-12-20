package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleIconBadge
import fr.passerelle.client.core.designsystem.format.formatFileSize
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.settings_section_api_tokens_title
import fr.passerelle.client.core.designsystem.resources.settings_section_appearance_title
import fr.passerelle.client.core.designsystem.resources.settings_section_audit_title
import fr.passerelle.client.core.designsystem.resources.settings_section_connection_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_section_connection_title
import fr.passerelle.client.core.designsystem.resources.settings_section_folders_title
import fr.passerelle.client.core.designsystem.resources.settings_section_storage_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_section_storage_title
import fr.passerelle.client.core.designsystem.resources.settings_section_users_title
import fr.passerelle.client.core.designsystem.resources.settings_section_webhooks_title
import fr.passerelle.client.core.designsystem.resources.settings_storage_summary_db
import fr.passerelle.client.core.designsystem.resources.settings_storage_summary_orphans
import fr.passerelle.client.core.designsystem.resources.settings_summary_2fa_disabled
import fr.passerelle.client.core.designsystem.resources.settings_summary_2fa_enabled
import fr.passerelle.client.core.designsystem.resources.settings_summary_api_tokens_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_api_tokens_none
import fr.passerelle.client.core.designsystem.resources.settings_summary_api_tokens_one
import fr.passerelle.client.core.designsystem.resources.settings_summary_audit_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_audit_none
import fr.passerelle.client.core.designsystem.resources.settings_summary_audit_one
import fr.passerelle.client.core.designsystem.resources.settings_summary_folder_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_folder_none
import fr.passerelle.client.core.designsystem.resources.settings_summary_folder_one
import fr.passerelle.client.core.designsystem.resources.settings_summary_invite_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_invite_one
import fr.passerelle.client.core.designsystem.resources.settings_summary_session_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_session_one
import fr.passerelle.client.core.designsystem.resources.settings_summary_user_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_user_one
import fr.passerelle.client.core.designsystem.resources.settings_summary_webhook_many
import fr.passerelle.client.core.designsystem.resources.settings_summary_webhook_none
import fr.passerelle.client.core.designsystem.resources.settings_summary_webhook_one
import fr.passerelle.client.core.designsystem.resources.settings_theme_dark
import fr.passerelle.client.core.designsystem.resources.settings_theme_light
import fr.passerelle.client.core.designsystem.resources.settings_theme_system
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.platform.ThemeMode
import fr.passerelle.client.feature.settings.presentation.SettingsSection
import fr.passerelle.client.feature.settings.presentation.SettingsUiState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsSectionList(
    uiState: SettingsUiState,
    showSelectionHighlight: Boolean,
    showTrailingChevron: Boolean,
    onSelectSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        uiState.availableSections.forEach { section ->
            val isSelected = showSelectionHighlight && uiState.selectedSection == section
            SettingsSectionListItem(
                title = settingsSectionTitle(section),
                summary = settingsSectionSummary(section, uiState),
                icon = settingsSectionIcon(section),
                isSelected = isSelected,
                showTrailingChevron = showTrailingChevron,
                onClick = { onSelectSection(section) },
            )
        }
    }
}

@Composable
internal fun settingsSectionTitle(section: SettingsSection): String = when (section) {
    SettingsSection.CONNECTION -> stringResource(Res.string.settings_section_connection_title)
    SettingsSection.APPEARANCE -> stringResource(Res.string.settings_section_appearance_title)
    SettingsSection.API_TOKENS -> stringResource(Res.string.settings_section_api_tokens_title)
    SettingsSection.FOLDERS -> stringResource(Res.string.settings_section_folders_title)
    SettingsSection.USERS -> stringResource(Res.string.settings_section_users_title)
    SettingsSection.AUDIT -> stringResource(Res.string.settings_section_audit_title)
    SettingsSection.WEBHOOKS -> stringResource(Res.string.settings_section_webhooks_title)
    SettingsSection.STORAGE -> stringResource(Res.string.settings_section_storage_title)
}

internal fun settingsSectionIcon(section: SettingsSection): ImageVector = when (section) {
    SettingsSection.CONNECTION -> Icons.Default.Lock
    SettingsSection.APPEARANCE -> Icons.Default.Palette
    SettingsSection.API_TOKENS -> Icons.Default.LockOpen
    SettingsSection.FOLDERS -> Icons.Default.Folder
    SettingsSection.USERS -> Icons.Default.Group
    SettingsSection.AUDIT -> Icons.Default.Event
    SettingsSection.WEBHOOKS -> Icons.Default.Notifications
    SettingsSection.STORAGE -> Icons.Default.Archive
}

internal fun formatSettingsSummary(vararg parts: String?): String = parts
    .asSequence()
    .filterNotNull()
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .joinToString(" · ")

@Composable
internal fun settingsSectionSummary(
    section: SettingsSection,
    uiState: SettingsUiState,
): String = when (section) {
    SettingsSection.CONNECTION -> {
        val usernamePart = uiState.currentUser?.username?.takeIf { it.isNotBlank() }
        val twoFactorPart = uiState.twoFactorStatus?.let { status ->
            stringResource(
                if (status.twoFactorEnabled) {
                    Res.string.settings_summary_2fa_enabled
                } else {
                    Res.string.settings_summary_2fa_disabled
                },
            )
        }
        val sessionPart = when (val sessionCount = uiState.sessions.size) {
            0 -> null
            1 -> stringResource(Res.string.settings_summary_session_one)
            else -> stringResource(Res.string.settings_summary_session_many, sessionCount)
        }
        val fallback = stringResource(Res.string.settings_section_connection_subtitle)
        formatSettingsSummary(usernamePart, twoFactorPart, sessionPart).ifEmpty { fallback }
    }
    SettingsSection.APPEARANCE -> stringResource(
        when (uiState.themeMode) {
            ThemeMode.SYSTEM -> Res.string.settings_theme_system
            ThemeMode.LIGHT -> Res.string.settings_theme_light
            ThemeMode.DARK -> Res.string.settings_theme_dark
        },
    )
    SettingsSection.API_TOKENS -> {
        when (val count = uiState.apiTokens.size) {
            0 -> stringResource(Res.string.settings_summary_api_tokens_none)
            1 -> stringResource(Res.string.settings_summary_api_tokens_one)
            else -> stringResource(Res.string.settings_summary_api_tokens_many, count)
        }
    }
    SettingsSection.FOLDERS -> {
        when (val count = uiState.rootFolders.size) {
            0 -> stringResource(Res.string.settings_summary_folder_none)
            1 -> stringResource(Res.string.settings_summary_folder_one)
            else -> stringResource(Res.string.settings_summary_folder_many, count)
        }
    }
    SettingsSection.USERS -> {
        val usersPart = when (val userCount = uiState.users.size) {
            1 -> stringResource(Res.string.settings_summary_user_one)
            else -> stringResource(Res.string.settings_summary_user_many, userCount)
        }
        val invitesPart = when (val inviteCount = uiState.invites.size) {
            0 -> null
            1 -> stringResource(Res.string.settings_summary_invite_one)
            else -> stringResource(Res.string.settings_summary_invite_many, inviteCount)
        }
        formatSettingsSummary(usersPart, invitesPart)
    }
    SettingsSection.AUDIT -> {
        when (val count = uiState.auditEvents.size) {
            0 -> stringResource(Res.string.settings_summary_audit_none)
            1 -> stringResource(Res.string.settings_summary_audit_one)
            else -> stringResource(Res.string.settings_summary_audit_many, count)
        }
    }
    SettingsSection.WEBHOOKS -> {
        when (val count = uiState.webhooks.size) {
            0 -> stringResource(Res.string.settings_summary_webhook_none)
            1 -> stringResource(Res.string.settings_summary_webhook_one)
            else -> stringResource(Res.string.settings_summary_webhook_many, count)
        }
    }
    SettingsSection.STORAGE -> {
        val stats = uiState.storageStats
        if (stats == null) {
            stringResource(Res.string.settings_section_storage_subtitle)
        } else {
            val dbPart = stringResource(Res.string.settings_storage_summary_db, formatFileSize(stats.dbBytes))
            val orphansPart = if (stats.orphanUploadsCount > 0L) {
                stringResource(Res.string.settings_storage_summary_orphans, stats.orphanUploadsCount)
            } else {
                null
            }
            formatSettingsSummary(dbPart, orphansPart)
        }
    }
}

@Composable
private fun SettingsSectionListItem(
    title: String,
    summary: String,
    icon: ImageVector,
    isSelected: Boolean,
    showTrailingChevron: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val titleColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val summaryColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (isSelected) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
    val badgeContainer = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val badgeContent = if (isSelected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .semantics { selected = isSelected }
            .clickable(role = Role.Tab, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            PasserelleIconBadge(
                icon = icon,
                containerColor = badgeContainer,
                contentColor = badgeContent,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = summaryColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showTrailingChevron) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
