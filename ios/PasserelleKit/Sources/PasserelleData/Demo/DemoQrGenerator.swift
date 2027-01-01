import Foundation

/// Generates a deterministic 25x25 QR-style SVG matching KMP `DemoQrGenerator`.
internal enum DemoQrGenerator {
    private static let size = 25

    static func generateSvg(seed: String) -> String {
        var matrix = Array(repeating: Array(repeating: false, count: size), count: size)

        func drawFinder(top: Int, left: Int) {
            for r in 0...6 {
                for c in 0...6 {
                    let isBorder = r == 0 || r == 6 || c == 0 || c == 6
                    let isCenter = (2...4).contains(r) && (2...4).contains(c)
                    matrix[top + r][left + c] = isBorder || isCenter
                }
            }
        }

        drawFinder(top: 0, left: 0)
        drawFinder(top: 0, left: size - 7)
        drawFinder(top: size - 7, left: 0)

        for i in 8..<(size - 8) {
            matrix[6][i] = i.isMultiple(of: 2)
            matrix[i][6] = i.isMultiple(of: 2)
        }

        for r in 16...20 {
            for c in 16...20 {
                let dr = abs(r - 18)
                let dc = abs(c - 18)
                matrix[r][c] = dr == 2 || dc == 2 || (dr == 0 && dc == 0)
            }
        }

        var hash: UInt32 = 2_166_136_261
        for scalar in seed.unicodeScalars {
            hash = (hash ^ scalar.value) &* 16_777_619
        }
        var state: UInt32 = hash == 0 ? 2_654_435_769 : hash

        func isReserved(r: Int, c: Int) -> Bool {
            let inTopLeft = r < 8 && c < 8
            let inTopRight = r < 8 && c >= size - 8
            let inBottomLeft = r >= size - 8 && c < 8
            let inTiming = r == 6 || c == 6
            let inAlign = (16...20).contains(r) && (16...20).contains(c)
            return inTopLeft || inTopRight || inBottomLeft || inTiming || inAlign
        }

        for r in 0..<size {
            for c in 0..<size {
                if !isReserved(r: r, c: c) {
                    state ^= state << 13
                    state ^= state >> 17
                    state ^= state << 5
                    matrix[r][c] = (state & 1) == 1
                }
            }
        }

        let viewSize = size + 4
        var svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 \(viewSize) \(viewSize)\" shape-rendering=\"crispEdges\">"
        svg += "<rect x=\"0\" y=\"0\" width=\"\(viewSize)\" height=\"\(viewSize)\" fill=\"#ffffff\"/>"
        for r in 0..<size {
            for c in 0..<size where matrix[r][c] {
                svg += "<rect x=\"\(c + 2)\" y=\"\(r + 2)\" width=\"1\" height=\"1\" fill=\"#111111\"/>"
            }
        }
        svg += "</svg>"
        return svg
    }
}
