import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Routes the active `SettingsSection` to its focused native iOS `.insetGrouped` detail view.
struct SettingsSectionDetailRouter: View {
    let section: SettingsSection
    @Bindable var viewModel: SettingsViewModel

    var body: some View {
        switch section {
        case .connection:
            ConnectionAndSecuritySectionView(viewModel: viewModel)
        case .appearance:
            AppearanceSectionView(viewModel: viewModel)
        case .apiTokens:
            ApiTokensSectionView(viewModel: viewModel)
        case .folders:
            FoldersSectionView(viewModel: viewModel)
        case .users:
            UsersAndInvitesSectionView(viewModel: viewModel)
        case .audit:
            AuditLogSectionView(viewModel: viewModel)
        case .webhooks:
            WebhooksSectionView(viewModel: viewModel)
        case .storage:
            StorageAndCleanupSectionView(viewModel: viewModel)
        }
    }
}

// MARK: - 1. Connection, Account, 2FA, Sessions & Logout

private struct ConnectionAndSecuritySectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    @State private var currentPassword = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var totpConfirmCode = ""
    @State private var disableTotpPassword = ""
    @State private var regeneratePassword = ""
    @State private var newSecurityKeyName = ""

    var body: some View {
        let state = viewModel.state
        List {
            accountSection(state: state)
            twoFactorSection(state: state)
            sessionsSection(state: state)
            logoutSection(state: state)
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
        .sheet(
            isPresented: Binding(
                get: { state.isChangePasswordOpen },
                set: { if !$0 { viewModel.dismissChangePassword() } }
            )
        ) {
            changePasswordSheet(state: state)
        }
        .sheet(
            isPresented: Binding(
                get: { state.pendingTotpSetup != nil },
                set: { if !$0 { viewModel.dismissTotpSetup() } }
            )
        ) {
            if let setup = state.pendingTotpSetup {
                totpSetupSheet(setup: setup, state: state)
            }
        }
        .sheet(
            isPresented: Binding(
                get: { state.generatedRecoveryCodes != nil },
                set: { if !$0 { viewModel.dismissGeneratedRecoveryCodes() } }
            )
        ) {
            if let codes = state.generatedRecoveryCodes {
                recoveryCodesSheet(codes: codes)
            }
        }
        .sheet(
            isPresented: Binding(
                get: { state.isAddSecurityKeyOpen },
                set: { if !$0 { viewModel.dismissAddSecurityKey() } }
            )
        ) {
            addSecurityKeySheet(state: state)
        }
        .sheet(
            isPresented: Binding(
                get: { state.isDisableTotpOpen },
                set: { if !$0 { viewModel.dismissDisableTotp() } }
            )
        ) {
            passwordConfirmSheet(
                title: PasserelleL10n.string(forKey: "settings_2fa_totp_disable_title"),
                subtitle: PasserelleL10n.string(forKey: "settings_2fa_totp_disable_body"),
                actionLabel: PasserelleL10n.string(forKey: "settings_2fa_totp_disable"),
                password: $disableTotpPassword,
                isSubmitting: state.isSubmittingTwoFactor,
                onConfirm: {
                    viewModel.submitDisableTotp(currentPassword: disableTotpPassword)
                    disableTotpPassword = ""
                },
                onDismiss: { viewModel.dismissDisableTotp() }
            )
        }
        .sheet(
            isPresented: Binding(
                get: { state.isRegenerateRecoveryOpen },
                set: { if !$0 { viewModel.dismissRegenerateRecoveryCodes() } }
            )
        ) {
            passwordConfirmSheet(
                title: PasserelleL10n.string(forKey: "settings_2fa_recovery_regenerate_title"),
                subtitle: PasserelleL10n.string(forKey: "settings_2fa_recovery_regenerate_body"),
                actionLabel: PasserelleL10n.string(forKey: "settings_2fa_recovery_regenerate"),
                password: $regeneratePassword,
                isSubmitting: state.isSubmittingTwoFactor,
                onConfirm: {
                    viewModel.submitRegenerateRecoveryCodes(currentPassword: regeneratePassword)
                    regeneratePassword = ""
                },
                onDismiss: { viewModel.dismissRegenerateRecoveryCodes() }
            )
        }
    }

    private func accountSection(state: SettingsUiState) -> some View {
        Section(PasserelleL10n.string(forKey: "settings_account_section")) {
            if let user = state.currentUser {
                HStack(spacing: PasserelleSpacing.md) {
                    PasserelleSettingsIconBadge(systemName: "person.fill", tint: .blue)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(user.username)
                            .passerelleTypography(PasserelleTypography.titleSmall)
                            .foregroundStyle(colors.onSurface)
                        Text(
                            PasserelleL10n.string(
                                forKey: user.role == .admin ? "settings_role_admin" : "settings_role_user"
                            )
                        )
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                    }

                    Spacer()

                    PasserelleStatusPill(
                        label: PasserelleL10n.string(
                            forKey: user.role == .admin ? "settings_role_admin" : "settings_role_user"
                        ),
                        tone: user.role == .admin ? .primary : .neutral
                    )
                }
                .padding(.vertical, 4)
            }

            Button {
                viewModel.openChangePassword()
            } label: {
                Label(PasserelleL10n.string(forKey: "settings_change_password"), systemImage: "key")
            }
            .foregroundStyle(colors.primary)
        }
    }

    private func twoFactorSection(state: SettingsUiState) -> some View {
        let status = state.twoFactorStatus

        return Section {
            if let status {
                LabeledContent(PasserelleL10n.string(forKey: "settings_2fa_section")) {
                    PasserelleStatusPill(
                        label: PasserelleL10n.string(
                            forKey: status.twoFactorEnabled ? "settings_2fa_status_enabled" : "settings_2fa_status_disabled"
                        ),
                        tone: status.twoFactorEnabled ? .active : .neutral,
                        leadingDot: true
                    )
                }
            }

            HStack {
                Text(PasserelleL10n.string(forKey: "settings_2fa_totp_title"))
                    .foregroundStyle(colors.onSurface)
                Spacer()
                if status?.totpEnabled == true {
                    Button(PasserelleL10n.string(forKey: "settings_2fa_totp_disable"), role: .destructive) {
                        viewModel.openDisableTotp()
                    }
                    .passerelleGlassButton(tint: colors.error)
                } else {
                    Button(PasserelleL10n.string(forKey: "settings_2fa_totp_enable")) {
                        viewModel.openTotpSetup()
                    }
                    .passerelleGlassButton(tint: colors.primary)
                }
            }

            if status?.twoFactorEnabled == true {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_title"))
                            .foregroundStyle(colors.onSurface)
                        Text(
                            PasserelleL10n.string(
                                forKey: "settings_2fa_recovery_remaining",
                                arguments: [Int64(status?.recoveryCodesRemaining ?? 0)]
                            )
                        )
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                    }
                    Spacer()
                    Button(PasserelleL10n.string(forKey: "settings_2fa_recovery_regenerate")) {
                        viewModel.openRegenerateRecoveryCodes()
                    }
                    .passerelleGlassButton(tint: colors.primary)
                }
            }

            HStack {
                Text(PasserelleL10n.string(forKey: "settings_2fa_keys_title"))
                    .foregroundStyle(colors.onSurface)
                Spacer()
                if state.isSecurityKeySupported {
                    Button(PasserelleL10n.string(forKey: "settings_2fa_key_add")) {
                        viewModel.openAddSecurityKey()
                    }
                    .passerelleGlassButton(tint: colors.primary)
                }
            }

            if let keys = status?.securityKeys, !keys.isEmpty {
                ForEach(keys) { key in
                    HStack {
                        Image(systemName: "key.radiowaves.switch")
                            .foregroundStyle(colors.primary)
                        Text(key.name)
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                        Spacer()
                        Button(role: .destructive) {
                            viewModel.deleteSecurityKey(id: key.id)
                        } label: {
                            Image(systemName: "trash")
                        }
                        .buttonStyle(.borderless)
                        .foregroundStyle(colors.error)
                    }
                }
            } else {
                Text(
                    PasserelleL10n.string(
                        forKey: state.isSecurityKeySupported ? "settings_2fa_keys_empty" : "settings_2fa_keys_web_only_hint"
                    )
                )
                .passerelleTypography(PasserelleTypography.bodySmall)
                .foregroundStyle(colors.onSurfaceVariant)
            }

            if state.isAdmin, let policy = state.securityPolicy {
                VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                    Toggle(
                        PasserelleL10n.string(forKey: "settings_2fa_policy_global_label"),
                        isOn: Binding(
                            get: { policy.requireTwoFactorGlobal },
                            set: { viewModel.toggleGlobalRequireTwoFactor($0) }
                        )
                    )
                    .tint(colors.primary)
                    .disabled(state.isUpdatingSecurityPolicy)

                    Text(PasserelleL10n.string(forKey: "settings_2fa_policy_global_hint"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                }
            }
        } header: {
            Text(PasserelleL10n.string(forKey: "settings_2fa_section"))
        } footer: {
            Text(PasserelleL10n.string(forKey: "settings_2fa_subtitle"))
        }
    }

    private func sessionsSection(state: SettingsUiState) -> some View {
        Section(PasserelleL10n.string(forKey: "settings_sessions_section")) {
            if state.isLoadingSessions && state.sessions.isEmpty {
                HStack {
                    Spacer()
                    ProgressView()
                    Spacer()
                }
            } else {
                ForEach(state.sessions) { session in
                    HStack(spacing: PasserelleSpacing.sm) {
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: PasserelleSpacing.xs) {
                                Text(session.deviceName)
                                    .passerelleTypography(PasserelleTypography.labelLarge)
                                if session.isCurrent {
                                    PasserelleStatusPill(
                                        label: PasserelleL10n.string(forKey: "settings_session_current"),
                                        tone: .active
                                    )
                                }
                            }
                            Text(PasserelleFormat.modifiedTimestamp(session.createdAt))
                                .passerelleTypography(PasserelleTypography.bodySmall)
                                .foregroundStyle(colors.onSurfaceVariant)
                        }
                        Spacer()
                        if !session.isCurrent {
                            Button(PasserelleL10n.string(forKey: "settings_session_revoke"), role: .destructive) {
                                viewModel.revokeSession(sessionId: session.id)
                            }
                            .buttonStyle(.borderless)
                            .disabled(state.revokingSessionIds.contains(session.id))
                        }
                    }
                }

                if state.sessions.contains(where: { !$0.isCurrent }) {
                    Button(PasserelleL10n.string(forKey: "settings_sessions_revoke_others"), role: .destructive) {
                        viewModel.revokeOtherSessions()
                    }
                    .disabled(state.isRevokingOtherSessions)
                }
            }
        }
    }

    private func logoutSection(state: SettingsUiState) -> some View {
        Section {
            Button(role: .destructive) {
                viewModel.requestLogout()
            } label: {
                HStack {
                    Spacer()
                    Label(PasserelleL10n.string(forKey: "action_logout"), systemImage: "rectangle.portrait.and.arrow.right")
                        .fontWeight(.semibold)
                    Spacer()
                }
            }
            .disabled(state.isLoggingOut)
        } header: {
            Text(PasserelleL10n.string(forKey: "settings_session_section_title"))
        } footer: {
            Text(PasserelleL10n.string(forKey: "settings_session_section_subtitle"))
        }
    }

    private func changePasswordSheet(state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    SecureField(PasserelleL10n.string(forKey: "settings_current_password"), text: $currentPassword)
                    SecureField(PasserelleL10n.string(forKey: "settings_new_password"), text: $newPassword)
                    SecureField(PasserelleL10n.string(forKey: "auth_confirm_password_label"), text: $confirmPassword)
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_change_password"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissChangePassword()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save")) {
                        viewModel.submitChangePassword(
                            currentPassword: currentPassword,
                            newPassword: newPassword,
                            confirmPassword: confirmPassword
                        )
                        currentPassword = ""
                        newPassword = ""
                        confirmPassword = ""
                    }
                    .disabled(state.isChangingPassword)
                }
            }
        }
    }

    private func totpSetupSheet(setup: TotpSetupData, state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_totp_setup_instructions"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    HStack {
                        Spacer()
                        PasserelleQrCodeView(svgContent: setup.qrSvg, size: 184)
                        Spacer()
                    }
                    .padding(.vertical, PasserelleSpacing.xs)
                }

                Section(PasserelleL10n.string(forKey: "settings_2fa_totp_manual_key")) {
                    HStack {
                        Text(setup.secret)
                            .font(.system(.caption, design: .monospaced))
                            .textSelection(.enabled)
                        Spacer()
                        Button(PasserelleL10n.string(forKey: "settings_2fa_totp_copy_key")) {
                            viewModel.copyTotpSecret(setup.secret)
                        }
                        .passerelleGlassButton(tint: colors.primary)
                    }

                    TextField(PasserelleL10n.string(forKey: "auth_2fa_totp_label"), text: $totpConfirmCode)
                        #if os(iOS)
                        .keyboardType(.numberPad)
                        #endif
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_2fa_totp_setup_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissTotpSetup()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "settings_2fa_totp_confirm_button")) {
                        viewModel.confirmTotpSetup(code: totpConfirmCode)
                        totpConfirmCode = ""
                    }
                    .disabled(state.isSubmittingTwoFactor)
                }
            }
        }
    }

    private func recoveryCodesSheet(codes: [String]) -> some View {
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        return NavigationStack {
            Form {
                Section {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_dialog_body"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: PasserelleSpacing.xs) {
                        ForEach(codes, id: \.self) { code in
                            Text(code)
                                .font(.system(.caption, design: .monospaced))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, PasserelleSpacing.xs)
                                .background(colors.surfaceContainerLow, in: shape)
                        }
                    }
                    .padding(.vertical, 4)

                    Button(PasserelleL10n.string(forKey: "settings_2fa_recovery_copy_all")) {
                        viewModel.copyRecoveryCodes(codes)
                    }
                    .passerelleProminentGlassButton(tint: colors.primary)
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_2fa_recovery_dialog_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_close")) {
                        viewModel.dismissGeneratedRecoveryCodes()
                    }
                }
            }
        }
    }

    private func addSecurityKeySheet(state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    TextField(
                        PasserelleL10n.string(forKey: "settings_2fa_key_name_placeholder"),
                        text: $newSecurityKeyName
                    )
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_2fa_key_add"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissAddSecurityKey()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "settings_2fa_key_register_action")) {
                        viewModel.submitAddSecurityKey(name: newSecurityKeyName)
                        newSecurityKeyName = ""
                    }
                    .disabled(state.isSubmittingTwoFactor)
                }
            }
        }
    }

    private func passwordConfirmSheet(
        title: String,
        subtitle: String,
        actionLabel: String,
        password: Binding<String>,
        isSubmitting: Bool,
        onConfirm: @escaping () -> Void,
        onDismiss: @escaping () -> Void
    ) -> some View {
        NavigationStack {
            Form {
                Section {
                    SecureField(PasserelleL10n.string(forKey: "settings_current_password"), text: password)
                } header: {
                    Text(subtitle)
                        .textCase(nil)
                }
            }
            .navigationTitle(title)
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel"), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(actionLabel, action: onConfirm)
                        .disabled(isSubmitting)
                }
            }
        }
    }
}

