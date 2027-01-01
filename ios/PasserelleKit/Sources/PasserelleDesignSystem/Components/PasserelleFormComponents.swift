#if canImport(SwiftUI)
import PasserelleDesignTokens
import PasserellePresentation
import SwiftUI

/// Secure password field with an accessible visibility toggle.
public struct PasserellePasswordField: View {
    @Environment(\.passerelleColors) private var colors

    @Binding private var text: String
    @State private var isRevealed = false
    private let title: String
    private let isEnabled: Bool
    private let leadingSystemImage: String?
    private let showPasswordLabel: String
    private let hidePasswordLabel: String

    public init(
        title: String,
        text: Binding<String>,
        isEnabled: Bool = true,
        leadingSystemImage: String? = nil,
        showPasswordLabel: String = PasserelleL10n.string(forKey: "auth_show_password"),
        hidePasswordLabel: String = PasserelleL10n.string(forKey: "auth_hide_password")
    ) {
        self.title = title
        _text = text
        self.isEnabled = isEnabled
        self.leadingSystemImage = leadingSystemImage
        self.showPasswordLabel = showPasswordLabel
        self.hidePasswordLabel = hidePasswordLabel
    }

    public var body: some View {
        let shape = RoundedRectangle(cornerRadius: PasserelleShapes.small, style: .continuous)

        HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
            if let leadingSystemImage {
                Image(systemName: leadingSystemImage)
                    .font(.system(size: 16, weight: .medium))
                    .foregroundStyle(colors.onSurfaceVariant)
                    .accessibilityHidden(true)
            }

            Group {
                if isRevealed {
                    TextField(title, text: $text)
                } else {
                    SecureField(title, text: $text)
                }
            }
            .passerelleTypography(PasserelleTypography.bodyLarge)
            .foregroundStyle(colors.onSurface)
            .textFieldStyle(.plain)
            #if os(iOS)
            .textInputAutocapitalization(.never)
            #endif
            .autocorrectionDisabled()
            .disabled(!isEnabled)

            toggleButton
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .frame(minHeight: 48)
        .background(colors.surfaceContainerLowest, in: shape)
        .overlay {
            shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
        }
        .opacity(isEnabled ? 1.0 : 0.6)
    }

    @ViewBuilder
    private var toggleButton: some View {
        let label = isRevealed ? hidePasswordLabel : showPasswordLabel
        let icon = isRevealed ? "eye.slash" : "eye"
        let button = Button {
            isRevealed.toggle()
        } label: {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .frame(width: 28, height: 28)
        }
        .buttonStyle(.plain)
        .disabled(!isEnabled)
        .accessibilityLabel(label)

        #if os(iOS)
        button.hoverEffect(.highlight)
        #else
        button
        #endif
    }
}

/// Numeric text input paired with a segmented unit picker (e.g., KB / MB / GB).
public struct PasserelleNumericUnitField<Unit: Hashable>: View {
    @Environment(\.passerelleColors) private var colors

    @Binding private var value: String
    @Binding private var selectedUnit: Unit
    private let title: String
    private let units: [Unit]
    private let unitLabel: (Unit) -> String
    private let isEnabled: Bool

    public init(
        title: String,
        value: Binding<String>,
        units: [Unit],
        selectedUnit: Binding<Unit>,
        unitLabel: @escaping (Unit) -> String,
        isEnabled: Bool = true
    ) {
        self.title = title
        _value = value
        self.units = units
        _selectedUnit = selectedUnit
        self.unitLabel = unitLabel
        self.isEnabled = isEnabled
    }

    public var body: some View {
        let shape = RoundedRectangle(cornerRadius: PasserelleShapes.small, style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
                TextField(title, text: $value)
                    .passerelleTypography(PasserelleTypography.bodyLarge)
                    .foregroundStyle(colors.onSurface)
                    .textFieldStyle(.plain)
                    #if os(iOS)
                    .keyboardType(.decimalPad)
                    #endif
                    .disabled(!isEnabled)

                Text(unitLabel(selectedUnit))
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)
            }
            .padding(.horizontal, PasserelleSpacing.md)
            .frame(minHeight: 46)
            .background(colors.surfaceContainerLowest, in: shape)
            .overlay {
                shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
            }

