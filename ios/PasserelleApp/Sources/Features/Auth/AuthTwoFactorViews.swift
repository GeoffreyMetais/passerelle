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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)

        VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
            if showCodeInput {
                VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
                    Text(
                        PasserelleL10n.string(
                            forKey: state.useRecoveryCode ? "auth_2fa_recovery_label" : "auth_2fa_totp_label"
                        )
                    )
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)

                    TextField(
                        state.useRecoveryCode
                            ? PasserelleL10n.string(forKey: "auth_2fa_recovery_placeholder")
                            : "000000",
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
                    .padding(.horizontal, PasserelleSpacing.md)
                    .frame(minHeight: 48)
                    .background(colors.surfaceContainerLowest, in: shape)
                    .overlay {
                        shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
                    }
                }
            }

            if supportsWebAuthn {
                if state.isSecurityKeySupported {
                    Button(action: onAuthenticateWithSecurityKey) {
                        HStack(spacing: PasserelleSpacing.sm) {
                            Image(systemName: "key.radiowaves.switch.fill")
                            Text(PasserelleL10n.string(forKey: "auth_2fa_use_security_key"))
                                .passerelleTypography(PasserelleTypography.labelLarge)
                        }
                        .foregroundStyle(colors.onPrimaryContainer)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                    }
                    .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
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
                                .tint(colors.onPrimary)
                        } else {
                            Text(PasserelleL10n.string(forKey: "auth_2fa_verify_button"))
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
            }

            if supportsTotp {
                Button(action: onToggleRecoveryCode) {
                    Text(
                        PasserelleL10n.string(
                            forKey: state.useRecoveryCode ? "auth_2fa_use_totp" : "auth_2fa_use_recovery"
                        )
                    )
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.primary)
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
                .disabled(state.isLoading)
            }

            Button(action: onCancel) {
                Text(PasserelleL10n.string(forKey: "action_cancel"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.plain)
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
                .buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private var totpTab: some View {
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)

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
                        .foregroundStyle(colors.primary)
                }
                .buttonStyle(.plain)
            }
            .padding(PasserelleSpacing.sm)
            .background(colors.surfaceContainerLow, in: shape)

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
            .padding(.horizontal, PasserelleSpacing.md)
            .frame(minHeight: 48)
            .background(colors.surfaceContainerLowest, in: shape)
            .overlay {
                shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
            }

            Button(action: onSubmit) {
                Text(PasserelleL10n.string(forKey: "settings_2fa_totp_confirm_button"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onPrimary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(colors.primary, in: Capsule(style: .continuous))
            }
            .buttonStyle(.plain)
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)

        if state.isSecurityKeySupported {
            VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                Text(PasserelleL10n.string(forKey: "settings_2fa_key_name_label"))
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .foregroundStyle(colors.onSurfaceVariant)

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
                .padding(.horizontal, PasserelleSpacing.md)
                .frame(minHeight: 48)
                .background(colors.surfaceContainerLowest, in: shape)
                .overlay {
                    shape.strokeBorder(colors.outlineVariant, lineWidth: 1)
                }

                Button(action: onRegisterSecurityKey) {
                    Text(PasserelleL10n.string(forKey: "settings_2fa_key_register_action"))
                        .passerelleTypography(PasserelleTypography.labelLarge)
                        .foregroundStyle(colors.onPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(colors.primary, in: Capsule(style: .continuous))
                }
                .buttonStyle(.plain)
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
        let shape = RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)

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
                        .padding(.vertical, PasserelleSpacing.xs)
                        .background(colors.surfaceContainerLow, in: shape)
                }
            }

            Button(action: onCopyRecoveryCodes) {
                Text(PasserelleL10n.string(forKey: "settings_2fa_recovery_copy_all"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.primary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 40)
            }
            .buttonStyle(PasserelleGlassButtonStyle(prominence: .regular))

            Button(action: onFinishOnboarding) {
                Text(PasserelleL10n.string(forKey: "auth_2fa_continue_button"))
                    .passerelleTypography(PasserelleTypography.labelLarge)
                    .foregroundStyle(colors.onPrimary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(colors.primary, in: Capsule(style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }
}
