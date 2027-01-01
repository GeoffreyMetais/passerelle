import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// File/folder inspector and custom share creation drawer.
struct FileInspectorPanel: View {
    let item: FileItem
    let state: FilesUiState
    let onClose: () -> Void
    let onQuickShare: () -> Void
    let onCopyLink: (String) -> Void
    let onShareLink: (PasserelleDomain.ShareLink) -> Void
    let onOpenQr: (PasserelleDomain.ShareLink) -> Void
    let onExpiryChanged: (ExpiryPreset) -> Void
    let onQuotaChanged: (QuotaPreset) -> Void
    let onCustomQuotaChanged: (String) -> Void
    let onPasswordChanged: (String) -> Void
    let onCustomSlugChanged: (String) -> Void
    let onAllowFolderBrowseChanged: (Bool) -> Void
    let onCreateShare: () -> Void
    let onDownload: () -> Void
    let onPreview: () -> Void
    let onOpenEditor: () -> Void
    let onRename: () -> Void
    let onDelete: () -> Void
    let onOpenParentFolder: () -> Void
    let onCreateFileRequest: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                headerSection

                quickActionsSection

                if let created = state.lastCreatedShare, created.relativePath == item.path {
                    createdShareSection(created)
                }

                existingSharesSection

                createShareFormSection
            }
            .padding(PasserelleSpacing.md)
        }
        .background(colors.background)
    }

    private var headerSection: some View {
        PasserelleSurfaceCard(useGlass: true) {
            HStack(spacing: PasserelleSpacing.sm) {
                FileItemVisuals.thumbnailOrBadge(
                    item: item,
                    thumbnailData: state.thumbnails[item.path],
                    size: 48,
                    colors: colors
                )

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.name)
                        .passerelleTypography(PasserelleTypography.titleMedium)
                        .foregroundStyle(colors.onSurface)
                        .lineLimit(2)

                    Text(FileItemVisuals.metadataLine(for: item))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                }

                Spacer(minLength: 0)

                Button(action: onClose) {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 20))
                        .foregroundStyle(colors.onSurfaceVariant)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(PasserelleL10n.string(forKey: "action_close"))
            }
            .padding(PasserelleSpacing.md)
        }
    }

    private var quickActionsSection: some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
            Button(action: onQuickShare) {
                Label(PasserelleL10n.string(forKey: "files_share_action_quick"), systemImage: "link.badge.plus")
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onPrimary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(colors.primary, in: Capsule(style: .continuous))
            }
            .buttonStyle(.plain)

            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: 120), spacing: PasserelleSpacing.xs)],
                spacing: PasserelleSpacing.xs
            ) {
                if !item.isDirectory {
                    actionChip(title: PasserelleL10n.string(forKey: "action_download"), systemName: "arrow.down.circle", action: onDownload)
                }
                if isPreviewableFile(item) {
                    actionChip(title: PasserelleL10n.string(forKey: "action_preview"), systemName: "eye", action: onPreview)
                }
                if isEditableTextFile(item) {
                    actionChip(title: PasserelleL10n.string(forKey: "action_open_editor"), systemName: "doc.text", action: onOpenEditor)
                }
                if state.isSearchActive {
                    actionChip(
                        title: PasserelleL10n.string(forKey: "files_open_parent_folder"),
                        systemName: "folder",
                        action: onOpenParentFolder
                    )
                }
                if item.isDirectory && item.isWritable {
                    actionChip(
                        title: PasserelleL10n.string(forKey: "requests_create_action"),
                        systemName: "tray.and.arrow.down",
                        action: onCreateFileRequest
                    )
                }
                if state.canRenameItem(item) {
                    actionChip(title: PasserelleL10n.string(forKey: "action_rename"), systemName: "pencil", action: onRename)
                }
                if state.canDeleteItem(item) {
                    actionChip(
                        title: PasserelleL10n.string(forKey: "action_delete"),
                        systemName: "trash",
                        isDestructive: true,
                        action: onDelete
                    )
                }
            }
        }
    }

    private func actionChip(
        title: String,
        systemName: String,
        isDestructive: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Label(title, systemImage: systemName)
                .passerelleTypography(PasserelleTypography.labelMedium)
                .foregroundStyle(isDestructive ? colors.error : colors.onSurface)
                .lineLimit(1)
                .padding(.horizontal, PasserelleSpacing.sm)
                .padding(.vertical, PasserelleSpacing.xs + 2)
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(PasserelleGlassButtonStyle(prominence: isDestructive ? .tintedDanger : .regular))
    }

    private func createdShareSection(_ share: PasserelleDomain.ShareLink) -> some View {
        PasserelleSurfaceCard(selected: true, useGlass: true) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(PasserelleL10n.string(forKey: "files_share_created_title"))
                    .passerelleTypography(PasserelleTypography.titleSmall)
                    .foregroundStyle(colors.primary)

                Text(share.publicUrl)
                    .font(.system(.caption, design: .monospaced))
                    .foregroundStyle(colors.onSurface)
                    .textSelection(.enabled)

                PasserelleActionStrip {
                    Button {
                        onCopyLink(share.publicUrl)
                    } label: {
                        Label(PasserelleL10n.string(forKey: "action_copy_link"), systemImage: "doc.on.doc")
                            .passerelleTypography(PasserelleTypography.labelMedium)
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    Button {
                        onShareLink(share)
                    } label: {
                        Label(PasserelleL10n.string(forKey: "action_share"), systemImage: "square.and.arrow.up")
                            .passerelleTypography(PasserelleTypography.labelMedium)
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    Button {
                        onOpenQr(share)
                    } label: {
                        Label(PasserelleL10n.string(forKey: "action_qr_code"), systemImage: "qrcode")
                            .passerelleTypography(PasserelleTypography.labelMedium)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(PasserelleSpacing.md)
        }
    }

    @ViewBuilder
    private var existingSharesSection: some View {
        if state.isLoadingSelectedShares {
            ProgressView()
                .frame(maxWidth: .infinity)
        } else if !state.selectedItemShares.isEmpty {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(
                    PasserelleL10n.string(
                        forKey: "files_existing_shares",
                        arguments: [Int64(state.selectedItemShares.count)]
                    )
                )
                .passerelleTypography(PasserelleTypography.titleSmall)
                .foregroundStyle(colors.onSurface)

                ForEach(state.selectedItemShares) { share in
                    PasserelleSurfaceCard(useGlass: false) {
                        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                            HStack {
                                Text("/d/\(share.slug)")
                                    .passerelleTypography(PasserelleTypography.labelLarge)
                                    .foregroundStyle(colors.primary)
                                Spacer()
                                if share.hasPassword {
                                    Image(systemName: "lock.fill")
                                        .font(.system(size: 12))
                                        .foregroundStyle(colors.onSurfaceVariant)
                                }
                            }

                            PasserelleActionStrip {
                                Button {
                                    onCopyLink(share.publicUrl)
                                } label: {
                                    Label(PasserelleL10n.string(forKey: "action_copy_link"), systemImage: "doc.on.doc")
                                        .passerelleTypography(PasserelleTypography.labelSmall)
                                }
                                .buttonStyle(.plain)
                                Spacer()
                                Button {
                                    onShareLink(share)
                                } label: {
                                    Label(PasserelleL10n.string(forKey: "action_share"), systemImage: "square.and.arrow.up")
                                        .passerelleTypography(PasserelleTypography.labelSmall)
                                }
                                .buttonStyle(.plain)
                                Spacer()
                                Button {
                                    onOpenQr(share)
                                } label: {
                                    Label(PasserelleL10n.string(forKey: "action_qr_code"), systemImage: "qrcode")
                                        .passerelleTypography(PasserelleTypography.labelSmall)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(PasserelleSpacing.sm)
                    }
                }
            }
        }
    }

    private var createShareFormSection: some View {
        let form = state.createShareForm
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)

        return PasserelleSurfaceCard(useGlass: false) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(
                    PasserelleL10n.string(
                        forKey: "files_create_share_title",
                        arguments: [item.name]
                    )
                )
                .passerelleTypography(PasserelleTypography.titleSmall)
                .foregroundStyle(colors.onSurface)

                Text(PasserelleL10n.string(forKey: "files_expiry_label"))
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: PasserelleSpacing.xs) {
                        ForEach(ExpiryPreset.allCases, id: \.self) { preset in
                            PasserelleFilterPill(
                                label: expiryLabel(preset),
                                selected: form.expiryPreset == preset,
                                showCheckOnSelected: true
                            ) {
                                onExpiryChanged(preset)
                            }
                        }
                    }
                }

                Text(PasserelleL10n.string(forKey: "files_quota_label"))
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: PasserelleSpacing.xs) {
                        ForEach(QuotaPreset.allCases, id: \.self) { preset in
                            PasserelleFilterPill(
                                label: quotaLabel(preset),
                                selected: form.customQuotaText.isEmpty && form.quotaPreset == preset,
                                showCheckOnSelected: true
                            ) {
                                onQuotaChanged(preset)
                            }
                        }
                    }
                }

                TextField(
                    PasserelleL10n.string(forKey: "files_quota_custom"),
                    text: Binding(
                        get: { form.customQuotaText },
                        set: onCustomQuotaChanged
                    )
                )
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .textFieldStyle(.plain)
                #if os(iOS)
                .keyboardType(.numberPad)
                #endif
                .padding(.horizontal, PasserelleSpacing.sm)
                .frame(height: 40)
                .background(colors.surfaceContainerLowest, in: shape)
                .overlay {
                    shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
                }

                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "files_password_optional"),
                    text: Binding(
                        get: { form.password },
                        set: onPasswordChanged
                    )
                )

                TextField(
                    PasserelleL10n.string(forKey: "files_custom_slug_optional"),
                    text: Binding(
                        get: { form.customSlug },
                        set: onCustomSlugChanged
                    )
                )
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .textFieldStyle(.plain)
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .autocorrectionDisabled()
                .padding(.horizontal, PasserelleSpacing.sm)
                .frame(height: 42)
                .background(colors.surfaceContainerLowest, in: shape)
                .overlay {
                    shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
                }

                if item.isDirectory {
                    Toggle(
                        PasserelleL10n.string(forKey: "share_allow_folder_browse"),
                        isOn: Binding(
                            get: { form.allowFolderBrowse },
                            set: onAllowFolderBrowseChanged
                        )
                    )
                    .passerelleTypography(PasserelleTypography.bodyMedium)
                    .tint(colors.primary)
                }

                if let error = form.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                Button(action: onCreateShare) {
                    Group {
                        if form.isSubmitting {
                            ProgressView()
                                .controlSize(.small)
                                .tint(colors.onPrimary)
                        } else {
                            Text(PasserelleL10n.string(forKey: "files_create_share_button"))
                        }
                    }
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onPrimary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(colors.primary, in: Capsule(style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(form.isSubmitting)
            }
            .padding(PasserelleSpacing.md)
        }
    }

    private func expiryLabel(_ preset: ExpiryPreset) -> String {
        switch preset {
        case .oneHour: return PasserelleL10n.string(forKey: "files_expiry_1h")
        case .oneDay: return PasserelleL10n.string(forKey: "files_expiry_24h")
        case .sevenDays: return PasserelleL10n.string(forKey: "files_expiry_7d")
        case .thirtyDays: return PasserelleL10n.string(forKey: "files_expiry_30d")
        case .never: return PasserelleL10n.string(forKey: "files_expiry_never")
        }
    }

    private func quotaLabel(_ preset: QuotaPreset) -> String {
        switch preset {
        case .one: return PasserelleL10n.string(forKey: "files_quota_1")
        case .five: return PasserelleL10n.string(forKey: "files_quota_5")
        case .ten: return PasserelleL10n.string(forKey: "files_quota_10")
        case .unlimited: return PasserelleL10n.string(forKey: "files_quota_unlimited")
        }
    }
}
