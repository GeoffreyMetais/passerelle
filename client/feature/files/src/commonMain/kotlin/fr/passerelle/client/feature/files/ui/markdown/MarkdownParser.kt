package fr.passerelle.client.feature.files.ui.markdown

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val inlines: List<MarkdownInline>) : MarkdownBlock
    data class Paragraph(val inlines: List<MarkdownInline>) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
    data class MermaidDiagram(val source: String) : MarkdownBlock
    data class BlockQuote(val inlines: List<MarkdownInline>) : MarkdownBlock
    data class BulletList(val items: List<List<MarkdownInline>>) : MarkdownBlock
    data class OrderedList(val items: List<Pair<Int, List<MarkdownInline>>>) : MarkdownBlock
    data class TaskList(val items: List<Pair<Boolean, List<MarkdownInline>>>) : MarkdownBlock
    data class Table(
        val headers: List<List<MarkdownInline>>,
        val rows: List<List<List<MarkdownInline>>>,
    ) : MarkdownBlock
    data object ThematicBreak : MarkdownBlock
}

sealed interface MarkdownInline {
    data class Text(val text: String) : MarkdownInline
    data class Bold(val text: String) : MarkdownInline
    data class Italic(val text: String) : MarkdownInline
    data class Strikethrough(val text: String) : MarkdownInline
    data class Code(val text: String) : MarkdownInline
    data class Link(val label: String, val url: String) : MarkdownInline
}

private val HEADING_REGEX = Regex("""^(#{1,6})\s+(.*)$""")
private val THEMATIC_BREAK_REGEX = Regex("""^\s*([-*_])(?:\s*\1){2,}\s*$""")
private val FENCE_START_REGEX = Regex("""^(`{3,}|~{3,})\s*([A-Za-z0-9_+#.-]*)\s*$""")
private val TASK_ITEM_REGEX = Regex("""^\s*[-*+]\s+\[([ xX])]\s+(.*)$""")
private val BULLET_ITEM_REGEX = Regex("""^\s*[-*+]\s+(.*)$""")
private val ORDERED_ITEM_REGEX = Regex("""^\s*(\d+)\.\s+(.*)$""")
private val BLOCKQUOTE_REGEX = Regex("""^\s*>\s?(.*)$""")
private val TABLE_SEPARATOR_REGEX = Regex("""^\s*\|?(?:\s*:?-{3,}:?\s*\|)+\s*:?-{3,}:?\s*\|?\s*$""")

