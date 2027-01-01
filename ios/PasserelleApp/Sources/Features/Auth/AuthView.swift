import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Centered Liquid Glass authentication view supporting Login, Initial Admin Setup,
/// Invite acceptance, and 2FA verification/onboarding.
struct AuthView: View {
    @Bindable var viewModel: AuthViewModel
    let isDemoMode: Bool
    let onEnterDemoMode: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let state = viewModel.state

        ScrollView {
            VStack(spacing: PasserelleSpacing.lg) {
                Spacer(minLength: PasserelleSpacing.lg)

                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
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
                .frame(maxWidth: CGFloat(PasserelleLayout.maxFormWidth))
                .passerelleGlassSurface(
                    prominence: .regular,
                    cornerRadius: CGFloat(PasserelleShapes.extraLarge)
                )

                if !isDemoMode && (state.mode == .login || state.mode == .setup) {
                    Button(action: onEnterDemoMode) {
                        HStack(spacing: PasserelleSpacing.xs) {
                            Image(systemName: "sparkles")
                                .font(.system(size: 14, weight: .medium))
                            Text(PasserelleL10n.string(forKey: "demo_mode_badge"))
                                .passerelleTypography(PasserelleTypography.labelLarge)
                        }
                        .foregroundStyle(colors.primary)
                        .padding(.horizontal, PasserelleSpacing.md)
                        .padding(.vertical, PasserelleSpacing.sm)
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .clear))
                }

                Spacer(minLength: PasserelleSpacing.lg)
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, PasserelleSpacing.md)
        }
        .background(colors.background.ignoresSafeArea())
    }

    @ViewBuilder
    private func headerSection(state: AuthUiState) -> some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            PasserelleBrandMark(
                title: headerTitle(for: state.mode),
                subtitle: PasserelleL10n.string(forKey: "app_tagline"),
                iconSize: 40,
                useGlassBadge: true
            )

            Text(headerSubtitle(for: state.mode))
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurfaceVariant)
                .padding(.top, PasserelleSpacing.xs)
        }
    }

    @ViewBuilder
    private func credentialsForm(state: AuthUiState) -> some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            if state.isServerUrlEditable {
                serverUrlField(state: state)
            }

            if state.mode == .invite {
                inviteSection(state: state)
            }

            if state.mode != .invite || state.invitePreview != nil {
                styledTextField(
                    title: PasserelleL10n.string(forKey: "auth_username_label"),
                    systemImage: "person",
                    text: Binding(
                        get: { state.username },
                        set: { viewModel.onUsernameChanged($0) }
                    ),
                    isEnabled: !state.isLoading
                )
                #if os(iOS)
                .textContentType(.username)
                #endif

                PasserellePasswordField(
                    title: PasserelleL10n.string(forKey: "auth_password_label"),
                    text: Binding(
                        get: { state.password },
                        set: { viewModel.onPasswordChanged($0) }
                    ),
                    isEnabled: !state.isLoading,
                    leadingSystemImage: "lock"
                )

                if state.mode == .setup || state.mode == .invite {
                    PasserellePasswordField(
                        title: PasserelleL10n.string(forKey: "auth_confirm_password_label"),
                        text: Binding(
                            get: { state.confirmPassword },
                            set: { viewModel.onConfirmPasswordChanged($0) }
                        ),
                        isEnabled: !state.isLoading,
                        leadingSystemImage: "lock.shield"
                    )
                }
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
                            .tint(colors.onPrimary)
                        Text(PasserelleL10n.string(forKey: "auth_connecting"))
                    } else {
                        Text(submitButtonTitle(for: state))
                    }
                }
                .passerelleTypography(PasserelleTypography.labelLarge)
                .foregroundStyle(colors.onPrimary)
                .frame(maxWidth: .infinity)
                .frame(height: 48)
                .background(colors.primary, in: Capsule(style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(state.isLoading)

            if state.mode == .login {
                Button {
                    viewModel.switchToInviteMode()
                } label: {
                    Text(PasserelleL10n.string(forKey: "auth_have_invite"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.primary)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
                .disabled(state.isLoading)
            } else if state.mode == .invite {
                Button {
                    viewModel.switchToLoginMode()
                } label: {
                    Text(PasserelleL10n.string(forKey: "auth_back_to_login"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.primary)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
                .disabled(state.isLoading)
            }
        }
    }

    @ViewBuilder
    private func serverUrlField(state: AuthUiState) -> some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            Text(PasserelleL10n.string(forKey: "auth_server_url_label"))
                .passerelleTypography(PasserelleTypography.labelMedium)
                .foregroundStyle(colors.onSurfaceVariant)

            HStack(spacing: PasserelleSpacing.sm) {
                Image(systemName: "cloud")
                    .font(.system(size: 16, weight: .medium))
                    .foregroundStyle(colors.onSurfaceVariant)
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
                        Image(systemName: "arrow.clockwise.circle")
                            .font(.system(size: 16))
                            .foregroundStyle(colors.primary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(PasserelleL10n.string(forKey: "auth_edit_server_url"))
                }
            }
            .padding(.horizontal, PasserelleSpacing.md)
            .frame(minHeight: 48)
            .background(colors.surfaceContainerLowest, in: shape)
            .overlay {
                shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
            }
        }
    }

    @ViewBuilder
    private func inviteSection(state: AuthUiState) -> some View {
        styledTextField(
            title: PasserelleL10n.string(forKey: "auth_invite_token_label"),
            systemImage: "ticket",
            text: Binding(
                get: { state.inviteTokenInput },
                set: { viewModel.onInviteTokenChanged($0) }
            ),
            isEnabled: !state.isLoading
        )

        if let preview = state.invitePreview {
            let roleLabel = preview.role == .admin
                ? PasserelleL10n.string(forKey: "settings_role_admin")
                : PasserelleL10n.string(forKey: "settings_role_user")
            let foldersLabel = preview.rootPermissions.isEmpty
                ? PasserelleL10n.string(forKey: "settings_user_no_folders")
                : preview.rootPermissions.map(\.rootName).joined(separator: ", ")

            PasserelleSurfaceCard(useGlass: false) {
                VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                    Text(PasserelleL10n.string(forKey: "auth_invite_role_summary", arguments: [roleLabel]))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onSurface)
                    Text(PasserelleL10n.string(forKey: "auth_invite_folders_summary", arguments: [foldersLabel]))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                }
                .padding(PasserelleSpacing.sm)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    private func styledTextField(
        title: String,
        systemImage: String,
        text: Binding<String>,
        isEnabled: Bool
    ) -> some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
        return HStack(spacing: PasserelleSpacing.sm) {
            Image(systemName: systemImage)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(colors.onSurfaceVariant)
                .accessibilityHidden(true)

            TextField(title, text: text)
                .passerelleTypography(PasserelleTypography.bodyLarge)
                .foregroundStyle(colors.onSurface)
                .textFieldStyle(.plain)
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .autocorrectionDisabled()
                .disabled(!isEnabled)
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .frame(minHeight: 48)
        .background(colors.surfaceContainerLowest, in: shape)
        .overlay {
            shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
        }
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
