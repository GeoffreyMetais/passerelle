package fr.passerelle.client.ui

import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.window.core.layout.WindowWidthSizeClass
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.platform.ThemeMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppDestinationTest {

    @Test
    fun isFilesDestinationDefaultsToTrueForNullOrFilesAndFalseForSharesAndSettings() {
        assertTrue(isFilesDestination(null))
        assertTrue(isFilesDestination(AppDestination.Files()))
        assertTrue(isFilesDestination(AppDestination.Files(path = "Photos")))
        assertFalse(isFilesDestination(AppDestination.Shares))
        assertFalse(isFilesDestination(AppDestination.Settings))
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
    fun usesTwoPaneSettingsLayoutActivatesOnlyForExpandedWidth() {
        assertFalse(usesTwoPaneSettingsLayout(WindowWidthSizeClass.COMPACT))
        assertFalse(usesTwoPaneSettingsLayout(WindowWidthSizeClass.MEDIUM))
        assertTrue(usesTwoPaneSettingsLayout(WindowWidthSizeClass.EXPANDED))
    }

    @Test
    fun appDestinationsRoundTripWithJsonSerialization() {
        val rootFiles = AppDestination.Files()
        val nestedFiles = AppDestination.Files(path = "Photos/2025")
        val rootEncoded = Json.encodeToString<AppDestination>(rootFiles)
        val nestedEncoded = Json.encodeToString<AppDestination>(nestedFiles)
        val sharesEncoded = Json.encodeToString<AppDestination>(AppDestination.Shares)
        val settingsEncoded = Json.encodeToString<AppDestination>(AppDestination.Settings)

        assertEquals(rootFiles, Json.decodeFromString<AppDestination>(rootEncoded))
        assertEquals(nestedFiles, Json.decodeFromString<AppDestination>(nestedEncoded))
        assertEquals(AppDestination.Shares, Json.decodeFromString<AppDestination>(sharesEncoded))
        assertEquals(AppDestination.Settings, Json.decodeFromString<AppDestination>(settingsEncoded))
    }

    @Test
    fun navBackDepthReflectsFolderNestingSharesAndSettingsRootDepth() {
        assertEquals(0, navBackDepthFor(null))
        assertEquals(0, navBackDepthFor(AppDestination.Files()))
        assertEquals(1, navBackDepthFor(AppDestination.Files(path = "Photos")))
        assertEquals(3, navBackDepthFor(AppDestination.Files(path = "Photos/2025/Summer")))
        assertEquals(2, navBackDepthFor(AppDestination.Files(path = "/Photos/2025/")))
        assertEquals(1, navBackDepthFor(AppDestination.Shares))
        assertEquals(1, navBackDepthFor(AppDestination.Settings))
    }

    @Test
    fun isAllRootsReadOnlyReturnsTrueOnlyWhenAllConfiguredRootsAreReadOnly() {
        assertFalse(isAllRootsReadOnly(emptyList()))
        assertFalse(
            isAllRootsReadOnly(
                listOf(
                    RootFolder(id = "1", name = "A", path = "/a", isStatic = false, isReadOnly = true),
                    RootFolder(id = "2", name = "B", path = "/b", isStatic = false, isReadOnly = false),
                )
            )
        )
        assertTrue(
            isAllRootsReadOnly(
                listOf(
                    RootFolder(id = null, name = "Config", path = "/data", isStatic = true, isReadOnly = true),
                    RootFolder(id = "1", name = "Archive", path = "/mnt/archive", isStatic = false, isReadOnly = true),
                )
            )
        )
    }

    @Test
    fun resolveTopLevelTabActionPopsFilesToRootWhenInSubfolderAndSwitchesBetweenTabs() {
        assertEquals(
            TopLevelTabAction.POP_FILES_TO_ROOT,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Files(path = "Photos"),
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.POP_FILES_TO_ROOT,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Files(path = "Photos/2025/Summer"),
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.NO_OP,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Files(),
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.NO_OP,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Files(path = "/"),
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.SWITCH_TAB,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Shares,
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.SWITCH_TAB,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Settings,
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.SWITCH_TAB,
            resolveTopLevelTabAction(
                currentDestination = null,
                targetDestination = AppDestination.Files(),
            ),
        )
        assertEquals(
            TopLevelTabAction.SWITCH_TAB,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Files(path = "Photos"),
                targetDestination = AppDestination.Shares,
            ),
        )
        assertEquals(
            TopLevelTabAction.NO_OP,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Shares,
                targetDestination = AppDestination.Shares,
            ),
        )
        assertEquals(
            TopLevelTabAction.NO_OP,
            resolveTopLevelTabAction(
                currentDestination = AppDestination.Settings,
                targetDestination = AppDestination.Settings,
            ),
        )
    }

    @Test
    fun resolveDarkThemeFollowsSystemWhenSystemModeSelectedAndOverridesForLightAndDark() {
        assertFalse(resolveDarkTheme(ThemeMode.SYSTEM, systemDark = false))
        assertTrue(resolveDarkTheme(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(resolveDarkTheme(ThemeMode.LIGHT, systemDark = false))
        assertFalse(resolveDarkTheme(ThemeMode.LIGHT, systemDark = true))
        assertTrue(resolveDarkTheme(ThemeMode.DARK, systemDark = false))
        assertTrue(resolveDarkTheme(ThemeMode.DARK, systemDark = true))
    }

    @Test
    fun topAppBarDividerAlphaFadesOutAsTopBarCollapsesAndClampsBounds() {
        assertEquals(0.45f, topAppBarDividerAlpha(0f), absoluteTolerance = 0.0001f)
        assertEquals(0.225f, topAppBarDividerAlpha(0.5f), absoluteTolerance = 0.0001f)
        assertEquals(0f, topAppBarDividerAlpha(1f), absoluteTolerance = 0.0001f)
        assertEquals(0.45f, topAppBarDividerAlpha(-0.25f), absoluteTolerance = 0.0001f)
        assertEquals(0f, topAppBarDividerAlpha(1.5f), absoluteTolerance = 0.0001f)
    }
}

