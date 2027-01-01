import Foundation

/// Supported client localization languages synchronized with KMP `strings.xml`.
public enum PasserelleLocale: String, Equatable, Hashable, Sendable, CaseIterable {
    case fr
    case en

    public static func resolve(from locale: Locale) -> PasserelleLocale {
        let languageCode = locale.language.languageCode?.identifier.lowercased()
            ?? locale.identifier.split(whereSeparator: { $0 == "_" || $0 == "-" }).first.map { String($0).lowercased() }
        if languageCode == "fr" {
            return .fr
        }
        return .en
    }

    public static func resolve(from identifier: String) -> PasserelleLocale {
        let prefix = identifier.split(whereSeparator: { $0 == "_" || $0 == "-" }).first.map { String($0).lowercased() }
        if prefix == "fr" {
            return .fr
        }
        return .en
    }
}

/// Thread-safe localization resolver backed by `fr.lproj` / `en.lproj` `Localizable.strings` in `Bundle.module`.
public enum PasserelleL10n: Sendable {
    private static let cache = StringsBundleCache()

    public static func string(
        forKey key: String,
        locale: Locale = .current,
        arguments: [any Sendable] = []
    ) -> String {
        let resolved = PasserelleLocale.resolve(from: locale)
        return string(forKey: key, locale: resolved.rawValue, arguments: arguments)
    }

    public static func string(
        forKey key: String,
        locale localeCode: String,
        arguments: [any Sendable] = []
    ) -> String {
        let resolved = PasserelleLocale.resolve(from: localeCode)
        let template = cache.value(forKey: key, locale: resolved)
            ?? (resolved != .en ? cache.value(forKey: key, locale: .en) : nil)
            ?? (resolved != .fr ? cache.value(forKey: key, locale: .fr) : nil)
            ?? key

        if arguments.isEmpty {
            return template
        }
        return formatTemplate(template, arguments: arguments)
    }

    internal static func parseStringsFile(_ content: String) -> [String: String] {
        var result: [String: String] = [:]
        var index = content.startIndex

        func skipWhitespaceAndComments() {
            while index < content.endIndex {
                let ch = content[index]
                if ch.isWhitespace {
                    index = content.index(after: index)
                    continue
                }
                if ch == "/" {
                    let next = content.index(after: index)
                    if next < content.endIndex {
                        if content[next] == "*" {
                            index = content.index(after: next)
                            while index < content.endIndex {
                                if content[index] == "*" {
                                    let afterStar = content.index(after: index)
                                    if afterStar < content.endIndex && content[afterStar] == "/" {
                                        index = content.index(after: afterStar)
                                        break
                                    }
                                }
                                index = content.index(after: index)
                            }
                            continue
                        }
                        if content[next] == "/" {
                            index = content.index(after: next)
                            while index < content.endIndex && content[index] != "\n" {
                                index = content.index(after: index)
                            }
                            continue
                        }
                    }
                }
                break
            }
        }

        func readQuotedString() -> String? {
            guard index < content.endIndex, content[index] == "\"" else {
                return nil
            }
            index = content.index(after: index)
            var buffer = ""
            while index < content.endIndex {
                let ch = content[index]
                if ch == "\"" {
                    index = content.index(after: index)
                    return buffer
                }
                if ch == "\\" {
                    let next = content.index(after: index)
                    guard next < content.endIndex else {
                        return nil
                    }
                    let esc = content[next]
                    switch esc {
                    case "n":
                        buffer.append("\n")
                    case "t":
                        buffer.append("\t")
                    case "r":
                        buffer.append("\r")
                    case "\\":
                        buffer.append("\\")
                    case "\"":
                        buffer.append("\"")
                    default:
                        buffer.append(esc)
                    }
                    index = content.index(after: next)
                    continue
                }
                buffer.append(ch)
                index = content.index(after: index)
            }
            return nil
        }

        while index < content.endIndex {
            skipWhitespaceAndComments()
            if index >= content.endIndex {
                break
            }
            guard let key = readQuotedString() else {
                index = content.index(after: index)
                continue
            }
            skipWhitespaceAndComments()
            guard index < content.endIndex, content[index] == "=" else {
                continue
            }
            index = content.index(after: index)
            skipWhitespaceAndComments()
            guard let value = readQuotedString() else {
                continue
            }
            skipWhitespaceAndComments()
            if index < content.endIndex && content[index] == ";" {
                index = content.index(after: index)
            }
            result[key] = value
        }

        return result
    }

