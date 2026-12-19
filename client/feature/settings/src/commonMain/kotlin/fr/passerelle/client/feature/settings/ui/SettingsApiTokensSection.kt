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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_action_create
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_add
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_dialog_create_title
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_empty
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_expires_on
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_expiry_1y
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_expiry_30d
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_expiry_90d
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_expiry_never
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_field_expiry
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_field_name
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_field_name_placeholder
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_field_scopes
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_last_used
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_never_used
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_no_expiry
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_revoke
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_revoke_message
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_revoke_title
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_scope_files_read
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_scope_files_write
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_scope_requests_write
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_scope_shares_read
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_scope_shares_write
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_secret_copy
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_secret_title
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_secret_warning
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_title
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreatedApiToken
import org.jetbrains.compose.resources.stringResource

private const val SECONDS_30_DAYS = 30L * 24L * 60L * 60L
private const val SECONDS_90_DAYS = 90L * 24L * 60L * 60L
private const val SECONDS_1_YEAR = 365L * 24L * 60L * 60L

private enum class ApiTokenExpiryPreset(val expiresInSeconds: Long?) {
    DAYS_30(SECONDS_30_DAYS),
    DAYS_90(SECONDS_90_DAYS),
    YEAR_1(SECONDS_1_YEAR),
    NEVER(null),
}

@Composable
internal fun SettingsApiTokensCard(
    tokens: List<ApiTokenInfo>,
    isLoading: Boolean,
    deletingIds: Set<String>,
    onOpenCreate: () -> Unit,
    onRequestDelete: (ApiTokenInfo) -> Unit,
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
                    text = stringResource(Res.string.settings_api_tokens_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.settings_api_tokens_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    text = stringResource(Res.string.settings_api_tokens_add),
                    modifier = Modifier.padding(start = Spacing.xs),
                )
            }

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (tokens.isEmpty() && !isLoading) {
                Text(
                    text = stringResource(Res.string.settings_api_tokens_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    tokens.forEach { token ->
                        ApiTokenRow(
                            token = token,
                            isDeleting = token.id in deletingIds,
                            onRequestDelete = { onRequestDelete(token) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApiTokenRow(
    token: ApiTokenInfo,
    isDeleting: Boolean,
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = token.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = token.tokenPrefix,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                token.scopes.forEach { scope ->
                    PasserelleStatusPill(
                        label = scope.displayLabel(),
                        tone = PasserelleStatusTone.NEUTRAL,
                    )
                }
            }

            val lastUsedText = token.lastUsedAt?.let { instant ->
                stringResource(Res.string.settings_api_tokens_last_used, instant.toString().substringBefore('T'))
            } ?: stringResource(Res.string.settings_api_tokens_never_used)
            val expiryText = token.expiresAt?.let { instant ->
                stringResource(Res.string.settings_api_tokens_expires_on, instant.toString().substringBefore('T'))
            } ?: stringResource(Res.string.settings_api_tokens_no_expiry)

            Text(
                text = formatSettingsSummary(lastUsedText, expiryText),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = onRequestDelete,
                    enabled = !isDeleting,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(Res.string.settings_api_tokens_revoke),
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
internal fun CreateApiTokenDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (name: String, scopes: List<ApiTokenScope>, expiresInSeconds: Long?) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selectedScopes by remember {
        mutableStateOf(setOf(ApiTokenScope.FILES_READ, ApiTokenScope.SHARES_READ))
    }
    var selectedExpiry by remember { mutableStateOf(ApiTokenExpiryPreset.DAYS_30) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.settings_api_tokens_dialog_create_title)) },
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
                    label = { Text(stringResource(Res.string.settings_api_tokens_field_name)) },
                    placeholder = { Text(stringResource(Res.string.settings_api_tokens_field_name_placeholder)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(Res.string.settings_api_tokens_field_scopes),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    ApiTokenScope.entries.forEach { scope ->
                        val isSelected = scope in selectedScopes
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedScopes = if (isSelected) {
                                    selectedScopes - scope
                                } else {
                                    selectedScopes + scope
                                }
                            },
                            label = { Text(scope.displayLabel()) },
                            enabled = !isSubmitting,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        )
                    }
                }

                Text(
                    text = stringResource(Res.string.settings_api_tokens_field_expiry),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    ApiTokenExpiryPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedExpiry == preset,
                            onClick = { selectedExpiry = preset },
                            label = { Text(preset.displayLabel()) },
                            enabled = !isSubmitting,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        name,
                        ApiTokenScope.entries.filter { it in selectedScopes },
                        selectedExpiry.expiresInSeconds,
                    )
                },
                enabled = !isSubmitting && name.isNotBlank() && selectedScopes.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(Res.string.settings_api_tokens_action_create))
                }
            }
        },
    )
}

@Composable
internal fun CreatedApiTokenDialog(
    createdToken: CreatedApiToken,
    onCopySecret: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.settings_api_tokens_secret_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(Res.string.settings_api_tokens_secret_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }

                Text(
                    text = createdToken.token.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            text = createdToken.secret,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(Spacing.sm),
                        )
                    }
                }

                FilledTonalButton(
                    onClick = { onCopySecret(createdToken.secret) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(Res.string.settings_api_tokens_secret_copy),
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}

@Composable
internal fun RevokeApiTokenConfirmDialog(
    token: ApiTokenInfo,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.settings_api_tokens_revoke_title)) },
        text = { Text(stringResource(Res.string.settings_api_tokens_revoke_message, token.name)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.settings_api_tokens_revoke))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ApiTokenScope.displayLabel(): String = when (this) {
    ApiTokenScope.FILES_READ -> stringResource(Res.string.settings_api_tokens_scope_files_read)
    ApiTokenScope.FILES_WRITE -> stringResource(Res.string.settings_api_tokens_scope_files_write)
    ApiTokenScope.SHARES_READ -> stringResource(Res.string.settings_api_tokens_scope_shares_read)
    ApiTokenScope.SHARES_WRITE -> stringResource(Res.string.settings_api_tokens_scope_shares_write)
    ApiTokenScope.REQUESTS_WRITE -> stringResource(Res.string.settings_api_tokens_scope_requests_write)
}

@Composable
private fun ApiTokenExpiryPreset.displayLabel(): String = when (this) {
    ApiTokenExpiryPreset.DAYS_30 -> stringResource(Res.string.settings_api_tokens_expiry_30d)
    ApiTokenExpiryPreset.DAYS_90 -> stringResource(Res.string.settings_api_tokens_expiry_90d)
    ApiTokenExpiryPreset.YEAR_1 -> stringResource(Res.string.settings_api_tokens_expiry_1y)
    ApiTokenExpiryPreset.NEVER -> stringResource(Res.string.settings_api_tokens_expiry_never)
}
