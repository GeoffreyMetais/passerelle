#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI

/// Toolbar icon button framed in a 40x40 Liquid Glass control surface.
public struct PasserelleToolbarButton: View {
    @Environment(\.passerelleColors) private var colors

    private let tooltipText: String
    private let systemName: String
    private let enabled: Bool
    private let tint: Color?
    private let action: () -> Void

    public init(
        tooltipText: String,
        systemName: String,
        enabled: Bool = true,
        tint: Color? = nil,
        action: @escaping () -> Void
    ) {
        self.tooltipText = tooltipText
        self.systemName = systemName
        self.enabled = enabled
        self.tint = tint
        self.action = action
    }

    public var body: some View {
        let button = Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(tint ?? colors.onSurfaceVariant)
                .frame(width: 40, height: 40)
                .passerelleGlassSurface(
                    prominence: .regular,
                    cornerRadius: PasserelleShapes.small,
                    interactive: enabled
                )
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .opacity(enabled ? 1.0 : 0.45)
        .help(tooltipText)
        .accessibilityLabel(tooltipText)

        #if os(iOS)
        button.hoverEffect(.highlight)
        #else
        button
        #endif
    }
}

/// Level-1 Passerelle card surface with hairline containment border and optional selection or Liquid Glass accent.
public struct PasserelleSurfaceCard<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme

    private let selected: Bool
    private let useGlass: Bool
    private let onTap: (() -> Void)?
    private let content: Content

    public init(
        selected: Bool = false,
        useGlass: Bool = false,
        onTap: (() -> Void)? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.selected = selected
        self.useGlass = useGlass
        self.onTap = onTap
        self.content = content()
    }

    public var body: some View {
        let spec = PasserelleSurfaceCardSpec.resolve(selected: selected, isDark: colorScheme == .dark)

        if let onTap {
            let button = Button(action: onTap) {
                cardContainer(spec: spec, interactive: true)
            }
            .buttonStyle(.plain)

            #if os(iOS)
            button.hoverEffect(.highlight)
            #else
            button
            #endif
        } else {
            cardContainer(spec: spec, interactive: false)
        }
    }

    @ViewBuilder
    private func cardContainer(spec: PasserelleSurfaceCardSpec, interactive: Bool) -> some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(spec.cornerRadius), style: .continuous)

        if useGlass {
            content
                .passerelleGlassSurface(
                    prominence: selected ? .tintedPrimary : .regular,
                    cornerRadius: CGFloat(spec.cornerRadius),
                    interactive: interactive
                )
                .overlay {
                    if selected {
                        shape.strokeBorder(
                            Color(rgbHex: spec.borderHex).opacity(spec.borderOpacity),
                            lineWidth: CGFloat(spec.borderWidth)
                        )
                    }
                }
        } else {
            content
                .background(Color(rgbHex: spec.containerHex), in: shape)
                .overlay {
                    shape.strokeBorder(
                        Color(rgbHex: spec.borderHex).opacity(spec.borderOpacity),
                        lineWidth: CGFloat(spec.borderWidth)
                    )
                }
        }
    }
}

/// Liquid Glass horizontal utility action strip for share cards and inspector sections.
public struct PasserelleActionStrip<Content: View>: View {
    private let content: Content

    public init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    public var body: some View {
        HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
            content
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, PasserelleSpacing.xs)
        .padding(.vertical, 2)
        .passerelleGlassSurface(prominence: .regular, cornerRadius: PasserelleShapes.medium)
    }
}
#endif