// MARK: - 2. Appearance

private struct AppearanceSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    var body: some View {
        List {
            Section {
                Picker(
                    PasserelleL10n.string(forKey: "settings_theme_label"),
                    selection: Binding(
                        get: { viewModel.state.themeMode },
                        set: { viewModel.setThemeMode($0) }
                    )
                ) {
                    Text(PasserelleL10n.string(forKey: "settings_theme_system")).tag(ThemeMode.system)
                    Text(PasserelleL10n.string(forKey: "settings_theme_light")).tag(ThemeMode.light)
                    Text(PasserelleL10n.string(forKey: "settings_theme_dark")).tag(ThemeMode.dark)
                }
                .pickerStyle(.segmented)
                .padding(.vertical, 4)
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_section_appearance_title"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_section_appearance_subtitle"))
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
    }
}

// MARK: - 3. API Tokens

private struct ApiTokensSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    @State private var tokenName = ""
    @State private var selectedScopes: Set<ApiTokenScope> = [.filesRead, .sharesRead]
    @State private var expirySeconds: Int64? = 2_592_000

    var body: some View {
        let state = viewModel.state
        List {
            Section {
                Button {
                    viewModel.openCreateApiToken()
                } label: {
                    Label(PasserelleL10n.string(forKey: "settings_api_tokens_add"), systemImage: "plus.circle.fill")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 2)
                }
                .passerelleGlassButton(tint: colors.primary)

                if state.isLoadingApiTokens && state.apiTokens.isEmpty {
                    HStack {
                        Spacer()
                        ProgressView()
                        Spacer()
                    }
                } else if state.apiTokens.isEmpty {
                    Text(PasserelleL10n.string(forKey: "settings_api_tokens_empty"))
                        .passerelleTypography(PasserelleTypography.bodyMedium)
                        .foregroundStyle(colors.onSurfaceVariant)
                } else {
                    ForEach(state.apiTokens) { token in
                        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                            HStack {
                                Text(token.name)
                                    .passerelleTypography(PasserelleTypography.titleSmall)
                                Text(token.tokenPrefix)
                                    .font(.system(.caption, design: .monospaced))
                                    .foregroundStyle(colors.onSurfaceVariant)
                                Spacer()
                                Button(PasserelleL10n.string(forKey: "settings_api_tokens_revoke"), role: .destructive) {
                                    viewModel.requestDeleteApiToken(token)
                                }
                                .buttonStyle(.borderless)
                                .disabled(state.deletingApiTokenIds.contains(token.id))
                            }

                            Text(token.scopes.map { scopeLabel($0) }.joined(separator: " · "))
                                .passerelleTypography(PasserelleTypography.labelSmall)
                                .foregroundStyle(colors.primary)
                        }
                        .padding(.vertical, 4)
                    }
                }
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_api_tokens_title"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_api_tokens_subtitle"))
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
        .sheet(
            isPresented: Binding(
                get: { state.isCreateApiTokenOpen },
                set: { if !$0 { viewModel.dismissCreateApiToken() } }
            )
        ) {
            createApiTokenSheet(state: state)
        }
        .sheet(
            isPresented: Binding(
                get: { state.createdApiToken != nil },
                set: { if !$0 { viewModel.dismissCreatedApiToken() } }
            )
        ) {
            if let created = state.createdApiToken {
                createdApiTokenSheet(created: created)
            }
        }
        .alert(
            PasserelleL10n.string(forKey: "settings_api_tokens_revoke_title"),
            isPresented: Binding(
                get: { state.pendingDeleteApiToken != nil },
                set: { if !$0 { viewModel.dismissDeleteApiToken() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "settings_api_tokens_revoke"), role: .destructive) {
                viewModel.confirmDeleteApiToken()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissDeleteApiToken()
            }
        } message: {
            if let token = state.pendingDeleteApiToken {
                Text(PasserelleL10n.string(forKey: "settings_api_tokens_revoke_message", arguments: [token.name]))
            }
        }
    }

    private func createApiTokenSheet(state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    TextField(
                        PasserelleL10n.string(forKey: "settings_api_tokens_field_name_placeholder"),
                        text: $tokenName
                    )
                }

                Section(PasserelleL10n.string(forKey: "settings_api_tokens_field_scopes")) {
                    ForEach(ApiTokenScope.allCases, id: \.self) { scope in
                        Toggle(
                            scopeLabel(scope),
                            isOn: Binding(
                                get: { selectedScopes.contains(scope) },
                                set: { enabled in
                                    if enabled { selectedScopes.insert(scope) } else { selectedScopes.remove(scope) }
                                }
                            )
                        )
                        .tint(colors.primary)
                    }
                }

                Section(PasserelleL10n.string(forKey: "settings_api_tokens_field_expiry")) {
                    Picker(
                        PasserelleL10n.string(forKey: "settings_api_tokens_field_expiry"),
                        selection: $expirySeconds
                    ) {
                        Text(PasserelleL10n.string(forKey: "settings_api_tokens_expiry_30d")).tag(Int64?(2_592_000))
                        Text(PasserelleL10n.string(forKey: "settings_api_tokens_expiry_90d")).tag(Int64?(7_776_000))
                        Text(PasserelleL10n.string(forKey: "settings_api_tokens_expiry_1y")).tag(Int64?(31_536_000))
                        Text(PasserelleL10n.string(forKey: "settings_api_tokens_expiry_never")).tag(Int64?.none)
                    }
                    .pickerStyle(.segmented)
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_api_tokens_dialog_create_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissCreateApiToken()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "settings_api_tokens_action_create")) {
                        viewModel.submitCreateApiToken(
                            name: tokenName,
                            scopes: Array(selectedScopes),
                            expiresInSeconds: expirySeconds
                        )
                        tokenName = ""
                    }
                    .disabled(state.isSubmittingApiToken)
                }
            }
        }
    }

    private func createdApiTokenSheet(created: CreatedApiToken) -> some View {
        NavigationStack {
            Form {
                Section {
                    Text(PasserelleL10n.string(forKey: "settings_api_tokens_secret_warning"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    Text(created.secret)
                        .font(.system(.caption, design: .monospaced))
                        .textSelection(.enabled)

                    Button(PasserelleL10n.string(forKey: "settings_api_tokens_secret_copy")) {
                        viewModel.copyApiTokenSecret(created.secret)
                    }
                    .passerelleProminentGlassButton(tint: colors.primary)
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_api_tokens_secret_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_close")) {
                        viewModel.dismissCreatedApiToken()
                    }
                }
            }
        }
    }

    private func scopeLabel(_ scope: ApiTokenScope) -> String {
        switch scope {
        case .filesRead: return PasserelleL10n.string(forKey: "settings_api_tokens_scope_files_read")
        case .filesWrite: return PasserelleL10n.string(forKey: "settings_api_tokens_scope_files_write")
        case .sharesRead: return PasserelleL10n.string(forKey: "settings_api_tokens_scope_shares_read")
        case .sharesWrite: return PasserelleL10n.string(forKey: "settings_api_tokens_scope_shares_write")
        case .requestsWrite: return PasserelleL10n.string(forKey: "settings_api_tokens_scope_requests_write")
        }
    }
}

