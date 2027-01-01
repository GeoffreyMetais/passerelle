import Testing
@testable import PasserelleDesignSystem
@testable import PasserelleDesignTokens

@Suite("PasserelleDesignSystem")
struct PasserelleDesignSystemTests {
    @Test("Status tone cases match KMP PasserelleStatusTone")
    func statusToneCases() {
        #expect(PasserelleStatusTone.allCases == [.active, .primary, .danger, .neutral])
    }

    @Test("PasserelleStatusPillSpec resolves exact light and dark tokens for all tones")
    func statusPillSpecLightAndDark() {
        let light = PasserelleColorPalette.light
        let dark = PasserelleColorPalette.dark

        let lightActive = PasserelleStatusPillSpec.resolve(tone: .active, isDark: false)
        #expect(lightActive.containerHex == light.tertiaryContainer)
        #expect(lightActive.contentHex == light.onTertiaryContainer)
        #expect(lightActive.dotHex == light.tertiary)

        let lightPrimary = PasserelleStatusPillSpec.resolve(tone: .primary, isDark: false)
        #expect(lightPrimary.containerHex == light.primaryContainer)
        #expect(lightPrimary.contentHex == light.onPrimaryContainer)
        #expect(lightPrimary.dotHex == light.primary)

        let lightDanger = PasserelleStatusPillSpec.resolve(tone: .danger, isDark: false)
        #expect(lightDanger.containerHex == light.errorContainer)
        #expect(lightDanger.contentHex == light.onErrorContainer)
        #expect(lightDanger.dotHex == light.error)

        let lightNeutral = PasserelleStatusPillSpec.resolve(tone: .neutral, isDark: false)
        #expect(lightNeutral.containerHex == light.surfaceContainer)
        #expect(lightNeutral.contentHex == light.onSurfaceVariant)
        #expect(lightNeutral.dotHex == light.outline)

        let darkActive = PasserelleStatusPillSpec.resolve(tone: .active, isDark: true)
        #expect(darkActive.containerHex == dark.tertiaryContainer)
        #expect(darkActive.contentHex == dark.onTertiaryContainer)
        #expect(darkActive.dotHex == dark.tertiary)

        let darkPrimary = PasserelleStatusPillSpec.resolve(tone: .primary, isDark: true)
        #expect(darkPrimary.containerHex == dark.primaryContainer)
        #expect(darkPrimary.contentHex == dark.onPrimaryContainer)
        #expect(darkPrimary.dotHex == dark.primary)

        let darkDanger = PasserelleStatusPillSpec.resolve(tone: .danger, isDark: true)
        #expect(darkDanger.containerHex == dark.errorContainer)
        #expect(darkDanger.contentHex == dark.onErrorContainer)
        #expect(darkDanger.dotHex == dark.error)

        let darkNeutral = PasserelleStatusPillSpec.resolve(tone: .neutral, isDark: true)
        #expect(darkNeutral.containerHex == dark.surfaceContainer)
        #expect(darkNeutral.contentHex == dark.onSurfaceVariant)
        #expect(darkNeutral.dotHex == dark.outline)
    }

    @Test("PasserelleSurfaceCardSpec resolves selected and unselected cards in light and dark modes")
    func surfaceCardSpecLightAndDark() {
        let light = PasserelleColorPalette.light
        let dark = PasserelleColorPalette.dark

        let lightUnselected = PasserelleSurfaceCardSpec.resolve(selected: false, isDark: false)
        #expect(lightUnselected.containerHex == light.surfaceContainerLowest)
        #expect(lightUnselected.borderHex == light.outlineVariant)
        #expect(lightUnselected.borderOpacity == 0.65)
        #expect(lightUnselected.borderWidth == 1.0)
        #expect(lightUnselected.cornerRadius == PasserelleShapes.medium)

        let lightSelected = PasserelleSurfaceCardSpec.resolve(selected: true, isDark: false)
        #expect(lightSelected.containerHex == light.surfaceContainerLow)
        #expect(lightSelected.borderHex == light.primary)
        #expect(lightSelected.borderOpacity == 1.0)
        #expect(lightSelected.borderWidth == 1.5)
        #expect(lightSelected.cornerRadius == PasserelleShapes.medium)

        let darkUnselected = PasserelleSurfaceCardSpec.resolve(selected: false, isDark: true)
        #expect(darkUnselected.containerHex == dark.surfaceContainerLowest)
        #expect(darkUnselected.borderHex == dark.outlineVariant)
        #expect(darkUnselected.borderOpacity == 0.65)
        #expect(darkUnselected.borderWidth == 1.0)

        let darkSelected = PasserelleSurfaceCardSpec.resolve(selected: true, isDark: true)
        #expect(darkSelected.containerHex == dark.surfaceContainerLow)
        #expect(darkSelected.borderHex == dark.primary)
        #expect(darkSelected.borderOpacity == 1.0)
        #expect(darkSelected.borderWidth == 1.5)
    }

