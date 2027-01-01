import Foundation

/// Single ordered list item with explicit item number and inline spans.
public struct OrderedListItem: Equatable, Hashable, Sendable {
    public let number: Int
    public let inlines: [MarkdownInline]

    public init(number: Int, inlines: [MarkdownInline]) {
        self.number = number
        self.inlines = inlines
    }
}

/// Single task list item with checkbox completion state and inline spans.
public struct TaskListItem: Equatable, Hashable, Sendable {
    public let isChecked: Bool
    public let inlines: [MarkdownInline]

    public init(isChecked: Bool, inlines: [MarkdownInline]) {
        self.isChecked = isChecked
        self.inlines = inlines
    }
}

/// Block-level Markdown AST nodes matching KMP `MarkdownParser.kt`.
public enum MarkdownBlock: Equatable, Hashable, Sendable {
    case heading(level: Int, inlines: [MarkdownInline])
    case paragraph(inlines: [MarkdownInline])
    case codeBlock(language: String?, code: String)
    case mermaidDiagram(source: String)
    case blockQuote(inlines: [MarkdownInline])
    case bulletList(items: [[MarkdownInline]])
    case orderedList(items: [OrderedListItem])
    case taskList(items: [TaskListItem])
    case table(headers: [[MarkdownInline]], rows: [[[MarkdownInline]]])
    case thematicBreak
}

/// Inline Markdown AST spans matching KMP `MarkdownParser.kt`.
public enum MarkdownInline: Equatable, Hashable, Sendable {
    case text(String)
    case bold(String)
    case italic(String)
    case strikethrough(String)
    case code(String)
    case link(label: String, url: String)
}

