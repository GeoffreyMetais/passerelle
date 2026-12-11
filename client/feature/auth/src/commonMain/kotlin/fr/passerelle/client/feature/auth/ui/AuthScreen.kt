package fr.passerelle.client.feature.auth.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.passerelle.client.core.designsystem.component.PasserelleBrandMark
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.icon.PasserelleIcons
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.app_tagline
import fr.passerelle.client.core.designsystem.resources.auth_back_to_login
import fr.passerelle.client.core.designsystem.resources.auth_confirm_password_label
import fr.passerelle.client.core.designsystem.resources.auth_connecting
import fr.passerelle.client.core.designsystem.resources.auth_have_invite
import fr.passerelle.client.core.designsystem.resources.auth_hide_password
import fr.passerelle.client.core.designsystem.resources.auth_invite_accept
import fr.passerelle.client.core.designsystem.resources.auth_invite_folders_summary
import fr.passerelle.client.core.designsystem.resources.auth_invite_role_summary
import fr.passerelle.client.core.designsystem.resources.auth_invite_subtitle
import fr.passerelle.client.core.designsystem.resources.auth_invite_title
import fr.passerelle.client.core.designsystem.resources.auth_invite_token_label
import fr.passerelle.client.core.designsystem.resources.auth_invite_verify
import fr.passerelle.client.core.designsystem.resources.auth_login_button
import fr.passerelle.client.core.designsystem.resources.auth_password_label
import fr.passerelle.client.core.designsystem.resources.auth_server_url_label
import fr.passerelle.client.core.designsystem.resources.auth_server_url_placeholder
import fr.passerelle.client.core.designsystem.resources.auth_setup_action
import fr.passerelle.client.core.designsystem.resources.auth_setup_subtitle
import fr.passerelle.client.core.designsystem.resources.auth_setup_title
import fr.passerelle.client.core.designsystem.resources.auth_show_password
import fr.passerelle.client.core.designsystem.resources.auth_subtitle
import fr.passerelle.client.core.designsystem.resources.auth_title
import fr.passerelle.client.core.designsystem.resources.auth_username_label
import fr.passerelle.client.core.designsystem.resources.settings_role_admin
import fr.passerelle.client.core.designsystem.resources.settings_role_user
import fr.passerelle.client.core.designsystem.resources.settings_user_all_folders
import fr.passerelle.client.core.designsystem.resources.settings_user_no_folders
import fr.passerelle.client.core.designsystem.theme.Layout
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.feature.auth.presentation.AuthEvent
import fr.passerelle.client.feature.auth.presentation.AuthMode
import fr.passerelle.client.feature.auth.presentation.AuthUiState
import fr.passerelle.client.feature.auth.presentation.AuthViewModel
import org.jetbrains.compose.resources.stringResource

@Composable
fun AuthRoute(
    viewModel: AuthViewModel,
    onLoginSuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                AuthEvent.LoginSucceeded -> onLoginSuccess()
            }
        }
    }

    AuthScreenContent(
        uiState = uiState,
        onServerUrlChanged = viewModel::onServerUrlChanged,
        onUsernameChanged = viewModel::onUsernameChanged,
        onPasswordChanged = viewModel::onPasswordChanged,
        onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
        onInviteTokenChanged = viewModel::onInviteTokenChanged,
        onTogglePasswordVisibility = viewModel::onTogglePasswordVisibility,
        onSwitchToInviteMode = viewModel::switchToInviteMode,
        onSwitchToLoginMode = viewModel::switchToLoginMode,
        onSubmit = viewModel::submit,
        modifier = modifier,
    )
}

