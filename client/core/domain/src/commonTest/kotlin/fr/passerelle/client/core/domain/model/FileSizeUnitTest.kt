package fr.passerelle.client.core.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileSizeUnitTest {

    @Test
    fun `default unit is GB`() {
        assertEquals(FileSizeUnit.GB, FileSizeUnit.DEFAULT)
    }

    @Test
    fun `parseToBytes converts integer values using binary 1024 multiples`() {
        assertEquals(2L * 1024L * 1024L * 1024L, FileSizeUnit.GB.parseToBytes("2"))
        assertEquals(500L * 1024L * 1024L, FileSizeUnit.MB.parseToBytes("500"))
        assertEquals(256L * 1024L, FileSizeUnit.KB.parseToBytes("256"))
    }

    @Test
    fun `parseToBytes supports dot and comma decimals`() {
        val expected = 1536L * 1024L * 1024L
        assertEquals(expected, FileSizeUnit.GB.parseToBytes("1.5"))
        assertEquals(expected, FileSizeUnit.GB.parseToBytes("1,5"))
    }

    @Test
    fun `parseToBytes handles blank invalid zero negative and overflow inputs`() {
        assertNull(FileSizeUnit.GB.parseToBytes(""))
        assertNull(FileSizeUnit.GB.parseToBytes("   "))
        assertNull(FileSizeUnit.GB.parseToBytes("abc"))
        assertEquals(0L, FileSizeUnit.GB.parseToBytes("0"))
        assertEquals(-5L, FileSizeUnit.MB.parseToBytes("-5"))
        assertEquals(0L, FileSizeUnit.GB.parseToBytes("-1.5"))
        assertNull(FileSizeUnit.GB.parseToBytes("99999999999999999"))
    }

    @Test
    fun `fromBytes picks largest exact binary unit`() {
        assertEquals("2" to FileSizeUnit.GB, FileSizeUnit.fromBytes(2L * 1024L * 1024L * 1024L))
        assertEquals("500" to FileSizeUnit.MB, FileSizeUnit.fromBytes(500L * 1024L * 1024L))
        assertEquals("512" to FileSizeUnit.KB, FileSizeUnit.fromBytes(512L * 1024L))
    }

    @Test
    fun `fromBytes formats non exact values cleanly and handles non positive`() {
        assertEquals("1.4" to FileSizeUnit.GB, FileSizeUnit.fromBytes(1_500_000_000L))
        assertEquals("" to FileSizeUnit.GB, FileSizeUnit.fromBytes(0L))
        assertEquals("" to FileSizeUnit.GB, FileSizeUnit.fromBytes(-1024L))
    }

    @Test
    fun `parseToBytes allows exact max unit boundary and rejects one above`() {
        val maxUnits = Long.MAX_VALUE / FileSizeUnit.GB.bytesPerUnit
        assertEquals(
            maxUnits * FileSizeUnit.GB.bytesPerUnit,
            FileSizeUnit.GB.parseToBytes(maxUnits.toString()),
        )
        assertNull(FileSizeUnit.GB.parseToBytes((maxUnits + 1).toString()))
    }

    @Test
    fun `parseToBytes rejects non-finite and oversized decimal inputs`() {
        assertNull(FileSizeUnit.GB.parseToBytes("NaN"))
        assertNull(FileSizeUnit.GB.parseToBytes("Infinity"))
        assertNull(FileSizeUnit.GB.parseToBytes("-Infinity"))
        assertNull(FileSizeUnit.GB.parseToBytes("1e30"))
    }

    @Test
    fun `parseToBytes handles zero decimal and tiny positive decimals`() {
        assertEquals(0L, FileSizeUnit.GB.parseToBytes("0.0"))
        assertEquals(1L, FileSizeUnit.KB.parseToBytes("0.0001"))
    }

    @Test
    fun `fromBytes handles sub-hundredth rounding and leading-zero hundredths`() {
        assertEquals("1" to FileSizeUnit.KB, FileSizeUnit.fromBytes(1L))
        assertEquals("1" to FileSizeUnit.MB, FileSizeUnit.fromBytes(1024L * 1024L + 1L))
        assertEquals("1.05" to FileSizeUnit.MB, FileSizeUnit.fromBytes(1024L * 1024L + 52_000L))
    }
}
