package fr.passerelle.client.feature.auth.ui

import androidx.compose.ui.autofill.ContentType
import fr.passerelle.client.feature.auth.presentation.AuthMode

private const val OUTLINED_FIELD_LABEL_TOP_INSET_DP = 8f
private const val LEADING_ICON_INSET_DP = 52f
private const val TRAILING_ICON_INSET_DP = 52f
private const val HORIZONTAL_TEXT_PADDING_DP = 16f
private const val MIN_INPUT_WIDTH_DP = 40f
private const val MIN_INPUT_HEIGHT_DP = 24f

internal data class AuthAutofillSpec(
    val usernameContentType: ContentType,
    val passwordContentType: ContentType,
    val confirmPasswordContentType: ContentType?,
    val usernameAutocomplete: String,
    val passwordAutocomplete: String,
    val confirmPasswordAutocomplete: String?,
)

internal data class OverlayInputCssRect(
    val leftCssPx: Float,
    val topCssPx: Float,
    val widthCssPx: Float,
    val heightCssPx: Float,
)

internal fun authAutofillSpecFor(mode: AuthMode): AuthAutofillSpec = when (mode) {
    AuthMode.LOGIN,
    AuthMode.TWO_FACTOR_VERIFY,
    AuthMode.TWO_FACTOR_SETUP_REQUIRED,
    -> AuthAutofillSpec(
        usernameContentType = combineContentTypes(ContentType.Username, ContentType.EmailAddress),
        passwordContentType = ContentType.Password,
        confirmPasswordContentType = null,
        usernameAutocomplete = "username",
        passwordAutocomplete = "current-password",
        confirmPasswordAutocomplete = null,
    )
    AuthMode.SETUP, AuthMode.INVITE -> AuthAutofillSpec(
        usernameContentType = combineContentTypes(ContentType.NewUsername, ContentType.Username, ContentType.EmailAddress),
        passwordContentType = ContentType.NewPassword,
        confirmPasswordContentType = ContentType.NewPassword,
        usernameAutocomplete = "username",
        passwordAutocomplete = "new-password",
        confirmPasswordAutocomplete = "new-password",
    )
}

internal fun computeOverlayInputCssRect(
    leftPx: Float,
    topPx: Float,
    widthPx: Float,
    heightPx: Float,
    density: Float,
    hasLeadingIcon: Boolean,
    hasTrailingIcon: Boolean,
): OverlayInputCssRect {
    val safeDensity = density.takeIf { it > 0f } ?: 1f
    val fieldLeftDp = leftPx / safeDensity
    val fieldTopDp = topPx / safeDensity
    val fieldWidthDp = widthPx / safeDensity
    val fieldHeightDp = heightPx / safeDensity

    val startInset = if (hasLeadingIcon) LEADING_ICON_INSET_DP else HORIZONTAL_TEXT_PADDING_DP
    val endInset = if (hasTrailingIcon) TRAILING_ICON_INSET_DP else HORIZONTAL_TEXT_PADDING_DP

    return OverlayInputCssRect(
        leftCssPx = fieldLeftDp + startInset,
        topCssPx = fieldTopDp + OUTLINED_FIELD_LABEL_TOP_INSET_DP,
        widthCssPx = (fieldWidthDp - startInset - endInset).coerceAtLeast(MIN_INPUT_WIDTH_DP),
        heightCssPx = (fieldHeightDp - OUTLINED_FIELD_LABEL_TOP_INSET_DP).coerceAtLeast(MIN_INPUT_HEIGHT_DP),
    )
}
