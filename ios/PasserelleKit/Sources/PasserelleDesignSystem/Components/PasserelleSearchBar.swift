#if canImport(SwiftUI)
import PasserelleDesignTokens
import SwiftUI

/// Pill-shaped Liquid Glass omni-search bar matching the Passerelle Core toolbar specification.
public struct PasserelleSearchBar: View {
    @Environment(\.passerelleColors) private var colors

    @Binding private var query: String
    private let placeholder: String
    private let clearAccessibilityLabel: String
    private let shortcutHint: String?
    private let onClear: (() -> Void)?

    public init(
        query: Binding<String>,
        placeholder: String,
        clearAccessibilityLabel: String,
        shortcutHint: String? = nil,
        onClear: (() -> Void)? = nil
    ) {
        _query = query
        self.placeholder = placeholder
        self.clearAccessibilityLabel = clearAccessibilityLabel
        self.shortcutHint = shortcutHint
        self.onClear = onClear
    }

    public var body: some View {
        HStack(alignment: .center, spacing: PasserelleSpacing.sm) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .accessibilityHidden(true)

            TextField(placeholder, text: $query)
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurface)
                .textFieldStyle(.plain)
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .autocorrectionDisabled()

            if !query.isEmpty {
                clearButton
            } else if let shortcutHint {
                Text(shortcutHint)
                    .passerelleTypography(PasserelleTypography.labelSmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(
                        colors.surfaceContainerLow,
                        in: RoundedRectangle(cornerRadius: PasserelleShapes.extraSmall, style: .continuous)
                    )
            }
        }
        .padding(.leading, PasserelleSpacing.md)
        .padding(.trailing, PasserelleSpacing.sm)
        .frame(height: 44)
        .passerelleGlassCapsule(prominence: .regular, interactive: true)
    }

    @ViewBuilder
    private var clearButton: some View {
        let button = Button {
            if let onClear {
                onClear()
            } else {
                query = ""
            }
        } label: {
            Image(systemName: "xmark.circle.fill")
                .font(.system(size: 16))
                .foregroundStyle(colors.onSurfaceVariant)
                .frame(width: 32, height: 32)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(clearAccessibilityLabel)

        #if os(iOS)
        button.hoverEffect(.highlight)
        #else
        button
        #endif
    }
}
#endif
