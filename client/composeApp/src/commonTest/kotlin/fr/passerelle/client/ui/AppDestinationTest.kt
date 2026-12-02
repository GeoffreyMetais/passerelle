package fr.passerelle.client.ui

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
}
