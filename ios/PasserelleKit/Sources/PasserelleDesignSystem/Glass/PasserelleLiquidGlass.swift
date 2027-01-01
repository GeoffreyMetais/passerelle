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
            let resolvedGlass = resolvedAppleGlass(prominence: prominence, spec: spec, isDark: isDark)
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
            let resolvedGlass = resolvedAppleGlass(prominence: prominence, spec: spec, isDark: isDark)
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
                            Color(rgbHex: palette.surfaceContainerLowest).opacity(isDark ? 0.16 : 0.55),
                            Color(rgbHex: spec.hairlineHex).opacity(spec.hairlineOpacity * 0.5),
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 0.75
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

#if compiler(>=6.2)
@available(iOS 26.0, macOS 26.0, *)
private func resolvedAppleGlass(
    prominence: PasserelleGlassProminence,
    spec: PasserelleGlassAppearanceSpec,
    isDark: Bool
) -> Glass {
    let baseGlass: Glass
    switch prominence {
    case .regular:
        baseGlass = .regular
    case .clear:
        baseGlass = .clear
    case .tintedPrimary, .tintedSuccess, .tintedDanger:
        baseGlass = .regular.tint(
            Color(rgbHex: spec.tintHex).opacity(isDark ? 0.35 : 0.22)
        )
    }
    return spec.isInteractive ? baseGlass.interactive() : baseGlass
}
#endif

/// Applies Apple's native iOS 26 `.buttonStyle(.glassProminent)` with optional tint,
/// falling back to capsule `.borderedProminent` on iOS 18–25.
public struct PasserelleProminentGlassButtonModifier: ViewModifier {
    private let tint: Color?

    public init(tint: Color? = nil) {
        self.tint = tint
    }

    @ViewBuilder
    public func body(content: Content) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, macOS 26.0, *) {
            if let tint {
                content
                    .buttonStyle(.glassProminent)
                    .tint(tint)
            } else {
                content
                    .buttonStyle(.glassProminent)
            }
        } else {
            fallbackButton(content: content)
        }
        #else
        fallbackButton(content: content)
        #endif
    }

    @ViewBuilder
    private func fallbackButton(content: Content) -> some View {
        if let tint {
            content
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .tint(tint)
        } else {
            content
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
        }
    }
}

/// Applies Apple's native iOS 26 `.buttonStyle(.glass)` with optional tint,
/// falling back to capsule `.bordered` on iOS 18–25.
public struct PasserelleGlassButtonModifier: ViewModifier {
    private let tint: Color?

    public init(tint: Color? = nil) {
        self.tint = tint
    }

    @ViewBuilder
    public func body(content: Content) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, macOS 26.0, *) {
            if let tint {
                content
                    .buttonStyle(.glass)
                    .tint(tint)
            } else {
                content
                    .buttonStyle(.glass)
            }
        } else {
            fallbackButton(content: content)
        }
        #else
        fallbackButton(content: content)
        #endif
    }

    @ViewBuilder
    private func fallbackButton(content: Content) -> some View {
        if let tint {
            content
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .tint(tint)
        } else {
            content
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
        }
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

/// Refined Apple-native luminous ambient backdrop derived strictly from `PasserelleColorPalette` tokens
/// so floating Liquid Glass cards, modals, and toolbars visibly refract color and depth.
public struct PasserelleAtmosphericBackdrop: View {
    @Environment(\.colorScheme) private var colorScheme

    public init() {}

    public var body: some View {
        let isDark = colorScheme == .dark
        let palette = PasserelleColorPalette.resolved(isDark: isDark)

        GeometryReader { proxy in
            let radius = max(proxy.size.width, proxy.size.height) * 0.78

            ZStack {
                Color(rgbHex: palette.background)

                RadialGradient(
                    colors: [
                        Color(rgbHex: palette.primaryContainer).opacity(isDark ? 0.45 : 0.70),
                        .clear,
                    ],
                    center: .topTrailing,
                    startRadius: 0,
                    endRadius: radius
                )

                RadialGradient(
                    colors: [
                        Color(rgbHex: palette.surfaceContainer).opacity(isDark ? 0.55 : 0.75),
                        .clear,
                    ],
                    center: .center,
                    startRadius: 0,
                    endRadius: radius * 0.9
                )

                RadialGradient(
                    colors: [
                        Color(rgbHex: palette.tertiaryContainer).opacity(isDark ? 0.28 : 0.42),
                        .clear,
                    ],
                    center: .bottomLeading,
                    startRadius: 0,
                    endRadius: radius * 0.85
                )
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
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

    /// Applies Apple's native `.glassProminent` button style on iOS 26+ with capsule `.borderedProminent` fallback.
    func passerelleProminentGlassButton(tint: Color? = nil) -> some View {
        modifier(PasserelleProminentGlassButtonModifier(tint: tint))
    }

    /// Applies Apple's native `.glass` button style on iOS 26+ with capsule `.bordered` fallback.
    func passerelleGlassButton(tint: Color? = nil) -> some View {
        modifier(PasserelleGlassButtonModifier(tint: tint))
    }
}
#endif
