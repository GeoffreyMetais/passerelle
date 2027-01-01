/// Pure Swift design tokens synchronized 1:1 with the KMP Material 3 design system (`PasserelleTheme.kt`).
public enum PasserelleSpacing: Sendable {
    public static let xs: Double = 4.0
    public static let sm: Double = 8.0
    public static let md: Double = 16.0
    public static let lg: Double = 24.0
    public static let xl: Double = 32.0
    public static let xxl: Double = 48.0
}

/// Layout width constraints and adaptive breakpoints for iPhone, iPhone Duo, and iPad.
public enum PasserelleLayout: Sendable {
    public static let maxContentWidth: Double = 1440.0
    public static let maxFormWidth: Double = 440.0
    public static let compactMaxWidth: Double = 600.0
    public static let duoMaxWidth: Double = 960.0
    public static let duoFoldGutter: Double = 24.0
}

/// Corner radius scale synchronized with `PasserelleShapes`.
public enum PasserelleShapes: Sendable {
    public static let extraSmall: Double = 4.0
    public static let small: Double = 8.0
    public static let medium: Double = 12.0
    public static let large: Double = 16.0
    public static let extraLarge: Double = 24.0
}

/// Framework-agnostic RGB hex color representation.
public enum PasserelleColorHex: Sendable {
    public struct RGBHex: Equatable, Hashable, Sendable {
        public let value: UInt32

        public init(value: UInt32) {
            self.value = value
        }

        public var hexString: String {
            let masked = value & 0x00FF_FFFF
            let digits: [Character] = [
                "0", "1", "2", "3", "4", "5", "6", "7",
                "8", "9", "A", "B", "C", "D", "E", "F",
            ]
            var result = "#"
            result.reserveCapacity(7)
            for shift in stride(from: 20, through: 0, by: -4) {
                let index = Int((masked >> shift) & 0xF)
                result.append(digits[index])
            }
            return result
        }
    }
}

/// Complete 35-role Material 3 color palette matching `LightColorScheme` and `DarkColorScheme`.
public struct PasserelleColorPalette: Equatable, Hashable, Sendable {
    public let primary: PasserelleColorHex.RGBHex
    public let onPrimary: PasserelleColorHex.RGBHex
    public let primaryContainer: PasserelleColorHex.RGBHex
    public let onPrimaryContainer: PasserelleColorHex.RGBHex
    public let secondary: PasserelleColorHex.RGBHex
    public let onSecondary: PasserelleColorHex.RGBHex
    public let secondaryContainer: PasserelleColorHex.RGBHex
    public let onSecondaryContainer: PasserelleColorHex.RGBHex
    public let tertiary: PasserelleColorHex.RGBHex
    public let onTertiary: PasserelleColorHex.RGBHex
    public let tertiaryContainer: PasserelleColorHex.RGBHex
    public let onTertiaryContainer: PasserelleColorHex.RGBHex
    public let error: PasserelleColorHex.RGBHex
    public let onError: PasserelleColorHex.RGBHex
    public let errorContainer: PasserelleColorHex.RGBHex
    public let onErrorContainer: PasserelleColorHex.RGBHex
    public let background: PasserelleColorHex.RGBHex
    public let onBackground: PasserelleColorHex.RGBHex
    public let surface: PasserelleColorHex.RGBHex
    public let onSurface: PasserelleColorHex.RGBHex
    public let surfaceVariant: PasserelleColorHex.RGBHex
    public let onSurfaceVariant: PasserelleColorHex.RGBHex
    public let outline: PasserelleColorHex.RGBHex
    public let outlineVariant: PasserelleColorHex.RGBHex
    public let surfaceDim: PasserelleColorHex.RGBHex
    public let surfaceBright: PasserelleColorHex.RGBHex
    public let surfaceContainerLowest: PasserelleColorHex.RGBHex
    public let surfaceContainerLow: PasserelleColorHex.RGBHex
    public let surfaceContainer: PasserelleColorHex.RGBHex
    public let surfaceContainerHigh: PasserelleColorHex.RGBHex
    public let surfaceContainerHighest: PasserelleColorHex.RGBHex
    public let inverseSurface: PasserelleColorHex.RGBHex
    public let inverseOnSurface: PasserelleColorHex.RGBHex
    public let inversePrimary: PasserelleColorHex.RGBHex
    public let surfaceTint: PasserelleColorHex.RGBHex

