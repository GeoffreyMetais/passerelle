import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI
import UniformTypeIdentifiers

/// View modifier hosting all Share & File Request creation, edit, secret URL, QR, and delete dialogs.
struct ShareDialogsModifier: ViewModifier {
    @Bindable var viewModel: SharesViewModel

    @State private var isUploadFileImporterPresented = false

    func body(content: Content) -> some View {
        let state = viewModel.state

        content
            .sheet(
                isPresented: Binding(
                    get: { state.editingShare != nil },
                    set: { if !$0 { viewModel.dismissEditDialog() } }
                )
            ) {
                if let edit = state.editingShare {
                    EditShareDialogSheet(
                        edit: edit,
                        onRevokedChanged: { viewModel.onEditRevokedChanged($0) },
                        onMaxDownloadsChanged: { viewModel.onEditMaxDownloadsChanged($0) },
                        onClearMaxDownloadsChanged: { viewModel.onEditClearMaxDownloadsChanged($0) },
                        onClearExpirationChanged: { viewModel.onEditClearExpirationChanged($0) },
                        onNewPasswordChanged: { viewModel.onEditNewPasswordChanged($0) },
                        onClearPasswordChanged: { viewModel.onEditClearPasswordChanged($0) },
                        onAllowFolderBrowseChanged: { viewModel.onEditAllowFolderBrowseChanged($0) },
                        onSubmit: { viewModel.submitEdit() },
                        onDismiss: { viewModel.dismissEditDialog() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.editingRequest != nil },
                    set: { if !$0 { viewModel.dismissEditRequestDialog() } }
                )
            ) {
                if let editReq = state.editingRequest {
                    EditFileRequestSheet(
                        edit: editReq,
                        onUpdate: { viewModel.updateEditRequestDialog($0) },
                        onSubmit: { viewModel.submitEditRequest() },
                        onDismiss: { viewModel.dismissEditRequestDialog() }
                    )
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.showCreateTextDialog },
                    set: { if !$0 { viewModel.dismissCreateTextDialog() } }
                )
            ) {
                CreateTextShareSheet(
                    state: state,
                    onTitleChanged: { viewModel.updateTextTitle($0) },
                    onContentChanged: { viewModel.updateTextContent($0) },
                    onMarkdownChanged: { viewModel.updateTextMarkdown($0) },
                    onEncryptedChanged: { viewModel.updateTextEncrypted($0) },
                    onEncryptionModeChanged: { viewModel.updateTextEncryptionMode($0) },
                    onPassphraseChanged: { viewModel.updateTextPassphrase($0) },
                    onBurnAfterReadingChanged: { viewModel.updateTextBurnAfterReading($0) },
                    onCustomSlugChanged: { viewModel.updateTextCustomSlug($0) },
                    onPasswordChanged: { viewModel.updateTextPassword($0) },
                    onSubmit: { viewModel.createTextShare() },
                    onDismiss: { viewModel.dismissCreateTextDialog() }
                )
            }
            .sheet(
                isPresented: Binding(
                    get: { state.showUploadFileDialog },
                    set: { if !$0 { viewModel.dismissUploadFileDialog() } }
                )
            ) {
                UploadFileShareSheet(
                    state: state,
                    onPickFile: { isUploadFileImporterPresented = true },
                    onCustomSlugChanged: { viewModel.updateUploadCustomSlug($0) },
                    onPasswordChanged: { viewModel.updateUploadPassword($0) },
                    onSubmit: { viewModel.uploadAndShareFile() },
                    onDismiss: { viewModel.dismissUploadFileDialog() }
                )
                .fileImporter(
                    isPresented: $isUploadFileImporterPresented,
                    allowedContentTypes: [.item],
                    allowsMultipleSelection: false
                ) { result in
                    if case .success(let urls) = result, let url = urls.first {
                        let scoped = url.startAccessingSecurityScopedResource()
                        defer {
                            if scoped { url.stopAccessingSecurityScopedResource() }
                        }
                        if let data = try? Data(contentsOf: url) {
                            let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType
                            viewModel.updateUploadFile(
                                PickedFile(name: url.lastPathComponent, mimeType: mime, bytes: data)
                            )
                        }
                    }
                }
            }
            .sheet(
                isPresented: Binding(
                    get: { state.createdSecretUrl != nil },
                    set: { if !$0 { viewModel.dismissCreatedSecretDialog() } }
                )
            ) {
                if let secretUrl = state.createdSecretUrl {
                    CreatedSecretUrlSheet(
                        secretUrl: secretUrl,
                        onCopy: { viewModel.copyCreatedSecretUrl(secretUrl) },
                        onDismiss: { viewModel.dismissCreatedSecretDialog() }
                    )
                    .presentationDetents([.medium])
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
            .alert(
                PasserelleL10n.string(forKey: "shares_delete_confirm_title"),
                isPresented: Binding(
                    get: { state.deletingShare != nil },
                    set: { if !$0 { viewModel.dismissDelete() } }
                )
            ) {
                Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                    viewModel.confirmDelete()
                }
                Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                    viewModel.dismissDelete()
                }
            } message: {
                if let target = state.deletingShare {
                    Text(PasserelleL10n.string(forKey: "shares_delete_confirm_body", arguments: [target.targetName]))
                }
            }
            .alert(
                PasserelleL10n.string(forKey: "requests_delete_confirm_title"),
                isPresented: Binding(
                    get: { state.deletingRequest != nil },
                    set: { if !$0 { viewModel.dismissDeleteFileRequest() } }
                )
            ) {
                Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                    viewModel.confirmDeleteFileRequest()
                }
                Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                    viewModel.dismissDeleteFileRequest()
                }
            } message: {
                Text(PasserelleL10n.string(forKey: "requests_delete_confirm_message"))
            }
    }
}