    internal static func formatTemplate(_ template: String, arguments: [any Sendable]) -> String {
        var output = ""
        var index = template.startIndex
        var nextSequentialArg = 0

        while index < template.endIndex {
            let ch = template[index]
            if ch != "%" {
                output.append(ch)
                index = template.index(after: index)
                continue
            }

            let afterPercent = template.index(after: index)
            guard afterPercent < template.endIndex else {
                output.append(ch)
                break
            }

            if template[afterPercent] == "%" {
                output.append("%")
                index = template.index(after: afterPercent)
                continue
            }

            // Positional specifier: %<digits>$@ or %<digits>$lld or %<digits>$d or %<digits>$s
            var scan = afterPercent
            var digits = ""
            while scan < template.endIndex, template[scan].isASCII, template[scan].isNumber {
                digits.append(template[scan])
                scan = template.index(after: scan)
            }

            if !digits.isEmpty, scan < template.endIndex, template[scan] == "$" {
                let specStart = template.index(after: scan)
                if let (argIndex, endIndex) = matchFormatType(in: template, from: specStart, explicitIndex: Int(digits)) {
                    let zeroBased = argIndex - 1
                    if zeroBased >= 0 && zeroBased < arguments.count {
                        output.append(String(describing: arguments[zeroBased]))
                    }
                    index = endIndex
                    continue
                }
            }

            // Sequential specifier: %@, %lld, %d, %s
            if let (_, endIndex) = matchFormatType(in: template, from: afterPercent, explicitIndex: nil) {
                if nextSequentialArg < arguments.count {
                    output.append(String(describing: arguments[nextSequentialArg]))
                    nextSequentialArg += 1
                }
                index = endIndex
                continue
            }

            output.append(ch)
            index = afterPercent
        }

        return output
    }

    private static func matchFormatType(
        in template: String,
        from start: String.Index,
        explicitIndex: Int?
    ) -> (Int, String.Index)? {
        guard start < template.endIndex else {
            return nil
        }
        let remainder = template[start...]
        if remainder.hasPrefix("@") {
            return (explicitIndex ?? 0, template.index(after: start))
        }
        if remainder.hasPrefix("lld") {
            return (explicitIndex ?? 0, template.index(start, offsetBy: 3))
        }
        if remainder.hasPrefix("ld") {
            return (explicitIndex ?? 0, template.index(start, offsetBy: 2))
        }
        if remainder.hasPrefix("d") || remainder.hasPrefix("s") {
            return (explicitIndex ?? 0, template.index(after: start))
        }
        return nil
    }
}

private final class StringsBundleCache: @unchecked Sendable {
    private let lock = NSLock()
    private var tables: [PasserelleLocale: [String: String]] = [:]

    func value(forKey key: String, locale: PasserelleLocale) -> String? {
        let table = loadTable(for: locale)
        return table[key]
    }

    private func loadTable(for locale: PasserelleLocale) -> [String: String] {
        lock.lock()
        if let cached = tables[locale] {
            lock.unlock()
            return cached
        }
        lock.unlock()

        let loaded = readStringsTable(for: locale)

        lock.lock()
        if let existing = tables[locale] {
            lock.unlock()
            return existing
        }
        tables[locale] = loaded
        lock.unlock()
        return loaded
    }

    private func readStringsTable(for locale: PasserelleLocale) -> [String: String] {
        let lproj = "\(locale.rawValue).lproj"
        let candidates: [URL?] = [
            Bundle.module.url(forResource: "Localizable", withExtension: "strings", subdirectory: lproj),
            Bundle.module.resourceURL?.appendingPathComponent(lproj).appendingPathComponent("Localizable.strings"),
            Bundle.module.bundleURL.appendingPathComponent(lproj).appendingPathComponent("Localizable.strings"),
        ]

        for candidate in candidates {
            guard let url = candidate,
                  let data = try? Data(contentsOf: url),
                  let content = String(data: data, encoding: .utf8)
            else {
                continue
            }
            let parsed = PasserelleL10n.parseStringsFile(content)
            if !parsed.isEmpty {
                return parsed
            }
        }
        return [:]
    }
}
