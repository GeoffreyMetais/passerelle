package fr.passerelle.client.feature.files.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

/**
 * Normalizes a single character for case-insensitive and accent/diacritic-insensitive matching.
 * Returns null for Unicode combining diacritical marks so they are ignored in the normalized form.
 */
private fun foldSearchChar(ch: Char): String? {
    if (ch in '\u0300'..'\u036F') return null
    return when (ch.lowercaseChar()) {
        'à', 'á', 'â', 'ã', 'ä', 'å', 'ā', 'ă', 'ą' -> "a"
        'ç', 'ć', 'ĉ', 'ċ', 'č' -> "c"
        'ď', 'đ' -> "d"
        'è', 'é', 'ê', 'ë', 'ē', 'ĕ', 'ė', 'ę', 'ě' -> "e"
        'ĝ', 'ğ', 'ġ', 'ģ' -> "g"
        'ĥ', 'ħ' -> "h"
        'ì', 'í', 'î', 'ï', 'ĩ', 'ī', 'ĭ', 'į', 'ı' -> "i"
        'ĵ' -> "j"
        'ķ' -> "k"
        'ĺ', 'ļ', 'ľ', 'ŀ', 'ł' -> "l"
        'ñ', 'ń', 'ņ', 'ň' -> "n"
        'ò', 'ó', 'ô', 'õ', 'ö', 'ø', 'ō', 'ŏ', 'ő' -> "o"
        'ŕ', 'ŗ', 'ř' -> "r"
        'ś', 'ŝ', 'ş', 'š' -> "s"
        'ţ', 'ť', 'ŧ' -> "t"
        'ù', 'ú', 'û', 'ü', 'ũ', 'ū', 'ŭ', 'ů', 'ű', 'ų' -> "u"
        'ŵ' -> "w"
        'ý', 'ÿ', 'ŷ' -> "y"
        'ź', 'ż', 'ž' -> "z"
        'æ' -> "ae"
        'œ' -> "oe"
        'ß' -> "ss"
        else -> ch.lowercaseChar().toString()
    }
}

private fun normalizeWithIndexMap(input: String): Pair<String, IntArray> {
    val sb = StringBuilder(input.length)
    val indexMap = ArrayList<Int>(input.length)
    for (i in input.indices) {
        val folded = foldSearchChar(input[i]) ?: continue
        for (c in folded) {
            sb.append(c)
            indexMap.add(i)
        }
    }
    return sb.toString() to indexMap.toIntArray()
}

private fun normalizeToken(token: String): String {
    val sb = StringBuilder(token.length)
    for (ch in token) {
        val folded = foldSearchChar(ch) ?: continue
        sb.append(folded)
    }
    return sb.toString()
}

/**
 * Finds sorted, merged, non-overlapping inclusive character ranges in [text] matching
 * any whitespace-separated token in [query] (case-insensitive and accent-insensitive).
 * When a token contains '/', its sub-segments are matched individually against [text].
 */
internal fun findHighlightRanges(text: String, query: String): List<IntRange> {
    if (text.isEmpty() || query.isBlank()) return emptyList()
    val tokens = query
        .split(' ', '\t', '\n', '\r')
        .flatMap { raw -> if ('/' in raw) raw.split('/') else listOf(raw) }
        .map(::normalizeToken)
        .filter { it.isNotEmpty() }
        .distinct()
    if (tokens.isEmpty()) return emptyList()

    val (normalizedText, indexMap) = normalizeWithIndexMap(text)
    if (normalizedText.isEmpty()) return emptyList()

    val rawRanges = mutableListOf<IntRange>()
    for (token in tokens) {
        var searchStart = 0
        while (searchStart <= normalizedText.length - token.length) {
            val found = normalizedText.indexOf(token, startIndex = searchStart)
            if (found < 0) break
            val origStart = indexMap[found]
            val origEnd = indexMap[found + token.length - 1]
            rawRanges.add(origStart..origEnd)
            searchStart = found + token.length
        }
    }
    if (rawRanges.isEmpty()) return emptyList()

    rawRanges.sortWith(compareBy<IntRange> { it.first }.thenBy { it.last })
    val merged = mutableListOf<IntRange>()
    for (range in rawRanges) {
        val last = merged.lastOrNull()
        if (last != null && range.first <= last.last + 1) {
            merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
        } else {
            merged.add(range)
        }
    }
    return merged
}

internal fun buildHighlightedText(
    text: String,
    query: String,
    highlightBackground: Color,
    highlightForeground: Color,
): AnnotatedString {
    val ranges = findHighlightRanges(text, query)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (range in ranges) {
            addStyle(
                style = SpanStyle(
                    background = highlightBackground,
                    color = highlightForeground,
                    fontWeight = FontWeight.SemiBold,
                ),
                start = range.first,
                end = (range.last + 1).coerceAtMost(text.length),
            )
        }
    }
}