private struct EditShareDialogSheet: View {
    let edit: EditShareDialogState
    let onRevokedChanged: (Bool) -> Void
    let onMaxDownloadsChanged: (String) -> Void
    let onClearMaxDownloadsChanged: (Bool) -> Void
    let onClearExpirationChanged: (Bool) -> Void
    let onNewPasswordChanged: (String) -> Void
    let onClearPasswordChanged: (Bool) -> Void
    let onAllowFolderBrowseChanged: (Bool) -> Void
    let onSubmit: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    Toggle(
                        PasserelleL10n.string(forKey: "shares_revoke_toggle"),
                        isOn: Binding(get: { edit.isRevoked }, set: onRevokedChanged)
                    )
                    .tint(colors.error)

                    Toggle(
                        PasserelleL10n.string(forKey: "shares_clear_expiration"),
                        isOn: Binding(get: { edit.clearExpiration }, set: onClearExpirationChanged)
                    )
                    .tint(colors.primary)

                    Toggle(
                        PasserelleL10n.string(forKey: "shares_clear_quota"),
                        isOn: Binding(get: { edit.clearMaxDownloads }, set: onClearMaxDownloadsChanged)
                    )
                    .tint(colors.primary)

                    if !edit.clearMaxDownloads {
                        TextField(
                            PasserelleL10n.string(forKey: "files_quota_label"),
                            text: Binding(get: { edit.maxDownloadsText }, set: onMaxDownloadsChanged)
                        )
                        .textFieldStyle(.plain)
                        #if os(iOS)
                        .keyboardType(.numberPad)
                        #endif
                        .padding(.horizontal, PasserelleSpacing.md)
                        .frame(minHeight: 46)
                        .background(colors.surfaceContainerLowest, in: shape)
                        .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }
                    }

                    Toggle(
                        PasserelleL10n.string(forKey: "shares_clear_password"),
                        isOn: Binding(get: { edit.clearPassword }, set: onClearPasswordChanged)
                    )
                    .tint(colors.primary)

                    if !edit.clearPassword {
                        PasserellePasswordField(
                            title: PasserelleL10n.string(forKey: "shares_new_password"),
                            text: Binding(get: { edit.newPassword }, set: onNewPasswordChanged)
                        )
                    }

                    if edit.share.kind == .file && edit.share.isDirectory {
                        Toggle(
                            PasserelleL10n.string(forKey: "share_allow_folder_browse"),
                            isOn: Binding(get: { edit.allowFolderBrowse }, set: onAllowFolderBrowseChanged)
                        )
                        .tint(colors.primary)
                    }

                    if let error = edit.error {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "shares_edit_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save"), action: onSubmit)
                        .disabled(edit.isSubmitting)
                }
            }
        }
    }
}

