package fr.passerelle.client.core.domain.model

import kotlin.math.roundToLong

enum class FileSizeUnit(val bytesPerUnit: Long) {
    KB(1024L),
    MB(1024L * 1024L),
    GB(1024L * 1024L * 1024L),
    ;

    fun parseToBytes(input: String): Long? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        trimmed.toLongOrNull()?.let { asLong ->
            if (asLong <= 0L) return asLong
            if (asLong > Long.MAX_VALUE / bytesPerUnit) return null
            return asLong * bytesPerUnit
        }

        val asDouble = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        if (!asDouble.isFinite()) return null
        if (asDouble <= 0.0) return 0L

        val scaled = asDouble * bytesPerUnit.toDouble()
        if (!scaled.isFinite() || scaled > Long.MAX_VALUE.toDouble()) return null
        return scaled.roundToLong().coerceAtLeast(1L)
    }

    companion object {
        val DEFAULT: FileSizeUnit = GB

        fun fromBytes(bytes: Long): Pair<String, FileSizeUnit> {
            if (bytes <= 0L) return "" to DEFAULT

            val descending = listOf(GB, MB, KB)
            for (unit in descending) {
                if (bytes >= unit.bytesPerUnit && bytes % unit.bytesPerUnit == 0L) {
                    return (bytes / unit.bytesPerUnit).toString() to unit
                }
            }

            val unit = descending.firstOrNull { bytes >= it.bytesPerUnit } ?: KB
            val roundedHundredths = ((bytes.toDouble() / unit.bytesPerUnit.toDouble()) * 100.0).roundToLong()
            val whole = roundedHundredths / 100L
            val frac = roundedHundredths % 100L
            val text = when {
                whole == 0L && frac == 0L -> "1"
                frac == 0L -> whole.toString()
                frac % 10L == 0L -> "$whole.${frac / 10L}"
                else -> "$whole.${frac.toString().padStart(2, '0')}"
            }
            return text to unit
        }
    }
}
