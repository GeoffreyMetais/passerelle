#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI

/// Brand mark displaying the Passerelle emblem, title, and optional subtitle or badge.
public struct PasserelleBrandMark: View {
    @Environment(\.passerelleColors) private var colors

    private let title: String
    private let subtitle: String?
    private let badgeText: String?
    private let iconSize: CGFloat
    private let useGlassBadge: Bool

    public init(
        title: String,
        subtitle: String? = nil,
        badgeText: String? = nil,
        iconSize: CGFloat = 36,
        useGlassBadge: Bool = false
    ) {
        self.title = title
        self.subtitle = subtitle
        self.badgeText = badgeText
        self.iconSize = iconSize
        self.useGlassBadge = useGlassBadge
    }

    public var body: some View {
        let iconShape = RoundedRectangle(cornerRadius: PasserelleShapes.medium, style: .continuous)

        HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
            Image("passerelle_logo")
                .resizable()
                .scaledToFill()
                .frame(width: iconSize, height: iconSize)
                .clipShape(iconShape)
                .overlay {
                    iconShape.strokeBorder(colors.outlineVariant, lineWidth: 0.5)
                }
                .accessibilityHidden(true)

            VStack(alignment: .leading, spacing: 1) {
                HStack(alignment: .center, spacing: PasserelleSpacing.xs) {
                    Text(title)
                        .passerelleTypography(PasserelleTypography.titleMedium)
                        .foregroundStyle(colors.onSurface)
                        .lineLimit(1)

                    if let badgeText {
                        badgeView(text: badgeText)
                    }
                }

                if let subtitle {
                    Text(subtitle)
                        .passerelleTypography(PasserelleTypography.labelSmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                        .lineLimit(1)
                }
            }
        }
    }

    @ViewBuilder
    private func badgeView(text: String) -> some View {
        let badgeLabel = Text(text)
            .passerelleTypography(PasserelleTypography.labelSmall)
            .foregroundStyle(colors.onSurfaceVariant)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)

        if useGlassBadge {
            badgeLabel.passerelleGlassCapsule(prominence: .clear)
        } else {
            badgeLabel.background(colors.surfaceContainerHigh, in: Capsule(style: .continuous))
        }
    }
}

/// Compact Liquid Glass status indicator pill with a semantic emerald dot (e.g., Read-Only instance indicator).
public struct PasserelleReadOnlyPill: View {
    @Environment(\.passerelleColors) private var colors

    private let label: String

    public init(label: String) {
        self.label = label
    }

    public var body: some View {
        HStack(alignment: .center, spacing: PasserelleSpacing.xs + 2) {
            Circle()
                .fill(colors.tertiary)
                .frame(width: 7, height: 7)

            Text(label)
                .passerelleTypography(PasserelleTypography.labelSmall)
                .foregroundStyle(colors.onSurfaceVariant)
                .lineLimit(1)
        }
        .padding(.horizontal, PasserelleSpacing.sm + PasserelleSpacing.xs)
        .padding(.vertical, PasserelleSpacing.xs)
        .passerelleGlassCapsule(prominence: .regular)
    }
}
#endif
