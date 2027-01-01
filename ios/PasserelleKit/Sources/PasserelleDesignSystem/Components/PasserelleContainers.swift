#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI

/// Toolbar icon button framed in a circular 36x36 Liquid Glass control surface.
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
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(tint ?? colors.onSurface)
                .frame(width: 36, height: 36)
                .passerelleGlassCapsule(
                    prominence: .regular,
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

/// Native iOS grouped card surface with continuous 16pt corners and cobalt hairline border when selected.
public struct PasserelleSurfaceCard<Content: View>: View {
    @Environment(\.passerelleColors) private var colors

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
        if let onTap {
            let button = Button(action: onTap) {
                cardContainer(interactive: true)
            }
            .buttonStyle(.plain)

            #if os(iOS)
            button.hoverEffect(.highlight)
            #else
            button
            #endif
        } else {
            cardContainer(interactive: false)
        }
    }

    @ViewBuilder
    private func cardContainer(interactive: Bool) -> some View {
        let cornerRadius = CGFloat(PasserelleShapes.large)
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)

        if useGlass {
            content
                .passerelleGlassSurface(
                    prominence: selected ? .tintedPrimary : .regular,
                    cornerRadius: cornerRadius,
                    interactive: interactive
                )
                .overlay {
                    if selected {
                        shape.strokeBorder(colors.primary, lineWidth: 1.5)
                    }
                }
        } else {
            content
                .background(colors.secondarySystemGroupedBackground, in: shape)
                .overlay {
                    if selected {
                        shape.strokeBorder(colors.primary, lineWidth: 1.5)
                    }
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
        PasserelleGlassContainer(spacing: 8) {
            HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
                content
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, PasserelleSpacing.sm)
            .padding(.vertical, PasserelleSpacing.xs)
            .passerelleGlassCapsule(prominence: .regular)
        }
    }
}
#endif
