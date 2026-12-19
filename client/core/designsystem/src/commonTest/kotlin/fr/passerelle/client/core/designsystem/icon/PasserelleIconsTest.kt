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
        Triple("CheckBox", { PasserelleIcons.CheckBox }, false),
        Triple("CheckBoxOutlineBlank", { PasserelleIcons.CheckBoxOutlineBlank }, false),
        Triple("ChevronRight", { PasserelleIcons.ChevronRight }, false),
        Triple("Cloud", { PasserelleIcons.Cloud }, false),
        Triple("ContentCopy", { PasserelleIcons.ContentCopy }, false),
        Triple("CreateNewFolder", { PasserelleIcons.CreateNewFolder }, false),
        Triple("DarkMode", { PasserelleIcons.DarkMode }, false),
        Triple("Delete", { PasserelleIcons.Delete }, false),
        Triple("Download", { PasserelleIcons.Download }, false),
        Triple("DriveFileMove", { PasserelleIcons.DriveFileMove }, true),
        Triple("Edit", { PasserelleIcons.Edit }, false),
        Triple("Event", { PasserelleIcons.Event }, false),
        Triple("Folder", { PasserelleIcons.Folder }, false),
        Triple("FolderZip", { PasserelleIcons.FolderZip }, false),
        Triple("GridView", { PasserelleIcons.GridView }, false),
        Triple("Group", { PasserelleIcons.Group }, false),
        Triple("Image", { PasserelleIcons.Image }, false),
        Triple("InsertDriveFile", { PasserelleIcons.InsertDriveFile }, true),
        Triple("LightMode", { PasserelleIcons.LightMode }, false),
        Triple("Link", { PasserelleIcons.Link }, false),
        Triple("Lock", { PasserelleIcons.Lock }, false),
        Triple("LockOpen", { PasserelleIcons.LockOpen }, false),
        Triple("Logout", { PasserelleIcons.Logout }, true),
        Triple("MoreVert", { PasserelleIcons.MoreVert }, false),
        Triple("PictureAsPdf", { PasserelleIcons.PictureAsPdf }, false),
        Triple("QrCode2", { PasserelleIcons.QrCode2 }, false),
        Triple("SelectAll", { PasserelleIcons.SelectAll }, false),
        Triple("Settings", { PasserelleIcons.Settings }, false),
        Triple("SwapHoriz", { PasserelleIcons.SwapHoriz }, false),
        Triple("Upload", { PasserelleIcons.Upload }, false),
        Triple("VideoFile", { PasserelleIcons.VideoFile }, false),
        Triple("ViewList", { PasserelleIcons.ViewList }, true),
        Triple("Visibility", { PasserelleIcons.Visibility }, false),
        Triple("VisibilityOff", { PasserelleIcons.VisibilityOff }, false),
        Triple("Warning", { PasserelleIcons.Warning }, false),
    )

    @Test
    fun `all 39 PasserelleIcons have valid 24dp dimensions, viewport, paths, and autoMirror flags`() {
        assertEquals(39, expectedIcons.size)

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
