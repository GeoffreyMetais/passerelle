package fr.passerelle.client.feature.settings.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsSummaryFormatterTest {

    @Test
    fun `formatSettingsSummary joins non-blank parts with middle dot and skips empty strings`() {
        assertEquals(
            "admin · 2FA enabled · 2 devices",
            formatSettingsSummary("admin", "2FA enabled", "2 devices"),
        )
        assertEquals(
            "1 invite",
            formatSettingsSummary("", "1 invite"),
        )
        assertEquals(
            "3 users · 1 invite",
            formatSettingsSummary("3 users", "1 invite"),
        )
        assertEquals(
            "admin · 2 devices",
            formatSettingsSummary("admin", "   ", null, "2 devices"),
        )
        assertEquals(
            "",
            formatSettingsSummary(null, "", "  "),
        )
    }
}
