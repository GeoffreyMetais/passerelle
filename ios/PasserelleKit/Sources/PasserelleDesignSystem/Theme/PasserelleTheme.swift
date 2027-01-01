#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI
#if canImport(UIKit)
import UIKit
#endif

public extension Color {
    /// Creates a SwiftUI `Color` from a framework-agnostic `PasserelleColorHex.RGBHex` token.
    init(rgbHex: PasserelleColorHex.RGBHex) {
        let red = Double((rgbHex.value >> 16) & 0xFF) / 255.0
        let green = Double((rgbHex.value >> 8) & 0xFF) / 255.0
        let blue = Double(rgbHex.value & 0xFF) / 255.0
        self.init(.sRGB, red: red, green: green, blue: blue, opacity: 1.0)
    }
}

/// Complete 35-role SwiftUI color palette derived from `PasserelleColorPalette`.
public struct PasserelleThemeColors: Equatable, Sendable {
    public let primary: Color
    public let onPrimary: Color
    public let primaryContainer: Color
    public let onPrimaryContainer: Color
    public let secondary: Color
    public let onSecondary: Color
    public let secondaryContainer: Color
    public let onSecondaryContainer: Color
    public let tertiary: Color
    public let onTertiary: Color
    public let tertiaryContainer: Color
    public let onTertiaryContainer: Color
    public let error: Color
    public let onError: Color
    public let errorContainer: Color
    public let onErrorContainer: Color
    public let background: Color
    public let onBackground: Color
    public let surface: Color
    public let onSurface: Color
    public let surfaceVariant: Color
    public let onSurfaceVariant: Color
    public let outline: Color
    public let outlineVariant: Color
    public let surfaceDim: Color
    public let surfaceBright: Color
    public let surfaceContainerLowest: Color
    public let surfaceContainerLow: Color
    public let surfaceContainer: Color
    public let surfaceContainerHigh: Color
    public let surfaceContainerHighest: Color
    public let inverseSurface: Color
    public let inverseOnSurface: Color
    public let inversePrimary: Color
    public let surfaceTint: Color

    public init(palette: PasserelleColorPalette) {
        self.primary = Color(rgbHex: palette.primary)
        self.onPrimary = Color(rgbHex: palette.onPrimary)
        self.primaryContainer = Color(rgbHex: palette.primaryContainer)
        self.onPrimaryContainer = Color(rgbHex: palette.onPrimaryContainer)
        self.secondary = Color(rgbHex: palette.secondary)
        self.onSecondary = Color(rgbHex: palette.onSecondary)
        self.secondaryContainer = Color(rgbHex: palette.secondaryContainer)
        self.onSecondaryContainer = Color(rgbHex: palette.onSecondaryContainer)
        self.tertiary = Color(rgbHex: palette.tertiary)
        self.onTertiary = Color(rgbHex: palette.onTertiary)
        self.tertiaryContainer = Color(rgbHex: palette.tertiaryContainer)
        self.onTertiaryContainer = Color(rgbHex: palette.onTertiaryContainer)
        self.error = Color(rgbHex: palette.error)
        self.onError = Color(rgbHex: palette.onError)
        self.errorContainer = Color(rgbHex: palette.errorContainer)
        self.onErrorContainer = Color(rgbHex: palette.onErrorContainer)
        self.background = Color(rgbHex: palette.background)
        self.onBackground = Color(rgbHex: palette.onBackground)
        self.surface = Color(rgbHex: palette.surface)
        self.onSurface = Color(rgbHex: palette.onSurface)
        self.surfaceVariant = Color(rgbHex: palette.surfaceVariant)
        self.onSurfaceVariant = Color(rgbHex: palette.onSurfaceVariant)
        self.outline = Color(rgbHex: palette.outline)
        self.outlineVariant = Color(rgbHex: palette.outlineVariant)
        self.surfaceDim = Color(rgbHex: palette.surfaceDim)
        self.surfaceBright = Color(rgbHex: palette.surfaceBright)
        self.surfaceContainerLowest = Color(rgbHex: palette.surfaceContainerLowest)
        self.surfaceContainerLow = Color(rgbHex: palette.surfaceContainerLow)
        self.surfaceContainer = Color(rgbHex: palette.surfaceContainer)
        self.surfaceContainerHigh = Color(rgbHex: palette.surfaceContainerHigh)
        self.surfaceContainerHighest = Color(rgbHex: palette.surfaceContainerHighest)
        self.inverseSurface = Color(rgbHex: palette.inverseSurface)
        self.inverseOnSurface = Color(rgbHex: palette.inverseOnSurface)
        self.inversePrimary = Color(rgbHex: palette.inversePrimary)
        self.surfaceTint = Color(rgbHex: palette.surfaceTint)
    }