@Composable
fun AuthScreenContent(
    uiState: AuthUiState,
    onServerUrlChanged: (String) -> Unit,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onInviteTokenChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSwitchToInviteMode: () -> Unit,
    onSwitchToLoginMode: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val autofillManager = LocalAutofillManager.current
    val submitForm = {
        if (uiState.username.isNotBlank() && uiState.password.isNotEmpty()) {
            autofillManager?.commit()
        }
        onSubmit()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = Layout.maxFormWidth)
                    .fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.lg)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                !uiState.isLoading
                            ) {
                                submitForm()
                                true
                            } else {
                                false
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    val headerTitle = when (uiState.mode) {
                        AuthMode.LOGIN -> stringResource(Res.string.auth_title)
                        AuthMode.SETUP -> stringResource(Res.string.auth_setup_title)
                        AuthMode.INVITE -> stringResource(Res.string.auth_invite_title)
                    }
                    val headerSubtitle = when (uiState.mode) {
                        AuthMode.LOGIN -> stringResource(Res.string.auth_subtitle)
                        AuthMode.SETUP -> stringResource(Res.string.auth_setup_subtitle)
                        AuthMode.INVITE -> stringResource(Res.string.auth_invite_subtitle)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        PasserelleBrandMark(
                            title = headerTitle,
                            subtitle = stringResource(Res.string.app_tagline),
                            iconSize = 42.dp,
                        )
                        Text(
                            text = headerSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (uiState.isServerUrlEditable) {
                        OutlinedTextField(
                            value = uiState.serverUrl,
                            onValueChange = onServerUrlChanged,
                            label = { Text(stringResource(Res.string.auth_server_url_label)) },
                            placeholder = { Text(stringResource(Res.string.auth_server_url_placeholder)) },
                            leadingIcon = {
                                Icon(imageVector = PasserelleIcons.Cloud, contentDescription = null)
                            },
                            singleLine = true,
                            enabled = !uiState.isLoading,
                            shape = MaterialTheme.shapes.small,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (uiState.mode == AuthMode.INVITE) {
                        OutlinedTextField(
                            value = uiState.inviteTokenInput,
                            onValueChange = onInviteTokenChanged,
                            label = { Text(stringResource(Res.string.auth_invite_token_label)) },
                            singleLine = true,
                            enabled = !uiState.isLoading,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        uiState.invitePreview?.let { preview ->
                            val roleLabel = if (preview.role == UserRole.ADMIN) {
                                stringResource(Res.string.settings_role_admin)
                            } else {
                                stringResource(Res.string.settings_role_user)
                            }
                            val foldersLabel = when {
                                preview.role == UserRole.ADMIN -> stringResource(Res.string.settings_user_all_folders)
                                preview.rootPermissions.isEmpty() -> stringResource(Res.string.settings_user_no_folders)
                                else -> preview.rootPermissions.joinToString(", ") { it.rootName }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(Spacing.sm + Spacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.auth_invite_role_summary, roleLabel),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = stringResource(Res.string.auth_invite_folders_summary, foldersLabel),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }

                    val showCredentialsFields =
                        uiState.mode != AuthMode.INVITE || uiState.invitePreview != null

                    if (showCredentialsFields) {
                        OutlinedTextField(
                            value = uiState.username,
                            onValueChange = onUsernameChanged,
                            label = { Text(stringResource(Res.string.auth_username_label)) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Person, contentDescription = null)
                            },
                            singleLine = true,
                            enabled = !uiState.isLoading,
                            shape = MaterialTheme.shapes.small,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentType = ContentType.Username },
                        )

                        OutlinedTextField(
                            value = uiState.password,
                            onValueChange = onPasswordChanged,
                            label = { Text(stringResource(Res.string.auth_password_label)) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                            },
                            trailingIcon = {
                                val description = if (uiState.isPasswordVisible) {
                                    stringResource(Res.string.auth_hide_password)
                                } else {
                                    stringResource(Res.string.auth_show_password)
                                }
                                IconButton(
                                    onClick = onTogglePasswordVisibility,
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isPasswordVisible) {
                                            PasserelleIcons.VisibilityOff
                                        } else {
                                            PasserelleIcons.Visibility
                                        },
                                        contentDescription = description,
                                    )
                                }
                            },
                            visualTransformation = if (uiState.isPasswordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            singleLine = true,
                            enabled = !uiState.isLoading,
                            shape = MaterialTheme.shapes.small,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = if (uiState.mode == AuthMode.LOGIN) ImeAction.Done else ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { if (uiState.mode == AuthMode.LOGIN) submitForm() },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentType = ContentType.Password },
                        )

                        if (uiState.mode != AuthMode.LOGIN) {
                            OutlinedTextField(
                                value = uiState.confirmPassword,
                                onValueChange = onConfirmPasswordChanged,
                                label = { Text(stringResource(Res.string.auth_confirm_password_label)) },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                                },
                                visualTransformation = if (uiState.isPasswordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                singleLine = true,
                                enabled = !uiState.isLoading,
                                shape = MaterialTheme.shapes.small,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitForm() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    uiState.error?.let { uiError ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = uiError.resolveMessage(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(Spacing.sm + Spacing.xs),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing.xs))

                    val actionLabel = when (uiState.mode) {
                        AuthMode.LOGIN -> stringResource(Res.string.auth_login_button)
                        AuthMode.SETUP -> stringResource(Res.string.auth_setup_action)
                        AuthMode.INVITE -> if (uiState.invitePreview == null) {
                            stringResource(Res.string.auth_invite_verify)
                        } else {
                            stringResource(Res.string.auth_invite_accept)
                        }
                    }

                    Button(
                        onClick = submitForm,
                        enabled = !uiState.isLoading,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .pointerHoverIcon(if (uiState.isLoading) PointerIcon.Default else PointerIcon.Hand),
                    ) {
                        if (uiState.isLoading) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Text(text = stringResource(Res.string.auth_connecting))
                            }
                        } else {
                            Text(text = actionLabel)
                        }
                    }

                    if (uiState.mode == AuthMode.LOGIN) {
                        TextButton(
                            onClick = onSwitchToInviteMode,
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(text = stringResource(Res.string.auth_have_invite))
                        }
                    } else if (uiState.mode == AuthMode.INVITE) {
                        TextButton(
                            onClick = onSwitchToLoginMode,
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(text = stringResource(Res.string.auth_back_to_login))
                        }
                    }
                }
            }
        }
    }
}
