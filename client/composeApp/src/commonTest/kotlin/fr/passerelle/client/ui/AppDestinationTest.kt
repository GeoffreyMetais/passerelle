package fr.passerelle.client.ui

import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.window.core.layout.WindowWidthSizeClass
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppDestinationTest {

    @Test
    fun isFilesDestinationDefaultsToTrueWhenNullOrFalseAndFalseWhenShares() {
        assertTrue(isFilesDestination(isSharesRoute = null))
        assertTrue(isFilesDestination(isSharesRoute = false))
        assertFalse(isFilesDestination(isSharesRoute = true))
    }

    @Test
    fun navigationSuiteTypeUsesRailForMediumAndExpandedWidth() {
        assertEquals(
            NavigationSuiteType.NavigationBar,
            navigationSuiteTypeFor(WindowWidthSizeClass.COMPACT),
        )
        assertEquals(
            NavigationSuiteType.NavigationRail,
            navigationSuiteTypeFor(WindowWidthSizeClass.MEDIUM),
        )
        assertEquals(
            NavigationSuiteType.NavigationRail,
            navigationSuiteTypeFor(WindowWidthSizeClass.EXPANDED),
        )
    }

    @Test
    fun appDestinationsRoundTripWithJsonSerialization() {
        val rootFiles = AppDestination.Files()
        val nestedFiles = AppDestination.Files(path = "Photos/2025")
        val rootEncoded = Json.encodeToString<AppDestination>(rootFiles)
        val nestedEncoded = Json.encodeToString<AppDestination>(nestedFiles)
        val sharesEncoded = Json.encodeToString<AppDestination>(AppDestination.Shares)

        assertEquals(rootFiles, Json.decodeFromString<AppDestination>(rootEncoded))
        assertEquals(nestedFiles, Json.decodeFromString<AppDestination>(nestedEncoded))
        assertEquals(AppDestination.Shares, Json.decodeFromString<AppDestination>(sharesEncoded))
    }

    @Test
    fun navBackDepthReflectsFolderNestingAndSharesRootDepth() {
        assertEquals(0, navBackDepthFor(null))
        assertEquals(0, navBackDepthFor(AppDestination.Files()))
        assertEquals(1, navBackDepthFor(AppDestination.Files(path = "Photos")))
        assertEquals(3, navBackDepthFor(AppDestination.Files(path = "Photos/2025/Summer")))
        assertEquals(2, navBackDepthFor(AppDestination.Files(path = "/Photos/2025/")))
        assertEquals(1, navBackDepthFor(AppDestination.Shares))
    }
}
