package fr.passerelle.client.feature.files.ui.markdown

import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownParserTest {

    @Test
    fun `parses headings paragraphs and thematic breaks`() {
        val md = """
            # Main Title

            ## Sub Heading

            Hello world.

            ---

            Second paragraph.
        """.trimIndent()

        val blocks = parseMarkdown(md)

        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, listOf(MarkdownInline.Text("Main Title"))),
                MarkdownBlock.Heading(2, listOf(MarkdownInline.Text("Sub Heading"))),
                MarkdownBlock.Paragraph(listOf(MarkdownInline.Text("Hello world."))),
                MarkdownBlock.ThematicBreak,
                MarkdownBlock.Paragraph(listOf(MarkdownInline.Text("Second paragraph."))),
            ),
            blocks,
        )
    }

    @Test
    fun `parses inline formatting and safe links only`() {
        val md = "Use **bold**, *italic*, ~~old~~, `code`, [Passerelle](https://example.com) and [bad](javascript:alert(1))."

        val blocks = parseMarkdown(md)

        assertEquals(
            listOf(
                MarkdownBlock.Paragraph(
                    listOf(
                        MarkdownInline.Text("Use "),
                        MarkdownInline.Bold("bold"),
                        MarkdownInline.Text(", "),
                        MarkdownInline.Italic("italic"),
                        MarkdownInline.Text(", "),
                        MarkdownInline.Strikethrough("old"),
                        MarkdownInline.Text(", "),
                        MarkdownInline.Code("code"),
                        MarkdownInline.Text(", "),
                        MarkdownInline.Link("Passerelle", "https://example.com"),
                        MarkdownInline.Text(" and [bad](javascript:alert(1))."),
                    )
                )
            ),
            blocks,
        )
    }

    @Test
    fun `parses fenced code blocks preserving raw content`() {
        val md = """
            ```kotlin
            fun greet() = "**not bold**"
            ```
        """.trimIndent()

        val blocks = parseMarkdown(md)

        assertEquals(
            listOf(
                MarkdownBlock.CodeBlock(
                    language = "kotlin",
                    code = """fun greet() = "**not bold**"""",
                )
            ),
            blocks,
        )
    }

    @Test
    fun `parses bullet ordered task lists and blockquotes`() {
        val md = """
            > Important **note**

            - First item
            - Second `item`

            1. Step one
            2. Step two

            - [ ] Todo task
            - [x] Done task
        """.trimIndent()

        val blocks = parseMarkdown(md)

        assertEquals(
            listOf(
                MarkdownBlock.BlockQuote(
                    listOf(
                        MarkdownInline.Text("Important "),
                        MarkdownInline.Bold("note"),
                    )
                ),
                MarkdownBlock.BulletList(
                    listOf(
                        listOf(MarkdownInline.Text("First item")),
                        listOf(MarkdownInline.Text("Second "), MarkdownInline.Code("item")),
                    )
                ),
                MarkdownBlock.OrderedList(
                    listOf(
                        1 to listOf(MarkdownInline.Text("Step one")),
                        2 to listOf(MarkdownInline.Text("Step two")),
                    )
                ),
                MarkdownBlock.TaskList(
                    listOf(
                        false to listOf(MarkdownInline.Text("Todo task")),
                        true to listOf(MarkdownInline.Text("Done task")),
                    )
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `parses gfm pipe table and normalizes crlf`() {
        val md = "| Name | Value |\r\n| --- | --- |\r\n| **Key** | `42` |"

        val blocks = parseMarkdown(md)

        assertEquals(
            listOf(
                MarkdownBlock.Table(
                    headers = listOf(
                        listOf(MarkdownInline.Text("Name")),
                        listOf(MarkdownInline.Text("Value")),
                    ),
                    rows = listOf(
                        listOf(
                            listOf(MarkdownInline.Bold("Key")),
                            listOf(MarkdownInline.Code("42")),
                        )
                    ),
                )
            ),
            blocks,
        )
    }

    @Test
    fun `parses mermaid fenced blocks into MermaidDiagram case insensitively`() {
        val md = """
            ```mermaid
            graph TD
              A[Client] --> B[Backend]
            ```

            ```MERMAID
            sequenceDiagram
              Alice->>Bob: Hello
            ```
        """.trimIndent()

        val blocks = parseMarkdown(md)

        assertEquals(
            listOf(
                MarkdownBlock.MermaidDiagram("graph TD\n  A[Client] --> B[Backend]"),
                MarkdownBlock.MermaidDiagram("sequenceDiagram\n  Alice->>Bob: Hello"),
            ),
            blocks,
        )
    }
}
