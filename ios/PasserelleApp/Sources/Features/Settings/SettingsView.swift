import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Adaptive Settings container supporting single-column compact navigation and
/// hinge-safe two-pane master-detail on iPhone Duo Unfolded and iPad Expanded.
struct SettingsView: View {
    @Bindable var viewModel: SettingsViewModel
    let layout: PasserelleAdaptiveLayout

    @Environment(\.passerelleColors) private var colors
    @State private var eventBannerMessage: String?

    var body: some View {
        let state = viewModel.state
        let sections = availableSettingsSections(isAdmin: state.isAdmin)

        VStack(spacing: 0) {
            if let eventBannerMessage {
                PasserelleStatusPill(label: eventBannerMessage, tone: .active, leadingDot: true)
                    .padding(.horizontal, PasserelleSpacing.md)
                    .padding(.top, PasserelleSpacing.xs)
            }

            if layout.usesTwoPaneSettings {
                twoPaneBody(state: state, sections: sections)
            } else {
                compactBody(state: state, sections: sections)
            }
        }
        .background(colors.background.ignoresSafeArea())
        .alert(
            PasserelleL10n.string(forKey: "logout_confirm_title"),
            isPresented: Binding(
                get: { state.isLogoutConfirmOpen },
                set: { if !$0 { viewModel.dismissLogout() } }
            )
        ) {
            Button(PasserelleL10n.string(forKey: "logout_confirm_button"), role: .destructive) {
                viewModel.confirmLogout()
            }
            Button(PasserelleL10n.string(forKey: "action_cancel"), role: .cancel) {
                viewModel.dismissLogout()
            }
        } message: {
            Text(PasserelleL10n.string(forKey: "logout_confirm_message"))
        }
        .task(id: ObjectIdentifier(viewModel)) {
            for await event in viewModel.events {
                eventBannerMessage = resolveEventMessage(event)
                try? await Task.sleep(nanoseconds: 2_800_000_000)
                if !Task.isCancelled {
                    eventBannerMessage = nil
                }
            }
        }
    }

