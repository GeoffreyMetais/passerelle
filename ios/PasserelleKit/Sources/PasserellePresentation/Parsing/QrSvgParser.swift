import Foundation

/// Single filled module rectangle extracted from an SVG QR code.
public struct QrRect: Equatable, Hashable, Sendable {
    public let x: Double
    public let y: Double
    public let width: Double
    public let height: Double

    public init(x: Double, y: Double, width: Double, height: Double) {
        self.x = x
        self.y = y
        self.width = width
        self.height = height
    }
}

/// Parsed QR vector geometry ready for SwiftUI `Canvas` rendering.
public struct SvgQrData: Equatable, Hashable, Sendable {
    public let width: Double
    public let height: Double
    public let rects: [QrRect]

    public init(width: Double, height: Double, rects: [QrRect]) {
        self.width = width
        self.height = height
        self.rects = rects
    }
}

/// Multiplatform QR SVG parser supporting both `<rect>` modules and Rust `qrcode` `<path>` subpaths.
public enum QrSvgParser: Sendable {
    private static let viewBoxRegex = try? NSRegularExpression(pattern: #"viewBox\s*=\s*"([^"]+)""#)
    private static let rectTagRegex = try? NSRegularExpression(pattern: #"<rect\b([^>]*)/?>"#)
    private static let pathDRegex = try? NSRegularExpression(pattern: #"<path\b[^>]*\bd\s*=\s*"([^"]+)""#)
    private static let attrRegex = try? NSRegularExpression(pattern: #"(\w+)\s*=\s*"([^"]+)""#)
    private static let subpathRectRegex = try? NSRegularExpression(
        pattern: #"(-?[\d.]+)[\s,]+(-?[\d.]+)h(-?[\d.]+)v(-?[\d.]+)"#
    )

    public static func parse(_ svg: String) -> SvgQrData? {
        let viewBoxValues = firstCapture(in: svg, regex: viewBoxRegex)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: { $0.isWhitespace || $0 == "," })
            .compactMap { Double($0) }

        let width = (viewBoxValues?.count ?? 0) >= 3 ? (viewBoxValues?[2] ?? 29.0) : 29.0
        let height = (viewBoxValues?.count ?? 0) >= 4 ? (viewBoxValues?[3] ?? 29.0) : 29.0

        var rects: [QrRect] = []
        for attrsRaw in allCaptures(in: svg, regex: rectTagRegex) {
            let attrs = parseAttributes(attrsRaw)
            if let fill = attrs["fill"]?.lowercased(),
               fill == "#fff" || fill == "#ffffff" || fill == "white" || fill == "none" {
                continue
            }
            guard let xStr = attrs["x"], let x = Double(xStr),
                  let yStr = attrs["y"], let y = Double(yStr),
                  let wStr = attrs["width"], let w = Double(wStr),
                  let hStr = attrs["height"], let h = Double(hStr)
            else {
                continue
            }
            if w >= width * 0.9 && h >= height * 0.9 {
                continue
            }
            rects.append(QrRect(x: x, y: y, width: w, height: h))
        }

        var pathRects: [QrRect] = []
        for pathD in allCaptures(in: svg, regex: pathDRegex) {
            pathRects.append(contentsOf: parsePathRects(pathD, canvasWidth: width, canvasHeight: height))
        }

        let allRects = rects + pathRects
        guard !allRects.isEmpty else {
            return nil
        }
        return SvgQrData(width: width, height: height, rects: allRects)
    }

    public static func parsePathRects(
        _ d: String,
        canvasWidth: Double,
        canvasHeight: Double
    ) -> [QrRect] {
        guard let regex = subpathRectRegex else {
            return []
        }
        let subpaths = d.split(whereSeparator: { $0 == "M" || $0 == "m" })
        var results: [QrRect] = []
        for rawSubpath in subpaths {
            let subpath = String(rawSubpath)
            if subpath.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                continue
            }
            let nsSubpath = subpath as NSString
            let fullRange = NSRange(location: 0, length: nsSubpath.length)
            guard let match = regex.firstMatch(in: subpath, range: fullRange),
                  match.numberOfRanges >= 5
            else {
                continue
            }
            guard let x = Double(nsSubpath.substring(with: match.range(at: 1))),
                  let y = Double(nsSubpath.substring(with: match.range(at: 2))),
                  let rawW = Double(nsSubpath.substring(with: match.range(at: 3))),
                  let rawH = Double(nsSubpath.substring(with: match.range(at: 4)))
            else {
                continue
            }
            let w = abs(rawW)
            let h = abs(rawH)
            if w <= 0.0 || h <= 0.0 {
                continue
            }
            if w >= canvasWidth * 0.9 && h >= canvasHeight * 0.9 {
                continue
            }
            results.append(QrRect(x: x, y: y, width: w, height: h))
        }
        return results
    }

    private static func parseAttributes(_ raw: String) -> [String: String] {
        guard let regex = attrRegex else {
            return [:]
        }
        let nsRaw = raw as NSString
        let matches = regex.matches(in: raw, range: NSRange(location: 0, length: nsRaw.length))
        var result: [String: String] = [:]
        for match in matches where match.numberOfRanges >= 3 {
            let key = nsRaw.substring(with: match.range(at: 1))
            let val = nsRaw.substring(with: match.range(at: 2))
            result[key] = val
        }
        return result
    }

    private static func firstCapture(in text: String, regex: NSRegularExpression?) -> String? {
        guard let regex else {
            return nil
        }
        let nsText = text as NSString
        guard let match = regex.firstMatch(in: text, range: NSRange(location: 0, length: nsText.length)),
              match.numberOfRanges >= 2
        else {
            return nil
        }
        return nsText.substring(with: match.range(at: 1))
    }

    private static func allCaptures(in text: String, regex: NSRegularExpression?) -> [String] {
        guard let regex else {
            return []
        }
        let nsText = text as NSString
        let matches = regex.matches(in: text, range: NSRange(location: 0, length: nsText.length))
        return matches.compactMap { match in
            guard match.numberOfRanges >= 2 else { return nil }
            return nsText.substring(with: match.range(at: 1))
        }
    }
}