// MARK: - 4. Accessible Folders

private struct FoldersSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let state = viewModel.state
        List {
            Section {
                if state.rootFolders.isEmpty {
                    Text(PasserelleL10n.string(forKey: "roots_empty"))
                        .passerelleTypography(PasserelleTypography.bodyMedium)
                        .foregroundStyle(colors.onSurfaceVariant)
                } else {
                    ForEach(state.rootFolders, id: \.name) { root in
                        HStack(spacing: PasserelleSpacing.sm) {
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: PasserelleSpacing.xs) {
                                    Text(root.name)
                                        .passerelleTypography(PasserelleTypography.titleSmall)
                                    if root.isStatic {
                                        PasserelleStatusPill(
                                            label: PasserelleL10n.string(forKey: "roots_badge_static"),
                                            tone: .neutral
                                        )
                                    }
                                    if root.isOsReadOnly {
                                        PasserelleStatusPill(
                                            label: PasserelleL10n.string(forKey: "settings_root_os_readonly_badge"),
                                            tone: .neutral
                                        )
                                    }
                                }
                                Text(root.path)
                                    .font(.system(.caption, design: .monospaced))
                                    .foregroundStyle(colors.onSurfaceVariant)
                            }
                            Spacer()
                            if !root.isStatic && !root.isOsReadOnly {
                                Toggle(
                                    PasserelleL10n.string(forKey: "settings_root_readonly_toggle"),
                                    isOn: Binding(
                                        get: { root.isReadOnly },
                                        set: { _ in viewModel.toggleRootReadOnly(root) }
                                    )
                                )
                                .labelsHidden()
                                .tint(colors.primary)

                                Button(role: .destructive) {
                                    viewModel.requestDeleteRoot(root)
                                } label: {
                                    Image(systemName: "trash")
                                }
                                .buttonStyle(.borderless)
                                .foregroundStyle(colors.error)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_roots_section_title"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_roots_section_subtitle"))
            }

            Section(PasserelleL10n.string(forKey: "roots_add_button")) {
                TextField(
                    PasserelleL10n.string(forKey: "roots_field_path_placeholder"),
                    text: Binding(
                        get: { state.newRootPath },
                        set: { viewModel.onNewRootPathChange($0) }
                    )
                )
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .autocorrectionDisabled()

                TextField(
                    PasserelleL10n.string(forKey: "roots_field_name_placeholder"),
                    text: Binding(
                        get: { state.newRootName },
                        set: { viewModel.onNewRootNameChange($0) }
                    )
                )

                Toggle(
                    PasserelleL10n.string(forKey: "settings_root_readonly_toggle"),
                    isOn: Binding(
                        get: { state.newRootReadOnly },
                        set: { viewModel.onNewRootReadOnlyChange($0) }
                    )
                )
                .tint(colors.primary)

                if let error = state.rootsError {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                Button {
                    viewModel.addRoot()
                } label: {
                    Text(PasserelleL10n.string(forKey: "roots_add_button"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 4)
                }
                .passerelleProminentGlassButton(tint: colors.primary)
                .controlSize(.large)
                .disabled(state.isSubmittingRoot)
                .padding(.vertical, 4)
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
        .alert(
            PasserelleL10n.string(forKey: "roots_delete_action"),
            isPresented: Binding(
                get: { state.pendingDeleteRoot != nil },
                set: { if !$0 { viewModel.dismissDeleteRoot() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                viewModel.confirmDeleteRoot()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissDeleteRoot()
            }
        }
    }
}

// MARK: - 5. Users & Invites

private struct UsersAndInvitesSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    @State private var newUsername = ""
    @State private var newPassword = ""
    @State private var newRole: UserRole = .user
    @State private var newRequire2FA = false
    @State private var inviteRole: UserRole = .user
    @State private var inviteExpirySeconds: Int64 = 604_800
    @State private var resetPasswordInput = ""

    var body: some View {
        let state = viewModel.state
        List {
            Section {
                PasserelleGlassContainer(spacing: 8) {
                    HStack(spacing: PasserelleSpacing.sm) {
                        Button(PasserelleL10n.string(forKey: "settings_user_invite")) {
                            viewModel.openCreateInvite()
                        }
                        .frame(maxWidth: .infinity)
                        .passerelleGlassButton()

                        Button(PasserelleL10n.string(forKey: "settings_user_create")) {
                            viewModel.openCreateUser()
                        }
                        .frame(maxWidth: .infinity)
                        .passerelleProminentGlassButton(tint: colors.primary)
                    }
                    .padding(.vertical, 4)
                }

                ForEach(state.users) { user in
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: PasserelleSpacing.xs) {
                                Text(user.username)
                                    .passerelleTypography(PasserelleTypography.titleSmall)
                                PasserelleStatusPill(
                                    label: PasserelleL10n.string(
                                        forKey: user.role == .admin ? "settings_role_admin" : "settings_role_user"
                                    ),
                                    tone: user.role == .admin ? .primary : .neutral
                                )
                                PasserelleStatusPill(
                                    label: PasserelleL10n.string(
                                        forKey: user.isActive ? "settings_user_status_active" : "settings_user_status_disabled"
                                    ),
                                    tone: user.isActive ? .active : .danger
                                )
                            }
                        }
                        Spacer()
                        Menu {
                            Button(PasserelleL10n.string(forKey: "settings_user_edit")) {
                                viewModel.openEditUser(user)
                            }
                            Button(PasserelleL10n.string(forKey: "settings_user_reset_password")) {
                                viewModel.openResetPassword(for: user)
                            }
                            if user.twoFactorEnabled {
                                Button(PasserelleL10n.string(forKey: "settings_user_reset_2fa")) {
                                    viewModel.requestResetUserTwoFactor(user)
                                }
                            }
                            Divider()
                            Button(PasserelleL10n.string(forKey: "settings_user_delete"), role: .destructive) {
                                viewModel.requestDeleteUser(user)
                            }
                        } label: {
                            Image(systemName: "ellipsis.circle")
                                .font(.system(size: 18))
                                .foregroundStyle(colors.onSurfaceVariant)
                        }
                    }
                }
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_users_section"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_users_subtitle"))
            }

            if !state.invites.isEmpty {
                Section(PasserelleL10n.string(forKey: "settings_invites_pending")) {
                    ForEach(state.invites) { invite in
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(
                                    PasserelleL10n.string(
                                        forKey: invite.role == .admin ? "settings_role_admin" : "settings_role_user"
                                    )
                                )
                                .passerelleTypography(PasserelleTypography.labelLarge)
                                Text(PasserelleFormat.relativeDate(invite.expiresAt))
                                    .passerelleTypography(PasserelleTypography.bodySmall)
                                    .foregroundStyle(colors.onSurfaceVariant)
                            }
                            Spacer()
                            Button(role: .destructive) {
                                viewModel.revokeInvite(id: invite.id)
                            } label: {
                                Image(systemName: "trash")
                            }
                            .buttonStyle(.borderless)
                            .foregroundStyle(colors.error)
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
        .sheet(
            isPresented: Binding(
                get: { state.isCreateUserOpen },
                set: { if !$0 { viewModel.dismissCreateUser() } }
            )
        ) {
            createUserSheet(state: state)
        }
        .sheet(
            isPresented: Binding(
                get: { state.editingUser != nil },
                set: { if !$0 { viewModel.dismissEditUser() } }
            )
        ) {
            if let editingUser = state.editingUser {
                EditUserSheet(user: editingUser, viewModel: viewModel)
            }
        }
        .sheet(
            isPresented: Binding(
                get: { state.resetPasswordUser != nil },
                set: { if !$0 { viewModel.dismissResetPassword() } }
            )
        ) {
            if let user = state.resetPasswordUser {
                resetPasswordSheet(user: user, state: state)
            }
        }
        .sheet(
            isPresented: Binding(
                get: { state.isCreateInviteOpen },
                set: { if !$0 { viewModel.dismissCreateInvite() } }
            )
        ) {
            createInviteSheet(state: state)
        }
        .sheet(
            isPresented: Binding(
                get: { state.createdInvite != nil },
                set: { if !$0 { viewModel.dismissCreatedInvite() } }
            )
        ) {
            if let invite = state.createdInvite {
                createdInviteSheet(invite: invite)
            }
        }
        .alert(
            PasserelleL10n.string(
                forKey: "settings_user_delete_confirm_title",
                arguments: [state.pendingDeleteUser?.username ?? ""]
            ),
            isPresented: Binding(
                get: { state.pendingDeleteUser != nil },
                set: { if !$0 { viewModel.dismissDeleteUser() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                viewModel.confirmDeleteUser()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissDeleteUser()
            }
        } message: {
            Text(PasserelleL10n.string(forKey: "settings_user_delete_confirm_body"))
        }
        .alert(
            PasserelleL10n.string(
                forKey: "settings_user_reset_2fa_confirm_title",
                arguments: [state.pendingResetTwoFactorUser?.username ?? ""]
            ),
            isPresented: Binding(
                get: { state.pendingResetTwoFactorUser != nil },
                set: { if !$0 { viewModel.dismissResetUserTwoFactor() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "settings_user_reset_2fa"), role: .destructive) {
                viewModel.confirmResetUserTwoFactor()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissResetUserTwoFactor()
            }
        } message: {
            Text(PasserelleL10n.string(forKey: "settings_user_reset_2fa_confirm_body"))
        }
    }

    private func createUserSheet(state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    TextField(PasserelleL10n.string(forKey: "auth_username_label"), text: $newUsername)
                        #if os(iOS)
                        .textInputAutocapitalization(.never)
                        #endif
                        .autocorrectionDisabled()

                    SecureField(PasserelleL10n.string(forKey: "auth_password_label"), text: $newPassword)
                }

                Section {
                    Picker(PasserelleL10n.string(forKey: "settings_role_user"), selection: $newRole) {
                        Text(PasserelleL10n.string(forKey: "settings_role_user")).tag(UserRole.user)
                        Text(PasserelleL10n.string(forKey: "settings_role_admin")).tag(UserRole.admin)
                    }
                    .pickerStyle(.segmented)

                    Toggle(PasserelleL10n.string(forKey: "settings_user_require_2fa_toggle"), isOn: $newRequire2FA)
                        .tint(colors.primary)
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_user_create"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissCreateUser()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save")) {
                        viewModel.submitCreateUser(
                            username: newUsername,
                            password: newPassword,
                            role: newRole,
                            permissions: state.rootFolders.map { UserRootPermission(rootName: $0.name, canWrite: false) },
                            requireTwoFactor: newRequire2FA
                        )
                        newUsername = ""
                        newPassword = ""
                    }
                    .disabled(state.isSubmittingUserAction)
                }
            }
        }
    }

    private func resetPasswordSheet(user: UserAccount, state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    SecureField(PasserelleL10n.string(forKey: "settings_new_password"), text: $resetPasswordInput)
                }
            }
            .navigationTitle(user.username)
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissResetPassword()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save")) {
                        viewModel.submitResetPassword(userId: user.id, newPassword: resetPasswordInput)
                        resetPasswordInput = ""
                    }
                    .disabled(state.isSubmittingUserAction)
                }
            }
        }
    }

    private func createInviteSheet(state: SettingsUiState) -> some View {
        NavigationStack {
            Form {
                Section {
                    Picker(PasserelleL10n.string(forKey: "settings_role_user"), selection: $inviteRole) {
                        Text(PasserelleL10n.string(forKey: "settings_role_user")).tag(UserRole.user)
                        Text(PasserelleL10n.string(forKey: "settings_role_admin")).tag(UserRole.admin)
                    }
                    .pickerStyle(.segmented)

                    Picker(PasserelleL10n.string(forKey: "files_expiry_label"), selection: $inviteExpirySeconds) {
                        Text(PasserelleL10n.string(forKey: "settings_invite_expiry_24h")).tag(Int64(86_400))
                        Text(PasserelleL10n.string(forKey: "settings_invite_expiry_7d")).tag(Int64(604_800))
                        Text(PasserelleL10n.string(forKey: "settings_invite_expiry_30d")).tag(Int64(2_592_000))
                    }
                    .pickerStyle(.segmented)
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_user_invite"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissCreateInvite()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "create_folder_confirm")) {
                        viewModel.submitCreateInvite(
                            role: inviteRole,
                            permissions: state.rootFolders.map { UserRootPermission(rootName: $0.name, canWrite: false) },
                            expiresInSeconds: inviteExpirySeconds
                        )
                    }
                    .disabled(state.isSubmittingUserAction)
                }
            }
        }
    }

    private func createdInviteSheet(invite: CreatedInvite) -> some View {
        let link = viewModel.buildInviteLink(token: invite.token)
        return NavigationStack {
            Form {
                Section {
                    Text(PasserelleL10n.string(forKey: "settings_invite_created_body"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    Text(link)
                        .font(.system(.caption, design: .monospaced))
                        .textSelection(.enabled)

                    PasserelleGlassContainer(spacing: 8) {
                        HStack(spacing: PasserelleSpacing.sm) {
                            Button(PasserelleL10n.string(forKey: "settings_invite_copy")) {
                                viewModel.copyInviteLink(token: invite.token)
                            }
                            .frame(maxWidth: .infinity)
                            .passerelleProminentGlassButton(tint: colors.primary)

                            Button(PasserelleL10n.string(forKey: "settings_invite_share")) {
                                viewModel.shareInviteLink(
                                    token: invite.token,
                                    title: PasserelleL10n.string(forKey: "settings_invite_created_title")
                                )
                            }
                            .frame(maxWidth: .infinity)
                            .passerelleGlassButton()
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle(PasserelleL10n.string(forKey: "settings_invite_created_title"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_close")) {
                        viewModel.dismissCreatedInvite()
                    }
                }
            }
        }
    }
}

private struct EditUserSheet: View {
    let user: UserAccount
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    @State private var role: UserRole
    @State private var isActive: Bool
    @State private var requireTwoFactor: Bool

    init(user: UserAccount, viewModel: SettingsViewModel) {
        self.user = user
        self.viewModel = viewModel
        _role = State(initialValue: user.role)
        _isActive = State(initialValue: user.isActive)
        _requireTwoFactor = State(initialValue: user.requireTwoFactor)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker(PasserelleL10n.string(forKey: "settings_role_user"), selection: $role) {
                        Text(PasserelleL10n.string(forKey: "settings_role_user")).tag(UserRole.user)
                        Text(PasserelleL10n.string(forKey: "settings_role_admin")).tag(UserRole.admin)
                    }
                    .pickerStyle(.segmented)

                    Toggle(PasserelleL10n.string(forKey: "settings_user_status_active"), isOn: $isActive)
                        .tint(colors.primary)

                    Toggle(PasserelleL10n.string(forKey: "settings_user_require_2fa_toggle"), isOn: $requireTwoFactor)
                        .tint(colors.primary)
                }
            }
            .navigationTitle(user.username)
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissEditUser()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save")) {
                        viewModel.submitEditUser(
                            userId: user.id,
                            role: role,
                            isActive: isActive,
                            permissions: user.rootPermissions,
                            requireTwoFactor: requireTwoFactor
                        )
                    }
                    .disabled(viewModel.state.isSubmittingUserAction)
                }
            }
        }
    }
}

