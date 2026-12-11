package fr.passerelle.client.feature.auth.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAutofillManager
import fr.passerelle.client.feature.auth.presentation.AuthMode

internal actual fun combineContentTypes(first: ContentType, vararg others: ContentType): ContentType =
    others.fold(first) { acc, next -> acc + next }

@Composable
internal actual fun rememberPlatformCredentialsAutofill(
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
): CredentialsOverlayHandle {
    val autofillManager = LocalAutofillManager.current
    return remember(autofillManager) {
        CredentialsOverlayHandle(
            usesNativeDomInputs = false,
            notifySubmit = {},
            notifyLoginSucceeded = { autofillManager?.commit() },
            onUsernameBoundsChanged = {},
            onPasswordBoundsChanged = {},
            onConfirmPasswordBoundsChanged = {},
        )
    }
}
