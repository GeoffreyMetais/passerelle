import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI
#if canImport(UIKit)
import UIKit
#endif

/// View modifier hosting all modal sheets and confirmation alerts for the Files feature.
struct FileDialogsModifier: ViewModifier {
    @Bindable var viewModel: FilesViewModel

    @Environment(\.passerelleColors) private var colors

    func body(content: Content) -> some View {
        let state = viewModel.state

        content
            .sheet(
                isPresented: Binding(
                    get: { state.renameDialog != nil },
                    set: { if !$0 { viewModel.dismissRenameDialog() } }
                )
            ) {
                if let dialog = state.renameDialog {
                    RenameDialogSheet(
                        dialog: dialog,
                        onNameChanged: { viewModel.onRenameNameChanged($0) },
                        onConfirm: { viewModel.confirmRename() },
                        onDismiss: { viewModel.dismissRenameDialog() }
                    )
                    .presentationDetents([.medium])
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.createFolderDialog != nil },
                    set: { if !$0 { viewModel.dismissCreateFolderDialog() } }
                )
            ) {
                if let dialog = state.createFolderDialog {
                    CreateFolderDialogSheet(
                        dialog: dialog,
                        onNameChanged: { viewModel.onCreateFolderNameChanged($0) },
                        onConfirm: { viewModel.confirmCreateFolder() },
                        onDismiss: { viewModel.dismissCreateFolderDialog() }
                    )
                    .presentationDetents([.medium])
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.destinationPicker != nil },
                    set: { if !$0 { viewModel.dismissDestinationPicker() } }
                )
            ) {
                if let picker = state.destinationPicker {
                    DestinationPickerSheet(
                        picker: picker,
                        onNavigate: { viewModel.navigateDestinationPicker(path: $0) },
                        onNavigateUp: { viewModel.navigateDestinationPickerUp() },
                        onConfirm: { viewModel.confirmDestinationPicker() },
                        onDismiss: { viewModel.dismissDestinationPicker() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.collectionShareDialog != nil },
                    set: { if !$0 { viewModel.dismissCollectionShareDialog() } }
                )
            ) {
                if let dialog = state.collectionShareDialog {
                    CollectionShareDialogSheet(
                        dialog: dialog,
                        onTitleChanged: { viewModel.onCollectionTitleChanged($0) },
                        onExpiryChanged: { viewModel.onCollectionExpiryChanged($0) },
                        onPasswordChanged: { viewModel.onCollectionPasswordChanged($0) },
                        onSlugChanged: { viewModel.onCollectionSlugChanged($0) },
                        onConfirm: { viewModel.confirmCollectionShare() },
                        onDismiss: { viewModel.dismissCollectionShareDialog() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.fileRequestDialog != nil },
                    set: { if !$0 { viewModel.dismissFileRequestDialog() } }
                )
            ) {
                if let dialog = state.fileRequestDialog {
                    FileRequestDialogSheet(
                        dialog: dialog,
                        onUpdate: { viewModel.updateFileRequestDialog($0) },
                        onConfirm: { viewModel.submitFileRequest() },
                        onDismiss: { viewModel.dismissFileRequestDialog() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.textEditor != nil },
                    set: { if !$0 { viewModel.requestCloseTextEditor() } }
                )
            ) {
                if let editor = state.textEditor {
                    TextEditorSheetView(
                        editor: editor,
                        onSetViewMode: { viewModel.setTextEditorViewMode($0) },
                        onContentChanged: { viewModel.onTextEditorContentChanged($0) },
                        onSave: { viewModel.saveTextEditor(forceOverwrite: $0) },
                        onReload: { viewModel.reloadTextEditor() },
                        onRequestClose: { viewModel.requestCloseTextEditor() },
                        onDismissDiscard: { viewModel.dismissDiscardTextEditorConfirm() },
                        onForceClose: { viewModel.forceCloseTextEditor() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.filePreviewDialog != nil },
                    set: { if !$0 { viewModel.dismissFilePreview() } }
                )
            ) {
                if let preview = state.filePreviewDialog {
                    FilePreviewSheet(
                        preview: preview,
                        onOpenInBrowser: { viewModel.openItemInlineInBrowser(preview.item) },
                        onDownload: { viewModel.downloadDirect(preview.item) },
                        onDismiss: { viewModel.dismissFilePreview() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.qrSvgForModal != nil },
                    set: { if !$0 { viewModel.dismissQrModal() } }
                )
            ) {
                if let svg = state.qrSvgForModal {
                    QrModalSheet(
                        title: state.qrShareTitle ?? PasserelleL10n.string(forKey: "shares_qr_title"),
                        svgContent: svg,
                        onDismiss: { viewModel.dismissQrModal() }
                    )
                    .presentationDetents([.medium])
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.deleteDialog != nil },
                    set: { if !$0 { viewModel.dismissDeleteDialog() } }
                )
            ) {
                if let deleteDialog = state.deleteDialog {
                    DeleteConfirmSheet(
                        dialog: deleteDialog,
                        onConfirm: { viewModel.confirmDelete() },
                        onDismiss: { viewModel.dismissDeleteDialog() }
                    )
                    .presentationDetents([.medium])
                }
            }
            .alert(
                PasserelleL10n.string(forKey: "overwrite_confirm_title"),
                isPresented: Binding(
                    get: { state.overwriteConfirm != nil },
                    set: { if !$0 { viewModel.dismissOverwriteConfirm() } }
                )
            ) {
                Button(PasserelleL10n.string(forKey: "action_overwrite"), role: .destructive) {
                    viewModel.confirmOverwrite()
                }
                Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                    viewModel.dismissOverwriteConfirm()
                }
            } message: {
                if let error = state.overwriteConfirm?.error {
                    Text(error.resolveMessage())
                } else {
                    Text(PasserelleL10n.string(forKey: "overwrite_confirm_message"))
                }
            }
            .alert(
                PasserelleL10n.string(forKey: "files_share_created_title"),
                isPresented: Binding(
                    get: { state.createdCollectionUrl != nil },
                    set: { if !$0 { viewModel.dismissCreatedCollectionUrl() } }
                )
            ) {
                if let url = state.createdCollectionUrl {
                    Button(PasserelleL10n.string(forKey: "action_copy_link")) {
                        viewModel.copyLink(url)
                        viewModel.dismissCreatedCollectionUrl()
                    }
                }
                Button(PasserelleL10n.string(forKey: "action_close"), role: .cancel) {
                    viewModel.dismissCreatedCollectionUrl()
                }
            } message: {
                Text(state.createdCollectionUrl ?? "")
            }
            .alert(
                PasserelleL10n.string(forKey: "requests_created_title"),
                isPresented: Binding(
                    get: { state.createdFileRequestUrl != nil },
                    set: { if !$0 { viewModel.dismissCreatedFileRequestUrl() } }
                )
            ) {
                if let url = state.createdFileRequestUrl {
                    Button(PasserelleL10n.string(forKey: "action_copy_link")) {
                        viewModel.copyLink(url)
                        viewModel.dismissCreatedFileRequestUrl()
                    }
                }
                Button(PasserelleL10n.string(forKey: "action_close"), role: .cancel) {
                    viewModel.dismissCreatedFileRequestUrl()
                }
            } message: {
                Text(state.createdFileRequestUrl ?? "")
            }
    }
}

private struct RenameDialogSheet: View {
    let dialog: RenameDialogState
    let onNameChanged: (String) -> Void
    let onConfirm: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Text(PasserelleL10n.string(forKey: "rename_field_label"))
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)

                TextField(
                    PasserelleL10n.string(forKey: "rename_field_label"),
                    text: Binding(get: { dialog.newName }, set: onNameChanged)
                )
                .passerelleTypography(PasserelleTypography.bodyLarge)
                .textFieldStyle(.plain)
                .padding(.horizontal, PasserelleSpacing.md)
                .frame(minHeight: 46)
                .background(colors.surfaceContainerLowest, in: shape)
                .overlay {
                    shape.strokeBorder(dialog.validationError ? colors.error : colors.outlineVariant, lineWidth: 1)
                }

                if dialog.validationError {
                    PasserelleErrorBanner(message: PasserelleL10n.string(forKey: "rename_invalid_name_error"))
                } else if let error = dialog.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "rename_dialog_title", arguments: [dialog.item.name]))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "rename_confirm_button"), action: onConfirm)
                        .disabled(dialog.isSubmitting)
                }
            }
        }
    }
}

