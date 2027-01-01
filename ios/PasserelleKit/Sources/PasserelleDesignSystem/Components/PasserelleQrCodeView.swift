#if canImport(SwiftUI)
import PasserelleDesignTokens
import PasserellePresentation
import SwiftUI

/// Native SwiftUI `Canvas` QR code renderer powered by `QrSvgParser` inside a crisp white quiet-zone
/// framed by a Liquid Glass card, matching KMP `SvgQrCodeView`.
public struct PasserelleQrCodeView: View {
    @Environment(\.passerelleColors) private var colors

    private let svgContent: String
    private let size: CGFloat

    public init(svgContent: String, size: CGFloat = 200) {
        self.svgContent = svgContent
        self.size = size
    }

    public var body: some View {
        let parsed = QrSvgParser.parse(svgContent)
        let quietZoneShape = RoundedRectangle(cornerRadius: PasserelleShapes.small, style: .continuous)

        Group {
            if let parsed {
                Canvas { context, canvasSize in
                    let scaleX = canvasSize.width / CGFloat(parsed.width)
                    let scaleY = canvasSize.height / CGFloat(parsed.height)
                    for rect in parsed.rects {
                        let moduleRect = CGRect(
                            x: CGFloat(rect.x) * scaleX,
                            y: CGFloat(rect.y) * scaleY,
                            width: CGFloat(rect.width) * scaleX,
                            height: CGFloat(rect.height) * scaleY
                        )
                        context.fill(Path(moduleRect), with: .color(.black))
                    }
                }
                .frame(width: size, height: size)
            } else {
                Text("QR")
                    .passerelleTypography(PasserelleTypography.titleLarge)
                    .foregroundStyle(colors.onSurface)
                    .frame(width: size, height: size)
            }
        }
        .padding(PasserelleSpacing.sm)
        .background(Color.white, in: quietZoneShape)
        .padding(PasserelleSpacing.md)
        .passerelleGlassSurface(prominence: .regular, cornerRadius: PasserelleShapes.large)
    }
}
#endif