    @Test("PasserelleGlassAppearanceSpec resolves valid tints, opacities, and radii for every prominence")
    func glassAppearanceSpecAllProminences() {
        let light = PasserelleColorPalette.light
        let dark = PasserelleColorPalette.dark

        for prominence in PasserelleGlassProminence.allCases {
            let lightSpec = PasserelleGlassAppearanceSpec.resolve(
                prominence: prominence,
                isDark: false,
                cornerRadius: PasserelleLiquidGlassTokens.glassCornerRadius,
                interactive: true
            )
            let darkSpec = PasserelleGlassAppearanceSpec.resolve(
                prominence: prominence,
                isDark: true,
                cornerRadius: PasserelleLiquidGlassTokens.glassCornerRadius,
                interactive: false
            )

            #expect(lightSpec.tintOpacity > 0.0 && lightSpec.tintOpacity <= 1.0)
            #expect(darkSpec.tintOpacity > 0.0 && darkSpec.tintOpacity <= 1.0)
            #expect(darkSpec.tintOpacity > lightSpec.tintOpacity)
            #expect(lightSpec.hairlineOpacity == PasserelleLiquidGlassTokens.hairlineOpacityLight)
            #expect(darkSpec.hairlineOpacity == PasserelleLiquidGlassTokens.hairlineOpacityDark)
            #expect(lightSpec.cornerRadius == PasserelleLiquidGlassTokens.glassCornerRadius)
            #expect(lightSpec.isInteractive == true)
            #expect(darkSpec.isInteractive == false)
            #expect(lightSpec.fallbackBlurRadius == PasserelleLiquidGlassTokens.fallbackBlurRadius)

            switch prominence {
            case .regular:
                #expect(lightSpec.tintHex == light.surfaceTint)
                #expect(darkSpec.tintHex == dark.surfaceTint)
                #expect(lightSpec.hairlineHex == light.outlineVariant)
                #expect(darkSpec.hairlineHex == dark.outlineVariant)
            case .clear:
                #expect(lightSpec.tintHex == light.surfaceContainerLowest)
                #expect(darkSpec.tintHex == dark.surfaceContainerLowest)
                #expect(lightSpec.hairlineHex == light.outlineVariant)
                #expect(darkSpec.hairlineHex == dark.outlineVariant)
            case .tintedPrimary:
                #expect(lightSpec.tintHex == light.primary)
                #expect(darkSpec.tintHex == dark.primary)
                #expect(lightSpec.hairlineHex == light.primary)
                #expect(darkSpec.hairlineHex == dark.primary)
            case .tintedSuccess:
                #expect(lightSpec.tintHex == light.tertiary)
                #expect(darkSpec.tintHex == dark.tertiary)
                #expect(lightSpec.hairlineHex == light.tertiary)
                #expect(darkSpec.hairlineHex == dark.tertiary)
            case .tintedDanger:
                #expect(lightSpec.tintHex == light.error)
                #expect(darkSpec.tintHex == dark.error)
                #expect(lightSpec.hairlineHex == light.error)
                #expect(darkSpec.hairlineHex == dark.error)
            }
        }
    }

    @Test("PasserelleGlassAppearanceSpec clamps negative corner radii to zero")
    func glassAppearanceSpecClampsRadius() {
        let spec = PasserelleGlassAppearanceSpec.resolve(
            prominence: .regular,
            isDark: false,
            cornerRadius: -8.0,
            interactive: false
        )
        #expect(spec.cornerRadius == 0.0)
    }
}

#if canImport(SwiftUI)
import SwiftUI

@Suite("PasserelleDesignSystemSwiftUI")
struct PasserelleDesignSystemSwiftUITests {
    @Test("Theme colors expose grouped backgrounds for light and dark schemes")
    func groupedBackgroundColorsExist() {
        let light = PasserelleThemeColors.resolved(for: .light)
        let dark = PasserelleThemeColors.resolved(for: .dark)
        _ = light.systemGroupedBackground
        _ = light.secondarySystemGroupedBackground
        _ = dark.systemGroupedBackground
        _ = dark.secondarySystemGroupedBackground
    }

    @Test("Liquid Glass components, backdrop, buttons, and settings icon badge instantiate cleanly")
    @MainActor
    func liquidGlassAndNativeComponentsInstantiate() {
        let colors = PasserelleThemeColors.light
        let backdrop = PasserelleAtmosphericBackdrop()
        let badge = PasserelleSettingsIconBadge(systemName: "key.fill", tint: colors.primary)
        let filterPill = PasserelleFilterPill(label: "All", selected: true) {}
        let toolbarButton = PasserelleToolbarButton(tooltipText: "Upload", systemName: "plus") {}
        let card = PasserelleSurfaceCard(selected: true, useGlass: false) {
            Text("Card")
        }
        let glassCard = PasserelleSurfaceCard(selected: false, useGlass: true) {
            Text("Glass")
        }
        let strip = PasserelleActionStrip {
            Button("Copy") {}
        }
        let prominentButton = Button("Sign In") {}
            .passerelleProminentGlassButton(tint: colors.primary)
        let glassButton = Button("Cancel") {}
            .passerelleGlassButton()

        _ = (backdrop, badge, filterPill, toolbarButton, card, glassCard, strip, prominentButton, glassButton)
    }
}
#endif
