import Testing
@testable import PasserellePresentation

@Suite("MarkdownParser")
struct MarkdownParserTests {
    @Test("Parses headings, paragraphs, and thematic breaks")
    func headingsParagraphsThematicBreaks() {
        let md = """
        # Main Title

        ## Sub Heading

        Hello world.

        ---

        Second paragraph.
        """

        let blocks = MarkdownParser.parse(md)
        #expect(blocks == [
            .heading(level: 1, inlines: [.text("Main Title")]),
            .heading(level: 2, inlines: [.text("Sub Heading")]),
            .paragraph(inlines: [.text("Hello world.")]),
            .thematicBreak,
            .paragraph(inlines: [.text("Second paragraph.")]),
        ])
    }

    @Test("Parses inline formatting and allows safe link schemes only")
    func inlineFormattingAndSafeLinks() {
        let md = "Use **bold**, *italic*, ~~old~~, `code`, [Passerelle](https://example.com) and [bad](javascript:alert(1))."
        let blocks = MarkdownParser.parse(md)

        #expect(blocks == [
            .paragraph(inlines: [
                .text("Use "),
                .bold("bold"),
                .text(", "),
                .italic("italic"),
                .text(", "),
                .strikethrough("old"),
                .text(", "),
                .code("code"),
                .text(", "),
                .link(label: "Passerelle", url: "https://example.com"),
                .text(" and [bad](javascript:alert(1))."),
            ])
        ])
    }

    @Test("Parses fenced code blocks and case-insensitive mermaid diagrams")
    func codeAndMermaidBlocks() {
        let md = """
        ```swift
        let x = "**not bold**"
        ```

        ```MERMAID
        graph TD
          A[Client] --> B[Backend]
        ```
        """

        let blocks = MarkdownParser.parse(md)
        #expect(blocks == [
            .codeBlock(language: "swift", code: "let x = \"**not bold**\""),
            .mermaidDiagram(source: "graph TD\n  A[Client] --> B[Backend]"),
        ])
    }

    @Test("Parses blockquotes, bullet, ordered, task lists, and GFM tables")
    func listsBlockquotesAndTables() {
        let md = """
        > Important **note**

        - First item
        - Second `item`

        1. Step one
        2. Step two

        - [ ] Todo task
        - [x] Done task

        | Name | Value |\r\n| --- | --- |\r\n| **Key** | `42` |
        """

        let blocks = MarkdownParser.parse(md)
        #expect(blocks == [
            .blockQuote(inlines: [.text("Important "), .bold("note")]),
            .bulletList(items: [
                [.text("First item")],
                [.text("Second "), .code("item")],
            ]),
            .orderedList(items: [
                OrderedListItem(number: 1, inlines: [.text("Step one")]),
                OrderedListItem(number: 2, inlines: [.text("Step two")]),
            ]),
            .taskList(items: [
                TaskListItem(isChecked: false, inlines: [.text("Todo task")]),
                TaskListItem(isChecked: true, inlines: [.text("Done task")]),
            ]),
            .table(
                headers: [[.text("Name")], [.text("Value")]],
                rows: [[[.bold("Key")], [.code("42")]]]
            ),
        ])
    }
}
