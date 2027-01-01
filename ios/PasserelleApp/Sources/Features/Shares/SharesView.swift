import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Adaptive Shares & File Requests management screen with segmented tab switcher,
/// Liquid Glass filter pills, search bar, and floating create actions.
struct SharesView: View {
    @Bindable var viewModel: SharesViewModel
    let layout: PasserelleAdaptiveLayout

    @Environment(\.passerelleColors) private var colors
    @State private var eventBannerMessage: String?

    var body: some View {
        let state = viewModel.state
        let totalCount = state.allShares.count
        let activeCount = state.allShares.filter(\.isActive).count
        let inactiveCount = totalCount - activeCount

        ZStack(alignment: .bottomTrailing) {
            VStack(spacing: PasserelleSpacing.sm) {
                headerSection(activeCount: activeCount)

                Picker(
                    PasserelleL10n.string(forKey: "shares_title"),
                    selection: Binding(
                        get: { state.activeTab },
                        set: { viewModel.onTabSelected($0) }
                    )
                ) {
                    Text(PasserelleL10n.string(forKey: "shares_tab_shares")).tag(SharesTab.shares)
                    Text(PasserelleL10n.string(forKey: "shares_tab_requests")).tag(SharesTab.requests)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, PasserelleSpacing.md)

                PasserelleSearchBar(
                    query: Binding(
                        get: { state.searchQuery },
                        set: { viewModel.onSearchQueryChanged($0) }
                    ),
                    placeholder: PasserelleL10n.string(forKey: "shares_search_placeholder"),
                    clearAccessibilityLabel: PasserelleL10n.string(forKey: "files_clear_search")
                )
                .padding(.horizontal, PasserelleSpacing.md)

                if state.activeTab == .shares {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: PasserelleSpacing.sm) {
                            PasserelleFilterPill(
                                label: PasserelleL10n.string(forKey: "shares_filter_all"),
                                selected: state.filter == .all,
                                count: totalCount,
                                showCheckOnSelected: true
                            ) {
                                viewModel.onFilterChanged(.all)
                            }
                            PasserelleFilterPill(
                                label: PasserelleL10n.string(forKey: "shares_filter_active"),
                                selected: state.filter == .active,
                                count: activeCount,
                                showCheckOnSelected: true
                            ) {
                                viewModel.onFilterChanged(.active)
                            }
                            PasserelleFilterPill(
                                label: PasserelleL10n.string(forKey: "shares_filter_inactive"),
                                selected: state.filter == .inactive,
                                count: inactiveCount,
                                showCheckOnSelected: true
                            ) {
                                viewModel.onFilterChanged(.inactive)
                            }
                        }
                        .padding(.horizontal, PasserelleSpacing.md)
                    }
                }

                if let eventBannerMessage {
                    PasserelleStatusPill(label: eventBannerMessage, tone: .active, leadingDot: true)
                        .padding(.horizontal, PasserelleSpacing.md)
                }

                if (state.isLoading || state.isLoadingRequests) && !state.isPullToRefreshVisible {
                    ProgressView()
                }

                contentArea(state: state)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            floatingCreateMenu
                .padding(.trailing, PasserelleSpacing.md)
                .padding(.bottom, PasserelleSpacing.md)
        }
        .background(colors.background.ignoresSafeArea())
        .modifier(ShareDialogsModifier(viewModel: viewModel))
        .task(id: ObjectIdentifier(viewModel)) {
            for await event in viewModel.events {
                if case .showMessage(let message) = event {
                    eventBannerMessage = resolveMessage(for: message)
                    try? await Task.sleep(nanoseconds: 2_600_000_000)
                    if !Task.isCancelled {
                        eventBannerMessage = nil
                    }
                }
            }
        }
    }

    private func headerSection(activeCount: Int) -> some View {
        VStack(alignment: .leading, spacing: PasserelleSpacing.xs) {
            HStack(spacing: PasserelleSpacing.sm) {
                Text(PasserelleL10n.string(forKey: "shares_title"))
                    .passerelleTypography(PasserelleTypography.headlineMedium)
                    .foregroundStyle(colors.onSurface)

                PasserelleStatusPill(
                    label: activeCount == 1
                        ? PasserelleL10n.string(forKey: "shares_active_count_single")
                        : PasserelleL10n.string(forKey: "shares_active_count", arguments: [Int64(activeCount)]),
                    tone: .primary
                )

                Spacer()
            }

            Text(PasserelleL10n.string(forKey: "shares_subtitle"))
                .passerelleTypography(PasserelleTypography.bodyMedium)
                .foregroundStyle(colors.onSurfaceVariant)
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .padding(.top, PasserelleSpacing.sm)
    }

    @ViewBuilder
    private func contentArea(state: SharesUiState) -> some View {
        let columnCount = layout.deviceClass == .iPhoneCompact ? 1 : 2
        let horizontalSpacing = max(CGFloat(PasserelleSpacing.md), CGFloat(layout.duoHingeGutter))
        let columns = Array(
            repeating: GridItem(.flexible(), spacing: horizontalSpacing),
            count: columnCount
        )

        if state.activeTab == .requests {
            let trimmedQuery = state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
            let filteredRequests = trimmedQuery.isEmpty
                ? state.fileRequests
                : state.fileRequests.filter {
                    $0.title.localizedCaseInsensitiveContains(trimmedQuery) ||
                        $0.slug.localizedCaseInsensitiveContains(trimmedQuery) ||
                        $0.destinationPath.localizedCaseInsensitiveContains(trimmedQuery)
                }

            if !state.isLoadingRequests && filteredRequests.isEmpty {
                PasserelleEmptyStateView(
                    systemName: "tray.and.arrow.down",
                    title: PasserelleL10n.string(forKey: "requests_empty")
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    LazyVGrid(columns: columns, spacing: PasserelleSpacing.md) {
                        ForEach(filteredRequests) { request in
                            FileRequestCardView(
                                request: request,
                                onCopyLink: { viewModel.copyRequestLink(request) },
                                onShareLink: { viewModel.shareRequestLink(request) },
                                onOpenQr: { viewModel.openRequestQrModal(for: request) },
                                onEdit: { viewModel.openEditRequestDialog(for: request) },
                                onDelete: { viewModel.requestDeleteFileRequest(request) }
                            )
                        }
                    }
                    .padding(.horizontal, PasserelleSpacing.md)
                    .padding(.bottom, 84)
                }
                .refreshable {
                    viewModel.refresh(fromPullToRefresh: true)
                }
            }
        } else if let error = state.error, state.filteredShares.isEmpty {
            VStack(spacing: PasserelleSpacing.md) {
                PasserelleErrorBanner(message: error.resolveMessage())
                Button(PasserelleL10n.string(forKey: "action_retry")) {
                    viewModel.refresh()
                }
                .buttonStyle(PasserelleGlassButtonStyle(prominence: .tintedPrimary))
            }
            .padding(PasserelleSpacing.lg)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if !state.isLoading && state.filteredShares.isEmpty {
            PasserelleEmptyStateView(
                systemName: "link",
                title: PasserelleL10n.string(forKey: "shares_empty")
            )
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVGrid(columns: columns, spacing: PasserelleSpacing.md) {
                    ForEach(state.filteredShares) { share in
                        ShareCardView(
                            share: share,
                            onCopyLink: { viewModel.copyLink(share) },
                            onShareLink: { viewModel.shareLink(share) },
                            onOpenQr: { viewModel.openQrModal(for: share) },
                            onEdit: { viewModel.openEditDialog(for: share) },
                            onDelete: { viewModel.requestDelete(share) }
                        )
                    }
                }
                .padding(.horizontal, PasserelleSpacing.md)
                .padding(.bottom, 84)
            }
            .refreshable {
                viewModel.refresh(fromPullToRefresh: true)
            }
        }
    }

    private var floatingCreateMenu: some View {
        PasserelleGlassContainer(spacing: PasserelleSpacing.sm) {
            Menu {
                Button {
                    viewModel.openCreateTextDialog()
                } label: {
                    Label(
                        "\(PasserelleL10n.string(forKey: "action_share")) · UTF-8 / Markdown",
                        systemImage: "doc.text"
                    )
                }

                Button {
                    viewModel.openUploadFileDialog()
                } label: {
                    Label(
                        PasserelleL10n.string(forKey: "action_upload_files"),
                        systemImage: "icloud.and.arrow.up"
                    )
                }
            } label: {
                Image(systemName: "plus")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(colors.onPrimaryContainer)
                    .frame(width: 56, height: 56)
                    .passerelleGlassCapsule(prominence: .tintedPrimary, interactive: true)
            }
            .accessibilityLabel(PasserelleL10n.string(forKey: "action_share"))
        }
    }

    private func resolveMessage(for type: SharesEvent.MessageType) -> String {
        switch type {
        case .linkCopied:
            return PasserelleL10n.string(forKey: "snackbar_link_copied")
        case .shareCreated:
            return PasserelleL10n.string(forKey: "snackbar_share_created")
        case .shareUpdated:
            return PasserelleL10n.string(forKey: "snackbar_share_updated")
        case .shareDeleted:
            return PasserelleL10n.string(forKey: "snackbar_share_deleted")
        case .requestUpdated:
            return PasserelleL10n.string(forKey: "snackbar_request_updated")
        case .requestDeleted:
            return PasserelleL10n.string(forKey: "snackbar_request_deleted")
        }
    }
}