// MARK: - 6. Audit Log

private struct AuditLogSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let state = viewModel.state
        List {
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    PasserelleGlassContainer(spacing: 6) {
                        HStack(spacing: PasserelleSpacing.xs) {
                            PasserelleFilterPill(
                                label: PasserelleL10n.string(forKey: "settings_audit_filter_all"),
                                selected: state.auditEventTypeFilter == nil
                            ) {
                                viewModel.selectAuditEventTypeFilter(nil)
                            }
                            ForEach(KnownAuditEventTypes.all, id: \.self) { eventType in
                                PasserelleFilterPill(
                                    label: eventType,
                                    selected: state.auditEventTypeFilter == eventType
                                ) {
                                    viewModel.selectAuditEventTypeFilter(eventType)
                                }
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }

                if let error = state.auditError {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                if state.isLoadingAudit && state.auditEvents.isEmpty {
                    HStack {
                        Spacer()
                        ProgressView()
                        Spacer()
                    }
                } else if state.auditEvents.isEmpty {
                    Text(PasserelleL10n.string(forKey: "settings_audit_empty"))
                        .passerelleTypography(PasserelleTypography.bodyMedium)
                        .foregroundStyle(colors.onSurfaceVariant)
                } else {
                    ForEach(state.auditEvents) { event in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                PasserelleStatusPill(label: event.eventType, tone: .primary)
                                Spacer()
                                Text(PasserelleFormat.modifiedTimestamp(event.createdAt))
                                    .passerelleTypography(PasserelleTypography.labelSmall)
                                    .foregroundStyle(colors.onSurfaceVariant)
                            }
                            Text(event.summary)
                                .passerelleTypography(PasserelleTypography.bodyMedium)
                            HStack(spacing: PasserelleSpacing.sm) {
                                Text(
                                    event.actorUsername ?? PasserelleL10n.string(forKey: "settings_audit_actor_system")
                                )
                                if let ip = event.ipRedacted {
                                    Text(PasserelleL10n.string(forKey: "settings_audit_ip_label", arguments: [ip]))
                                }
                                if let target = event.targetId {
                                    Text(PasserelleL10n.string(forKey: "settings_audit_target_label", arguments: [target]))
                                }
                            }
                            .passerelleTypography(PasserelleTypography.labelSmall)
                            .foregroundStyle(colors.onSurfaceVariant)
                        }
                        .padding(.vertical, 4)
                    }

                    if state.auditNextCursor != nil {
                        Button(PasserelleL10n.string(forKey: "settings_audit_load_more")) {
                            viewModel.loadMoreAuditEvents()
                        }
                        .passerelleGlassButton(tint: colors.primary)
                        .disabled(state.isLoadingMoreAudit)
                    }
                }
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_audit_title"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_audit_subtitle"))
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
    }
}

