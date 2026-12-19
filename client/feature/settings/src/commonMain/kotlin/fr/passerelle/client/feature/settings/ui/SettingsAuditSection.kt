package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.settings_audit_actor_system
import fr.passerelle.client.core.designsystem.resources.settings_audit_empty
import fr.passerelle.client.core.designsystem.resources.settings_audit_filter_all
import fr.passerelle.client.core.designsystem.resources.settings_audit_ip_label
import fr.passerelle.client.core.designsystem.resources.settings_audit_load_more
import fr.passerelle.client.core.designsystem.resources.settings_audit_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_audit_target_label
import fr.passerelle.client.core.designsystem.resources.settings_audit_title
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.AuditEvent
import fr.passerelle.client.core.domain.model.KNOWN_AUDIT_EVENT_TYPES
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsAuditCard(
    events: List<AuditEvent>,
    selectedEventType: String?,
    nextCursor: String?,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    error: UiError?,
    onSelectEventType: (String?) -> Unit,
    onLoadMore: () -> Unit,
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
                    text = stringResource(Res.string.settings_audit_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.settings_audit_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = selectedEventType == null,
                    onClick = { onSelectEventType(null) },
                    label = { Text(stringResource(Res.string.settings_audit_filter_all)) },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                )
                KNOWN_AUDIT_EVENT_TYPES.forEach { eventType ->
                    FilterChip(
                        selected = selectedEventType == eventType,
                        onClick = { onSelectEventType(eventType) },
                        label = {
                            Text(
                                text = eventType,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    )
                }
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

            if (events.isEmpty() && !isLoading) {
                Text(
                    text = stringResource(Res.string.settings_audit_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    events.forEach { event ->
                        AuditEventRow(event = event)
                    }
                }
            }

            if (nextCursor != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                OutlinedButton(
                    onClick = onLoadMore,
                    enabled = !isLoadingMore && !isLoading,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isLoadingMore) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(Res.string.settings_audit_load_more))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuditEventRow(event: AuditEvent) {
    val tone = when {
        event.eventType.endsWith("_failed") || event.eventType.endsWith(".deleted") -> PasserelleStatusTone.DANGER
        event.eventType.startsWith("auth.") -> PasserelleStatusTone.NEUTRAL
        else -> PasserelleStatusTone.ACTIVE
    }
    val actorLabel = event.actorUsername?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.settings_audit_actor_system)
    val targetLabel = listOfNotNull(event.targetType, event.targetId)
        .filter { it.isNotBlank() }
        .joinToString(":")
        .takeIf { it.isNotEmpty() }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PasserelleStatusPill(
                    label = event.eventType,
                    tone = tone,
                )
                Text(
                    text = formatAuditTimestamp(event.createdAt.toString()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = event.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = actorLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (targetLabel != null) {
                    Text(
                        text = stringResource(Res.string.settings_audit_target_label, targetLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!event.ipRedacted.isNullOrBlank()) {
                    Text(
                        text = stringResource(Res.string.settings_audit_ip_label, event.ipRedacted!!),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatAuditTimestamp(iso: String): String =
    iso.replace('T', ' ').substringBefore('.').removeSuffix("Z")