    @ViewBuilder
    private func twoPaneBody(state: SettingsUiState, sections: [SettingsSection]) -> some View {
        HStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    settingsHeader(state: state)

                    SettingsSectionListView(
                        sections: sections,
                        state: state,
                        showSelectionHighlight: true,
                        showChevron: false,
                        onSelect: { viewModel.selectSection($0) }
                    )
                }
                .padding(PasserelleSpacing.md)
            }
            .frame(width: 310)

            Spacer()
                .frame(width: max(1.0, CGFloat(layout.duoHingeGutter)))

            ScrollView {
                SettingsSectionDetailRouter(
                    section: state.selectedSection,
                    viewModel: viewModel
                )
                .padding(PasserelleSpacing.md)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }
        }
    }

    @ViewBuilder
    private func compactBody(state: SettingsUiState, sections: [SettingsSection]) -> some View {
        if state.isCompactDetailOpen && sections.count > 1 {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    Button {
                        viewModel.closeCompactDetail()
                    } label: {
                        HStack(spacing: PasserelleSpacing.xs) {
                            Image(systemName: "chevron.left")
                            Text(PasserelleL10n.string(forKey: "settings_back_to_sections"))
                                .passerelleTypography(PasserelleTypography.labelLarge)
                        }
                        .foregroundStyle(colors.primary)
                    }
                    .buttonStyle(.plain)

                    Text(sectionTitle(for: state.selectedSection))
                        .passerelleTypography(PasserelleTypography.headlineSmall)
                        .foregroundStyle(colors.onSurface)

                    SettingsSectionDetailRouter(
                        section: state.selectedSection,
                        viewModel: viewModel
                    )
                }
                .padding(PasserelleSpacing.md)
            }
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }
        } else {
            ScrollView {
                VStack(alignment: .leading, spacing: PasserelleSpacing.md) {
                    settingsHeader(state: state)

                    SettingsSectionListView(
                        sections: sections,
                        state: state,
                        showSelectionHighlight: false,
                        showChevron: true,
                        onSelect: { viewModel.selectSection($0) }
                    )
                }
                .padding(PasserelleSpacing.md)
            }
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }
        }
    }

    private func settingsHeader(state: SettingsUiState) -> some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            Text(PasserelleL10n.string(forKey: "settings_title"))
                .passerelleTypography(PasserelleTypography.headlineMedium)
                .foregroundStyle(colors.onSurface)

            Text(
                PasserelleL10n.string(
                    forKey: state.isAdmin ? "settings_subtitle" : "settings_subtitle_user"
                )
            )
            .passerelleTypography(PasserelleTypography.bodyMedium)
            .foregroundStyle(colors.onSurfaceVariant)
        }
    }

    private func sectionTitle(for section: SettingsSection) -> String {
        switch section {
        case .connection: return PasserelleL10n.string(forKey: "settings_section_connection_title")
        case .appearance: return PasserelleL10n.string(forKey: "settings_section_appearance_title")
        case .apiTokens: return PasserelleL10n.string(forKey: "settings_section_api_tokens_title")
        case .folders: return PasserelleL10n.string(forKey: "settings_section_folders_title")
        case .users: return PasserelleL10n.string(forKey: "settings_section_users_title")
        case .audit: return PasserelleL10n.string(forKey: "settings_section_audit_title")
        case .webhooks: return PasserelleL10n.string(forKey: "settings_section_webhooks_title")
        case .storage: return PasserelleL10n.string(forKey: "settings_section_storage_title")
        }
    }

    private func resolveEventMessage(_ event: SettingsUiEvent) -> String {
        switch event {
        case .rootAdded: return PasserelleL10n.string(forKey: "snackbar_root_added")
        case .rootUpdated: return PasserelleL10n.string(forKey: "snackbar_root_updated")
        case .rootDeleted: return PasserelleL10n.string(forKey: "snackbar_root_deleted")
        case .passwordChanged: return PasserelleL10n.string(forKey: "settings_password_changed")
        case .sessionRevoked: return PasserelleL10n.string(forKey: "settings_session_revoked")
        case .otherSessionsRevoked: return PasserelleL10n.string(forKey: "settings_sessions_others_revoked")
        case .totpEnabled: return PasserelleL10n.string(forKey: "settings_2fa_totp_enabled_snackbar")
        case .totpDisabled: return PasserelleL10n.string(forKey: "settings_2fa_totp_disabled_snackbar")
        case .totpSecretCopied: return PasserelleL10n.string(forKey: "settings_2fa_totp_key_copied")
        case .recoveryCodesCopied: return PasserelleL10n.string(forKey: "settings_2fa_recovery_copied")
        case .securityKeyAdded: return PasserelleL10n.string(forKey: "settings_2fa_key_added_snackbar")
        case .securityKeyDeleted: return PasserelleL10n.string(forKey: "settings_2fa_key_deleted_snackbar")
        case .securityPolicyUpdated: return PasserelleL10n.string(forKey: "settings_2fa_policy_updated_snackbar")
        case .userCreated: return PasserelleL10n.string(forKey: "settings_user_created")
        case .userUpdated: return PasserelleL10n.string(forKey: "settings_user_updated")
        case .userDeleted: return PasserelleL10n.string(forKey: "settings_user_deleted")
        case .userPasswordReset: return PasserelleL10n.string(forKey: "settings_user_password_reset")
        case .userTwoFactorReset: return PasserelleL10n.string(forKey: "settings_user_2fa_reset_snackbar")
        case .inviteRevoked: return PasserelleL10n.string(forKey: "settings_invite_revoked")
        case .inviteCopied: return PasserelleL10n.string(forKey: "settings_invite_copied")
        case .webhookCreated: return PasserelleL10n.string(forKey: "settings_webhooks_snackbar_created")
        case .webhookUpdated: return PasserelleL10n.string(forKey: "settings_webhooks_snackbar_updated")
        case .webhookDeleted: return PasserelleL10n.string(forKey: "settings_webhooks_snackbar_deleted")
        case .apiTokenCreated: return PasserelleL10n.string(forKey: "settings_api_tokens_snackbar_created")
        case .apiTokenRevoked: return PasserelleL10n.string(forKey: "settings_api_tokens_snackbar_revoked")
        case .apiTokenSecretCopied: return PasserelleL10n.string(forKey: "settings_api_tokens_snackbar_copied")
        case .webhookTestSucceeded(let code):
            if let code {
                return PasserelleL10n.string(forKey: "settings_webhooks_snackbar_test_ok", arguments: [Int64(code)])
            }
            return PasserelleL10n.string(forKey: "settings_webhooks_snackbar_test_ok_no_code")
        case .webhookTestFailed(let code, let errorMessage):
            let msg = (errorMessage?.isEmpty == false ? errorMessage : nil) ?? PasserelleL10n.string(forKey: "error_generic")
            if let code {
                return PasserelleL10n.string(
                    forKey: "settings_webhooks_snackbar_test_failed",
                    arguments: [Int64(code), msg]
                )
            }
            return PasserelleL10n.string(forKey: "settings_webhooks_snackbar_test_failed_no_code", arguments: [msg])
        case .storageCleaned(let freedBytes, let removedItems):
            return PasserelleL10n.string(
                forKey: "settings_storage_cleanup_snackbar",
                arguments: [removedItems, PasserelleFormat.fileSize(freedBytes)]
            )
        case .error(let err):
            return err.resolveMessage()
        }
    }
}

/// Master list of visible `SettingsSection` rows with localized titles and live summaries.
private struct SettingsSectionListView: View {
    let sections: [SettingsSection]
    let state: SettingsUiState
    let showSelectionHighlight: Bool
    let showChevron: Bool
    let onSelect: (SettingsSection) -> Void

    @Environment(\.passerelleColors) private var colors