/// Pure Swift Markdown block and inline parser synchronized 1:1 with KMP `MarkdownParser.kt`.
public enum MarkdownParser: Sendable {
    private static let headingRegex = try? NSRegularExpression(pattern: #"^(#{1,6})\s+(.*)$"#)
    private static let thematicBreakRegex = try? NSRegularExpression(pattern: #"^\s*([-*_])(?:\s*\1){2,}\s*$"#)
    private static let fenceStartRegex = try? NSRegularExpression(pattern: #"^(`{3,}|~{3,})\s*([A-Za-z0-9_+#.-]*)\s*$"#)
    private static let taskItemRegex = try? NSRegularExpression(pattern: #"^\s*[-*+]\s+\[([ xX])\]\s+(.*)$"#)
    private static let bulletItemRegex = try? NSRegularExpression(pattern: #"^\s*[-*+]\s+(.*)$"#)
    private static let orderedItemRegex = try? NSRegularExpression(pattern: #"^\s*(\d+)\.\s+(.*)$"#)
    private static let blockquoteRegex = try? NSRegularExpression(pattern: #"^\s*>\s?(.*)$"#)
    private static let tableSeparatorRegex = try? NSRegularExpression(
        pattern: #"^\s*\|?(?:\s*:?-{3,}:?\s*\|)+\s*:?-{3,}:?\s*\|?\s*$"#
    )

    public static func parse(_ source: String) -> [MarkdownBlock] {
        let normalized = source
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        let lines = normalized.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
        var blocks: [MarkdownBlock] = []
        var index = 0

        while index < lines.count {
            let line = lines[index]
            if isBlank(line) {
                index += 1
                continue
            }

            // Fenced code block (or Mermaid diagram)
            if let fenceMatch = matchCaptures(trimTrailingWhitespace(line), regex: fenceStartRegex) {
                let fenceToken = fenceMatch[1]
                let rawLanguage = fenceMatch.count > 2 ? fenceMatch[2] : ""
                let language: String? = isBlank(rawLanguage) ? nil : rawLanguage
                if let fenceChar = fenceToken.first {
                    let fenceLen = fenceToken.count
                    var codeLines: [String] = []
                    index += 1
                    while index < lines.count {
                        let candidate = trimTrailingWhitespace(lines[index])
                        if candidate.count >= fenceLen && candidate.allSatisfy({ $0 == fenceChar }) {
                            index += 1
                            break
                        }
                        codeLines.append(lines[index])
                        index += 1
                    }
                    let code = codeLines.joined(separator: "\n")
                    if language?.lowercased() == "mermaid" {
                        blocks.append(.mermaidDiagram(source: code))
                    } else {
                        blocks.append(.codeBlock(language: language, code: code))
                    }
                    continue
                }
            }

            // Thematic break
            if matches(line, regex: thematicBreakRegex) {
                blocks.append(.thematicBreak)
                index += 1
                continue
            }

            // ATX heading
            if let headingMatch = matchCaptures(line, regex: headingRegex) {
                let level = headingMatch[1].count
                let stripped = trimTrailingHashesAndWhitespace(headingMatch[2])
                blocks.append(.heading(level: level, inlines: parseInlines(stripped)))
                index += 1
                continue
            }

            // GFM pipe table
            if line.contains("|"),
               index + 1 < lines.count,
               matches(lines[index + 1], regex: tableSeparatorRegex) {
                let headers = splitTableRow(line).map(parseInlines)
                index += 2
                var rows: [[[MarkdownInline]]] = []
                while index < lines.count && !isBlank(lines[index]) && lines[index].contains("|") {
                    let cells = splitTableRow(lines[index]).map(parseInlines)
                    rows.append(cells)
                    index += 1
                }
                blocks.append(.table(headers: headers, rows: rows))
                continue
            }

            // Blockquote
            if matches(line, regex: blockquoteRegex) {
                var quoteLines: [String] = []
                while index < lines.count,
                      let qMatch = matchCaptures(lines[index], regex: blockquoteRegex) {
                    quoteLines.append(qMatch[1])
                    index += 1
                }
                blocks.append(.blockQuote(inlines: parseInlines(quoteLines.joined(separator: " "))))
                continue
            }

            // Task list
            if matches(line, regex: taskItemRegex) {
                var items: [TaskListItem] = []
                while index < lines.count,
                      let tMatch = matchCaptures(lines[index], regex: taskItemRegex) {
                    let checked = tMatch[1].lowercased() == "x"
                    items.append(TaskListItem(isChecked: checked, inlines: parseInlines(tMatch[2])))
                    index += 1
                }
                blocks.append(.taskList(items: items))
                continue
            }

            // Unordered bullet list
            if matches(line, regex: bulletItemRegex) {
                var items: [[MarkdownInline]] = []
                while index < lines.count {
                    if matches(lines[index], regex: taskItemRegex) {
                        break
                    }
                    guard let bMatch = matchCaptures(lines[index], regex: bulletItemRegex) else {
                        break
                    }
                    items.append(parseInlines(bMatch[1]))
                    index += 1
                }
                blocks.append(.bulletList(items: items))
                continue
            }

            // Ordered list
            if matches(line, regex: orderedItemRegex) {
                var items: [OrderedListItem] = []
                while index < lines.count,
                      let oMatch = matchCaptures(lines[index], regex: orderedItemRegex) {
                    let number = Int(oMatch[1]) ?? (items.count + 1)
                    items.append(OrderedListItem(number: number, inlines: parseInlines(oMatch[2])))
                    index += 1
                }
                blocks.append(.orderedList(items: items))
                continue
            }

            // Paragraph
            var paragraphLines: [String] = []
            while index < lines.count {
                let current = lines[index]
                if isBlank(current) ||
                    matches(trimTrailingWhitespace(current), regex: fenceStartRegex) ||
                    matches(current, regex: thematicBreakRegex) ||
                    matches(current, regex: headingRegex) ||
                    matches(current, regex: blockquoteRegex) ||
                    matches(current, regex: taskItemRegex) ||
                    matches(current, regex: bulletItemRegex) ||
                    matches(current, regex: orderedItemRegex) ||
                    (current.contains("|") && index + 1 < lines.count && matches(lines[index + 1], regex: tableSeparatorRegex)) {
                    break
                }
                paragraphLines.append(trimTrailingWhitespace(current))
                index += 1
            }
            if !paragraphLines.isEmpty {
                blocks.append(.paragraph(inlines: parseInlines(paragraphLines.joined(separator: "\n"))))
            }
        }

        return blocks
    }

    public static func parseInlines(_ text: String) -> [MarkdownInline] {
        guard !text.isEmpty else {
            return []
        }

        var result: [MarkdownInline] = []
        var plain = ""

        func flushPlain() {
            if !plain.isEmpty {
                result.append(.text(plain))
                plain.removeAll(keepingCapacity: true)
            }
        }

        let chars = Array(text)
        let count = chars.count
        var i = 0

        while i < count {
            // Inline code: `...`
            if chars[i] == "`" {
                if let end = findChar("`", in: chars, from: i + 1), end > i + 1 {
                    flushPlain()
                    result.append(.code(String(chars[(i + 1)..<end])))
                    i = end + 1
                    continue
                }
            }

            // Link: [label](url)
            if chars[i] == "[" {
                if let closeBracket = findChar("]", in: chars, from: i + 1),
                   closeBracket > i + 1,
                   closeBracket + 1 < count,
                   chars[closeBracket + 1] == "(",
                   let closeParen = findChar(")", in: chars, from: closeBracket + 2),
                   closeParen > closeBracket + 2 {
                    let label = String(chars[(i + 1)..<closeBracket])
                    let url = String(chars[(closeBracket + 2)..<closeParen])
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                    if isSafeLinkUrl(url) {
                        flushPlain()
                        result.append(.link(label: label, url: url))
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Bold: **...** or __...__
            if i + 1 < count,
               ((chars[i] == "*" && chars[i + 1] == "*") || (chars[i] == "_" && chars[i + 1] == "_")) {
                let delim = chars[i]
                if let end = findDoubleChar(delim, in: chars, from: i + 2), end > i + 2 {
                    flushPlain()
                    result.append(.bold(String(chars[(i + 2)..<end])))
                    i = end + 2
                    continue
                }
            }

            // Strikethrough: ~~...~~
            if i + 1 < count, chars[i] == "~", chars[i + 1] == "~" {
                if let end = findDoubleChar("~", in: chars, from: i + 2), end > i + 2 {
                    flushPlain()
                    result.append(.strikethrough(String(chars[(i + 2)..<end])))
                    i = end + 2
                    continue
                }
            }

            // Italic: *...*
            if chars[i] == "*" {
                if let end = findChar("*", in: chars, from: i + 1), end > i + 1 {
                    flushPlain()
                    result.append(.italic(String(chars[(i + 1)..<end])))
                    i = end + 1
                    continue
                }
            }

            plain.append(chars[i])
            i += 1
        }

        flushPlain()
        return result
    }

    private static func splitTableRow(_ line: String) -> [String] {
        var trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("|") {
            trimmed.removeFirst()
        }
        if trimmed.hasSuffix("|") {
            trimmed.removeLast()
        }
        return trimmed
            .split(separator: "|", omittingEmptySubsequences: false)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
    }

    private static func isSafeLinkUrl(_ url: String) -> Bool {
        let lower = url.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return lower.hasPrefix("https://") || lower.hasPrefix("http://") || lower.hasPrefix("mailto:")
    }

    private static func isBlank(_ line: String) -> Bool {
        line.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private static func trimTrailingWhitespace(_ line: String) -> String {
        var end = line.endIndex
        while end > line.startIndex {
            let prev = line.index(before: end)
            if line[prev].isWhitespace {
                end = prev
            } else {
                break
            }
        }
        return String(line[..<end])
    }

    private static func trimTrailingHashesAndWhitespace(_ text: String) -> String {
        var end = text.endIndex
        while end > text.startIndex {
            let prev = text.index(before: end)
            if text[prev].isWhitespace {
                end = prev
            } else {
                break
            }
        }
        while end > text.startIndex {
            let prev = text.index(before: end)
            if text[prev] == "#" {
                end = prev
            } else {
                break
            }
        }
        while end > text.startIndex {
            let prev = text.index(before: end)
            if text[prev].isWhitespace {
                end = prev
            } else {
                break
            }
        }
        return String(text[..<end])
    }

    private static func findChar(_ target: Character, in chars: [Character], from start: Int) -> Int? {
        var i = start
        while i < chars.count {
            if chars[i] == target {
                return i
            }
            i += 1
        }
        return nil
    }

    private static func findDoubleChar(_ target: Character, in chars: [Character], from start: Int) -> Int? {
        var i = start
        while i + 1 < chars.count {
            if chars[i] == target && chars[i + 1] == target {
                return i
            }
            i += 1
        }
        return nil
    }

    private static func matches(_ line: String, regex: NSRegularExpression?) -> Bool {
        guard let regex else { return false }
        let nsLine = line as NSString
        let range = NSRange(location: 0, length: nsLine.length)
        return regex.firstMatch(in: line, range: range) != nil
    }

    private static func matchCaptures(_ line: String, regex: NSRegularExpression?) -> [String]? {
        guard let regex else { return nil }
        let nsLine = line as NSString
        let range = NSRange(location: 0, length: nsLine.length)
        guard let match = regex.firstMatch(in: line, range: range) else {
            return nil
        }
        var captures: [String] = []
        captures.reserveCapacity(match.numberOfRanges)
        for idx in 0..<match.numberOfRanges {
            let r = match.range(at: idx)
            if r.location != NSNotFound {
                captures.append(nsLine.substring(with: r))
            } else {
                captures.append("")
            }
        }
        return captures
    }
}