            Picker(title, selection: $selectedUnit) {
                ForEach(units, id: \.self) { unit in
                    Text(unitLabel(unit)).tag(unit)
                }
            }
            .pickerStyle(.segmented)
            .disabled(!isEnabled)
        }
        .opacity(isEnabled ? 1.0 : 0.6)
    }
}

/// High-contrast error banner matching KMP `PasserelleErrorMessage`.
public struct PasserelleErrorBanner: View {
    @Environment(\.passerelleColors) private var colors

    private let message: String

    public init(message: String) {
        self.message = message
    }

    public var body: some View {
        let shape = RoundedRectangle(cornerRadius: PasserelleShapes.small, style: .continuous)

        HStack(alignment: .top, spacing: PasserelleSpacing.sm) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(colors.onErrorContainer)
                .padding(.top, 2)
                .accessibilityHidden(true)

            Text(message)
                .passerelleTypography(PasserelleTypography.bodySmall)
                .foregroundStyle(colors.onErrorContainer)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(PasserelleSpacing.sm)
        .background(colors.errorContainer, in: shape)
    }
}

/// Centered empty-state placeholder with a Liquid Glass emblem, title, optional subtitle, and CTA button.
public struct PasserelleEmptyStateView: View {
    @Environment(\.passerelleColors) private var colors

    private let systemName: String
    private let title: String
    private let subtitle: String?
    private let actionTitle: String?
    private let action: (() -> Void)?

    public init(
        systemName: String,
        title: String,
        subtitle: String? = nil,
        actionTitle: String? = nil,
        action: (() -> Void)? = nil
    ) {
        self.systemName = systemName
        self.title = title
        self.subtitle = subtitle
        self.actionTitle = actionTitle
        self.action = action
    }

    public var body: some View {
        VStack(alignment: .center, spacing: PasserelleSpacing.md) {
            Image(systemName: systemName)
                .font(.system(size: 26, weight: .medium))
                .foregroundStyle(colors.primary)
                .frame(width: 60, height: 60)
                .passerelleGlassCapsule(prominence: .tintedPrimary)
                .accessibilityHidden(true)

            VStack(alignment: .center, spacing: PasserelleSpacing.xs) {
                Text(title)
                    .passerelleTypography(PasserelleTypography.titleMedium)
                    .foregroundStyle(colors.onSurface)
                    .multilineTextAlignment(.center)

                if let subtitle {
                    Text(subtitle)
                        .passerelleTypography(PasserelleTypography.bodyMedium)
                        .foregroundStyle(colors.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                }
            }

            if let actionTitle, let action {
                Button(action: action) {
                    Text(actionTitle)
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onPrimaryContainer)
                        .padding(.horizontal, PasserelleSpacing.md)
                        .padding(.vertical, PasserelleSpacing.sm)
                }
                .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
            }
        }
        .padding(PasserelleSpacing.lg)
        .frame(maxWidth: PasserelleLayout.maxFormWidth)
    }
}

/// Liquid Glass progress capsule displaying determinate or indeterminate transfer progress.
public struct PasserelleProgressPill: View {
    @Environment(\.passerelleColors) private var colors

    private let label: String
    private let progress: Double?

    public init(label: String, progress: Double? = nil) {
        self.label = label
        self.progress = progress
    }

    public var body: some View {
        HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
            if let progress {
                ProgressView(value: min(max(progress, 0.0), 1.0))
                    .progressViewStyle(.circular)
                    .controlSize(.small)
                    .tint(colors.primary)
            } else {
                ProgressView()
                    .progressViewStyle(.circular)
                    .controlSize(.small)
                    .tint(colors.primary)
            }

            Text(label)
                .passerelleTypography(PasserelleTypography.labelMedium)
                .foregroundStyle(colors.onSurface)
                .lineLimit(1)
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .padding(.vertical, PasserelleSpacing.sm)
        .passerelleGlassCapsule(prominence: .tintedPrimary)
    }
}
#endif
