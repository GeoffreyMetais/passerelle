package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_save
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_add
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_clear_secret
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_dialog_create_title
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_dialog_edit_title
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_empty
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_enabled
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_events
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_name
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_preset
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_secret
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_secret_edit_hint
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_field_url
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_last_error
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_last_status
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_secret_set
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_test
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_title
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.KNOWN_AUDIT_EVENT_TYPES
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookPreset
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsWebhooksCard(
    webhooks: List<Webhook>,
    isLoading: Boolean,
    testingIds: Set<String>,
    togglingIds: Set<String>,
    deletingIds: Set<String>,
    onOpenCreate: () -> Unit,
    onEdit: (Webhook) -> Unit,
    onToggleEnabled: (Webhook) -> Unit,
    onTest: (Webhook) -> Unit,
    onRequestDelete: (Webhook) -> Unit,
    modifier: Modifier = Modifier,
) {
    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = stringResource(Res.string.settings_webhooks_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.settings_webhooks_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FilledTonalButton(
                onClick = onOpenCreate,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(Res.string.settings_webhooks_add),
                    modifier = Modifier.padding(start = Spacing.xs),
                )
            }

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (webhooks.isEmpty() && !isLoading) {
                Text(
                    text = stringResource(Res.string.settings_webhooks_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    webhooks.forEach { webhook ->
                        WebhookRow(
                            webhook = webhook,
                            isTesting = webhook.id in testingIds,
                            isToggling = webhook.id in togglingIds,
                            isDeleting = webhook.id in deletingIds,
                            onEdit = { onEdit(webhook) },
                            onToggleEnabled = { onToggleEnabled(webhook) },
                            onTest = { onTest(webhook) },
                            onRequestDelete = { onRequestDelete(webhook) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WebhookRow(
    webhook: Webhook,
    isTesting: Boolean,
    isToggling: Boolean,
    isDeleting: Boolean,
    onEdit: () -> Unit,
    onToggleEnabled: () -> Unit,
    onTest: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = webhook.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        PasserelleStatusPill(
                            label = webhook.preset.wireValue,
                            tone = PasserelleStatusTone.NEUTRAL,
                        )
                        if (webhook.hasSecret) {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_webhooks_secret_set),
                                tone = PasserelleStatusTone.ACTIVE,
                            )
                        }
                    }
                    Text(
                        text = webhook.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = webhook.isEnabled,
                    onCheckedChange = { onToggleEnabled() },
                    enabled = !isToggling && !isDeleting,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                webhook.events.forEach { evt ->
                    PasserelleStatusPill(
                        label = evt,
                        tone = PasserelleStatusTone.NEUTRAL,
                    )
                }
            }

            webhook.lastStatus?.let { status ->
                Text(
                    text = stringResource(Res.string.settings_webhooks_last_status, status),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (status in 200..299) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            webhook.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    text = stringResource(Res.string.settings_webhooks_last_error, err),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onTest,
                    enabled = !isTesting && !isDeleting,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(Res.string.settings_webhooks_test))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    IconButton(
                        onClick = onEdit,
                        enabled = !isDeleting,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(Res.string.settings_webhooks_dialog_edit_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onRequestDelete,
                        enabled = !isDeleting,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        if (isDeleting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(Res.string.action_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebhookEditorDialog(
    editingWebhook: Webhook?,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        preset: WebhookPreset,
        url: String,
        secret: String,
        clearSecret: Boolean,
        events: List<String>,
        isEnabled: Boolean,
    ) -> Unit,
) {
    var name by remember(editingWebhook) { mutableStateOf(editingWebhook?.name.orEmpty()) }
    var preset by remember(editingWebhook) { mutableStateOf(editingWebhook?.preset ?: WebhookPreset.GENERIC) }
    var url by remember(editingWebhook) { mutableStateOf(editingWebhook?.url.orEmpty()) }
    var secret by remember(editingWebhook) { mutableStateOf("") }
    var clearSecret by remember(editingWebhook) { mutableStateOf(false) }
    var isEnabled by remember(editingWebhook) { mutableStateOf(editingWebhook?.isEnabled ?: true) }
    var selectedEvents by remember(editingWebhook) {
        mutableStateOf(
            editingWebhook?.events?.toSet()
                ?: setOf("share.downloaded", "request.uploaded")
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (editingWebhook == null) {
                        Res.string.settings_webhooks_dialog_create_title
                    } else {
                        Res.string.settings_webhooks_dialog_edit_title
                    }
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.settings_webhooks_field_name)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(Res.string.settings_webhooks_field_preset),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    WebhookPreset.entries.forEach { option ->
                        FilterChip(
                            selected = preset == option,
                            onClick = { preset = option },
                            label = { Text(option.wireValue) },
                            enabled = !isSubmitting,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        )
                    }
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(Res.string.settings_webhooks_field_url)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = secret,
                    onValueChange = {
                        secret = it
                        if (it.isNotEmpty()) clearSecret = false
                    },
                    label = { Text(stringResource(Res.string.settings_webhooks_field_secret)) },
                    supportingText = if (editingWebhook?.hasSecret == true) {
                        { Text(stringResource(Res.string.settings_webhooks_field_secret_edit_hint)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    enabled = !isSubmitting && !clearSecret,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (editingWebhook?.hasSecret == true) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Checkbox(
                            checked = clearSecret,
                            onCheckedChange = {
                                clearSecret = it
                                if (it) secret = ""
                            },
                            enabled = !isSubmitting,
                        )
                        Text(
                            text = stringResource(Res.string.settings_webhooks_clear_secret),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_webhooks_field_enabled),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                        enabled = !isSubmitting,
                    )
                }
                Text(
                    text = stringResource(Res.string.settings_webhooks_field_events),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    KNOWN_AUDIT_EVENT_TYPES.forEach { eventType ->
                        val checked = eventType in selectedEvents
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedEvents = if (isChecked) {
                                        selectedEvents + eventType
                                    } else {
                                        selectedEvents - eventType
                                    }
                                },
                                enabled = !isSubmitting,
                            )
                            Text(
                                text = eventType,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        name,
                        preset,
                        url,
                        secret,
                        clearSecret,
                        selectedEvents.toList(),
                        isEnabled,
                    )
                },
                enabled = !isSubmitting,
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(Res.string.action_save))
                }
            }
        },
    )
}
