import PasserelleDesignTokens

public extension PasserelleColorPalette {
    /// Resolves the light or dark palette for the requested appearance mode.
    static func resolved(isDark: Bool) -> PasserelleColorPalette {
        isDark ? .dark : .light
    }
}

/// Semantic tone for `PasserelleStatusPill`, synchronized 1:1 with KMP `PasserelleStatusTone`.
public enum PasserelleStatusTone: String, Equatable, Hashable, Sendable, CaseIterable {
    case active
    case primary
    case danger
    case neutral
}

/// Visual prominence variants for Liquid Glass surfaces and interactive pills.
public enum PasserelleGlassProminence: String, Equatable, Hashable, Sendable, CaseIterable {
    case regular
    case clear
    case tintedPrimary
    case tintedSuccess
    case tintedDanger
}

/// Pure Swift appearance specification for Liquid Glass surfaces across iOS 26+ and iOS 18–25 fallbacks.
public struct PasserelleGlassAppearanceSpec: Equatable, Hashable, Sendable {
    public let tintHex: PasserelleColorHex.RGBHex
    public let tintOpacity: Double
    public let hairlineHex: PasserelleColorHex.RGBHex
    public let hairlineOpacity: Double
    public let cornerRadius: Double
    public let isInteractive: Bool
    public let fallbackBlurRadius: Double
    public let shadowOpacity: Double

    public init(
        tintHex: PasserelleColorHex.RGBHex,
        tintOpacity: Double,
        hairlineHex: PasserelleColorHex.RGBHex,
        hairlineOpacity: Double,
        cornerRadius: Double,
        isInteractive: Bool,
        fallbackBlurRadius: Double,
        shadowOpacity: Double
    ) {
        self.tintHex = tintHex
        self.tintOpacity = tintOpacity
        self.hairlineHex = hairlineHex
        self.hairlineOpacity = hairlineOpacity
        self.cornerRadius = cornerRadius
        self.isInteractive = isInteractive
        self.fallbackBlurRadius = fallbackBlurRadius
        self.shadowOpacity = shadowOpacity
    }

    public static func resolve(
        prominence: PasserelleGlassProminence,
        isDark: Bool,
        cornerRadius: Double = PasserelleLiquidGlassTokens.glassCornerRadius,
        interactive: Bool = false
    ) -> PasserelleGlassAppearanceSpec {
        let palette = PasserelleColorPalette.resolved(isDark: isDark)
        let baseTintOpacity = isDark
            ? PasserelleLiquidGlassTokens.darkTintOpacity
            : PasserelleLiquidGlassTokens.lightTintOpacity
        let hairlineOpacity = isDark
            ? PasserelleLiquidGlassTokens.hairlineOpacityDark
            : PasserelleLiquidGlassTokens.hairlineOpacityLight

        let tintHex: PasserelleColorHex.RGBHex
        let tintOpacity: Double
        let hairlineHex: PasserelleColorHex.RGBHex

        switch prominence {
        case .regular:
            tintHex = palette.surfaceTint
            tintOpacity = baseTintOpacity * 0.5
            hairlineHex = palette.outlineVariant
        case .clear:
            tintHex = palette.surfaceContainerLowest
            tintOpacity = baseTintOpacity * 0.25
            hairlineHex = palette.outlineVariant
        case .tintedPrimary:
            tintHex = palette.primary
            tintOpacity = baseTintOpacity
            hairlineHex = palette.primary
        case .tintedSuccess:
            tintHex = palette.tertiary
            tintOpacity = baseTintOpacity
            hairlineHex = palette.tertiary
        case .tintedDanger:
            tintHex = palette.error
            tintOpacity = baseTintOpacity
            hairlineHex = palette.error
        }

        return PasserelleGlassAppearanceSpec(
            tintHex: tintHex,
            tintOpacity: tintOpacity,
            hairlineHex: hairlineHex,
            hairlineOpacity: hairlineOpacity,
            cornerRadius: max(0.0, cornerRadius),
            isInteractive: interactive,
            fallbackBlurRadius: PasserelleLiquidGlassTokens.fallbackBlurRadius,
            shadowOpacity: isDark ? 0.28 : 0.08
        )
    }
}

/// Pure Swift color-role specification for `PasserelleStatusPill`, matching KMP `PasserellePills.kt`.
public struct PasserelleStatusPillSpec: Equatable, Hashable, Sendable {
    public let containerHex: PasserelleColorHex.RGBHex
    public let contentHex: PasserelleColorHex.RGBHex
    public let dotHex: PasserelleColorHex.RGBHex

    public init(
        containerHex: PasserelleColorHex.RGBHex,
        contentHex: PasserelleColorHex.RGBHex,
        dotHex: PasserelleColorHex.RGBHex
    ) {
        self.containerHex = containerHex
        self.contentHex = contentHex
        self.dotHex = dotHex
    }

    public static func resolve(tone: PasserelleStatusTone, isDark: Bool) -> PasserelleStatusPillSpec {
        let palette = PasserelleColorPalette.resolved(isDark: isDark)
        switch tone {
        case .active:
            return PasserelleStatusPillSpec(
                containerHex: palette.tertiaryContainer,
                contentHex: palette.onTertiaryContainer,
                dotHex: palette.tertiary
            )
        case .primary:
            return PasserelleStatusPillSpec(
                containerHex: palette.primaryContainer,
                contentHex: palette.onPrimaryContainer,
                dotHex: palette.primary
            )
        case .danger:
            return PasserelleStatusPillSpec(
                containerHex: palette.errorContainer,
                contentHex: palette.onErrorContainer,
                dotHex: palette.error
            )
        case .neutral:
            return PasserelleStatusPillSpec(
                containerHex: palette.surfaceContainer,
                contentHex: palette.onSurfaceVariant,
                dotHex: palette.outline
            )
        }
    }
}

/// Pure Swift container and border specification for `PasserelleSurfaceCard`, matching KMP `PasserelleContainers.kt`.
public struct PasserelleSurfaceCardSpec: Equatable, Hashable, Sendable {
    public let containerHex: PasserelleColorHex.RGBHex
    public let borderHex: PasserelleColorHex.RGBHex
    public let borderOpacity: Double
    public let borderWidth: Double
    public let cornerRadius: Double

    public init(
        containerHex: PasserelleColorHex.RGBHex,
        borderHex: PasserelleColorHex.RGBHex,
        borderOpacity: Double,
        borderWidth: Double,
        cornerRadius: Double
    ) {
        self.containerHex = containerHex
        self.borderHex = borderHex
        self.borderOpacity = borderOpacity
        self.borderWidth = borderWidth
        self.cornerRadius = cornerRadius
    }

    public static func resolve(selected: Bool, isDark: Bool) -> PasserelleSurfaceCardSpec {
        let palette = PasserelleColorPalette.resolved(isDark: isDark)
        return PasserelleSurfaceCardSpec(
            containerHex: selected ? palette.surfaceContainerLow : palette.surfaceContainerLowest,
            borderHex: selected ? palette.primary : palette.outlineVariant,
            borderOpacity: selected ? 1.0 : 0.65,
            borderWidth: selected ? 1.5 : 1.0,
            cornerRadius: PasserelleShapes.medium
        )
    }
}
