import Testing
@testable import PasserellePresentation

@Suite("QrSvgParser")
struct QrSvgParserTests {
    @Test("Parses viewBox and dark module rects ignoring background rect")
    func parsesRectsAndIgnoresBackground() {
        let svg = """
        <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 29 29">
          <rect x="0" y="0" width="29" height="29" fill="#ffffff"/>
          <rect x="4" y="4" width="1" height="1" fill="#000000"/>
          <rect x="5" y="4" width="1" height="1" fill="#000000"/>
        </svg>
        """

        let parsed = QrSvgParser.parse(svg)
        #expect(parsed != nil)
        #expect(parsed?.width == 29.0)
        #expect(parsed?.height == 29.0)
        #expect(parsed?.rects.count == 2)
        #expect(parsed?.rects.first == QrRect(x: 4, y: 4, width: 1, height: 1))
    }

    @Test("Parses Rust qrcode crate path output with pixel-scaled modules")
    func parsesRustQrcodePathOutput() {
        let svg = """
        <?xml version="1.0" standalone="yes"?><svg xmlns="http://www.w3.org/2000/svg" version="1.1" width="264" height="264" viewBox="0 0 264 264" shape-rendering="crispEdges"><rect x="0" y="0" width="264" height="264" fill="#ffffff"/><path fill="#111111" d="M16 16h8v8H16V16M32 16h8v8H32V16M16 24h24v8H16V24"/></svg>
        """

        let parsed = QrSvgParser.parse(svg)
        #expect(parsed != nil)
        #expect(parsed?.width == 264.0)
        #expect(parsed?.height == 264.0)
        #expect(parsed?.rects.count == 3)
        #expect(parsed?.rects[0] == QrRect(x: 16, y: 16, width: 8, height: 8))
        #expect(parsed?.rects[2] == QrRect(x: 16, y: 24, width: 24, height: 8))
    }

    @Test("Ignores path subpaths covering the whole canvas and returns nil when empty")
    func ignoresFullCanvasSubpathAndEmptySvg() {
        let svg = ##"<svg viewBox="0 0 29 29"><path fill="#ffffff" d="M0 0h29v29H0V0"/><path fill="#000000" d="M4 4h1v1H4V4"/></svg>"##
        let parsed = QrSvgParser.parse(svg)
        #expect(parsed?.rects == [QrRect(x: 4, y: 4, width: 1, height: 1)])
        #expect(QrSvgParser.parse("<svg></svg>") == nil)
    }
}