// MARK: - 7. Webhooks

private struct WebhooksSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let state = viewModel.state
        List {
            Section {
                Button {
                    viewModel.openCreateWebhook()
                } label: {
                    Label(PasserelleL10n.string(forKey: "settings_webhooks_add"), systemImage: "plus.circle.fill")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 2)
                }
                .passerelleGlassButton(tint: colors.primary)

                if state.isLoadingWebhooks && state.webhooks.isEmpty {
                    HStack {
                        Spacer()
                        ProgressView()
                        Spacer()
                    }
                } else if state.webhooks.isEmpty {
                    Text(PasserelleL10n.string(forKey: "settings_webhooks_empty"))
                        .passerelleTypography(PasserelleTypography.bodyMedium)
                        .foregroundStyle(colors.onSurfaceVariant)
                } else {
                    ForEach(state.webhooks) { hook in
                        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                            HStack {
                                Text(hook.name)
                                    .passerelleTypography(PasserelleTypography.titleSmall)
                                PasserelleStatusPill(label: hook.preset.rawValue, tone: .neutral)
                                Spacer()
                                Toggle(
                                    PasserelleL10n.string(forKey: "settings_webhooks_field_enabled"),
                                    isOn: Binding(
                                        get: { hook.isEnabled },
                                        set: { _ in viewModel.toggleWebhookEnabled(hook) }
                                    )
                                )
                                .labelsHidden()
                                .tint(colors.primary)
                            }

                            Text(hook.url)
                                .font(.system(.caption, design: .monospaced))
                                .foregroundStyle(colors.onSurfaceVariant)
                                .lineLimit(1)

                            if let status = hook.lastStatus {
                                Text(PasserelleL10n.string(forKey: "settings_webhooks_last_status", arguments: [Int64(status)]))
                                    .passerelleTypography(PasserelleTypography.labelSmall)
                                    .foregroundStyle(colors.onSurfaceVariant)
                            }
                            if let error = hook.lastError, !error.isEmpty {
                                Text(PasserelleL10n.string(forKey: "settings_webhooks_last_error", arguments: [error]))
                                    .passerelleTypography(PasserelleTypography.labelSmall)
                                    .foregroundStyle(colors.error)
                            }

                            HStack(spacing: PasserelleSpacing.md) {
                                Button(PasserelleL10n.string(forKey: "settings_webhooks_test")) {
                                    viewModel.testWebhook(hook)
                                }
                                .buttonStyle(.borderless)
                                .disabled(state.testingWebhookIds.contains(hook.id))

                                Button(PasserelleL10n.string(forKey: "action_edit")) {
                                    viewModel.openEditWebhook(hook)
                                }
                                .buttonStyle(.borderless)

                                Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                                    viewModel.requestDeleteWebhook(hook)
                                }
                                .buttonStyle(.borderless)
                            }
                            .passerelleTypography(PasserelleTypography.labelMedium)
                        }
                        .padding(.vertical, 4)
                    }
                }
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_webhooks_title"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_webhooks_subtitle"))
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
        .sheet(
            isPresented: Binding(
                get: { state.isWebhookDialogOpen },
                set: { if !$0 { viewModel.dismissWebhookDialog() } }
            )
        ) {
            WebhookEditorSheet(editing: state.editingWebhook, viewModel: viewModel)
        }
        .alert(
            PasserelleL10n.string(forKey: "settings_webhooks_delete_title"),
            isPresented: Binding(
                get: { state.pendingDeleteWebhook != nil },
                set: { if !$0 { viewModel.dismissDeleteWebhook() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                viewModel.confirmDeleteWebhook()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissDeleteWebhook()
            }
        } message: {
            if let hook = state.pendingDeleteWebhook {
                Text(PasserelleL10n.string(forKey: "settings_webhooks_delete_message", arguments: [hook.name]))
            }
        }
    }
}

