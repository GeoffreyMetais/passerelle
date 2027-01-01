import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Routes the active `SettingsSection` to its focused SRP detail view.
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
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            accountCard(state: state)
            twoFactorCard(state: state)
            sessionsCard(state: state)
            logoutCard(state: state)
        }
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

    private func accountCard(state: SettingsUiState) -> some View {
        PasserelleSurfaceCard(useGlass: false) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(PasserelleL10n.string(forKey: "settings_account_section"))
                    .passerelleTypography(PasserelleTypography.titleMedium)
                    .foregroundStyle(colors.onSurface)

                if let user = state.currentUser {
                    HStack(spacing: PasserelleSpacing.sm) {
                        PasserelleIconBadge(
                            systemName: "person.fill",
                            containerColor: colors.primaryContainer,
                            contentColor: colors.primary
                        )
                        VStack(alignment: .leading, spacing: 2) {
                            Text(user.username)
                                .passerelleTypography(PasserelleTypography.titleSmall)
                                .foregroundStyle(colors.onSurface)
                            PasserelleStatusPill(
                                label: PasserelleL10n.string(
                                    forKey: user.role == .admin ? "settings_role_admin" : "settings_role_user"
                                ),
                                tone: user.role == .admin ? .primary : .neutral
                            )
                        }
                        Spacer()
                    }
                }

                Button {
                    viewModel.openChangePassword()
                } label: {
                    Label(PasserelleL10n.string(forKey: "settings_change_password"), systemImage: "key")
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .padding(.horizontal, PasserelleSpacing.md)
                        .padding(.vertical, PasserelleSpacing.sm)
                }
                .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
            }
            .padding(PasserelleSpacing.md)
        }
    }

    private func twoFactorCard(state: SettingsUiState) -> some View {
        let status = state.twoFactorStatus
        return PasserelleSurfaceCard(useGlass: false) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                HStack {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_section"))
                        .passerelleTypography(PasserelleTypography.titleMedium)
                        .foregroundStyle(colors.onSurface)
                    Spacer()
                    if let status {
                        PasserelleStatusPill(
                            label: PasserelleL10n.string(
                                forKey: status.twoFactorEnabled ? "settings_2fa_status_enabled" : "settings_2fa_status_disabled"
                            ),
                            tone: status.twoFactorEnabled ? .active : .neutral,
                            leadingDot: true
                        )
                    }
                }

                Text(PasserelleL10n.string(forKey: "settings_2fa_subtitle"))
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)

                Divider()

                HStack {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_totp_title"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                    Spacer()
                    if status?.totpEnabled == true {
                        Button(PasserelleL10n.string(forKey: "settings_2fa_totp_disable")) {
                            viewModel.openDisableTotp()
                        }
                        .foregroundStyle(colors.error)
                    } else {
                        Button(PasserelleL10n.string(forKey: "settings_2fa_totp_enable")) {
                            viewModel.openTotpSetup()
                        }
                        .foregroundStyle(colors.primary)
                    }
                }

                if status?.twoFactorEnabled == true {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_title"))
                                .passerelleTypography(PasserelleTypography.labelLarge)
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
                        .foregroundStyle(colors.primary)
                    }
                }

                Divider()

                HStack {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_keys_title"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                    Spacer()
                    if state.isSecurityKeySupported {
                        Button(PasserelleL10n.string(forKey: "settings_2fa_key_add")) {
                            viewModel.openAddSecurityKey()
                        }
                        .foregroundStyle(colors.primary)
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
                                    .foregroundStyle(colors.error)
                            }
                            .buttonStyle(.plain)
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
                    Divider()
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
            .padding(PasserelleSpacing.md)
        }
    }

    private func sessionsCard(state: SettingsUiState) -> some View {
        PasserelleSurfaceCard(useGlass: false) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                HStack {
                    Text(PasserelleL10n.string(forKey: "settings_sessions_section"))
                        .passerelleTypography(PasserelleTypography.titleMedium)
                    Spacer()
                    if state.sessions.contains(where: { !$0.isCurrent }) {
                        Button(PasserelleL10n.string(forKey: "settings_sessions_revoke_others")) {
                            viewModel.revokeOtherSessions()
                        }
                        .foregroundStyle(colors.error)
                        .disabled(state.isRevokingOtherSessions)
                    }
                }

                if state.isLoadingSessions && state.sessions.isEmpty {
                    ProgressView()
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
                                Button(PasserelleL10n.string(forKey: "settings_session_revoke")) {
                                    viewModel.revokeSession(sessionId: session.id)
                                }
                                .foregroundStyle(colors.error)
                                .disabled(state.revokingSessionIds.contains(session.id))
                            }
                        }
                        Divider()
                    }
                }
            }
            .padding(PasserelleSpacing.md)
        }
    }

    private func logoutCard(state: SettingsUiState) -> some View {
        PasserelleSurfaceCard(useGlass: false) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(PasserelleL10n.string(forKey: "settings_session_section_title"))
                    .passerelleTypography(PasserelleTypography.titleMedium)
                Text(PasserelleL10n.string(forKey: "settings_session_section_subtitle"))
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                Button(role: .destructive) {
                    viewModel.requestLogout()
                } label: {
                    Label(PasserelleL10n.string(forKey: "action_logout"), systemImage: "rectangle.portrait.and.arrow.right")
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onError)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(colors.error, in: Capsule(style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(state.isLoggingOut)
            }
            .padding(PasserelleSpacing.md)
        }
    }

    private func changePasswordSheet(state: SettingsUiState) -> some View {
        NavigationStack {
            VStack(spacing: PasserelleSpacing.md) {
                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "settings_current_password"),
                    text: $currentPassword
                )
                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "settings_new_password"),
                    text: $newPassword
                )
                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "auth_confirm_password_label"),
                    text: $confirmPassword
                )
                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_totp_setup_instructions"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    HStack {
                        Spacer()
                        PasserelleQrCodeView(svgContent: setup.qrSvg, size: 184)
                        Spacer()
                    }

                    HStack {
                        Text(setup.secret)
                            .font(.system(.caption, design: .monospaced))
                            .textSelection(.enabled)
                        Spacer()
                        Button(PasserelleL10n.string(forKey: "settings_2fa_totp_copy_key")) {
                            viewModel.copyTotpSecret(setup.secret)
                        }
                    }
                    .padding(PasserelleSpacing.sm)
                    .background(colors.surfaceContainerLow, in: shape)

                    TextField(PasserelleL10n.string(forKey: "auth_2fa_totp_label"), text: $totpConfirmCode)
                        .textFieldStyle(.plain)
                        #if os(iOS)
                        .keyboardType(.numberPad)
                        #endif
                        .padding(.horizontal, PasserelleSpacing.md)
                        .frame(minHeight: 46)
                        .background(colors.surfaceContainerLowest, in: shape)
                        .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }
                }
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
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

                Button(PasserelleL10n.string(forKey: "settings_2fa_recovery_copy_all")) {
                    viewModel.copyRecoveryCodes(codes)
                }
                .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                TextField(
                    PasserelleL10n.string(forKey: "settings_2fa_key_name_placeholder"),
                    text: $newSecurityKeyName
                )
                .textFieldStyle(.plain)
                .padding(.horizontal, PasserelleSpacing.md)
                .frame(minHeight: 46)
                .background(colors.surfaceContainerLowest, in: shape)
                .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Text(subtitle)
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "settings_current_password"),
                    text: password
                )
                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
        PasserelleSurfaceCard(useGlass: false) {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Text(PasserelleL10n.string(forKey: "settings_section_appearance_title"))
                    .passerelleTypography(PasserelleTypography.titleMedium)
                    .foregroundStyle(colors.onSurface)

                Text(PasserelleL10n.string(forKey: "settings_section_appearance_subtitle"))
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)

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
            }
            .padding(PasserelleSpacing.md)
        }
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
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    HStack {
                        Text(PasserelleL10n.string(forKey: "settings_api_tokens_title"))
                            .passerelleTypography(PasserelleTypography.titleMedium)
                        Spacer()
                        Button(PasserelleL10n.string(forKey: "settings_api_tokens_add")) {
                            viewModel.openCreateApiToken()
                        }
                        .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
                    }

                    Text(PasserelleL10n.string(forKey: "settings_api_tokens_subtitle"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    if state.isLoadingApiTokens && state.apiTokens.isEmpty {
                        ProgressView()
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
                                    Button(PasserelleL10n.string(forKey: "settings_api_tokens_revoke")) {
                                        viewModel.requestDeleteApiToken(token)
                                    }
                                    .foregroundStyle(colors.error)
                                    .disabled(state.deletingApiTokenIds.contains(token.id))
                                }

                                Text(token.scopes.map { scopeLabel($0) }.joined(separator: " · "))
                                    .passerelleTypography(PasserelleTypography.labelSmall)
                                    .foregroundStyle(colors.primary)
                            }
                            .padding(.vertical, PasserelleSpacing.xs)
                            Divider()
                        }
                    }
                }
                .padding(PasserelleSpacing.md)
            }
        }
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    TextField(
                        PasserelleL10n.string(forKey: "settings_api_tokens_field_name_placeholder"),
                        text: $tokenName
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    Text(PasserelleL10n.string(forKey: "settings_api_tokens_field_scopes"))
                        .passerelleTypography(PasserelleTypography.labelMedium)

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

                    Text(PasserelleL10n.string(forKey: "settings_api_tokens_field_expiry"))
                        .passerelleTypography(PasserelleTypography.labelMedium)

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
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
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
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Text(PasserelleL10n.string(forKey: "settings_api_tokens_secret_warning"))
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)

                Text(created.secret)
                    .font(.system(.caption, design: .monospaced))
                    .textSelection(.enabled)
                    .padding(PasserelleSpacing.md)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .passerelleGlassSurface(prominence: .regular, cornerRadius: CGFloat(PasserelleShapes.medium))

                Button(PasserelleL10n.string(forKey: "settings_api_tokens_secret_copy")) {
                    viewModel.copyApiTokenSecret(created.secret)
                }
                .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    Text(PasserelleL10n.string(forKey: "settings_roots_section_title"))
                        .passerelleTypography(PasserelleTypography.titleMedium)
                    Text(PasserelleL10n.string(forKey: "settings_roots_section_subtitle"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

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
                                            .foregroundStyle(colors.error)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            Divider()
                        }
                    }
                }
                .padding(PasserelleSpacing.md)
            }

            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    TextField(
                        PasserelleL10n.string(forKey: "roots_field_path_placeholder"),
                        text: Binding(
                            get: { state.newRootPath },
                            set: { viewModel.onNewRootPathChange($0) }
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
                        PasserelleL10n.string(forKey: "roots_field_name_placeholder"),
                        text: Binding(
                            get: { state.newRootName },
                            set: { viewModel.onNewRootNameChange($0) }
                        )
                    )
                    .textFieldStyle(.plain)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 46)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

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
                            .foregroundStyle(colors.onPrimary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(colors.primary, in: Capsule(style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(state.isSubmittingRoot)
                }
                .padding(PasserelleSpacing.md)
            }
        }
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
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    HStack {
                        Text(PasserelleL10n.string(forKey: "settings_users_section"))
                            .passerelleTypography(PasserelleTypography.titleMedium)
                        Spacer()
                        Button(PasserelleL10n.string(forKey: "settings_user_invite")) {
                            viewModel.openCreateInvite()
                        }
                        .buttonStyle(PasserelleGlassButtonStyle(prominence: .regular))

                        Button(PasserelleL10n.string(forKey: "settings_user_create")) {
                            viewModel.openCreateUser()
                        }
                        .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
                    }

                    Text(PasserelleL10n.string(forKey: "settings_users_subtitle"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    ForEach(state.users) { user in
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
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
                        Divider()
                    }
                }
                .padding(PasserelleSpacing.md)
            }

            if !state.invites.isEmpty {
                PasserelleSurfaceCard(useGlass: false) {
                    VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                        Text(PasserelleL10n.string(forKey: "settings_invites_pending"))
                            .passerelleTypography(PasserelleTypography.titleMedium)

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
                                        .foregroundStyle(colors.error)
                                }
                                .buttonStyle(.plain)
                            }
                            Divider()
                        }
                    }
                    .padding(PasserelleSpacing.md)
                }
            }
        }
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return NavigationStack {
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                TextField(PasserelleL10n.string(forKey: "auth_username_label"), text: $newUsername)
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
                    title: PasserelleL10n.string(forKey: "auth_password_label"),
                    text: $newPassword
                )

                Picker(PasserelleL10n.string(forKey: "settings_role_user"), selection: $newRole) {
                    Text(PasserelleL10n.string(forKey: "settings_role_user")).tag(UserRole.user)
                    Text(PasserelleL10n.string(forKey: "settings_role_admin")).tag(UserRole.admin)
                }
                .pickerStyle(.segmented)

                Toggle(PasserelleL10n.string(forKey: "settings_user_require_2fa_toggle"), isOn: $newRequire2FA)
                    .tint(colors.primary)

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
            VStack(spacing: PasserelleSpacing.md) {
                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "settings_new_password"),
                    text: $resetPasswordInput
                )
                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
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

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Text(PasserelleL10n.string(forKey: "settings_invite_created_body"))
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)

                Text(link)
                    .font(.system(.caption, design: .monospaced))
                    .textSelection(.enabled)
                    .padding(PasserelleSpacing.md)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .passerelleGlassSurface(prominence: .regular, cornerRadius: CGFloat(PasserelleShapes.medium))

                HStack(spacing: PasserelleSpacing.sm) {
                    Button(PasserelleL10n.string(forKey: "settings_invite_copy")) {
                        viewModel.copyInviteLink(token: invite.token)
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))

                    Button(PasserelleL10n.string(forKey: "settings_invite_share")) {
                        viewModel.shareInviteLink(
                            token: invite.token,
                            title: PasserelleL10n.string(forKey: "settings_invite_created_title")
                        )
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .regular))
                }
                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
            VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                Picker(PasserelleL10n.string(forKey: "settings_role_user"), selection: $role) {
                    Text(PasserelleL10n.string(forKey: "settings_role_user")).tag(UserRole.user)
                    Text(PasserelleL10n.string(forKey: "settings_role_admin")).tag(UserRole.admin)
                }
                .pickerStyle(.segmented)

                Toggle(PasserelleL10n.string(forKey: "settings_user_status_active"), isOn: $isActive)
                    .tint(colors.primary)

                Toggle(PasserelleL10n.string(forKey: "settings_user_require_2fa_toggle"), isOn: $requireTwoFactor)
                    .tint(colors.primary)

                Spacer()
            }
            .padding(PasserelleSpacing.md)
            .background(colors.background.ignoresSafeArea())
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
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    Text(PasserelleL10n.string(forKey: "settings_audit_title"))
                        .passerelleTypography(PasserelleTypography.titleMedium)
                    Text(PasserelleL10n.string(forKey: "settings_audit_subtitle"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    ScrollView(.horizontal, showsIndicators: false) {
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
                    }

                    if let error = state.auditError {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }

                    if state.isLoadingAudit && state.auditEvents.isEmpty {
                        ProgressView()
                    } else if state.auditEvents.isEmpty {
                        Text(PasserelleL10n.string(forKey: "settings_audit_empty"))
                            .passerelleTypography(PasserelleTypography.bodyMedium)
                            .foregroundStyle(colors.onSurfaceVariant)
                    } else {
                        ForEach(state.auditEvents) { event in
                            VStack(alignment: .leading, spacing: 2) {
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
                            .padding(.vertical, PasserelleSpacing.xs)
                            Divider()
                        }

                        if state.auditNextCursor != nil {
                            Button(PasserelleL10n.string(forKey: "settings_audit_load_more")) {
                                viewModel.loadMoreAuditEvents()
                            }
                            .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
                            .disabled(state.isLoadingMoreAudit)
                        }
                    }
                }
                .padding(PasserelleSpacing.md)
            }
        }
    }
}