private struct EditFileRequestSheet: View {
    let edit: EditFileRequestDialogState
    let onUpdate: (EditFileRequestDialogState) -> Void
    let onSubmit: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    TextField(
                        PasserelleL10n.string(forKey: "requests_title_label"),
                        text: Binding(
                            get: { edit.title },
                            set: { var copy = edit; copy.title = $0; onUpdate(copy) }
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
                            get: { edit.description },
                            set: { var copy = edit; copy.description = $0; onUpdate(copy) }
                        )
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    Toggle(
                        PasserelleL10n.string(forKey: "requests_revoke"),
                        isOn: Binding(
                            get: { edit.isRevoked },
                            set: { var copy = edit; copy.isRevoked = $0; onUpdate(copy) }
                        )
                    )
                    .tint(colors.error)

                    TextField(
                        PasserelleL10n.string(forKey: "requests_max_files_label"),
                        text: Binding(
                            get: { edit.maxFilesText },
                            set: { var copy = edit; copy.maxFilesText = $0.filter(\.isNumber); onUpdate(copy) }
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
                            get: { edit.maxFileSizeText },
                            set: { var copy = edit; copy.maxFileSizeText = $0; onUpdate(copy) }
                        ),
                        units: FileSizeUnit.allCases,
                        selectedUnit: Binding(
                            get: { edit.maxFileSizeUnit },
                            set: { var copy = edit; copy.maxFileSizeUnit = $0; onUpdate(copy) }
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
                            get: { edit.allowedExtensionsText },
                            set: { var copy = edit; copy.allowedExtensionsText = $0; onUpdate(copy) }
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

                    Toggle(
                        PasserelleL10n.string(forKey: "shares_clear_password"),
                        isOn: Binding(
                            get: { edit.clearPassword },
                            set: { var copy = edit; copy.clearPassword = $0; onUpdate(copy) }
                        )
                    )
                    .tint(colors.primary)

                    if !edit.clearPassword {
                        PasserellePasswordField(
                            title: PasserelleL10n.string(forKey: "shares_new_password"),
                            text: Binding(
                                get: { edit.newPassword },
                                set: { var copy = edit; copy.newPassword = $0; onUpdate(copy) }
                            )
                        )
                    }

                    if let error = edit.error {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "requests_edit_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save"), action: onSubmit)
                        .disabled(edit.isSubmitting)
                }
            }
        }
    }
}