private struct CreateFolderDialogSheet: View {
    let dialog: CreateFolderDialogState
    let onNameChanged: (String) -> Void
    let onConfirm: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Text(PasserelleL10n.string(forKey: "create_folder_label"))
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)

                TextField(
                    PasserelleL10n.string(forKey: "create_folder_label"),
                    text: Binding(get: { dialog.name }, set: onNameChanged)
                )
                .passerelleTypography(PasserelleTypography.bodyLarge)
                .textFieldStyle(.plain)
                .padding(.horizontal, PasserelleSpacing.md)
                .frame(minHeight: 46)
                .background(colors.surfaceContainerLowest, in: shape)
                .overlay {
                    shape.strokeBorder(dialog.validationError ? colors.error : colors.outlineVariant, lineWidth: 1)
                }

                if dialog.validationError {
                    PasserelleErrorBanner(message: PasserelleL10n.string(forKey: "rename_invalid_name_error"))
                } else if let error = dialog.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "create_folder_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "create_folder_confirm"), action: onConfirm)
                        .disabled(dialog.isSubmitting)
                }
            }
        }
    }
}

private struct DeleteConfirmSheet: View {
    let dialog: DeleteDialogState
    let onConfirm: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                let firstItemName = dialog.items.first?.name ?? ""
                Text(
                    dialog.items.count == 1
                        ? PasserelleL10n.string(forKey: "delete_confirm_message_single")
                        : PasserelleL10n.string(
                            forKey: "delete_confirm_message_plural",
                            arguments: [Int64(dialog.items.count)]
                        )
                )
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurfaceVariant)

                if dialog.hasDirectory {
                    PasserelleErrorBanner(message: PasserelleL10n.string(forKey: "delete_confirm_recursive_warning"))
                }

                if dialog.isLoadingPreview {
                    ProgressView()
                } else if dialog.affectedShareCount > 0 {
                    PasserelleErrorBanner(
                        message: dialog.affectedShareCount == 1
                            ? PasserelleL10n.string(forKey: "delete_confirm_shares_warning_single")
                            : PasserelleL10n.string(
                                forKey: "delete_confirm_shares_warning_plural",
                                arguments: [dialog.affectedShareCount]
                            )
                    )
                }

                if let error = dialog.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                Spacer()

                Button(role: .destructive, action: onConfirm) {
                    Text(PasserelleL10n.string(forKey: "delete_confirm_button"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onError)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(colors.error, in: Capsule(style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(dialog.isDeleting)
                .accessibilityLabel(firstItemName)
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(
                dialog.items.count == 1
                    ? PasserelleL10n.string(forKey: "delete_confirm_title_single", arguments: [dialog.items.first?.name ?? ""])
                    : PasserelleL10n.string(
                        forKey: "delete_confirm_title_plural",
                        arguments: [Int64(dialog.items.count)]
                    )
            )
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
            }
        }
    }
}