// MARK: - 7. Webhooks

private struct WebhooksSectionView: View {
    @Bindable var viewModel: SettingsViewModel
    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let state = viewModel.state
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    HStack {
                        Text(PasserelleL10n.string(forKey: "settings_webhooks_title"))
                            .passerelleTypography(PasserelleTypography.titleMedium)
                        Spacer()
                        Button(PasserelleL10n.string(forKey: "settings_webhooks_add")) {
                            viewModel.openCreateWebhook()
                        }
                        .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
                    }

                    Text(PasserelleL10n.string(forKey: "settings_webhooks_subtitle"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    if state.isLoadingWebhooks && state.webhooks.isEmpty {
                        ProgressView()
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
                                    .disabled(state.testingWebhookIds.contains(hook.id))
                                    Button(PasserelleL10n.string(forKey: "action_edit")) {
                                        viewModel.openEditWebhook(hook)
                                    }
                                    Button(PasserelleL10n.string(forKey: "action_delete"), role: .destructive) {
                                        viewModel.requestDeleteWebhook(hook)
                                    }
                                }
                                .passerelleTypography(PasserelleTypography.labelMedium)
                            }
                            .padding(.vertical, PasserelleSpacing.xs)
                            Divider()
                        }
                    }
                }
                .padding(PasserelleSpacing.md)
            }
        }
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    TextField(PasserelleL10n.string(forKey: "settings_webhooks_field_name"), text: $name)
                        .textFieldStyle(.plain)
                        .padding(.horizontal, PasserelleSpacing.md)
                        .frame(minHeight: 46)
                        .background(colors.surfaceContainerLowest, in: shape)
                        .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    Picker(PasserelleL10n.string(forKey: "settings_webhooks_field_preset"), selection: $preset) {
                        ForEach(WebhookPreset.allCases, id: \.self) { item in
                            Text(item.rawValue).tag(item)
                        }
                    }
                    .pickerStyle(.segmented)

                    TextField(PasserelleL10n.string(forKey: "settings_webhooks_field_url"), text: $url)
                        .textFieldStyle(.plain)
                        #if os(iOS)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        #endif
                        .autocorrectionDisabled()
                        .padding(.horizontal, PasserelleSpacing.md)
                        .frame(minHeight: 46)
                        .background(colors.surfaceContainerLowest, in: shape)
                        .overlay { shape.strokeBorder(colors.outlineVariant, lineWidth: 1) }

                    PasserellePasswordField(
                        title: PasserelleL10n.string(forKey: "settings_webhooks_field_secret"),
                        text: $secret
                    )

                    if editing?.hasSecret == true {
                        Toggle(PasserelleL10n.string(forKey: "settings_webhooks_clear_secret"), isOn: $clearSecret)
                            .tint(colors.primary)
                    }

                    Toggle(PasserelleL10n.string(forKey: "settings_webhooks_field_enabled"), isOn: $isEnabled)
                        .tint(colors.primary)

                    Text(PasserelleL10n.string(forKey: "settings_webhooks_field_events"))
                        .passerelleTypography(PasserelleTypography.labelMedium)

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
                .padding(PasserelleSpacing.md)
            }
            .background(colors.background.ignoresSafeArea())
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
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    Text(PasserelleL10n.string(forKey: "settings_storage_title"))
                        .passerelleTypography(PasserelleTypography.titleMedium)
                    Text(PasserelleL10n.string(forKey: "settings_storage_subtitle"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)

                    if let error = state.storageError {
                        PasserelleErrorBanner(message: error.resolveMessage())
                    }

                    if state.isLoadingStorage && state.storageStats == nil {
                        ProgressView()
                    } else if let stats = state.storageStats {
                        statRow(
                            label: PasserelleL10n.string(forKey: "settings_storage_db_label"),
                            value: PasserelleFormat.fileSize(stats.dbBytes)
                        )
                        statRow(
                            label: PasserelleL10n.string(forKey: "settings_storage_uploads_label"),
                            value: PasserelleFormat.fileSize(stats.uploadsBytes)
                        )
                        statRow(
                            label: PasserelleL10n.string(forKey: "settings_storage_thumbnails_label"),
                            value: PasserelleFormat.fileSize(stats.thumbnailsBytes)
                        )
                        statRow(
                            label: PasserelleL10n.string(forKey: "settings_storage_expired_shares_label"),
                            value: String(stats.expiredOrRevokedSharesCount)
                        )
                        statRow(
                            label: PasserelleL10n.string(forKey: "settings_storage_orphans_label"),
                            value: PasserelleL10n.string(
                                forKey: "settings_storage_orphans_value",
                                arguments: [stats.orphanUploadsCount, PasserelleFormat.fileSize(stats.orphanUploadsBytes)]
                            )
                        )
                    }
                }
                .padding(PasserelleSpacing.md)
            }

            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    Text(PasserelleL10n.string(forKey: "settings_storage_cleanup_title"))
                        .passerelleTypography(PasserelleTypography.titleMedium)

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
                            .foregroundStyle(colors.onPrimary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(colors.primary, in: Capsule(style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(
                        state.isCleaningStorage ||
                            (!state.cleanupPurgeExpiredShares &&
                                !state.cleanupPurgeOrphanUploads &&
                                !state.cleanupClearThumbnailCache)
                    )
                }
                .padding(PasserelleSpacing.md)
            }
        }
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

    private func statRow(label: String, value: String) -> some View {
        HStack {
            Text(label)
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurfaceVariant)
            Spacer()
            Text(value)
                .passerelleTypography(PasserelleTypography.labelLarge)
                .foregroundStyle(colors.onSurface)
        }
    }
}