private struct WebhookEditorSheet: View {
    let editing: Webhook?
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    @State private var name: String
    @State private var preset: WebhookPreset
    @State private var url: String
    @State private var secret = ""
    @State private var clearSecret = false
    @State private var selectedEvents: Set<String>
    @State private var isEnabled: Bool

    init(editing: Webhook?, viewModel: SettingsViewModel) {
        self.editing = editing
        self.viewModel = viewModel
        _name = State(initialValue: editing?.name ?? "")
        _preset = State(initialValue: editing?.preset ?? .generic)
        _url = State(initialValue: editing?.url ?? "")
        _selectedEvents = State(initialValue: Set(editing?.events ?? KnownAuditEventTypes.all))
        _isEnabled = State(initialValue: editing?.isEnabled ?? true)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(PasserelleL10n.string(forKey: "settings_webhooks_field_name"), text: $name)

                    Picker(PasserelleL10n.string(forKey: "settings_webhooks_field_preset"), selection: $preset) {
                        ForEach(WebhookPreset.allCases, id: \.self) { item in
                            Text(item.rawValue).tag(item)
                        }
                    }
                    .pickerStyle(.segmented)

                    TextField(PasserelleL10n.string(forKey: "settings_webhooks_field_url"), text: $url)
                        #if os(iOS)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        #endif
                        .autocorrectionDisabled()

                    SecureField(PasserelleL10n.string(forKey: "settings_webhooks_field_secret"), text: $secret)

                    if editing?.hasSecret == true {
                        Toggle(PasserelleL10n.string(forKey: "settings_webhooks_clear_secret"), isOn: $clearSecret)
                            .tint(colors.primary)
                    }

                    Toggle(PasserelleL10n.string(forKey: "settings_webhooks_field_enabled"), isOn: $isEnabled)
                        .tint(colors.primary)
                }

