import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Adaptive Apple Settings-inspired container supporting single-column `.insetGrouped` navigation
/// on iPhone Compact and hinge-safe two-pane master-detail on iPhone Duo Unfolded and iPad Expanded.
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
                    .padding(.vertical, PasserelleSpacing.xs)
            }

            if layout.usesTwoPaneSettings {
                twoPaneBody(state: state, sections: sections)
            } else {
                compactBody(state: state, sections: sections)
            }
        }
        .background(colors.systemGroupedBackground.ignoresSafeArea())
        .navigationTitle(activeNavigationTitle(state: state, sections: sections))
        #if os(iOS)
        .navigationBarTitleDisplayMode(
            (!layout.usesTwoPaneSettings && state.isCompactDetailOpen && sections.count > 1) ||
                layout.deviceClass != .iPhoneCompact
                ? .inline
                : .large
        )
        #endif
        .toolbar {
            if !layout.usesTwoPaneSettings && state.isCompactDetailOpen && sections.count > 1 {
                #if os(iOS)
                ToolbarItem(placement: .topBarLeading) {
                    compactBackButton
                }
                #else
                ToolbarItem(placement: .navigation) {
                    compactBackButton
                }
                #endif
            }
        }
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

    private var compactBackButton: some View {
        Button {
            viewModel.closeCompactDetail()
        } label: {
            HStack(spacing: 4) {
                Image(systemName: "chevron.left")
                    .font(.system(size: 15, weight: .semibold))
                Text(PasserelleL10n.string(forKey: "settings_title"))
            }
        }
    }

    private func activeNavigationTitle(state: SettingsUiState, sections: [SettingsSection]) -> String {
        if !layout.usesTwoPaneSettings && state.isCompactDetailOpen && sections.count > 1 {
            return sectionTitle(for: state.selectedSection)
        }
        return PasserelleL10n.string(forKey: "settings_title")
    }

    @ViewBuilder
    private func twoPaneBody(state: SettingsUiState, sections: [SettingsSection]) -> some View {
        HStack(spacing: 0) {
            SettingsSectionListView(
                sections: sections,
                state: state,
                showSelectionHighlight: true,
                showChevron: false,
                onSelect: { viewModel.selectSection($0) }
            )
            .frame(width: 320)
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }

            Spacer()
                .frame(width: max(1.0, CGFloat(layout.duoHingeGutter)))

            SettingsSectionDetailRouter(
                section: state.selectedSection,
                viewModel: viewModel
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }
        }
    }

    @ViewBuilder
    private func compactBody(state: SettingsUiState, sections: [SettingsSection]) -> some View {
        if state.isCompactDetailOpen && sections.count > 1 {
            SettingsSectionDetailRouter(
                section: state.selectedSection,
                viewModel: viewModel
            )
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }
        } else {
            SettingsSectionListView(
                sections: sections,
                state: state,
                showSelectionHighlight: false,
                showChevron: true,
                onSelect: { viewModel.selectSection($0) }
            )
            .refreshable {
                viewModel.refreshAll(fromPullToRefresh: true)
            }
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

/// Native Apple Settings `.insetGrouped` master list divided into primary and administration sections.
private struct SettingsSectionListView: View {
    let sections: [SettingsSection]
    let state: SettingsUiState
    let showSelectionHighlight: Bool
    let showChevron: Bool
    let onSelect: (SettingsSection) -> Void

    @Environment(\.passerelleColors) private var colors

    private var primarySections: [SettingsSection] {
        sections.filter { $0 == .connection || $0 == .appearance || $0 == .apiTokens }
    }

    private var adminSections: [SettingsSection] {
        sections.filter { $0 == .folders || $0 == .users || $0 == .audit || $0 == .webhooks || $0 == .storage }
    }

    var body: some View {
        List {
            if !primarySections.isEmpty {
                Section {
                    ForEach(primarySections, id: \.self) { section in
                        sectionRow(for: section)
                    }
                } header: {
                    Text(
                        PasserelleL10n.string(
                            forKey: state.isAdmin ? "settings_subtitle" : "settings_subtitle_user"
                        )
                    )
                    .textCase(nil)
                    .passerelleTypography(PasserelleTypography.bodySmall)
                    .foregroundStyle(colors.onSurfaceVariant)
                }
            }

            if !adminSections.isEmpty {
                Section {
                    ForEach(adminSections, id: \.self) { section in
                        sectionRow(for: section)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(colors.systemGroupedBackground)
    }

    private func sectionRow(for section: SettingsSection) -> some View {
        let isSelected = showSelectionHighlight && state.selectedSection == section

        return Button {
            onSelect(section)
        } label: {
            HStack(spacing: PasserelleSpacing.md) {
                PasserelleSettingsIconBadge(
                    systemName: icon(for: section),
                    tint: badgeTint(for: section)
                )

                Text(title(for: section))
                    .passerelleTypography(PasserelleTypography.bodyLarge)
                    .foregroundStyle(colors.onSurface)
                    .lineLimit(1)

                Spacer(minLength: PasserelleSpacing.xs)

                Text(summary(for: section))
                    .passerelleTypography(PasserelleTypography.bodyMedium)
                    .foregroundStyle(colors.onSurfaceVariant)
                    .lineLimit(1)

                if showChevron {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(colors.outline)
                }
            }
            .contentShape(Rectangle())
            .padding(.vertical, 2)
        }
        .buttonStyle(.plain)
        .listRowBackground(
            isSelected
                ? colors.primaryContainer.opacity(0.38)
                : colors.secondarySystemGroupedBackground
        )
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

    private func badgeTint(for section: SettingsSection) -> Color {
        switch section {
        case .connection: return .blue
        case .appearance: return .indigo
        case .apiTokens: return .orange
        case .folders: return .cyan
        case .users: return .purple
        case .audit: return .teal
        case .webhooks: return .pink
        case .storage: return .gray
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