    public static let light = PasserelleThemeColors(palette: .light)
    public static let dark = PasserelleThemeColors(palette: .dark)

    public static func resolved(for colorScheme: ColorScheme) -> PasserelleThemeColors {
        colorScheme == .dark ? .dark : .light
    }

    /// Native iOS grouped list/form canvas color, falling back to `background` on macOS.
    public var systemGroupedBackground: Color {
        #if canImport(UIKit)
        Color(uiColor: .systemGroupedBackground)
        #else
        background
        #endif
    }

    /// Native iOS grouped row/card surface color, falling back to `surfaceContainerLowest` on macOS.
    public var secondarySystemGroupedBackground: Color {
        #if canImport(UIKit)
        Color(uiColor: .secondarySystemGroupedBackground)
        #else
        surfaceContainerLowest
        #endif
    }
}

private struct PasserelleColorsEnvironmentKey: EnvironmentKey {
    static let defaultValue = PasserelleThemeColors.light
}

public extension EnvironmentValues {
    /// Active Passerelle color tokens resolved for the current light or dark appearance.
    var passerelleColors: PasserelleThemeColors {
        get { self[PasserelleColorsEnvironmentKey.self] }
        set { self[PasserelleColorsEnvironmentKey.self] = newValue }
    }
}

/// Applies Passerelle's typography token with Dynamic Type scaling and matching line spacing.
public struct PasserelleFontModifier: ViewModifier {
    private let token: PasserelleTextStyleToken
    @ScaledMetric private var scaledFontSize: CGFloat
    @ScaledMetric private var scaledLineHeight: CGFloat

    public init(token: PasserelleTextStyleToken) {
        self.token = token
        let relativeStyle = Self.relativeTextStyle(for: token)
        _scaledFontSize = ScaledMetric(wrappedValue: CGFloat(token.fontSize), relativeTo: relativeStyle)
        _scaledLineHeight = ScaledMetric(wrappedValue: CGFloat(token.lineHeight), relativeTo: relativeStyle)
    }

    public func body(content: Content) -> some View {
        content
            .font(.system(size: scaledFontSize, weight: Self.swiftWeight(for: token.weight)))
            .lineSpacing(max(0, scaledLineHeight - scaledFontSize))
    }

    private static func swiftWeight(for weight: PasserelleFontWeight) -> Font.Weight {
        switch weight {
        case .regular:
            return .regular
        case .medium:
            return .medium
        case .semibold:
            return .semibold
        case .bold:
            return .bold
        }
    }

    private static func relativeTextStyle(for token: PasserelleTextStyleToken) -> Font.TextStyle {
        switch token.fontSize {
        case 30...:
            return .largeTitle
        case 22..<30:
            return .title
        case 18..<22:
            return .title2
        case 15..<18:
            return token.weight == .semibold ? .headline : .body
        case 13..<15:
            return token.weight == .semibold ? .subheadline : .callout
        case 11.5..<13:
            return .caption
        default:
            return .caption2
        }
    }
}

/// Configures the Passerelle theme environment, accent tint, background surface, and optional color scheme.
public struct PasserelleThemeModifier: ViewModifier {
    @Environment(\.colorScheme) private var systemColorScheme
    private let preferredColorScheme: ColorScheme?

    public init(preferredColorScheme: ColorScheme? = nil) {
        self.preferredColorScheme = preferredColorScheme
    }

    public func body(content: Content) -> some View {
        let effectiveScheme = preferredColorScheme ?? systemColorScheme
        let colors = PasserelleThemeColors.resolved(for: effectiveScheme)

        content
            .environment(\.passerelleColors, colors)
            .tint(colors.primary)
            .background(colors.background.ignoresSafeArea())
            .preferredColorScheme(preferredColorScheme)
    }
}

public extension View {
    /// Applies a `PasserelleTypography` token with Dynamic Type support.
    func passerelleTypography(_ token: PasserelleTextStyleToken) -> some View {
        modifier(PasserelleFontModifier(token: token))
    }

    /// Injects `PasserelleThemeColors`, cobalt accent tint, and themed background into the view hierarchy.
    func passerelleTheme(preferredColorScheme: ColorScheme? = nil) -> some View {
        modifier(PasserelleThemeModifier(preferredColorScheme: preferredColorScheme))
    }
}
#endif