                Section(PasserelleL10n.string(forKey: "settings_webhooks_field_events")) {
                    ForEach(KnownAuditEventTypes.all, id: \.self) { eventType in
                        Toggle(
                            eventType,
                            isOn: Binding(
                                get: { selectedEvents.contains(eventType) },
                                set: { enabled in
                                    if enabled { selectedEvents.insert(eventType) } else { selectedEvents.remove(eventType) }
                                }
                            )
                        )
                        .tint(colors.primary)
                    }
                }
            }
            .navigationTitle(
                PasserelleL10n.string(
                    forKey: editing == nil ? "settings_webhooks_dialog_create_title" : "settings_webhooks_dialog_edit_title"
                )
            )
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(PasserelleL10n.string(forKey: "action_cancel")) {
                        viewModel.dismissWebhookDialog()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(PasserelleL10n.string(forKey: "action_save")) {
                        viewModel.submitWebhook(
                            name: name,
                            preset: preset,
                            url: url,
                            secret: secret,
                            clearSecret: clearSecret,
                            events: Array(selectedEvents),
                            isEnabled: isEnabled
                        )
                    }
                    .disabled(viewModel.state.isSubmittingWebhook)
                }
            }
        }
    }
}

// MARK: - 8. Storage & Cleanup

private struct StorageAndCleanupSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let state = viewModel.state
        List {
            Section {
                if let error = state.storageError {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                if state.isLoadingStorage && state.storageStats == nil {
                    HStack {
                        Spacer()
                        ProgressView()
                        Spacer()
                    }
                } else if let stats = state.storageStats {
                    LabeledContent(
                        PasserelleL10n.string(forKey: "settings_storage_db_label"),
                        value: PasserelleFormat.fileSize(stats.dbBytes)
                    )
                    LabeledContent(
                        PasserelleL10n.string(forKey: "settings_storage_uploads_label"),
                        value: PasserelleFormat.fileSize(stats.uploadsBytes)
                    )
                    LabeledContent(
                        PasserelleL10n.string(forKey: "settings_storage_thumbnails_label"),
                        value: PasserelleFormat.fileSize(stats.thumbnailsBytes)
                    )
                    LabeledContent(
                        PasserelleL10n.string(forKey: "settings_storage_expired_shares_label"),
                        value: String(stats.expiredOrRevokedSharesCount)
                    )
                    LabeledContent(
                        PasserelleL10n.string(forKey: "settings_storage_orphans_label"),
                        value: PasserelleL10n.string(
                            forKey: "settings_storage_orphans_value",
                            arguments: [stats.orphanUploadsCount, PasserelleFormat.fileSize(stats.orphanUploadsBytes)]
                        )
                    )
                }
            } header: {
                Text(PasserelleL10n.string(forKey: "settings_storage_title"))
            } footer: {
                Text(PasserelleL10n.string(forKey: "settings_storage_subtitle"))
            }

            Section(PasserelleL10n.string(forKey: "settings_storage_cleanup_title")) {
                Toggle(
                    PasserelleL10n.string(forKey: "settings_storage_cleanup_expired_shares"),
                    isOn: Binding(
                        get: { state.cleanupPurgeExpiredShares },
                        set: { viewModel.setCleanupPurgeExpiredShares($0) }
                    )
                )
                .tint(colors.primary)

                Toggle(
                    PasserelleL10n.string(forKey: "settings_storage_cleanup_orphans"),
                    isOn: Binding(
                        get: { state.cleanupPurgeOrphanUploads },
                        set: { viewModel.setCleanupPurgeOrphanUploads($0) }
                    )
                )
                .tint(colors.primary)

                Toggle(
                    PasserelleL10n.string(forKey: "settings_storage_cleanup_thumbnails"),
                    isOn: Binding(
                        get: { state.cleanupClearThumbnailCache },
                        set: { viewModel.setCleanupClearThumbnailCache($0) }
                    )
                )
                .tint(colors.primary)

                Button {
                    viewModel.requestStorageCleanup()
                } label: {
                    Text(PasserelleL10n.string(forKey: "settings_storage_cleanup_action"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 4)
                }
                .passerelleProminentGlassButton(tint: colors.primary)
                .controlSize(.large)
                .disabled(
                    state.isCleaningStorage ||
                        (!state.cleanupPurgeExpiredShares &&
                            !state.cleanupPurgeOrphanUploads &&
                            !state.cleanupClearThumbnailCache)
                )
                .padding(.vertical, 4)
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
        .alert(
            PasserelleL10n.string(forKey: "settings_storage_cleanup_confirm_title"),
            isPresented: Binding(
                get: { state.isStorageCleanupConfirmOpen },
                set: { if !$0 { viewModel.dismissStorageCleanupConfirm() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "settings_storage_cleanup_action"), role: .destructive) {
                viewModel.confirmStorageCleanup()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissStorageCleanupConfirm()
            }
        } message: {
            Text(PasserelleL10n.string(forKey: "settings_storage_cleanup_confirm_message"))
        }
    }
}