    public init(
        primary: PasserelleColorHex.RGBHex,
        onPrimary: PasserelleColorHex.RGBHex,
        primaryContainer: PasserelleColorHex.RGBHex,
        onPrimaryContainer: PasserelleColorHex.RGBHex,
        secondary: PasserelleColorHex.RGBHex,
        onSecondary: PasserelleColorHex.RGBHex,
        secondaryContainer: PasserelleColorHex.RGBHex,
        onSecondaryContainer: PasserelleColorHex.RGBHex,
        tertiary: PasserelleColorHex.RGBHex,
        onTertiary: PasserelleColorHex.RGBHex,
        tertiaryContainer: PasserelleColorHex.RGBHex,
        onTertiaryContainer: PasserelleColorHex.RGBHex,
        error: PasserelleColorHex.RGBHex,
        onError: PasserelleColorHex.RGBHex,
        errorContainer: PasserelleColorHex.RGBHex,
        onErrorContainer: PasserelleColorHex.RGBHex,
        background: PasserelleColorHex.RGBHex,
        onBackground: PasserelleColorHex.RGBHex,
        surface: PasserelleColorHex.RGBHex,
        onSurface: PasserelleColorHex.RGBHex,
        surfaceVariant: PasserelleColorHex.RGBHex,
        onSurfaceVariant: PasserelleColorHex.RGBHex,
        outline: PasserelleColorHex.RGBHex,
        outlineVariant: PasserelleColorHex.RGBHex,
        surfaceDim: PasserelleColorHex.RGBHex,
        surfaceBright: PasserelleColorHex.RGBHex,
        surfaceContainerLowest: PasserelleColorHex.RGBHex,
        surfaceContainerLow: PasserelleColorHex.RGBHex,
        surfaceContainer: PasserelleColorHex.RGBHex,
        surfaceContainerHigh: PasserelleColorHex.RGBHex,
        surfaceContainerHighest: PasserelleColorHex.RGBHex,
        inverseSurface: PasserelleColorHex.RGBHex,
        inverseOnSurface: PasserelleColorHex.RGBHex,
        inversePrimary: PasserelleColorHex.RGBHex,
        surfaceTint: PasserelleColorHex.RGBHex
    ) {
        self.primary = primary
        self.onPrimary = onPrimary
        self.primaryContainer = primaryContainer
        self.onPrimaryContainer = onPrimaryContainer
        self.secondary = secondary
        self.onSecondary = onSecondary
        self.secondaryContainer = secondaryContainer
        self.onSecondaryContainer = onSecondaryContainer
        self.tertiary = tertiary
        self.onTertiary = onTertiary
        self.tertiaryContainer = tertiaryContainer
        self.onTertiaryContainer = onTertiaryContainer
        self.error = error
        self.onError = onError
        self.errorContainer = errorContainer
        self.onErrorContainer = onErrorContainer
        self.background = background
        self.onBackground = onBackground
        self.surface = surface
        self.onSurface = onSurface
        self.surfaceVariant = surfaceVariant
        self.onSurfaceVariant = onSurfaceVariant
        self.outline = outline
        self.outlineVariant = outlineVariant
        self.surfaceDim = surfaceDim
        self.surfaceBright = surfaceBright
        self.surfaceContainerLowest = surfaceContainerLowest
        self.surfaceContainerLow = surfaceContainerLow
        self.surfaceContainer = surfaceContainer
        self.surfaceContainerHigh = surfaceContainerHigh
        self.surfaceContainerHighest = surfaceContainerHighest
        self.inverseSurface = inverseSurface
        self.inverseOnSurface = inverseOnSurface
        self.inversePrimary = inversePrimary
        self.surfaceTint = surfaceTint
    }

