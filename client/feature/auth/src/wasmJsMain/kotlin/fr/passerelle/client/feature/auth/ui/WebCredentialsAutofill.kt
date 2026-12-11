package fr.passerelle.client.feature.auth.ui

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import fr.passerelle.client.feature.auth.presentation.AuthMode
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLFormElement
import org.w3c.dom.HTMLInputElement

internal actual fun combineContentTypes(first: ContentType, vararg others: ContentType): ContentType = first

@JsFun("(form) => { if (typeof form.requestSubmit === 'function') { form.requestSubmit(); } else { form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })); } }")
private external fun triggerFormSubmit(form: HTMLFormElement)

private fun Color.toCssRgba(): String {
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return "rgba($r, $g, $b, $alpha)"
}

private class WebCredentialsFormController(
    private val usernameInteractionSource: MutableInteractionSource,
    private val passwordInteractionSource: MutableInteractionSource,
    private val confirmPasswordInteractionSource: MutableInteractionSource,
) {
    val form: HTMLFormElement = (document.createElement("form") as HTMLFormElement).apply {
        id = "passerelle-auth-form"
        method = "post"
        action = "javascript:void(0)"
        setAttribute("autocomplete", "on")
        noValidate = true
        style.position = "fixed"
        style.top = "0"
        style.left = "0"
        style.width = "0"
        style.height = "0"
        style.margin = "0"
        style.padding = "0"
        style.zIndex = "10"
        style.setProperty("pointer-events", "none")
    }

    val usernameInput: HTMLInputElement = createInput(
        id = "passerelle-username",
        name = "username",
        type = "text",
        autocomplete = "username",
    )

    val passwordInput: HTMLInputElement = createInput(
        id = "passerelle-password",
        name = "password",
        type = "password",
        autocomplete = "current-password",
    )

    val confirmPasswordInput: HTMLInputElement = createInput(
        id = "passerelle-confirm-password",
        name = "confirm-password",
        type = "password",
        autocomplete = "new-password",
    )

    private val submitButton: HTMLButtonElement = (document.createElement("button") as HTMLButtonElement).apply {
        type = "submit"
        tabIndex = -1
        setAttribute("aria-hidden", "true")
        style.position = "fixed"
        style.left = "-9999px"
        style.top = "-9999px"
        style.width = "1px"
        style.height = "1px"
        style.opacity = "0"
        style.setProperty("pointer-events", "none")
        textContent = "Sign in"
    }

    var onUsernameChanged: (String) -> Unit = {}
    var onPasswordChanged: (String) -> Unit = {}
    var onConfirmPasswordChanged: (String) -> Unit = {}
    var onSubmit: () -> Unit = {}
    var density: Float = 1f

    private var suppressSubmitCallback: Boolean = false
    private var usernameFocus: FocusInteraction.Focus? = null
    private var passwordFocus: FocusInteraction.Focus? = null
    private var confirmFocus: FocusInteraction.Focus? = null

    init {
        form.appendChild(usernameInput)
        form.appendChild(passwordInput)
        form.appendChild(submitButton)

        bindInputEvents(
            input = usernameInput,
            onValue = { onUsernameChanged(it) },
            onFocus = {
                val focus = FocusInteraction.Focus()
                usernameFocus = focus
                usernameInteractionSource.tryEmit(focus)
            },
            onBlur = {
                usernameFocus?.let { usernameInteractionSource.tryEmit(FocusInteraction.Unfocus(it)) }
                usernameFocus = null
            },
        )
        bindInputEvents(
            input = passwordInput,
            onValue = { onPasswordChanged(it) },
            onFocus = {
                val focus = FocusInteraction.Focus()
                passwordFocus = focus
                passwordInteractionSource.tryEmit(focus)
            },
            onBlur = {
                passwordFocus?.let { passwordInteractionSource.tryEmit(FocusInteraction.Unfocus(it)) }
                passwordFocus = null
            },
        )
        bindInputEvents(
            input = confirmPasswordInput,
            onValue = { onConfirmPasswordChanged(it) },
            onFocus = {
                val focus = FocusInteraction.Focus()
                confirmFocus = focus
                confirmPasswordInteractionSource.tryEmit(focus)
            },
            onBlur = {
                confirmFocus?.let { confirmPasswordInteractionSource.tryEmit(FocusInteraction.Unfocus(it)) }
                confirmFocus = null
            },
        )

        form.addEventListener("submit") { event ->
            event.preventDefault()
            if (!suppressSubmitCallback) {
                onSubmit()
            }
        }
    }

    fun attach() {
        val body = document.body ?: return
        if (form.parentNode == null) {
            body.appendChild(form)
        }
    }

    fun detach() {
        usernameFocus?.let { usernameInteractionSource.tryEmit(FocusInteraction.Unfocus(it)) }
        passwordFocus?.let { passwordInteractionSource.tryEmit(FocusInteraction.Unfocus(it)) }
        confirmFocus?.let { confirmPasswordInteractionSource.tryEmit(FocusInteraction.Unfocus(it)) }
        usernameFocus = null
        passwordFocus = null
        confirmFocus = null
        form.parentNode?.removeChild(form)
    }

    fun sync(
        mode: AuthMode,
        isLoading: Boolean,
        isPasswordVisible: Boolean,
        username: String,
        password: String,
        confirmPassword: String,
        usernameLabel: String,
        passwordLabel: String,
        confirmPasswordLabel: String,
        textColorCss: String,
        caretColorCss: String,
    ) {
        val spec = authAutofillSpecFor(mode)

        usernameInput.setAttribute("autocomplete", spec.usernameAutocomplete)
        usernameInput.setAttribute("aria-label", usernameLabel)
        usernameInput.readOnly = isLoading
        if (usernameInput.value != username) {
            usernameInput.value = username
        }
        applyTheme(usernameInput, textColorCss, caretColorCss)

        passwordInput.type = if (isPasswordVisible) "text" else "password"
        passwordInput.name = if (mode == AuthMode.LOGIN) "password" else "new-password"
        passwordInput.setAttribute("autocomplete", spec.passwordAutocomplete)
        passwordInput.setAttribute("aria-label", passwordLabel)
        passwordInput.readOnly = isLoading
        if (passwordInput.value != password) {
            passwordInput.value = password
        }
        applyTheme(passwordInput, textColorCss, caretColorCss)

        if (spec.confirmPasswordAutocomplete != null) {
            if (confirmPasswordInput.parentNode == null) {
                form.insertBefore(confirmPasswordInput, submitButton)
            }
            confirmPasswordInput.type = if (isPasswordVisible) "text" else "password"
            confirmPasswordInput.setAttribute("autocomplete", spec.confirmPasswordAutocomplete)
            confirmPasswordInput.setAttribute("aria-label", confirmPasswordLabel)
            confirmPasswordInput.readOnly = isLoading
            if (confirmPasswordInput.value != confirmPassword) {
                confirmPasswordInput.value = confirmPassword
            }
            applyTheme(confirmPasswordInput, textColorCss, caretColorCss)
        } else if (confirmPasswordInput.parentNode != null) {
            confirmPasswordInput.parentNode?.removeChild(confirmPasswordInput)
        }
    }

    fun updateRect(
        input: HTMLInputElement,
        bounds: Rect,
        hasLeadingIcon: Boolean,
        hasTrailingIcon: Boolean,
    ) {
        if (bounds.width <= 0f || bounds.height <= 0f) {
            input.style.display = "none"
            return
        }
        val cssRect = computeOverlayInputCssRect(
            leftPx = bounds.left,
            topPx = bounds.top,
            widthPx = bounds.width,
            heightPx = bounds.height,
            density = density,
            hasLeadingIcon = hasLeadingIcon,
            hasTrailingIcon = hasTrailingIcon,
        )
        input.style.display = "block"
        input.style.left = "${cssRect.leftCssPx}px"
        input.style.top = "${cssRect.topCssPx}px"
        input.style.width = "${cssRect.widthCssPx}px"
        input.style.height = "${cssRect.heightCssPx}px"
    }

    fun notifyExternalSubmit() {
        if (form.parentNode == null) return
        suppressSubmitCallback = true
        try {
            triggerFormSubmit(form)
        } finally {
            suppressSubmitCallback = false
        }
    }

    private fun createInput(
        id: String,
        name: String,
        type: String,
        autocomplete: String,
    ): HTMLInputElement = (document.createElement("input") as HTMLInputElement).apply {
        this.id = id
        this.name = name
        this.type = type
        this.className = "passerelle-native-input"
        setAttribute("autocomplete", autocomplete)
        setAttribute("autocapitalize", "none")
        setAttribute("autocorrect", "off")
        setAttribute("spellcheck", "false")
        style.position = "fixed"
        style.display = "none"
        style.setProperty("pointer-events", "auto")
        style.backgroundColor = "transparent"
        style.border = "none"
        style.outline = "none"
        style.setProperty("box-shadow", "none")
        style.margin = "0"
        style.padding = "0"
        style.setProperty("box-sizing", "border-box")
        style.fontFamily = "\"Inter\", system-ui, -apple-system, BlinkMacSystemFont, \"Segoe UI\", Roboto, sans-serif"
        style.fontSize = "16px"
        style.lineHeight = "24px"
        style.zIndex = "11"
    }

    private fun applyTheme(
        input: HTMLInputElement,
        textColorCss: String,
        caretColorCss: String,
    ) {
        input.style.color = textColorCss
        input.style.setProperty("caret-color", caretColorCss)
        input.style.setProperty("-webkit-text-fill-color", textColorCss)
    }

    private fun bindInputEvents(
        input: HTMLInputElement,
        onValue: (String) -> Unit,
        onFocus: () -> Unit,
        onBlur: () -> Unit,
    ) {
        input.addEventListener("input") { onValue(input.value) }
        input.addEventListener("change") { onValue(input.value) }
        input.addEventListener("focus") { onFocus() }
        input.addEventListener("blur") { onBlur() }
    }
}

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
    val density = LocalDensity.current.density
    val currentOnUsernameChanged by rememberUpdatedState(onUsernameChanged)
    val currentOnPasswordChanged by rememberUpdatedState(onPasswordChanged)
    val currentOnConfirmPasswordChanged by rememberUpdatedState(onConfirmPasswordChanged)
    val currentOnSubmit by rememberUpdatedState(onSubmit)

    val controller = remember(
        usernameInteractionSource,
        passwordInteractionSource,
        confirmPasswordInteractionSource,
    ) {
        WebCredentialsFormController(
            usernameInteractionSource = usernameInteractionSource,
            passwordInteractionSource = passwordInteractionSource,
            confirmPasswordInteractionSource = confirmPasswordInteractionSource,
        )
    }

    DisposableEffect(controller, enabled) {
        if (enabled) {
            controller.attach()
        } else {
            controller.detach()
        }
        onDispose {
            controller.detach()
        }
    }

    SideEffect {
        controller.density = density
        controller.onUsernameChanged = { currentOnUsernameChanged(it) }
        controller.onPasswordChanged = { currentOnPasswordChanged(it) }
        controller.onConfirmPasswordChanged = { currentOnConfirmPasswordChanged(it) }
        controller.onSubmit = { currentOnSubmit() }
        if (enabled) {
            controller.sync(
                mode = mode,
                isLoading = isLoading,
                isPasswordVisible = isPasswordVisible,
                username = username,
                password = password,
                confirmPassword = confirmPassword,
                usernameLabel = usernameLabel,
                passwordLabel = passwordLabel,
                confirmPasswordLabel = confirmPasswordLabel,
                textColorCss = textColor.toCssRgba(),
                caretColorCss = caretColor.toCssRgba(),
            )
        }
    }

    return remember(controller) {
        CredentialsOverlayHandle(
            usesNativeDomInputs = true,
            notifySubmit = { controller.notifyExternalSubmit() },
            notifyLoginSucceeded = {},
            onUsernameBoundsChanged = { rect ->
                controller.updateRect(
                    input = controller.usernameInput,
                    bounds = rect,
                    hasLeadingIcon = true,
                    hasTrailingIcon = false,
                )
            },
            onPasswordBoundsChanged = { rect ->
                controller.updateRect(
                    input = controller.passwordInput,
                    bounds = rect,
                    hasLeadingIcon = true,
                    hasTrailingIcon = true,
                )
            },
            onConfirmPasswordBoundsChanged = { rect ->
                controller.updateRect(
                    input = controller.confirmPasswordInput,
                    bounds = rect,
                    hasLeadingIcon = true,
                    hasTrailingIcon = false,
                )
            },
        )
    }
}