private struct CreateTextShareSheet: View {
    let state: SharesUiState
    let onTitleChanged: (String) -> Void
    let onContentChanged: (String) -> Void
    let onMarkdownChanged: (Bool) -> Void
    let onEncryptedChanged: (Bool) -> Void
    let onEncryptionModeChanged: (EncryptionMode) -> Void
    let onPassphraseChanged: (String) -> Void
    let onBurnAfterReadingChanged: (Bool) -> Void
    let onCustomSlugChanged: (String) -> Void
    let onPasswordChanged: (String) -> Void
    let onSubmit: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    TextField(
                        PasserelleL10n.string(forKey: "requests_title_label"),
                        text: Binding(get: { state.textTitleInput }, set: onTitleChanged)
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    TextEditor(
                        text: Binding(get: { state.textContentInput }, set: onContentChanged)
                    )
                    .frame(minHeight: 140)
                    .scrollContentBackground(.hidden)
                    .padding(PasserelleSpacing.xs)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    Toggle(
                        "Markdown",
                        isOn: Binding(get: { state.isMarkdownInput }, set: onMarkdownChanged)
                    )
                    .tint(colors.primary)

                    Toggle(
                        "E2EE (AES-256-GCM)",
                        isOn: Binding(get: { state.isEncryptedInput }, set: onEncryptedChanged)
                    )
                    .tint(colors.primary)

                    if state.isEncryptedInput {
                        Picker(
                            "E2EE",
                            selection: Binding(
                                get: { state.encryptionModeInput },
                                set: onEncryptionModeChanged
                            )
                        ) {
                            Text("#key").tag(EncryptionMode.fragmentKey)
                            Text(PasserelleL10n.string(forKey: "auth_password_label")).tag(EncryptionMode.passphrase)
                        }
                        .pickerStyle(.segmented)

                        if state.encryptionModeInput == .passphrase {
                            PasserellePasswordField(
                                title: PasserelleL10n.string(forKey: "auth_password_label"),
                                text: Binding(get: { state.textPassphraseInput }, set: onPassphraseChanged)
                            )
                        }
                    }

                    Toggle(
                        PasserelleL10n.string(forKey: "files_quota_1"),
                        isOn: Binding(get: { state.burnAfterReadingInput }, set: onBurnAfterReadingChanged)
                    )
                    .tint(colors.primary)

                    TextField(
                        PasserelleL10n.string(forKey: "files_custom_slug_optional"),
                        text: Binding(get: { state.textCustomSlugInput }, set: onCustomSlugChanged)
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
                        text: Binding(get: { state.textPasswordInput }, set: onPasswordChanged)
                    )

                    if let error = state.textShareError {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle("\(PasserelleL10n.string(forKey: "action_share")) · UTF-8")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "files_create_share_button"), action: onSubmit)
                        .disabled(
                            state.isCreatingTextShare ||
                                state.textContentInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        )
                }
            }
        }
    }
}

private struct UploadFileShareSheet: View {
    let state: SharesUiState
    let onPickFile: () -> Void
    let onCustomSlugChanged: (String) -> Void
    let onPasswordChanged: (String) -> Void
    let onSubmit: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    Button(action: onPickFile) {
                        HStack(spacing: PasserelleSpacing.sm) {
                            Image(systemName: "doc.badge.plus")
                            if let file = state.uploadFile {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(file.name)
                                        .passerelleTypography(PasserelleTypography.labelLarge)
                                        .foregroundStyle(colors.onSurface)
                                    Text(PasserelleFormat.fileSize(Int64(file.bytes.count)))
                                        .passerelleTypography(PasserelleTypography.labelSmall)
                                        .foregroundStyle(colors.onSurfaceVariant)
                                }
                            } else {
                                Text(PasserelleL10n.string(forKey: "action_select"))
                                    .passerelleTypography(PasserelleTypography.labelLarge)
                            }
                            Spacer()
                        }
                        .padding(PasserelleSpacing.md)
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))

                    TextField(
                        PasserelleL10n.string(forKey: "files_custom_slug_optional"),
                        text: Binding(get: { state.uploadCustomSlugInput }, set: onCustomSlugChanged)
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
                        text: Binding(get: { state.uploadPasswordInput }, set: onPasswordChanged)
                    )

                    if state.isUploadingFile {
                        ProgressView()
                            .frame(maxWidth: .infinity)
                    }

                    if let error = state.uploadFileError {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "action_upload_files"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_upload_files"), action: onSubmit)
                        .disabled(state.isUploadingFile || state.uploadFile == nil)
                }
            }
        }
    }
}

private struct CreatedSecretUrlSheet: View {
    let secretUrl: String
    let onCopy: () -> Void
    let onDismiss: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                PasserelleStatusPill(label: "E2EE #key", tone: .active, leadingDot: true)

                Text(secretUrl)
                    .font(.system(.caption, design: .monospaced))
                    .foregroundStyle(colors.primary)
                    .textSelection(.enabled)
                    .padding(PasserelleSpacing.md)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .passerelleGlassSurface(prominence: .regular, cornerRadius: CGFloat(PasserelleShapes.medium))

                Button(action: onCopy) {
                    Label(PasserelleL10n.string(forKey: "action_copy_link"), systemImage: "doc.on.doc")
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(colors.primary, in: Capsule(style: .continuous))
                }
                .buttonStyle(.plain)

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
            .navigationTitle(PasserelleL10n.string(forKey: "files_share_created_title"))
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
