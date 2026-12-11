package fr.passerelle.client.feature.auth.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import fr.passerelle.client.feature.auth.presentation.AuthMode

internal expect fun combineContentTypes(first: ContentType, vararg others: ContentType): ContentType

internal data class CredentialsOverlayHandle(
    val usesNativeDomInputs: Boolean,
    val notifySubmit: () -> Unit,
    val notifyLoginSucceeded: () -> Unit,
    val onUsernameBoundsChanged: (Rect) -> Unit,
    val onPasswordBoundsChanged: (Rect) -> Unit,
    val onConfirmPasswordBoundsChanged: (Rect) -> Unit,
)

@Composable
internal expect fun rememberPlatformCredentialsAutofill(
    enabled: Boolean,
    mode: AuthMode,
    isLoading: Boolean,
    isPasswordVisible: Boolean,
    username: String,
    password: String,
    confirmPassword: String,
    usernameLabel: String,
    passwordLabel: String,
    confirmPasswordLabel: String,
    textColor: Color,
    caretColor: Color,
    usernameInteractionSource: MutableInteractionSource,
    passwordInteractionSource: MutableInteractionSource,
    confirmPasswordInteractionSource: MutableInteractionSource,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
): CredentialsOverlayHandle
