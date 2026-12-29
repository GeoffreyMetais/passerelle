package fr.passerelle.client.feature.files.ui.markdown

import kotlin.test.Test
import kotlin.test.assertEquals

class MermaidSizingTest {

    @Test
    fun `keeps natural size when diagram fits within wide desktop viewport`() {
        val size = computeMermaidDisplaySize(
            naturalWidth = 480f,
            naturalHeight = 320f,
            availableWidth = 1600f,
        )

        assertEquals(480f, size.width, 0.01f)
        assertEquals(320f, size.height, 0.01f)
    }

    @Test
    fun `scales wide diagram down proportionally to available width without cropping`() {
        val size = computeMermaidDisplaySize(
            naturalWidth = 2400f,
            naturalHeight = 800f,
            availableWidth = 1200f,
        )

        assertEquals(1200f, size.width, 0.01f)
        assertEquals(400f, size.height, 0.01f)
    }

    @Test
    fun `preserves full height of tall diagrams instead of truncating`() {
        val size = computeMermaidDisplaySize(
            naturalWidth = 600f,
            naturalHeight = 1400f,
            availableWidth = 1600f,
        )

        assertEquals(600f, size.width, 0.01f)
        assertEquals(1400f, size.height, 0.01f)
    }

    @Test
    fun `scales tall and wide diagram down proportionally on narrow viewport`() {
        val size = computeMermaidDisplaySize(
            naturalWidth = 900f,
            naturalHeight = 1800f,
            availableWidth = 360f,
        )

        assertEquals(360f, size.width, 0.01f)
        assertEquals(720f, size.height, 0.01f)
    }
}