private struct DestinationPickerSheet: View {
    let picker: DestinationPickerState
    let onNavigate: (String) -> Void
    let onNavigateUp: () -> Void
    let onConfirm: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        NavigationStack {
            VStack(spacing: PasserelleSpacing.sm) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: PasserelleSpacing.xs) {
                        ForEach(picker.breadcrumbs, id: \.path) { crumb in
                            PasserelleFilterPill(
                                label: crumb.path.isEmpty ? PasserelleL10n.string(forKey: "files_root_label") : crumb.name,
                                selected: crumb.path == picker.currentPath
                            ) {
                                onNavigate(crumb.path)
                            }
                        }
                    }
                    .padding(.horizontal, PasserelleSpacing.md)
                }

                if !picker.isCurrentDirWritable && !picker.isLoading {
                    PasserelleErrorBanner(message: PasserelleL10n.string(forKey: "destination_read_only_hint"))
                        .padding(.horizontal, PasserelleSpacing.md)
                }

                if let error = picker.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                        .padding(.horizontal, PasserelleSpacing.md)
                }

                if picker.isLoading {
                    Spacer()
                    ProgressView()
                    Spacer()
                } else {
                    List {
                        if picker.parentPath != nil {
                            Button(action: onNavigateUp) {
                                Label(PasserelleL10n.string(forKey: "files_open_parent_folder"), systemImage: "arrow.up.left")
                            }
                        }
                        ForEach(picker.directories, id: \.path) { dir in
                            Button {
                                onNavigate(dir.path)
                            } label: {
                                Label(dir.name, systemImage: "folder.fill")
                            }
                        }
                    }
                }
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(
                PasserelleL10n.string(forKey: picker.mode == .copy ? "copy_to_title" : "move_to_title")
            )
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(
                        PasserelleL10n.string(forKey: picker.mode == .copy ? "action_copy_here" : "action_move_here"),
                        action: onConfirm
                    )
                    .disabled(!picker.isCurrentDirWritable || picker.isSubmitting || picker.isLoading)
                }
            }
        }
    }
}