    public static let light = PasserelleColorPalette(
        primary: PasserelleColorHex.RGBHex(value: 0x1D4ED8),
        onPrimary: PasserelleColorHex.RGBHex(value: 0xFFFFFF),
        primaryContainer: PasserelleColorHex.RGBHex(value: 0xDCE1FF),
        onPrimaryContainer: PasserelleColorHex.RGBHex(value: 0x001551),
        secondary: PasserelleColorHex.RGBHex(value: 0x0051D5),
        onSecondary: PasserelleColorHex.RGBHex(value: 0xFFFFFF),
        secondaryContainer: PasserelleColorHex.RGBHex(value: 0xDBE1FF),
        onSecondaryContainer: PasserelleColorHex.RGBHex(value: 0x00174B),
        tertiary: PasserelleColorHex.RGBHex(value: 0x004F35),
        onTertiary: PasserelleColorHex.RGBHex(value: 0xFFFFFF),
        tertiaryContainer: PasserelleColorHex.RGBHex(value: 0xD1FAE5),
        onTertiaryContainer: PasserelleColorHex.RGBHex(value: 0x002114),
        error: PasserelleColorHex.RGBHex(value: 0xBA1A1A),
        onError: PasserelleColorHex.RGBHex(value: 0xFFFFFF),
        errorContainer: PasserelleColorHex.RGBHex(value: 0xFFDAD6),
        onErrorContainer: PasserelleColorHex.RGBHex(value: 0x93000A),
        background: PasserelleColorHex.RGBHex(value: 0xF8F9FF),
        onBackground: PasserelleColorHex.RGBHex(value: 0x0B1C30),
        surface: PasserelleColorHex.RGBHex(value: 0xF8F9FF),
        onSurface: PasserelleColorHex.RGBHex(value: 0x0B1C30),
        surfaceVariant: PasserelleColorHex.RGBHex(value: 0xD3E4FE),
        onSurfaceVariant: PasserelleColorHex.RGBHex(value: 0x434655),
        outline: PasserelleColorHex.RGBHex(value: 0x747686),
        outlineVariant: PasserelleColorHex.RGBHex(value: 0xC4C5D7),
        surfaceDim: PasserelleColorHex.RGBHex(value: 0xCBDBF5),
        surfaceBright: PasserelleColorHex.RGBHex(value: 0xF8F9FF),
        surfaceContainerLowest: PasserelleColorHex.RGBHex(value: 0xFFFFFF),
        surfaceContainerLow: PasserelleColorHex.RGBHex(value: 0xEFF4FF),
        surfaceContainer: PasserelleColorHex.RGBHex(value: 0xE5EEFF),
        surfaceContainerHigh: PasserelleColorHex.RGBHex(value: 0xDCE9FF),
        surfaceContainerHighest: PasserelleColorHex.RGBHex(value: 0xD3E4FE),
        inverseSurface: PasserelleColorHex.RGBHex(value: 0x213145),
        inverseOnSurface: PasserelleColorHex.RGBHex(value: 0xEAF1FF),
        inversePrimary: PasserelleColorHex.RGBHex(value: 0xB7C4FF),
        surfaceTint: PasserelleColorHex.RGBHex(value: 0x2151DA)
    )

    public static let dark = PasserelleColorPalette(
        primary: PasserelleColorHex.RGBHex(value: 0xB7C4FF),
        onPrimary: PasserelleColorHex.RGBHex(value: 0x00247B),
        primaryContainer: PasserelleColorHex.RGBHex(value: 0x0037B0),
        onPrimaryContainer: PasserelleColorHex.RGBHex(value: 0xDCE1FF),
        secondary: PasserelleColorHex.RGBHex(value: 0xB4C5FF),
        onSecondary: PasserelleColorHex.RGBHex(value: 0x00297A),
        secondaryContainer: PasserelleColorHex.RGBHex(value: 0x003EA8),
        onSecondaryContainer: PasserelleColorHex.RGBHex(value: 0xDBE1FF),
        tertiary: PasserelleColorHex.RGBHex(value: 0x68DBA9),
        onTertiary: PasserelleColorHex.RGBHex(value: 0x003824),
        tertiaryContainer: PasserelleColorHex.RGBHex(value: 0x005137),
        onTertiaryContainer: PasserelleColorHex.RGBHex(value: 0x85F8C4),
        error: PasserelleColorHex.RGBHex(value: 0xFFB4AB),
        onError: PasserelleColorHex.RGBHex(value: 0x690005),
        errorContainer: PasserelleColorHex.RGBHex(value: 0x93000A),
        onErrorContainer: PasserelleColorHex.RGBHex(value: 0xFFDAD6),
        background: PasserelleColorHex.RGBHex(value: 0x0B1320),
        onBackground: PasserelleColorHex.RGBHex(value: 0xE5EEFF),
        surface: PasserelleColorHex.RGBHex(value: 0x0B1320),
        onSurface: PasserelleColorHex.RGBHex(value: 0xE5EEFF),
        surfaceVariant: PasserelleColorHex.RGBHex(value: 0x213145),
        onSurfaceVariant: PasserelleColorHex.RGBHex(value: 0xC4C5D7),
        outline: PasserelleColorHex.RGBHex(value: 0x8E90A0),
        outlineVariant: PasserelleColorHex.RGBHex(value: 0x324156),
        surfaceDim: PasserelleColorHex.RGBHex(value: 0x080E18),
        surfaceBright: PasserelleColorHex.RGBHex(value: 0x1E2C44),
        surfaceContainerLowest: PasserelleColorHex.RGBHex(value: 0x080E18),
        surfaceContainerLow: PasserelleColorHex.RGBHex(value: 0x101A2B),
        surfaceContainer: PasserelleColorHex.RGBHex(value: 0x162236),
        surfaceContainerHigh: PasserelleColorHex.RGBHex(value: 0x1E2C44),
        surfaceContainerHighest: PasserelleColorHex.RGBHex(value: 0x273752),
        inverseSurface: PasserelleColorHex.RGBHex(value: 0xE5EEFF),
        inverseOnSurface: PasserelleColorHex.RGBHex(value: 0x0B1C30),
        inversePrimary: PasserelleColorHex.RGBHex(value: 0x1D4ED8),
        surfaceTint: PasserelleColorHex.RGBHex(value: 0xB7C4FF)
    )
}

