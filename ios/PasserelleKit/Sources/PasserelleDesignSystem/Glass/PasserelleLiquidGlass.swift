#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI

/// Groups neighboring Liquid Glass surfaces using iOS 26 `GlassEffectContainer` when available,
/// falling back cleanly to transparent layout composition on iOS 18–25.
public struct PasserelleGlassContainer<Content: View>: View {
    private let spacing: CGFloat
    private let content: Content

    public init(
        spacing: CGFloat = CGFloat(PasserelleLiquidGlassTokens.containerSpacing),
        @ViewBuilder content: () -> Content
    ) {
        self.spacing = spacing
        self.content = content()
    }

    public var body: some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, macOS 26.0, *) {
            GlassEffectContainer(spacing: spacing) {
                content
            }
        } else {
            content
        }
        #else
        content
        #endif
    }
}

/// Applies native iOS 26 Liquid Glass `.glassEffect(...)` on rounded surfaces, or a crafted
/// frosted-glass fallback with tonal tint, specular top-edge hairline stroke, and elevation shadow on iOS 18–25.
public struct PasserelleGlassSurfaceModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    private let prominence: PasserelleGlassProminence
    private let cornerRadius: CGFloat
    private let interactive: Bool

    public init(
        prominence: PasserelleGlassProminence = .regular,
        cornerRadius: CGFloat = CGFloat(PasserelleLiquidGlassTokens.glassCornerRadius),
        interactive: Bool = false
    ) {
        self.prominence = prominence
        self.cornerRadius = cornerRadius
        self.interactive = interactive
    }

    @ViewBuilder
    public func body(content: Content) -> some View {
        let isDark = colorScheme == .dark
        let spec = PasserelleGlassAppearanceSpec.resolve(
            prominence: prominence,
            isDark: isDark,
            cornerRadius: Double(cornerRadius),
            interactive: interactive
        )
        let palette = PasserelleColorPalette.resolved(isDark: isDark)
        let shape = RoundedRectangle(cornerRadius: CGFloat(spec.cornerRadius), style: .continuous)

        #if compiler(>=6.2)
        if #available(iOS 26.0, macOS 26.0, *) {
            let baseGlass: Glass = prominence == .clear ? .clear : .regular
            let tintedGlass = baseGlass.tint(Color(rgbHex: spec.tintHex).opacity(spec.tintOpacity))
            let resolvedGlass = spec.isInteractive ? tintedGlass.interactive() : tintedGlass
            content.glassEffect(resolvedGlass, in: shape)
        } else {
            fallbackSurface(content: content, spec: spec, palette: palette, shape: shape, isDark: isDark)
        }
        #else
        fallbackSurface(content: content, spec: spec, palette: palette, shape: shape, isDark: isDark)
        #endif
    }

    private func fallbackSurface(
        content: Content,
        spec: PasserelleGlassAppearanceSpec,
        palette: PasserelleColorPalette,
        shape: RoundedRectangle,
        isDark: Bool
    ) -> some View {
        content
            .background {
                shape
                    .fill(.ultraThinMaterial)
                    .overlay {
                        shape.fill(Color(rgbHex: spec.tintHex).opacity(spec.tintOpacity))
                    }
            }
            .overlay {
                shape.strokeBorder(
                    LinearGradient(
                        colors: [
                            Color(rgbHex: palette.surfaceContainerLowest).opacity(isDark ? 0.18 : 0.65),
                            Color(rgbHex: spec.hairlineHex).opacity(spec.hairlineOpacity),
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 1.0
                )
            }
            .clipShape(shape)
            .shadow(
                color: Color(rgbHex: palette.onSurface).opacity(spec.shadowOpacity),
                radius: 10,
                x: 0,
                y: 4
            )
    }
}

/// Applies native iOS 26 Liquid Glass `.glassEffect(...)` in a continuous capsule for pills,
/// filter chips, toolbar controls, and search bars, with a frosted capsule fallback on iOS 18–25.
public struct PasserelleGlassCapsuleModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    private let prominence: PasserelleGlassProminence
    private let interactive: Bool

    public init(
        prominence: PasserelleGlassProminence = .regular,
        interactive: Bool = false
    ) {
        self.prominence = prominence
        self.interactive = interactive
    }

    @ViewBuilder
    public func body(content: Content) -> some View {
        let isDark = colorScheme == .dark
        let spec = PasserelleGlassAppearanceSpec.resolve(
            prominence: prominence,
            isDark: isDark,
            cornerRadius: PasserelleLiquidGlassTokens.pillCornerRadius,
            interactive: interactive
        )
        let palette = PasserelleColorPalette.resolved(isDark: isDark)
        let shape = Capsule(style: .continuous)

        #if compiler(>=6.2)
        if #available(iOS 26.0, macOS 26.0, *) {
            let baseGlass: Glass = prominence == .clear ? .clear : .regular
            let tintedGlass = baseGlass.tint(Color(rgbHex: spec.tintHex).opacity(spec.tintOpacity))
            let resolvedGlass = spec.isInteractive ? tintedGlass.interactive() : tintedGlass
            content.glassEffect(resolvedGlass, in: shape)
        } else {
            fallbackCapsule(content: content, spec: spec, palette: palette, shape: shape, isDark: isDark)
        }
        #else
        fallbackCapsule(content: content, spec: spec, palette: palette, shape: shape, isDark: isDark)
        #endif
    }

    private func fallbackCapsule(
        content: Content,
        spec: PasserelleGlassAppearanceSpec,
        palette: PasserelleColorPalette,
        shape: Capsule,
        isDark: Bool
    ) -> some View {
        content
            .background {
                shape
                    .fill(.ultraThinMaterial)
                    .overlay {
                        shape.fill(Color(rgbHex: spec.tintHex).opacity(spec.tintOpacity))
                    }
            }
            .overlay {
                shape.strokeBorder(
                    LinearGradient(
                        colors: [
                            Color(rgbHex: palette.surfaceContainerLowest).opacity(isDark ? 0.18 : 0.65),
                            Color(rgbHex: spec.hairlineHex).opacity(spec.hairlineOpacity),
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 1.0
                )
            }
            .clipShape(shape)
            .shadow(
                color: Color(rgbHex: palette.onSurface).opacity(spec.shadowOpacity),
                radius: 8,
                x: 0,
                y: 3
            )
    }
}

/// Interactive Liquid Glass capsule button style with spring press feedback and iPadOS pointer highlight.
public struct PasserelleGlassButtonStyle: ButtonStyle {
    private let prominence: PasserelleGlassProminence

    public init(prominence: PasserelleGlassProminence = .regular) {
        self.prominence = prominence
    }

    @ViewBuilder
    public func makeBody(configuration: Configuration) -> some View {
        let base = configuration.label
            .passerelleGlassCapsule(prominence: prominence, interactive: true)
            .scaleEffect(configuration.isPressed ? 0.97 : 1.0)
            .animation(.spring(response: 0.25, dampingFraction: 0.75), value: configuration.isPressed)

        #if os(iOS)
        base.hoverEffect(.highlight)
        #else
        base
        #endif
    }
}

public extension View {
    /// Wraps the view in a rounded Liquid Glass surface (or frosted fallback on iOS 18–25).
    func passerelleGlassSurface(
        prominence: PasserelleGlassProminence = .regular,
        cornerRadius: CGFloat = CGFloat(PasserelleLiquidGlassTokens.glassCornerRadius),
        interactive: Bool = false
    ) -> some View {
        modifier(
            PasserelleGlassSurfaceModifier(
                prominence: prominence,
                cornerRadius: cornerRadius,
                interactive: interactive
            )
        )
    }

    /// Wraps the view in a capsule-shaped Liquid Glass surface (or frosted fallback on iOS 18–25).
    func passerelleGlassCapsule(
        prominence: PasserelleGlassProminence = .regular,
        interactive: Bool = false
    ) -> some View {
        modifier(
            PasserelleGlassCapsuleModifier(
                prominence: prominence,
                interactive: interactive
            )
        )
    }
}
#endif
