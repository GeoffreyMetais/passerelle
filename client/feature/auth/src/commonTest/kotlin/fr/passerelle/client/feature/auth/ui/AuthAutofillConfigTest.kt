package fr.passerelle.client.feature.auth.ui

import fr.passerelle.client.feature.auth.presentation.AuthMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AuthAutofillConfigTest {

    @Test
    fun `login mode maps to login autocomplete attributes`() {
        val config = authAutofillSpecFor(AuthMode.LOGIN)
        assertEquals("username", config.usernameAutocomplete)
        assertEquals("current-password", config.passwordAutocomplete)
        assertNull(config.confirmPasswordAutocomplete)
    }

    @Test
    fun `setup and invite modes map to new-password autocomplete attributes`() {
        val setupConfig = authAutofillSpecFor(AuthMode.SETUP)
        assertEquals("username", setupConfig.usernameAutocomplete)
        assertEquals("new-password", setupConfig.passwordAutocomplete)
        assertEquals("new-password", setupConfig.confirmPasswordAutocomplete)

        val inviteConfig = authAutofillSpecFor(AuthMode.INVITE)
        assertEquals("username", inviteConfig.usernameAutocomplete)
        assertEquals("new-password", inviteConfig.passwordAutocomplete)
        assertEquals("new-password", inviteConfig.confirmPasswordAutocomplete)
    }

    @Test
    fun `computes css input rect inside outlined text field accounting for density and icons`() {
        val rect = computeOverlayInputCssRect(
            leftPx = 200f,
            topPx = 400f,
            widthPx = 600f,
            heightPx = 128f,
            density = 2f,
            hasLeadingIcon = true,
            hasTrailingIcon = true,
        )
        // CSS field box: left=100, top=200, width=300, height=64
        // Insets: top=8 (M3 outlined label), left=52 (leading icon), right=52 (trailing icon)
        assertEquals(152f, rect.leftCssPx)
        assertEquals(208f, rect.topCssPx)
        assertEquals(196f, rect.widthCssPx)
        assertEquals(56f, rect.heightCssPx)
    }

    @Test
    fun `computes css input rect without trailing icon`() {
        val rect = computeOverlayInputCssRect(
            leftPx = 100f,
            topPx = 200f,
            widthPx = 300f,
            heightPx = 64f,
            density = 1f,
            hasLeadingIcon = true,
            hasTrailingIcon = false,
        )
        assertEquals(152f, rect.leftCssPx)
        assertEquals(208f, rect.topCssPx)
        assertEquals(232f, rect.widthCssPx)
        assertEquals(56f, rect.heightCssPx)
    }
}
