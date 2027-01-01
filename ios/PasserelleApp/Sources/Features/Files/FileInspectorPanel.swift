import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Native iOS inset-grouped file/folder inspector and custom share creation panel.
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
    @State private var isPasswordRevealed = false

    var body: some View {
        List {
            headerAndQuickActionsSection

            if let created = state.lastCreatedShare, created.relativePath == item.path {
                createdShareSection(created)
            }

            if state.isLoadingSelectedShares || !state.selectedItemShares.isEmpty {
                existingSharesSection
            }

            createShareFormSection
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
    }

    private var headerAndQuickActionsSection: some View {
        Section {
            HStack(spacing: PasserelleSpacing.sm) {
                FileItemVisuals.thumbnailOrBadge(
                    item: item,
                    thumbnailData: state.thumbnails[item.path],
                    size: 52,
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
            .padding(.vertical, 4)

            VStack(spacing: PasserelleSpacing.sm) {
                Button(action: onQuickShare) {
                    Label(
                        PasserelleL10n.string(forKey: "files_share_action_quick"),
                        systemImage: "link.badge.plus"
                    )
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onPrimary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 4)
                }
                .passerelleProminentGlassButton(tint: colors.primary)
                .controlSize(.large)

                if !item.isDirectory || isPreviewableFile(item) {
                    PasserelleGlassContainer(spacing: 8) {
                        HStack(spacing: PasserelleSpacing.sm) {
                            if !item.isDirectory {
                                Button(action: onDownload) {
                                    Label(
                                        PasserelleL10n.string(forKey: "action_download"),
                                        systemImage: "arrow.down.circle"
                                    )
                                    .passerelleTypography(PasserelleTypography.labelMedium)
                                    .frame(maxWidth: .infinity)
                                }
                                .passerelleGlassButton()
                            }

                            if isPreviewableFile(item) {
                                Button(action: onPreview) {
                                    Label(
                                        PasserelleL10n.string(forKey: "action_preview"),
                                        systemImage: "eye"
                                    )
                                    .passerelleTypography(PasserelleTypography.labelMedium)
                                    .frame(maxWidth: .infinity)
                                }
                                .passerelleGlassButton()
                            }
                        }
                    }
                }
            }
            .padding(.vertical, 4)

            if isEditableTextFile(item) {
                Button(action: onOpenEditor) {
                    Label(PasserelleL10n.string(forKey: "action_open_editor"), systemImage: "doc.text")
                }
            }
            if state.isSearchActive {
                Button(action: onOpenParentFolder) {
                    Label(PasserelleL10n.string(forKey: "files_open_parent_folder"), systemImage: "folder")
                }
            }
            if item.isDirectory && item.isWritable {
                Button(action: onCreateFileRequest) {
                    Label(
                        PasserelleL10n.string(forKey: "requests_create_action"),
                        systemImage: "tray.and.arrow.down"
                    )
                }
            }
            if state.canRenameItem(item) {
                Button(action: onRename) {
                    Label(PasserelleL10n.string(forKey: "action_rename"), systemImage: "pencil")
                }
            }
            if state.canDeleteItem(item) {
                Button(role: .destructive, action: onDelete) {
                    Label(PasserelleL10n.string(forKey: "action_delete"), systemImage: "trash")
                }
            }
        }
    }

    private func createdShareSection(_ share: PasserelleDomain.ShareLink) -> some View {
        Section(PasserelleL10n.string(forKey: "files_share_created_title")) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(share.publicUrl)
                    .font(.system(.caption, design: .monospaced))
                    .foregroundStyle(colors.primary)
                    .textSelection(.enabled)

                shareActionStrip(for: share)
            }
            .padding(.vertical, 4)
        }
    }

    @ViewBuilder
    private var existingSharesSection: some View {
        Section(
            PasserelleL10n.string(
                forKey: "files_existing_shares",
                arguments: [Int64(state.selectedItemShares.count)]
            )
        ) {
            if state.isLoadingSelectedShares {
                HStack {
                    Spacer()
                    ProgressView()
                    Spacer()
                }
            } else {
                ForEach(state.selectedItemShares) { share in
                    VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                        HStack {
                            Text("/d/\(share.slug)")
                                .font(.system(.subheadline, design: .monospaced, weight: .semibold))
                                .foregroundStyle(colors.primary)
                            Spacer()
                            if share.hasPassword {
                                Image(systemName: "lock.fill")
                                    .font(.system(size: 12))
                                    .foregroundStyle(colors.onSurfaceVariant)
                            }
                        }

                        shareActionStrip(for: share)
                    }
                    .padding(.vertical, 4)
                }
            }
        }
    }

    private func shareActionStrip(for share: PasserelleDomain.ShareLink) -> some View {
        PasserelleActionStrip {
            Button {
                onCopyLink(share.publicUrl)
            } label: {
                Label(PasserelleL10n.string(forKey: "action_copy_link"), systemImage: "doc.on.doc")
                    .passerelleTypography(PasserelleTypography.labelSmall)
            }
            .buttonStyle(.plain)

            Spacer(minLength: 0)

            Button {
                onShareLink(share)
            } label: {
                Label(PasserelleL10n.string(forKey: "action_share"), systemImage: "square.and.arrow.up")
                    .passerelleTypography(PasserelleTypography.labelSmall)
            }
            .buttonStyle(.plain)

            Spacer(minLength: 0)

            Button {
                onOpenQr(share)
            } label: {
                Label(PasserelleL10n.string(forKey: "action_qr_code"), systemImage: "qrcode")
                    .passerelleTypography(PasserelleTypography.labelSmall)
            }
            .buttonStyle(.plain)
        }
    }

    private var createShareFormSection: some View {
        let form = state.createShareForm

        return Section(
            PasserelleL10n.string(
                forKey: "files_create_share_title",
                arguments: [item.name]
            )
        ) {
            Picker(
                PasserelleL10n.string(forKey: "files_expiry_label"),
                selection: Binding(get: { form.expiryPreset }, set: onExpiryChanged)
            ) {
                ForEach(ExpiryPreset.allCases, id: \.self) { preset in
                    Text(expiryLabel(preset)).tag(preset)
                }
            }
            .pickerStyle(.menu)

            Picker(
                PasserelleL10n.string(forKey: "files_quota_label"),
                selection: Binding(get: { form.quotaPreset }, set: onQuotaChanged)
            ) {
                ForEach(QuotaPreset.allCases, id: \.self) { preset in
                    Text(quotaLabel(preset)).tag(preset)
                }
            }
            .pickerStyle(.menu)

            TextField(
                PasserelleL10n.string(forKey: "files_quota_custom"),
                text: Binding(get: { form.customQuotaText }, set: onCustomQuotaChanged)
            )
            #if os(iOS)
            .keyboardType(.numberPad)
            #endif

            HStack(spacing: PasserelleSpacing.sm) {
                Group {
                    if isPasswordRevealed {
                        TextField(
                            PasserelleL10n.string(forKey: "files_password_optional"),
                            text: Binding(get: { form.password }, set: onPasswordChanged)
                        )
                    } else {
                        SecureField(
                            PasserelleL10n.string(forKey: "files_password_optional"),
                            text: Binding(get: { form.password }, set: onPasswordChanged)
                        )
                    }
                }
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .autocorrectionDisabled()

                Button {
                    isPasswordRevealed.toggle()
                } label: {
                    Image(systemName: isPasswordRevealed ? "eye.slash" : "eye")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(colors.onSurfaceVariant)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(
                    PasserelleL10n.string(forKey: isPasswordRevealed ? "auth_hide_password" : "auth_show_password")
                )
            }

            TextField(
                PasserelleL10n.string(forKey: "files_custom_slug_optional"),
                text: Binding(get: { form.customSlug }, set: onCustomSlugChanged)
            )
            #if os(iOS)
            .textInputAutocapitalization(.never)
            #endif
            .autocorrectionDisabled()

            if item.isDirectory {
                Toggle(
                    PasserelleL10n.string(forKey: "share_allow_folder_browse"),
                    isOn: Binding(get: { form.allowFolderBrowse }, set: onAllowFolderBrowseChanged)
                )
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
                    } else {
                        Text(PasserelleL10n.string(forKey: "files_create_share_button"))
                    }
                }
                .passerelleTypography(PasserelleTypography.labelLarge)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 4)
            }
            .passerelleProminentGlassButton(tint: colors.primary)
            .controlSize(.large)
            .disabled(form.isSubmitting)
            .padding(.vertical, 4)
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
