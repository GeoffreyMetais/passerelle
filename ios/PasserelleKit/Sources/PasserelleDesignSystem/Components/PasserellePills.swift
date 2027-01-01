#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI

/// Rounded tonal frame enclosing a file-type or section SF Symbol icon.
public struct PasserelleIconBadge: View {
    @Environment(\.passerelleColors) private var colors

    private let systemName: String
    private let containerColor: Color?
    private let contentColor: Color?
    private let size: CGFloat
    private let iconSize: CGFloat
    private let accessibilityLabel: String?

    public init(
        systemName: String,
        containerColor: Color? = nil,
        contentColor: Color? = nil,
        size: CGFloat = 40,
        iconSize: CGFloat = 18,
        accessibilityLabel: String? = nil
    ) {
        self.systemName = systemName
        self.containerColor = containerColor
        self.contentColor = contentColor
        self.size = size
        self.iconSize = iconSize
        self.accessibilityLabel = accessibilityLabel
    }

    public var body: some View {
        let shape = RoundedRectangle(cornerRadius: PasserelleShapes.small, style: .continuous)

        ZStack {
            shape.fill(containerColor ?? colors.surfaceContainer)
            Image(systemName: systemName)
                .font(.system(size: iconSize, weight: .medium))
                .foregroundStyle(contentColor ?? colors.onSurfaceVariant)
        }
        .frame(width: size, height: size)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityLabel ?? "")
        .accessibilityHidden(accessibilityLabel == nil)
    }
}

/// Authentic Apple Settings 30x30 continuous-rounded-square badge with a crisp white SF Symbol glyph.
public struct PasserelleSettingsIconBadge: View {
    private let systemName: String
    private let tint: Color
    private let accessibilityLabel: String?

    public init(
        systemName: String,
        tint: Color,
        accessibilityLabel: String? = nil
    ) {
        self.systemName = systemName
        self.tint = tint
        self.accessibilityLabel = accessibilityLabel
    }

    public var body: some View {
        let shape = RoundedRectangle(cornerRadius: 7, style: .continuous)

        ZStack {
            shape.fill(tint.gradient)
            Image(systemName: systemName)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
        }
        .frame(width: 30, height: 30)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityLabel ?? "")
        .accessibilityHidden(accessibilityLabel == nil)
    }
}

/// Pill-shaped semantic status badge (Active, Revoked, Expired, Count).
public struct PasserelleStatusPill: View {
    @Environment(\.colorScheme) private var colorScheme

    private let label: String
    private let tone: PasserelleStatusTone
    private let leadingDot: Bool

    public init(
        label: String,
        tone: PasserelleStatusTone,
        leadingDot: Bool = false
    ) {
        self.label = label
        self.tone = tone
        self.leadingDot = leadingDot
    }

    public var body: some View {
        let spec = PasserelleStatusPillSpec.resolve(tone: tone, isDark: colorScheme == .dark)

        HStack(alignment: .center, spacing: 5) {
            if leadingDot {
                Circle()
                    .fill(Color(rgbHex: spec.dotHex))
                    .frame(width: 6, height: 6)
            }

            Text(label)
                .passerelleTypography(PasserelleTypography.labelSmall)
                .fontWeight(.semibold)
                .foregroundStyle(Color(rgbHex: spec.contentHex))
                .lineLimit(1)
        }
        .padding(.horizontal, PasserelleSpacing.sm + 2)
        .padding(.vertical, PasserelleSpacing.xs)
        .background(Color(rgbHex: spec.containerHex), in: Capsule(style: .continuous))
    }
}

/// Liquid Glass interactive filter or segmented option chip.
public struct PasserelleFilterPill: View {
    @Environment(\.passerelleColors) private var colors

    private let label: String
    private let selected: Bool
    private let count: Int?
    private let showCheckOnSelected: Bool
    private let leadingSystemImage: String?
    private let trailingSystemImage: String?
    private let action: () -> Void

    public init(
        label: String,
        selected: Bool,
        count: Int? = nil,
        showCheckOnSelected: Bool = false,
        leadingSystemImage: String? = nil,
        trailingSystemImage: String? = nil,
        action: @escaping () -> Void
    ) {
        self.label = label
        self.selected = selected
        self.count = count
        self.showCheckOnSelected = showCheckOnSelected
        self.leadingSystemImage = leadingSystemImage
        self.trailingSystemImage = trailingSystemImage
        self.action = action
    }

    public var body: some View {
        let contentColor = selected ? colors.onPrimaryContainer : colors.onSurfaceVariant

        let button = Button(action: action) {
            HStack(alignment: .center, spacing: PasserelleSpacing.xs + 2) {
                if showCheckOnSelected && selected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 13, weight: .semibold))
                } else if let leadingSystemImage {
                    Image(systemName: leadingSystemImage)
                        .font(.system(size: 13, weight: .medium))
                }

                Text(label)
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .lineLimit(1)

                if let count {
                    Text(String(count))
                        .passerelleTypography(PasserelleTypography.labelSmall)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 1)
                        .background(
                            selected ? colors.primary.opacity(0.14) : colors.surfaceContainer,
                            in: Capsule(style: .continuous)
                        )
                }

                if let trailingSystemImage {
                    Image(systemName: trailingSystemImage)
                        .font(.system(size: 13, weight: .medium))
                }
            }
            .foregroundStyle(contentColor)
            .padding(.horizontal, PasserelleSpacing.sm + PasserelleSpacing.xs)
            .padding(.vertical, 7)
            .passerelleGlassCapsule(prominence: selected ? .tintedPrimary : .regular, interactive: true)
        }
        .buttonStyle(.plain)

        #if os(iOS)
        button.hoverEffect(.highlight)
        #else
        button
        #endif
    }
}
#endif
