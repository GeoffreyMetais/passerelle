import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Two-factor verification step during login (TOTP 6-digit, Recovery Code, or WebAuthn Security Key).
struct AuthTwoFactorVerifyView: View {
    let state: AuthUiState
    let onCodeChanged: (String) -> Void
    let onToggleRecoveryCode: () -> Void
    let onAuthenticateWithSecurityKey: () -> Void
    let onSubmit: () -> Void
    let onCancel: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        let supportsTotp = state.twoFactorAvailableMethods.contains(.totp)
        let supportsWebAuthn = state.twoFactorAvailableMethods.contains(.webauthn)
        let showCodeInput = state.useRecoveryCode || supportsTotp
        let wellShape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            if showCodeInput {
                HStack(spacing: PasserelleSpacing.sm) {
                    Image(systemName: state.useRecoveryCode ? "key.fill" : "number")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundStyle(colors.onSurfaceVariant)
                        .frame(width: 24)
                        .accessibilityHidden(true)

                    TextField(
                        state.useRecoveryCode
                            ? PasserelleL10n.string(forKey: "auth_2fa_recovery_placeholder")
                            : PasserelleL10n.string(forKey: "auth_2fa_totp_label"),
                        text: Binding(
                            get: { state.twoFactorCodeInput },
                            set: onCodeChanged
                        )
                    )
                    .passerelleTypography(PasserelleTypography.bodyLarge)
                    .foregroundStyle(colors.onSurface)
                    .textFieldStyle(.plain)
                    #if os(iOS)
                    .keyboardType(state.useRecoveryCode ? .asciiCapable : .numberPad)
                    .textInputAutocapitalization(.never)
                    #endif
                    .autocorrectionDisabled()
                    .disabled(state.isLoading)
                }
                .padding(.horizontal, PasserelleSpacing.md)
                .frame(minHeight: 50)
                .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: wellShape)
            }

            if supportsWebAuthn {
                if state.isSecurityKeySupported {
                    Button(action: onAuthenticateWithSecurityKey) {
                        Label(
                            PasserelleL10n.string(forKey: "auth_2fa_use_security_key"),
                            systemImage: "key.radiowaves.switch.fill"
                        )
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 4)
                    }
                    .passerelleGlassButton(tint: colors.primary)
                    .controlSize(.large)
                    .disabled(state.isLoading)
                } else {
                    Text(PasserelleL10n.string(forKey: "auth_2fa_security_key_web_only"))
                        .passerelleTypography(PasserelleTypography.bodySmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                }
            }

            if let error = state.error {
                PasserelleErrorBanner(message: error.resolveMessage())
            }

            if showCodeInput {
                Button(action: onSubmit) {
                    Group {
                        if state.isLoading {
                            ProgressView()
                                .controlSize(.small)
                        } else {
                            Text(PasserelleL10n.string(forKey: "auth_2fa_verify_button"))
                        }
                    }
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 4)
                }
                .passerelleProminentGlassButton(tint: colors.primary)
                .controlSize(.large)
                .disabled(state.isLoading)
            }

            if supportsTotp {
                Button(action: onToggleRecoveryCode) {
                    Text(
                        PasserelleL10n.string(
                            forKey: state.useRecoveryCode ? "auth_2fa_use_totp" : "auth_2fa_use_recovery"
                        )
                    )
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderless)
                .tint(colors.primary)
                .disabled(state.isLoading)
            }

            Button(action: onCancel) {
                Text(PasserelleL10n.string(forKey: "action_cancel"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderless)
        }
    }
}