fun parseMarkdown(source: String): List<MarkdownBlock> {
    val normalized = source.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var index = 0

    while (index < lines.size) {
        val line = lines[index]
        if (line.isBlank()) {
            index++
            continue
        }

        // Fenced code block (or Mermaid diagram)
        val fenceMatch = FENCE_START_REGEX.matchEntire(line.trimEnd())
        if (fenceMatch != null) {
            val fenceToken = fenceMatch.groupValues[1]
            val language = fenceMatch.groupValues[2].ifBlank { null }
            val fenceChar = fenceToken.first()
            val fenceLen = fenceToken.length
            val codeLines = mutableListOf<String>()
            index++
            while (index < lines.size) {
                val candidate = lines[index].trimEnd()
                if (candidate.length >= fenceLen && candidate.all { it == fenceChar }) {
                    index++
                    break
                }
                codeLines.add(lines[index])
                index++
            }
            val code = codeLines.joinToString("\n")
            if (language.equals("mermaid", ignoreCase = true)) {
                blocks.add(MarkdownBlock.MermaidDiagram(source = code))
            } else {
                blocks.add(MarkdownBlock.CodeBlock(language = language, code = code))
            }
            continue
        }

        // Thematic break
        if (THEMATIC_BREAK_REGEX.matches(line)) {
            blocks.add(MarkdownBlock.ThematicBreak)
            index++
            continue
        }

        // ATX heading
        val headingMatch = HEADING_REGEX.matchEntire(line)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val text = headingMatch.groupValues[2].trimEnd().trimEnd('#').trimEnd()
            blocks.add(MarkdownBlock.Heading(level = level, inlines = parseInlines(text)))
            index++
            continue
        }

        // GFM pipe table
        if (line.contains('|') && index + 1 < lines.size && TABLE_SEPARATOR_REGEX.matches(lines[index + 1])) {
            val headers = splitTableRow(line).map(::parseInlines)
            index += 2
            val rows = mutableListOf<List<List<MarkdownInline>>>()
            while (index < lines.size && lines[index].isNotBlank() && lines[index].contains('|')) {
                val cells = splitTableRow(lines[index]).map(::parseInlines)
                rows.add(cells)
                index++
            }
            blocks.add(MarkdownBlock.Table(headers = headers, rows = rows))
            continue
        }

        // Blockquote
        if (BLOCKQUOTE_REGEX.matches(line)) {
            val quoteLines = mutableListOf<String>()
            while (index < lines.size) {
                val qMatch = BLOCKQUOTE_REGEX.matchEntire(lines[index]) ?: break
                quoteLines.add(qMatch.groupValues[1])
                index++
            }
            blocks.add(MarkdownBlock.BlockQuote(parseInlines(quoteLines.joinToString(" "))))
            continue
        }

        // Task list
        if (TASK_ITEM_REGEX.matches(line)) {
            val items = mutableListOf<Pair<Boolean, List<MarkdownInline>>>()
            while (index < lines.size) {
                val tMatch = TASK_ITEM_REGEX.matchEntire(lines[index]) ?: break
                val checked = tMatch.groupValues[1].equals("x", ignoreCase = true)
                items.add(checked to parseInlines(tMatch.groupValues[2]))
                index++
            }
            blocks.add(MarkdownBlock.TaskList(items))
            continue
        }

        // Unordered bullet list
        if (BULLET_ITEM_REGEX.matches(line)) {
            val items = mutableListOf<List<MarkdownInline>>()
            while (index < lines.size) {
                if (TASK_ITEM_REGEX.matches(lines[index])) break
                val bMatch = BULLET_ITEM_REGEX.matchEntire(lines[index]) ?: break
                items.add(parseInlines(bMatch.groupValues[1]))
                index++
            }
            blocks.add(MarkdownBlock.BulletList(items))
            continue
        }

        // Ordered list
        if (ORDERED_ITEM_REGEX.matches(line)) {
            val items = mutableListOf<Pair<Int, List<MarkdownInline>>>()
            while (index < lines.size) {
                val oMatch = ORDERED_ITEM_REGEX.matchEntire(lines[index]) ?: break
                val number = oMatch.groupValues[1].toIntOrNull() ?: (items.size + 1)
                items.add(number to parseInlines(oMatch.groupValues[2]))
                index++
            }
            blocks.add(MarkdownBlock.OrderedList(items))
            continue
        }

        // Paragraph (collect consecutive plain lines)
        val paragraphLines = mutableListOf<String>()
        while (index < lines.size) {
            val current = lines[index]
            if (
                current.isBlank() ||
                FENCE_START_REGEX.matches(current.trimEnd()) ||
                THEMATIC_BREAK_REGEX.matches(current) ||
                HEADING_REGEX.matches(current) ||
                BLOCKQUOTE_REGEX.matches(current) ||
                TASK_ITEM_REGEX.matches(current) ||
                BULLET_ITEM_REGEX.matches(current) ||
                ORDERED_ITEM_REGEX.matches(current) ||
                (current.contains('|') && index + 1 < lines.size && TABLE_SEPARATOR_REGEX.matches(lines[index + 1]))
            ) {
                break
            }
            paragraphLines.add(current.trimEnd())
            index++
        }
        if (paragraphLines.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(parseInlines(paragraphLines.joinToString("\n"))))
        }
    }

    return blocks
}

private fun splitTableRow(line: String): List<String> {
    val trimmed = line.trim().removePrefix("|").removeSuffix("|")
    return trimmed.split('|').map { it.trim() }
}

private fun isSafeLinkUrl(url: String): Boolean {
    val lower = url.trim().lowercase()
    return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:")
}

internal fun parseInlines(text: String): List<MarkdownInline> {
    if (text.isEmpty()) return emptyList()
    val result = mutableListOf<MarkdownInline>()
    val plain = StringBuilder()

    fun flushPlain() {
        if (plain.isNotEmpty()) {
            result.add(MarkdownInline.Text(plain.toString()))
            plain.clear()
        }
    }

    var i = 0
    val n = text.length
    while (i < n) {
        // Inline code: `...`
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                flushPlain()
                result.add(MarkdownInline.Code(text.substring(i + 1, end)))
                i = end + 1
                continue
            }
        }

        // Link: [label](url)
        if (text[i] == '[') {
            val closeBracket = text.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = text.substring(i + 1, closeBracket)
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (isSafeLinkUrl(url)) {
                        flushPlain()
                        result.add(MarkdownInline.Link(label = label, url = url))
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }

        // Bold: **...** or __...__
        if (i + 1 < n && ((text[i] == '*' && text[i + 1] == '*') || (text[i] == '_' && text[i + 1] == '_'))) {
            val delim = text.substring(i, i + 2)
            val end = text.indexOf(delim, i + 2)
            if (end > i + 2) {
                flushPlain()
                result.add(MarkdownInline.Bold(text.substring(i + 2, end)))
                i = end + 2
                continue
            }
        }

        // Strikethrough: ~~...~~
        if (i + 1 < n && text[i] == '~' && text[i + 1] == '~') {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                flushPlain()
                result.add(MarkdownInline.Strikethrough(text.substring(i + 2, end)))
                i = end + 2
                continue
            }
        }

        // Italic: *...*
        if (text[i] == '*') {
            val end = text.indexOf('*', i + 1)
            if (end > i + 1) {
                flushPlain()
                result.add(MarkdownInline.Italic(text.substring(i + 1, end)))
                i = end + 1
                continue
            }
        }

        plain.append(text[i])
        i++
    }
    flushPlain()
    return result
}