private struct CollectionShareDialogSheet: View {
    let dialog: CollectionShareDialogState
    let onTitleChanged: (String) -> Void
    let onExpiryChanged: (ExpiryPreset) -> Void
    let onPasswordChanged: (String) -> Void
    let onSlugChanged: (String) -> Void
    let onConfirm: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    PasserelleStatusPill(
                        label: PasserelleL10n.string(
                            forKey: "collection_share_count",
                            arguments: [Int64(dialog.paths.count)]
                        ),
                        tone: .primary
                    )

                    TextField(
                        PasserelleL10n.string(forKey: "collection_title_label"),
                        text: Binding(get: { dialog.title }, set: onTitleChanged)
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    Text(PasserelleL10n.string(forKey: "files_expiry_label"))
                        .passerelleTypography(PasserelleTypography.labelMedium)
                        .foregroundStyle(colors.onSurfaceVariant)

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: PasserelleSpacing.xs) {
                            ForEach(ExpiryPreset.allCases, id: \.self) { preset in
                                PasserelleFilterPill(
                                    label: expiryText(preset),
                                    selected: dialog.expiryPreset == preset,
                                    showCheckOnSelected: true
                                ) {
                                    onExpiryChanged(preset)
                                }
                            }
                        }
                    }

                    PasserellePasswordField(
                        title: PasserelleL10n.string(forKey: "files_password_optional"),
                        text: Binding(get: { dialog.password }, set: onPasswordChanged)
                    )

                    TextField(
                        PasserelleL10n.string(forKey: "files_custom_slug_optional"),
                        text: Binding(get: { dialog.customSlug }, set: onSlugChanged)
                    )
                    .textFieldStyle(.plain)
                    #if os(iOS)
                    .textInputAutocapitalization(.never)
                    #endif
                    .autocorrectionDisabled()
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    if let error = dialog.error {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "collection_share_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "files_create_share_button"), action: onConfirm)
                        .disabled(dialog.isSubmitting)
                }
            }
        }
    }

    private func expiryText(_ preset: ExpiryPreset) -> String {
        switch preset {
        case .oneHour: return PasserelleL10n.string(forKey: "files_expiry_1h")
        case .oneDay: return PasserelleL10n.string(forKey: "files_expiry_24h")
        case .sevenDays: return PasserelleL10n.string(forKey: "files_expiry_7d")
        case .thirtyDays: return PasserelleL10n.string(forKey: "files_expiry_30d")
        case .never: return PasserelleL10n.string(forKey: "files_expiry_never")
        }
    }
}

