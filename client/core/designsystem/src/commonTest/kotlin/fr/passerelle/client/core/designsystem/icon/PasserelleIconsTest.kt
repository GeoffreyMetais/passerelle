package fr.passerelle.client.core.designsystem.icon

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PasserelleIconsTest {

    private val expectedIcons: List<Triple<String, () -> ImageVector, Boolean>> = listOf(
        Triple("Archive", { PasserelleIcons.Archive }, false),
        Triple("ArrowDownward", { PasserelleIcons.ArrowDownward }, false),
        Triple("ArrowUpward", { PasserelleIcons.ArrowUpward }, false),
        Triple("AudioFile", { PasserelleIcons.AudioFile }, false),
        Triple("ChevronRight", { PasserelleIcons.ChevronRight }, false),
        Triple("Cloud", { PasserelleIcons.Cloud }, false),
        Triple("ContentCopy", { PasserelleIcons.ContentCopy }, false),
        Triple("DarkMode", { PasserelleIcons.DarkMode }, false),
        Triple("Download", { PasserelleIcons.Download }, false),
        Triple("Event", { PasserelleIcons.Event }, false),
        Triple("Folder", { PasserelleIcons.Folder }, false),
        Triple("FolderZip", { PasserelleIcons.FolderZip }, false),
        Triple("GridView", { PasserelleIcons.GridView }, false),
        Triple("Image", { PasserelleIcons.Image }, false),
        Triple("InsertDriveFile", { PasserelleIcons.InsertDriveFile }, true),
        Triple("LightMode", { PasserelleIcons.LightMode }, false),
        Triple("Link", { PasserelleIcons.Link }, false),
        Triple("Logout", { PasserelleIcons.Logout }, true),
        Triple("PictureAsPdf", { PasserelleIcons.PictureAsPdf }, false),
        Triple("QrCode2", { PasserelleIcons.QrCode2 }, false),
        Triple("SwapHoriz", { PasserelleIcons.SwapHoriz }, false),
        Triple("VideoFile", { PasserelleIcons.VideoFile }, false),
        Triple("ViewList", { PasserelleIcons.ViewList }, true),
        Triple("Visibility", { PasserelleIcons.Visibility }, false),
        Triple("VisibilityOff", { PasserelleIcons.VisibilityOff }, false),
    )

    @Test
    fun `all 25 PasserelleIcons have valid 24dp dimensions, viewport, paths, and autoMirror flags`() {
        assertEquals(25, expectedIcons.size)

        expectedIcons.forEach { (name, provider, expectedAutoMirror) ->
            val icon = provider()
            assertEquals(24.dp, icon.defaultWidth, "$name defaultWidth should be 24.dp")
            assertEquals(24.dp, icon.defaultHeight, "$name defaultHeight should be 24.dp")
            assertEquals(24f, icon.viewportWidth, "$name viewportWidth should be 24f")
            assertEquals(24f, icon.viewportHeight, "$name viewportHeight should be 24f")
            assertTrue(icon.root.size > 0, "$name root should have at least one vector node")
            if (expectedAutoMirror) {
                assertTrue(icon.autoMirror, "$name autoMirror should be true")
            } else {
                assertFalse(icon.autoMirror, "$name autoMirror should be false")
            }
            assertSame(icon, provider(), "$name should return a cached ImageVector instance")
        }
    }
}
