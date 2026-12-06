package fr.passerelle.client.feature.files.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchHighlightTest {

    @Test
    fun `finds accent and case insensitive multi-token ranges`() {
        val ranges = findHighlightRanges(
            text = "Plage_Été_2025.jpg",
            query = "plage ete",
        )
        assertEquals(listOf(0..4, 6..8), ranges)
    }

    @Test
    fun `handles path query by highlighting filename segment tokens`() {
        val ranges = findHighlightRanges(
            text = "notes_été.pdf",
            query = "photos/ete notes",
        )
        assertEquals(listOf(0..4, 6..8), ranges)
    }

    @Test
    fun `returns empty list for blank query`() {
        assertEquals(emptyList(), findHighlightRanges("plage.jpg", "   "))
    }
}