private struct FileRequestDialogSheet: View {
    let dialog: FileRequestDialogState
    let onUpdate: (FileRequestDialogState) -> Void
    let onConfirm: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    Text(
                        PasserelleL10n.string(
                            forKey: "requests_destination_label",
                            arguments: [dialog.destinationPath]
                        )
                    )
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.primary)

                    TextField(
                        PasserelleL10n.string(forKey: "requests_title_label"),
                        text: Binding(
                            get: { dialog.title },
                            set: { var copy = dialog; copy.title = $0; copy.error = nil; onUpdate(copy) }
                        )
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    TextField(
                        PasserelleL10n.string(forKey: "requests_description_label"),
                        text: Binding(
                            get: { dialog.description },
                            set: { var copy = dialog; copy.description = $0; copy.error = nil; onUpdate(copy) }
                        )
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    TextField(
                        PasserelleL10n.string(forKey: "requests_max_files_label"),
                        text: Binding(
                            get: { dialog.maxFilesText },
                            set: { var copy = dialog; copy.maxFilesText = $0.filter(\.isNumber); onUpdate(copy) }
                        )
                    )
                    .textFieldStyle(.plain)
                    #if os(iOS)
                    .keyboardType(.numberPad)
                    #endif
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    PasserelleNumericUnitField(
                        title: PasserelleL10n.string(forKey: "requests_max_file_size_label"),
                        value: Binding(
                            get: { dialog.maxFileSizeText },
                            set: { var copy = dialog; copy.maxFileSizeText = $0; onUpdate(copy) }
                        ),
                        units: FileSizeUnit.allCases,
                        selectedUnit: Binding(
                            get: { dialog.maxFileSizeUnit },
                            set: { var copy = dialog; copy.maxFileSizeUnit = $0; onUpdate(copy) }
                        ),
                        unitLabel: { unit in
                            switch unit {
                            case .kb: return PasserelleL10n.string(forKey: "size_unit_kb")
                            case .mb: return PasserelleL10n.string(forKey: "size_unit_mb")
                            case .gb: return PasserelleL10n.string(forKey: "size_unit_gb")
                            }
                        }
                    )

                    TextField(
                        PasserelleL10n.string(forKey: "requests_allowed_ext_label"),
                        text: Binding(
                            get: { dialog.allowedExtensionsText },
                            set: { var copy = dialog; copy.allowedExtensionsText = $0; onUpdate(copy) }
                        )
                    )
                    .textFieldStyle(.plain)
                    #if os(iOS)
                    .textInputAutocapitalization(.never)
                    #endif
                    .autocorrectionDisabled()
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    TextField(
                        PasserelleL10n.string(forKey: "files_custom_slug_optional"),
                        text: Binding(
                            get: { dialog.customSlug },
                            set: { var copy = dialog; copy.customSlug = $0; onUpdate(copy) }
                        )
                    )
                    .textFieldStyle(.plain)
                    #if os(iOS)
                    .textInputAutocapitalization(.never)
                    #endif
                    .autocorrectionDisabled()
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    PasserellePasswordField(
                        title: PasserelleL10n.string(forKey: "files_password_optional"),
                        text: Binding(
                            get: { dialog.password },
                            set: { var copy = dialog; copy.password = $0; onUpdate(copy) }
                        )
                    )

                    if let error = dialog.error {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "requests_create_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "create_folder_confirm"), action: onConfirm)
                        .disabled(dialog.isSubmitting)
                }
            }
        }
    }
}

private struct FilePreviewSheet: View {
    let preview: FilePreviewDialogState
    let onOpenInBrowser: () -> Void
    let onDownload: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        NavigationStack {
            VStack(spacing: PasserelleSpacing.md) {
                if preview.isLoading {
                    Spacer()
                    ProgressView()
                    Spacer()
                } else {
                    #if canImport(UIKit)
                    if let data = preview.imageBytes ?? preview.thumbnailBytes,
                       let image = UIImage(data: data) {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFit()
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .clipShape(RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.medium), style: .continuous))
                    } else {
                        previewFallback
                    }
                    #else
                    previewFallback
                    #endif
                }

                if let error = preview.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                HStack(spacing: PasserelleSpacing.sm) {
                    Button(action: onOpenInBrowser) {
                        Label(PasserelleL10n.string(forKey: "action_open_in_browser"), systemImage: "safari")
                            .passerelleTypography(PasserelleTypography.labelLarge)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))

                    Button(action: onDownload) {
                        Label(PasserelleL10n.string(forKey: "action_download"), systemImage: "arrow.down.circle")
                            .passerelleTypography(PasserelleTypography.labelLarge)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .regular))
                }
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(preview.item.name)
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_close"), action: onDismiss)
                }
            }
        }
    }

    private var previewFallback: some View {
        PasserelleEmptyStateView(
            systemName: FileItemVisuals.systemImage(for: preview.item),
            title: preview.item.name,
            subtitle: PasserelleL10n.string(forKey: "preview_open_external_hint")
        )
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// Reusable Liquid Glass modal presenting a QR code generated by the backend.
struct QrModalSheet: View {
    let title: String
    let svgContent: String
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        NavigationStack {
            VStack(spacing: PasserelleSpacing.lg) {
                Spacer()
                PasserelleQrCodeView(svgContent: svgContent, size: 220)
                Spacer()
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(title)
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_close"), action: onDismiss)
                }
            }
        }
    }
}