    var body: some View {
        VStack(spacing: PasserelleSpacing.sm) {
            ForEach(sections, id: \.self) { section in
                let isSelected = showSelectionHighlight && state.selectedSection == section
                PasserelleSurfaceCard(selected: isSelected) {
                    onSelect(section)
                } content: {
                    HStack(spacing: PasserelleSpacing.md) {
                        PasserelleIconBadge(
                            systemName: icon(for: section),
                            containerColor: isSelected ? colors.primary : colors.primaryContainer,
                            contentColor: isSelected ? colors.onPrimary : colors.onPrimaryContainer
                        )

                        VStack(alignment: .leading, spacing: 2) {
                            Text(title(for: section))
                                .passerelleTypography(PasserelleTypography.titleSmall)
                                .foregroundStyle(colors.onSurface)
                                .lineLimit(1)
                            Text(summary(for: section))
                                .passerelleTypography(PasserelleTypography.bodySmall)
                                .foregroundStyle(colors.onSurfaceVariant)
                                .lineLimit(2)
                        }

                        Spacer(minLength: 0)

                        if showChevron {
                            Image(systemName: "chevron.right")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(colors.onSurfaceVariant)
                        }
                    }
                    .padding(PasserelleSpacing.md)
                }
            }
        }
    }

    private func title(for section: SettingsSection) -> String {
        switch section {
        case .connection: return PasserelleL10n.string(forKey: "settings_section_connection_title")
        case .appearance: return PasserelleL10n.string(forKey: "settings_section_appearance_title")
        case .apiTokens: return PasserelleL10n.string(forKey: "settings_section_api_tokens_title")
        case .folders: return PasserelleL10n.string(forKey: "settings_section_folders_title")
        case .users: return PasserelleL10n.string(forKey: "settings_section_users_title")
        case .audit: return PasserelleL10n.string(forKey: "settings_section_audit_title")
        case .webhooks: return PasserelleL10n.string(forKey: "settings_section_webhooks_title")
        case .storage: return PasserelleL10n.string(forKey: "settings_section_storage_title")
        }
    }

    private func icon(for section: SettingsSection) -> String {
        switch section {
        case .connection: return "lock.fill"
        case .appearance: return "paintbrush.fill"
        case .apiTokens: return "key.fill"
        case .folders: return "folder.fill"
        case .users: return "person.2.fill"
        case .audit: return "list.bullet.rectangle"
        case .webhooks: return "bell.badge.fill"
        case .storage: return "externaldrive.fill"
        }
    }

    private func summary(for section: SettingsSection) -> String {
        switch section {
        case .connection:
            return state.currentUser?.username ?? PasserelleL10n.string(forKey: "settings_section_connection_subtitle")
        case .appearance:
            switch state.themeMode {
            case .system: return PasserelleL10n.string(forKey: "settings_theme_system")
            case .light: return PasserelleL10n.string(forKey: "settings_theme_light")
            case .dark: return PasserelleL10n.string(forKey: "settings_theme_dark")
            }
        case .apiTokens:
            let count = state.apiTokens.count
            if count == 0 { return PasserelleL10n.string(forKey: "settings_summary_api_tokens_none") }
            if count == 1 { return PasserelleL10n.string(forKey: "settings_summary_api_tokens_one") }
            return PasserelleL10n.string(forKey: "settings_summary_api_tokens_many", arguments: [Int64(count)])
        case .folders:
            let count = state.rootFolders.count
            if count == 0 { return PasserelleL10n.string(forKey: "settings_summary_folder_none") }
            if count == 1 { return PasserelleL10n.string(forKey: "settings_summary_folder_one") }
            return PasserelleL10n.string(forKey: "settings_summary_folder_many", arguments: [Int64(count)])
        case .users:
            let count = state.users.count
            return count == 1
                ? PasserelleL10n.string(forKey: "settings_summary_user_one")
                : PasserelleL10n.string(forKey: "settings_summary_user_many", arguments: [Int64(count)])
        case .audit:
            let count = state.auditEvents.count
            if count == 0 { return PasserelleL10n.string(forKey: "settings_summary_audit_none") }
            if count == 1 { return PasserelleL10n.string(forKey: "settings_summary_audit_one") }
            return PasserelleL10n.string(forKey: "settings_summary_audit_many", arguments: [Int64(count)])
        case .webhooks:
            let count = state.webhooks.count
            if count == 0 { return PasserelleL10n.string(forKey: "settings_summary_webhook_none") }
            if count == 1 { return PasserelleL10n.string(forKey: "settings_summary_webhook_one") }
            return PasserelleL10n.string(forKey: "settings_summary_webhook_many", arguments: [Int64(count)])
        case .storage:
            if let stats = state.storageStats {
                return PasserelleL10n.string(
                    forKey: "settings_storage_summary_db",
                    arguments: [PasserelleFormat.fileSize(stats.dbBytes)]
                )
            }
            return PasserelleL10n.string(forKey: "settings_section_storage_subtitle")
        }
    }
}
