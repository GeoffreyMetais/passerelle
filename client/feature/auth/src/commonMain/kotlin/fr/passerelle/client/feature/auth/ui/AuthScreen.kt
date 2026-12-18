package fr.passerelle.client.feature.auth.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDataType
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
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.app_tagline
import fr.passerelle.client.core.designsystem.resources.auth_2fa_continue_button
import fr.passerelle.client.core.designsystem.resources.auth_2fa_setup_required_subtitle
import fr.passerelle.client.core.designsystem.resources.auth_2fa_setup_required_title
import fr.passerelle.client.core.designsystem.resources.auth_2fa_subtitle
import fr.passerelle.client.core.designsystem.resources.auth_2fa_title
import fr.passerelle.client.core.designsystem.resources.auth_2fa_verify_button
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
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_register_action
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_confirm_button
import fr.passerelle.client.core.designsystem.resources.settings_role_admin
import fr.passerelle.client.core.designsystem.resources.settings_role_user
import fr.passerelle.client.core.designsystem.resources.settings_user_all_folders
import fr.passerelle.client.core.designsystem.resources.settings_user_no_folders
import fr.passerelle.client.core.designsystem.theme.Layout
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.TwoFactorMethod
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
    var loginSucceededSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                AuthEvent.LoginSucceeded -> {
                    loginSucceededSignal += 1
                    onLoginSuccess()
                }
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
        onTwoFactorCodeChanged = viewModel::onTwoFactorCodeChanged,
        onToggleRecoveryCodeMode = viewModel::onToggleRecoveryCodeMode,
        onAuthenticateWithSecurityKey = viewModel::authenticateWithSecurityKey,
        onOnboardingTabChanged = viewModel::onOnboardingTabChanged,
        onOnboardingKeyNameChanged = viewModel::onOnboardingKeyNameChanged,
        onCopyOnboardingSecret = viewModel::copyOnboardingSecret,
        onCopyOnboardingRecoveryCodes = viewModel::copyOnboardingRecoveryCodes,
        onFinishOnboarding = viewModel::finishOnboarding,
        onCancelTwoFactor = viewModel::cancelTwoFactor,
        onSubmit = viewModel::submit,
        loginSucceededSignal = loginSucceededSignal,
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
    onTwoFactorCodeChanged: (String) -> Unit = {},
    onToggleRecoveryCodeMode: () -> Unit = {},
    onAuthenticateWithSecurityKey: () -> Unit = {},
    onOnboardingTabChanged: (Boolean) -> Unit = {},
    onOnboardingKeyNameChanged: (String) -> Unit = {},
    onCopyOnboardingSecret: () -> Unit = {},
    onCopyOnboardingRecoveryCodes: () -> Unit = {},
    onFinishOnboarding: () -> Unit = {},
    onCancelTwoFactor: () -> Unit = {},
    loginSucceededSignal: Int = 0,
    modifier: Modifier = Modifier,
) {
    val isTwoFactorMode =
        uiState.mode == AuthMode.TWO_FACTOR_VERIFY || uiState.mode == AuthMode.TWO_FACTOR_SETUP_REQUIRED
    val showCredentialsFields =
        !isTwoFactorMode && (uiState.mode != AuthMode.INVITE || uiState.invitePreview != null)
    val autofillSpec = remember(uiState.mode) { authAutofillSpecFor(uiState.mode) }
    val usernameInteractionSource = remember { MutableInteractionSource() }
    val passwordInteractionSource = remember { MutableInteractionSource() }
    val confirmPasswordInteractionSource = remember { MutableInteractionSource() }
    val usernameLabel = stringResource(Res.string.auth_username_label)
    val passwordLabel = stringResource(Res.string.auth_password_label)
    val confirmPasswordLabel = stringResource(Res.string.auth_confirm_password_label)

    val credentialsAutofill = rememberPlatformCredentialsAutofill(
        enabled = showCredentialsFields,
        mode = uiState.mode,
        isLoading = uiState.isLoading,
        isPasswordVisible = uiState.isPasswordVisible,
        username = uiState.username,
        password = uiState.password,
        confirmPassword = uiState.confirmPassword,
        usernameLabel = usernameLabel,
        passwordLabel = passwordLabel,
        confirmPasswordLabel = confirmPasswordLabel,
        textColor = MaterialTheme.colorScheme.onSurface,
        caretColor = MaterialTheme.colorScheme.primary,
        usernameInteractionSource = usernameInteractionSource,
        passwordInteractionSource = passwordInteractionSource,
        confirmPasswordInteractionSource = confirmPasswordInteractionSource,
        onUsernameChanged = onUsernameChanged,
        onPasswordChanged = onPasswordChanged,
        onConfirmPasswordChanged = onConfirmPasswordChanged,
        onSubmit = onSubmit,
    )

    LaunchedEffect(loginSucceededSignal) {
        if (loginSucceededSignal > 0) {
            credentialsAutofill.notifyLoginSucceeded()
        }
    }

    val submitForm = {
        if (showCredentialsFields && uiState.username.isNotBlank() && uiState.password.isNotEmpty()) {
            credentialsAutofill.notifySubmit()
        }
        onSubmit()
    }

    val credentialFieldColors = if (credentialsAutofill.usesNativeDomInputs) {
        OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.Transparent,
            unfocusedTextColor = Color.Transparent,
            disabledTextColor = Color.Transparent,
            errorTextColor = Color.Transparent,
            cursorColor = Color.Transparent,
            errorCursorColor = Color.Transparent,
        )
    } else {
        OutlinedTextFieldDefaults.colors()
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
                        AuthMode.TWO_FACTOR_VERIFY -> stringResource(Res.string.auth_2fa_title)
                        AuthMode.TWO_FACTOR_SETUP_REQUIRED -> stringResource(Res.string.auth_2fa_setup_required_title)
                    }
                    val headerSubtitle = when (uiState.mode) {
                        AuthMode.LOGIN -> stringResource(Res.string.auth_subtitle)
                        AuthMode.SETUP -> stringResource(Res.string.auth_setup_subtitle)
                        AuthMode.INVITE -> stringResource(Res.string.auth_invite_subtitle)
                        AuthMode.TWO_FACTOR_VERIFY -> stringResource(Res.string.auth_2fa_subtitle)
                        AuthMode.TWO_FACTOR_SETUP_REQUIRED -> stringResource(Res.string.auth_2fa_setup_required_subtitle)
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

                    if (uiState.isServerUrlEditable && !isTwoFactorMode) {
                        OutlinedTextField(
                            value = uiState.serverUrl,
                            onValueChange = onServerUrlChanged,
                            label = { Text(stringResource(Res.string.auth_server_url_label)) },
                            placeholder = { Text(stringResource(Res.string.auth_server_url_placeholder)) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Cloud, contentDescription = null)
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDataType = ContentDataType.None },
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDataType = ContentDataType.None },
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

                    if (showCredentialsFields) {
                        OutlinedTextField(
                            value = uiState.username,
                            onValueChange = onUsernameChanged,
                            label = { Text(usernameLabel) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Default.Person, contentDescription = null)
                            },
                            singleLine = true,
                            readOnly = uiState.isLoading,
                            interactionSource = usernameInteractionSource,
                            colors = credentialFieldColors,
                            shape = MaterialTheme.shapes.small,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    credentialsAutofill.onUsernameBoundsChanged(coords.boundsInWindow())
                                }
                                .semantics { contentType = autofillSpec.usernameContentType },
                        )

                        OutlinedTextField(
                            value = uiState.password,
                            onValueChange = onPasswordChanged,
                            label = { Text(passwordLabel) },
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
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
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
                            readOnly = uiState.isLoading,
                            interactionSource = passwordInteractionSource,
                            colors = credentialFieldColors,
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
                                .onGloballyPositioned { coords ->
                                    credentialsAutofill.onPasswordBoundsChanged(coords.boundsInWindow())
                                }
                                .semantics { contentType = autofillSpec.passwordContentType },
                        )

                        if (uiState.mode != AuthMode.LOGIN) {
                            OutlinedTextField(
                                value = uiState.confirmPassword,
                                onValueChange = onConfirmPasswordChanged,
                                label = { Text(confirmPasswordLabel) },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                                },
                                visualTransformation = if (uiState.isPasswordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                singleLine = true,
                                readOnly = uiState.isLoading,
                                interactionSource = confirmPasswordInteractionSource,
                                colors = credentialFieldColors,
                                shape = MaterialTheme.shapes.small,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitForm() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { coords ->
                                        credentialsAutofill.onConfirmPasswordBoundsChanged(coords.boundsInWindow())
                                    }
                                    .semantics {
                                        autofillSpec.confirmPasswordContentType?.let { contentType = it }
                                    },
                            )
                        }
                    }

                    when (uiState.mode) {
                        AuthMode.TWO_FACTOR_VERIFY -> {
                            TwoFactorVerifyBody(
                                uiState = uiState,
                                onTwoFactorCodeChanged = onTwoFactorCodeChanged,
                                onToggleRecoveryCodeMode = onToggleRecoveryCodeMode,
                                onAuthenticateWithSecurityKey = onAuthenticateWithSecurityKey,
                                onSubmit = submitForm,
                            )
                        }
                        AuthMode.TWO_FACTOR_SETUP_REQUIRED -> {
                            TwoFactorSetupBody(
                                uiState = uiState,
                                onOnboardingTabChanged = onOnboardingTabChanged,
                                onTwoFactorCodeChanged = onTwoFactorCodeChanged,
                                onOnboardingKeyNameChanged = onOnboardingKeyNameChanged,
                                onCopyOnboardingSecret = onCopyOnboardingSecret,
                                onCopyOnboardingRecoveryCodes = onCopyOnboardingRecoveryCodes,
                                onSubmit = submitForm,
                            )
                        }
                        AuthMode.LOGIN, AuthMode.SETUP, AuthMode.INVITE -> Unit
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

                    val showPrimaryActionButton = when (uiState.mode) {
                        AuthMode.TWO_FACTOR_VERIFY ->
                            TwoFactorMethod.TOTP in uiState.twoFactorAvailableMethods || uiState.useRecoveryCode
                        AuthMode.LOGIN,
                        AuthMode.SETUP,
                        AuthMode.INVITE,
                        AuthMode.TWO_FACTOR_SETUP_REQUIRED,
                        -> true
                    }

                    val primaryActionEnabled = !uiState.isLoading && !(
                        uiState.mode == AuthMode.TWO_FACTOR_SETUP_REQUIRED &&
                            uiState.onboardingResult == null &&
                            !uiState.onboardingUseSecurityKey &&
                            uiState.onboardingTotpSetup == null
                        )

                    val actionLabel = when (uiState.mode) {
                        AuthMode.LOGIN -> stringResource(Res.string.auth_login_button)
                        AuthMode.SETUP -> stringResource(Res.string.auth_setup_action)
                        AuthMode.INVITE -> if (uiState.invitePreview == null) {
                            stringResource(Res.string.auth_invite_verify)
                        } else {
                            stringResource(Res.string.auth_invite_accept)
                        }
                        AuthMode.TWO_FACTOR_VERIFY -> stringResource(Res.string.auth_2fa_verify_button)
                        AuthMode.TWO_FACTOR_SETUP_REQUIRED -> when {
                            uiState.onboardingResult != null ->
                                stringResource(Res.string.auth_2fa_continue_button)
                            uiState.onboardingUseSecurityKey ->
                                stringResource(Res.string.settings_2fa_key_register_action)
                            else ->
                                stringResource(Res.string.settings_2fa_totp_confirm_button)
                        }
                    }

                    if (showPrimaryActionButton) {
                        Button(
                            onClick = {
                                if (uiState.mode == AuthMode.TWO_FACTOR_SETUP_REQUIRED &&
                                    uiState.onboardingResult != null
                                ) {
                                    onFinishOnboarding()
                                } else {
                                    submitForm()
                                }
                            },
                            enabled = primaryActionEnabled,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .pointerHoverIcon(if (primaryActionEnabled) PointerIcon.Hand else PointerIcon.Default),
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
                    }

                    when (uiState.mode) {
                        AuthMode.LOGIN -> {
                            TextButton(
                                onClick = onSwitchToInviteMode,
                                enabled = !uiState.isLoading,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Text(text = stringResource(Res.string.auth_have_invite))
                            }
                        }
                        AuthMode.INVITE -> {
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
                        AuthMode.TWO_FACTOR_VERIFY,
                        AuthMode.TWO_FACTOR_SETUP_REQUIRED,
                        -> {
                            TextButton(
                                onClick = onCancelTwoFactor,
                                enabled = !uiState.isLoading,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Text(text = stringResource(Res.string.auth_back_to_login))
                            }
                        }
                        AuthMode.SETUP -> Unit
                    }
                }
            }
        }
    }
}
