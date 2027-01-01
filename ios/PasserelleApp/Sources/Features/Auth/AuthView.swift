import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Centered iOS 26 Liquid Glass authentication sheet over `PasserelleAtmosphericBackdrop`,
/// supporting Login, Initial Admin Setup, Invite acceptance, and 2FA verification/onboarding.
struct AuthView: View {
    @Bindable var viewModel: AuthViewModel
    let isDemoMode: Bool
    let onEnterDemoMode: () -> Void

    @Environment(\.passerelleColors) private var colors
    @State private var isPasswordRevealed = false
    @State private var isConfirmPasswordRevealed = false

    var body: some View {
        let state = viewModel.state

        ZStack {
            PasserelleAtmosphericBackdrop()

            ScrollView {
                VStack(spacing: PasserelleSpacing.lg) {
                    Spacer(minLength: PasserelleSpacing.lg)

                    VStack(spacing: PasserelleSpacing.lg) {
                        headerSection(state: state)

                        if state.mode == .twoFactorVerify {
                            AuthTwoFactorVerifyView(
                                state: state,
                                onCodeChanged: { viewModel.onTwoFactorCodeChanged($0) },
                                onToggleRecoveryCode: { viewModel.onToggleRecoveryCodeMode() },
                                onAuthenticateWithSecurityKey: { viewModel.authenticateWithSecurityKey() },
                                onSubmit: { viewModel.submit() },
                                onCancel: { viewModel.cancelTwoFactor() }
                            )
                        } else if state.mode == .twoFactorSetupRequired {
                            AuthTwoFactorOnboardingView(
                                state: state,
                                onTabChanged: { viewModel.onOnboardingTabChanged(useSecurityKey: $0) },
                                onCodeChanged: { viewModel.onTwoFactorCodeChanged($0) },
                                onKeyNameChanged: { viewModel.onOnboardingKeyNameChanged($0) },
                                onCopySecret: { viewModel.copyOnboardingSecret() },
                                onCopyRecoveryCodes: { viewModel.copyOnboardingRecoveryCodes() },
                                onRegisterSecurityKey: { viewModel.registerOnboardingSecurityKey() },
                                onSubmit: { viewModel.submit() },
                                onFinishOnboarding: { viewModel.finishOnboarding() },
                                onCancel: { viewModel.cancelTwoFactor() }
                            )
                        } else {
                            credentialsForm(state: state)
                        }
                    }
                    .padding(PasserelleSpacing.lg)
                    .frame(maxWidth: 420)
                    .passerelleGlassSurface(prominence: .regular, cornerRadius: 28)

                    if !isDemoMode && (state.mode == .login || state.mode == .setup) {
                        Button(action: onEnterDemoMode) {
                            Label(
                                PasserelleL10n.string(forKey: "demo_mode_badge"),
                                systemImage: "sparkles"
                            )
                            .passerelleTypography(PasserelleTypography.labelLarge)
                            .padding(.horizontal, PasserelleSpacing.sm)
                            .padding(.vertical, 4)
                        }
                        .passerelleGlassButton(tint: colors.primary)
                        .controlSize(.regular)
                    }

                    Spacer(minLength: PasserelleSpacing.lg)
                }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, PasserelleSpacing.md)
            }
        }
    }

    @ViewBuilder
    private func headerSection(state: AuthUiState) -> some View {
        let iconShape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        VStack(alignment: .center, spacing: PasserelleSpacing.sm) {
            Image("passerelle_logo")
                .resizable()
                .scaledToFill()
                .frame(width: 60, height: 60)
                .clipShape(iconShape)
                .shadow(color: colors.onSurface.opacity(0.14), radius: 12, x: 0, y: 6)
                .accessibilityHidden(true)

            VStack(spacing: PasserelleSpacing.xs) {
                Text(headerTitle(for: state.mode))
                    .font(.system(.title, design: .rounded, weight: .bold))
                    .foregroundStyle(colors.onSurface)
                    .multilineTextAlignment(.center)

                Text(headerSubtitle(for: state.mode))
                    .passerelleTypography(PasserelleTypography.bodyMedium)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder
    private func credentialsForm(state: AuthUiState) -> some View {
        let showCredentialRows = state.mode != .invite || state.invitePreview != nil
        let showConfirmPassword = state.mode == .setup || state.mode == .invite

        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            groupedInputWell(
                state: state,
                showCredentialRows: showCredentialRows,
                showConfirmPassword: showConfirmPassword
            )

            if state.mode == .invite, let preview = state.invitePreview {
                invitePreviewBanner(preview: preview)
            }

            if let error = state.error {
                PasserelleErrorBanner(message: error.resolveMessage())
            }

            Button {
                viewModel.submit()
            } label: {
                HStack(spacing: PasserelleSpacing.sm) {
                    if state.isLoading {
                        ProgressView()
                            .controlSize(.small)
                        Text(PasserelleL10n.string(forKey: "auth_connecting"))
                    } else {
                        Text(submitButtonTitle(for: state))
                    }
                }
                .passerelleTypography(PasserelleTypography.labelLarge)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 4)
            }
            .passerelleProminentGlassButton(tint: colors.primary)
            .controlSize(.large)
            .disabled(state.isLoading)

            if state.mode == .login {
                Button {
                    viewModel.switchToInviteMode()
                } label: {
                    Text(PasserelleL10n.string(forKey: "auth_have_invite"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderless)
                .tint(colors.primary)
                .disabled(state.isLoading)
            } else if state.mode == .invite {
                Button {
                    viewModel.switchToLoginMode()
                } label: {
                    Text(PasserelleL10n.string(forKey: "auth_back_to_login"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderless)
                .tint(colors.primary)
                .disabled(state.isLoading)
            }
        }
    }

    private func groupedInputWell(
        state: AuthUiState,
        showCredentialRows: Bool,
        showConfirmPassword: Bool
    ) -> some View {
        let wellShape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        return VStack(spacing: 0) {
            if state.isServerUrlEditable {
                serverUrlWellRow(state: state)

                if state.mode == .invite || showCredentialRows {
                    insetRowDivider
                }
            }

            if state.mode == .invite {
                inviteTokenWellRow(state: state)

                if showCredentialRows {
                    insetRowDivider
                }
            }

            if showCredentialRows {
                usernameWellRow(state: state)
                insetRowDivider
                passwordWellRow(
                    title: PasserelleL10n.string(forKey: "auth_password_label"),
                    systemImage: "lock",
                    text: Binding(
                        get: { state.password },
                        set: { viewModel.onPasswordChanged($0) }
                    ),
                    isRevealed: $isPasswordRevealed,
                    isEnabled: !state.isLoading
                )

                if showConfirmPassword {
                    insetRowDivider
                    passwordWellRow(
                        title: PasserelleL10n.string(forKey: "auth_confirm_password_label"),
                        systemImage: "lock.shield",
                        text: Binding(
                            get: { state.confirmPassword },
                            set: { viewModel.onConfirmPasswordChanged($0) }
                        ),
                        isRevealed: $isConfirmPasswordRevealed,
                        isEnabled: !state.isLoading
                    )
                }
            }
        }
        .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: wellShape)
        .clipShape(wellShape)
    }

    private var insetRowDivider: some View {
        Divider()
            .padding(.leading, 44)
    }

    private func serverUrlWellRow(state: AuthUiState) -> some View {
        HStack(spacing: PasserelleSpacing.sm) {
            Image(systemName: "globe")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .frame(width: 24)
                .accessibilityHidden(true)

            TextField(
                PasserelleL10n.string(forKey: "auth_server_url_placeholder"),
                text: Binding(
                    get: { state.serverUrl },
                    set: { viewModel.onServerUrlChanged($0) }
                )
            )
            .passerelleTypography(PasserelleTypography.bodyLarge)
            .foregroundStyle(colors.onSurface)
            .textFieldStyle(.plain)
            #if os(iOS)
            .keyboardType(.URL)
            .textInputAutocapitalization(.never)
            #endif
            .autocorrectionDisabled()
            .disabled(state.isLoading)
            .onSubmit {
                viewModel.checkServerStatus()
            }

            if state.isCheckingStatus {
                ProgressView()
                    .controlSize(.small)
            } else if !state.serverUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Button {
                    viewModel.checkServerStatus()
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(colors.primary)
                        .frame(width: 28, height: 28)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(PasserelleL10n.string(forKey: "auth_edit_server_url"))
            }
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .frame(minHeight: 50)
    }

    private func inviteTokenWellRow(state: AuthUiState) -> some View {
        HStack(spacing: PasserelleSpacing.sm) {
            Image(systemName: "ticket")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .frame(width: 24)
                .accessibilityHidden(true)

            TextField(
                PasserelleL10n.string(forKey: "auth_invite_token_label"),
                text: Binding(
                    get: { state.inviteTokenInput },
                    set: { viewModel.onInviteTokenChanged($0) }
                )
            )
            .passerelleTypography(PasserelleTypography.bodyLarge)
            .foregroundStyle(colors.onSurface)
            .textFieldStyle(.plain)
            #if os(iOS)
            .textInputAutocapitalization(.never)
            #endif
            .autocorrectionDisabled()
            .disabled(state.isLoading)
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .frame(minHeight: 50)
    }

    private func usernameWellRow(state: AuthUiState) -> some View {
        HStack(spacing: PasserelleSpacing.sm) {
            Image(systemName: "person")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .frame(width: 24)
                .accessibilityHidden(true)

            TextField(
                PasserelleL10n.string(forKey: "auth_username_label"),
                text: Binding(
                    get: { state.username },
                    set: { viewModel.onUsernameChanged($0) }
                )
            )
            .passerelleTypography(PasserelleTypography.bodyLarge)
            .foregroundStyle(colors.onSurface)
            .textFieldStyle(.plain)
            #if os(iOS)
            .textContentType(.username)
            .textInputAutocapitalization(.never)
            #endif
            .autocorrectionDisabled()
            .disabled(state.isLoading)
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .frame(minHeight: 50)
    }

    private func passwordWellRow(
        title: String,
        systemImage: String,
        text: Binding<String>,
        isRevealed: Binding<Bool>,
        isEnabled: Bool
    ) -> some View {
        let revealLabel = isRevealed.wrappedValue
            ? PasserelleL10n.string(forKey: "auth_hide_password")
            : PasserelleL10n.string(forKey: "auth_show_password")

        return HStack(spacing: PasserelleSpacing.sm) {
            Image(systemName: systemImage)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .frame(width: 24)
                .accessibilityHidden(true)

            Group {
                if isRevealed.wrappedValue {
                    TextField(title, text: text)
                } else {
                    SecureField(title, text: text)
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

            Button {
                isRevealed.wrappedValue.toggle()
            } label: {
                Image(systemName: isRevealed.wrappedValue ? "eye.slash" : "eye")
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(colors.onSurfaceVariant)
                    .frame(width: 28, height: 28)
            }
            .buttonStyle(.plain)
            .disabled(!isEnabled)
            .accessibilityLabel(revealLabel)
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .frame(minHeight: 50)
    }

    private func invitePreviewBanner(preview: InvitePreview) -> some View {
        let roleLabel = preview.role == .admin
            ? PasserelleL10n.string(forKey: "settings_role_admin")
            : PasserelleL10n.string(forKey: "settings_role_user")
        let foldersLabel = preview.rootPermissions.isEmpty
            ? PasserelleL10n.string(forKey: "settings_user_no_folders")
            : preview.rootPermissions.map(\.rootName).joined(separator: ", ")
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)

        return VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            Text(PasserelleL10n.string(forKey: "auth_invite_role_summary", arguments: [roleLabel]))
                .passerelleTypography(PasserelleTypography.labelLarge)
                .foregroundStyle(colors.onSurface)
            Text(PasserelleL10n.string(forKey: "auth_invite_folders_summary", arguments: [foldersLabel]))
                .passerelleTypography(PasserelleTypography.bodySmall)
                .foregroundStyle(colors.onSurfaceVariant)
        }
        .padding(PasserelleSpacing.sm + 4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: shape)
    }

    private func headerTitle(for mode: AuthMode) -> String {
        switch mode {
        case .login:
            return PasserelleL10n.string(forKey: "auth_title")
        case .setup:
            return PasserelleL10n.string(forKey: "auth_setup_title")
        case .invite:
            return PasserelleL10n.string(forKey: "auth_invite_title")
        case .twoFactorVerify:
            return PasserelleL10n.string(forKey: "auth_2fa_title")
        case .twoFactorSetupRequired:
            return PasserelleL10n.string(forKey: "auth_2fa_setup_required_title")
        }
    }

    private func headerSubtitle(for mode: AuthMode) -> String {
        switch mode {
        case .login:
            return PasserelleL10n.string(forKey: "auth_subtitle")
        case .setup:
            return PasserelleL10n.string(forKey: "auth_setup_subtitle")
        case .invite:
            return PasserelleL10n.string(forKey: "auth_invite_subtitle")
        case .twoFactorVerify:
            return PasserelleL10n.string(forKey: "auth_2fa_subtitle")
        case .twoFactorSetupRequired:
            return PasserelleL10n.string(forKey: "auth_2fa_setup_required_subtitle")
        }
    }

    private func submitButtonTitle(for state: AuthUiState) -> String {
        switch state.mode {
        case .login:
            return PasserelleL10n.string(forKey: "auth_login_button")
        case .setup:
            return PasserelleL10n.string(forKey: "auth_setup_action")
        case .invite:
            return state.invitePreview == nil
                ? PasserelleL10n.string(forKey: "auth_invite_verify")
                : PasserelleL10n.string(forKey: "auth_invite_accept")
        case .twoFactorVerify:
            return PasserelleL10n.string(forKey: "auth_2fa_verify_button")
        case .twoFactorSetupRequired:
            return PasserelleL10n.string(forKey: "auth_2fa_continue_button")
        }
    }
}