/// Mandatory 2FA onboarding view supporting TOTP QR setup, Security Key registration,
/// and recovery code acknowledgment.
struct AuthTwoFactorOnboardingView: View {
    let state: AuthUiState
    let onTabChanged: (Bool) -> Void
    let onCodeChanged: (String) -> Void
    let onKeyNameChanged: (String) -> Void
    let onCopySecret: () -> Void
    let onCopyRecoveryCodes: () -> Void
    let onRegisterSecurityKey: () -> Void
    let onSubmit: () -> Void
    let onFinishOnboarding: () -> Void
    let onCancel: () -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            if let result = state.onboardingResult {
                recoveryCodesConfirmation(codes: result.recoveryCodes)
            } else {
                Picker(
                    PasserelleL10n.string(forKey: "settings_2fa_section"),
                    selection: Binding(
                        get: { state.onboardingUseSecurityKey },
                        set: onTabChanged
                    )
                ) {
                    Text(PasserelleL10n.string(forKey: "auth_2fa_setup_totp_tab")).tag(false)
                    Text(PasserelleL10n.string(forKey: "auth_2fa_setup_key_tab")).tag(true)
                }
                .pickerStyle(.segmented)

                if state.onboardingUseSecurityKey {
                    securityKeyTab
                } else {
                    totpTab
                }

                if let error = state.error {
                    PasserelleErrorBanner(message: error.resolveMessage())
                }

                Button(action: onCancel) {
                    Text(PasserelleL10n.string(forKey: "action_cancel"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onSurfaceVariant)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderless)
            }
        }
    }

    @ViewBuilder
    private var totpTab: some View {
        let wellShape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        if let setup = state.onboardingTotpSetup {
            Text(PasserelleL10n.string(forKey: "settings_2fa_totp_setup_instructions"))
                .passerelleTypography(PasserelleTypography.bodySmall)
                .foregroundStyle(colors.onSurfaceVariant)

            HStack {
                Spacer()
                PasserelleQrCodeView(svgContent: setup.qrSvg, size: 176)
                Spacer()
            }

            HStack(spacing: PasserelleSpacing.sm) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_totp_manual_key"))
                        .passerelleTypography(PasserelleTypography.labelSmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                    Text(setup.secret)
                        .font(.system(.caption, design: .monospaced))
                        .foregroundStyle(colors.onSurface)
                        .textSelection(.enabled)
                }
                Spacer()
                Button(action: onCopySecret) {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_totp_copy_key"))
                        .passerelleTypography(PasserelleTypography.labelMedium)
                }
                .buttonStyle(.borderless)
                .tint(colors.primary)
            }
            .padding(PasserelleSpacing.sm + 4)
            .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: wellShape)

            HStack(spacing: PasserelleSpacing.sm) {
                Image(systemName: "number")
                    .font(.system(size: 16, weight: .medium))
                    .foregroundStyle(colors.onSurfaceVariant)
                    .frame(width: 24)
                    .accessibilityHidden(true)

                TextField(
                    PasserelleL10n.string(forKey: "auth_2fa_totp_label"),
                    text: Binding(
                        get: { state.twoFactorCodeInput },
                        set: onCodeChanged
                    )
                )
                .passerelleTypography(PasserelleTypography.bodyLarge)
                .foregroundStyle(colors.onSurface)
                .textFieldStyle(.plain)
                #if os(iOS)
                .keyboardType(.numberPad)
                #endif
            }
            .padding(.horizontal, PasserelleSpacing.md)
            .frame(minHeight: 50)
            .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: wellShape)

            Button(action: onSubmit) {
                Text(PasserelleL10n.string(forKey: "settings_2fa_totp_confirm_button"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 4)
            }
            .passerelleProminentGlassButton(tint: colors.primary)
            .controlSize(.large)
            .disabled(state.isLoading)
        } else {
            HStack {
                Spacer()
                ProgressView()
                Spacer()
            }
            .padding(.vertical, PasserelleSpacing.lg)
        }
    }

    @ViewBuilder
    private var securityKeyTab: some View {
        let wellShape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        if state.isSecurityKeySupported {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                HStack(spacing: PasserelleSpacing.sm) {
                    Image(systemName: "key.radiowaves.switch")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundStyle(colors.onSurfaceVariant)
                        .frame(width: 24)
                        .accessibilityHidden(true)

                    TextField(
                        PasserelleL10n.string(forKey: "settings_2fa_key_name_placeholder"),
                        text: Binding(
                            get: { state.onboardingKeyName },
                            set: onKeyNameChanged
                        )
                    )
                    .passerelleTypography(PasserelleTypography.bodyLarge)
                    .foregroundStyle(colors.onSurface)
                    .textFieldStyle(.plain)
                }
                .padding(.horizontal, PasserelleSpacing.md)
                .frame(minHeight: 50)
                .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: wellShape)

                Button(action: onRegisterSecurityKey) {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_key_register_action"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 4)
                }
                .passerelleProminentGlassButton(tint: colors.primary)
                .controlSize(.large)
                .disabled(state.isLoading)
            }
        } else {
            Text(PasserelleL10n.string(forKey: "auth_2fa_security_key_web_only"))
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurfaceVariant)
        }
    }

    @ViewBuilder
    private func recoveryCodesConfirmation(codes: [String]) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
            Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_dialog_title"))
                .passerelleTypography(PasserelleTypography.titleMedium)
                .foregroundStyle(colors.onSurface)

            Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_dialog_body"))
                .passerelleTypography(PasserelleTypography.bodySmall)
                .foregroundStyle(colors.onSurfaceVariant)

            LazyVGrid(
                columns: [GridItem(.flexible()), GridItem(.flexible())],
                spacing: PasserelleSpacing.xs
            ) {
                ForEach(codes, id: \.self) { code in
                    Text(code)
                        .font(.system(.caption, design: .monospaced))
                        .foregroundStyle(colors.onSurface)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, PasserelleSpacing.xs + 2)
                        .background(colors.secondarySystemGroupedBackground.opacity(0.85), in: shape)
                }
            }

            Button(action: onCopyRecoveryCodes) {
                Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_copy_all"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 2)
            }
            .passerelleGlassButton(tint: colors.primary)
            .controlSize(.regular)

            Button(action: onFinishOnboarding) {
                Text(PasserelleL10n.string(forKey: "auth_2fa_continue_button"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 4)
            }
            .passerelleProminentGlassButton(tint: colors.primary)
            .controlSize(.large)
        }
    }
}
