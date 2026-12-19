package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.format.formatFileSize
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_action
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_expired_shares
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_orphans
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_thumbnails
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_title
import fr.passerelle.client.core.designsystem.resources.settings_storage_db_label
import fr.passerelle.client.core.designsystem.resources.settings_storage_expired_shares_label
import fr.passerelle.client.core.designsystem.resources.settings_storage_orphans_label
import fr.passerelle.client.core.designsystem.resources.settings_storage_orphans_value
import fr.passerelle.client.core.designsystem.resources.settings_storage_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_storage_thumbnails_label
import fr.passerelle.client.core.designsystem.resources.settings_storage_title
import fr.passerelle.client.core.designsystem.resources.settings_storage_uploads_label
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.StorageStats
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsStorageCard(
    stats: StorageStats?,
    isLoading: Boolean,
    isCleaning: Boolean,
    purgeExpiredShares: Boolean,
    purgeOrphanUploads: Boolean,
    clearThumbnailCache: Boolean,
    error: UiError?,
    onPurgeExpiredSharesChange: (Boolean) -> Unit,
    onPurgeOrphanUploadsChange: (Boolean) -> Unit,
    onClearThumbnailCacheChange: (Boolean) -> Unit,
    onRequestCleanup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canRunCleanup = !isCleaning &&
        !isLoading &&
        (purgeExpiredShares || purgeOrphanUploads || clearThumbnailCache)

    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = stringResource(Res.string.settings_storage_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.settings_storage_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (error != null) {
                Text(
                    text = error.resolveMessage(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (stats != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StorageStatTile(
                        label = stringResource(Res.string.settings_storage_db_label),
                        value = formatFileSize(stats.dbBytes),
                    )
                    StorageStatTile(
                        label = stringResource(Res.string.settings_storage_uploads_label),
                        value = formatFileSize(stats.uploadsBytes),
                    )
                    StorageStatTile(
                        label = stringResource(Res.string.settings_storage_thumbnails_label),
                        value = formatFileSize(stats.thumbnailsBytes),
                    )
                    StorageStatTile(
                        label = stringResource(Res.string.settings_storage_expired_shares_label),
                        value = stats.expiredOrRevokedSharesCount.toString(),
                    )
                    StorageStatTile(
                        label = stringResource(Res.string.settings_storage_orphans_label),
                        value = stringResource(
                            Res.string.settings_storage_orphans_value,
                            stats.orphanUploadsCount,
                            formatFileSize(stats.orphanUploadsBytes),
                        ),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = stringResource(Res.string.settings_storage_cleanup_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                CleanupOptionRow(
                    label = stringResource(Res.string.settings_storage_cleanup_expired_shares),
                    checked = purgeExpiredShares,
                    enabled = !isCleaning,
                    onCheckedChange = onPurgeExpiredSharesChange,
                )
                CleanupOptionRow(
                    label = stringResource(Res.string.settings_storage_cleanup_orphans),
                    checked = purgeOrphanUploads,
                    enabled = !isCleaning,
                    onCheckedChange = onPurgeOrphanUploadsChange,
                )
                CleanupOptionRow(
                    label = stringResource(Res.string.settings_storage_cleanup_thumbnails),
                    checked = clearThumbnailCache,
                    enabled = !isCleaning,
                    onCheckedChange = onClearThumbnailCacheChange,
                )
            }

            Button(
                onClick = onRequestCleanup,
                enabled = canRunCleanup,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                if (isCleaning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(Res.string.settings_storage_cleanup_action))
                }
            }
        }
    }
}

@Composable
private fun StorageStatTile(
    label: String,
    value: String,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun CleanupOptionRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