/// Platform-agnostic font weight tokens.
public enum PasserelleFontWeight: String, Equatable, Hashable, Sendable {
    case regular
    case medium
    case semibold
    case bold
}

/// Framework-agnostic text style specification.
public struct PasserelleTextStyleToken: Equatable, Hashable, Sendable {
    public let fontSize: Double
    public let lineHeight: Double
    public let weight: PasserelleFontWeight

    public init(fontSize: Double, lineHeight: Double, weight: PasserelleFontWeight) {
        self.fontSize = fontSize
        self.lineHeight = lineHeight
        self.weight = weight
    }
}

/// Typography scale synchronized 1:1 with `PasserelleTypography`.
public enum PasserelleTypography: Sendable {
    public static let headlineLarge = PasserelleTextStyleToken(fontSize: 32.0, lineHeight: 40.0, weight: .semibold)
    public static let headlineMedium = PasserelleTextStyleToken(fontSize: 24.0, lineHeight: 32.0, weight: .semibold)
    public static let headlineSmall = PasserelleTextStyleToken(fontSize: 20.0, lineHeight: 28.0, weight: .semibold)
    public static let titleLarge = PasserelleTextStyleToken(fontSize: 20.0, lineHeight: 28.0, weight: .semibold)
    public static let titleMedium = PasserelleTextStyleToken(fontSize: 16.0, lineHeight: 24.0, weight: .semibold)
    public static let titleSmall = PasserelleTextStyleToken(fontSize: 14.0, lineHeight: 20.0, weight: .semibold)
    public static let bodyLarge = PasserelleTextStyleToken(fontSize: 16.0, lineHeight: 24.0, weight: .regular)
    public static let bodyMedium = PasserelleTextStyleToken(fontSize: 14.0, lineHeight: 20.0, weight: .regular)
    public static let bodySmall = PasserelleTextStyleToken(fontSize: 12.0, lineHeight: 16.0, weight: .regular)
    public static let labelLarge = PasserelleTextStyleToken(fontSize: 14.0, lineHeight: 20.0, weight: .medium)
    public static let labelMedium = PasserelleTextStyleToken(fontSize: 12.0, lineHeight: 16.0, weight: .medium)
    public static let labelSmall = PasserelleTextStyleToken(fontSize: 11.0, lineHeight: 14.0, weight: .medium)
}

/// Translucent Liquid Glass design tokens for iOS 26+ and iOS 18 material fallback.
public enum PasserelleLiquidGlassTokens: Sendable {
    public static let glassCornerRadius: Double = 20.0
    public static let pillCornerRadius: Double = 999.0
    public static let containerSpacing: Double = 12.0
    public static let lightTintOpacity: Double = 0.14
    public static let darkTintOpacity: Double = 0.22
    public static let hairlineOpacityLight: Double = 0.35
    public static let hairlineOpacityDark: Double = 0.24
    public static let fallbackBlurRadius: Double = 20.0
}
