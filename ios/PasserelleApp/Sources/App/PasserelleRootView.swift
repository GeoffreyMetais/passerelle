import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Top-level adaptive navigation shell switching cleanly across iPhone Compact,
/// iPhone Duo Unfolded (floating top Liquid Glass segmented bar + hinge-safe dual-pane),
/// and iPad Expanded (`NavigationSplitView` + Inspector).
struct PasserelleRootView: View {
    @Bindable var container: AppContainer
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.passerelleColors) private var colors

    @State private var selectedDestination: RootTabDestination = .files
    @State private var columnVisibility: NavigationSplitViewVisibility = .all
    @State private var searchFocusTrigger: Int = 0

    init(container: AppContainer, initialDestination: RootTabDestination = .files) {
        self.container = container
        _selectedDestination = State(initialValue: initialDestination)
    }

    var body: some View {
        GeometryReader { proxy in
            let isCompactClass = horizontalSizeClass == .compact
            let isFoldedCover = Self.isFoldedDuoCover(width: Double(proxy.size.width), isCompact: isCompactClass)
            let isUnfoldedDuo = Self.isUnfoldedDuo(width: Double(proxy.size.width), isCompact: isCompactClass)
            let layout = PasserelleAdaptiveLayout.resolve(
                width: Double(proxy.size.width),
                height: Double(proxy.size.height),
                isCompactHorizontalSizeClass: isCompactClass,
                isFoldedDuoCover: isFoldedCover,
                isUnfoldedDuo: isUnfoldedDuo,
                hasHardwareFold: isUnfoldedDuo || isFoldedCover,
                hasHardwareKeyboard: false
            )

            Group {
                if !container.isAuthenticated {
                    AuthView(
                        viewModel: container.authViewModel,
                        isDemoMode: container.isDemoMode,
                        onEnterDemoMode: { container.enterDemoMode() }
                    )
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    authenticatedShell(layout: layout)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                if container.isDemoMode {
                    DemoModeBannerView(
                        isCompact: layout.deviceClass == .iPhoneCompact,
                        onResetDemo: { container.resetDemo() },
                        onExitDemo: { container.exitDemoMode() }
                    )
                }
            }
            .background(colors.systemGroupedBackground.ignoresSafeArea())
        }
    }

    @ViewBuilder
    private func authenticatedShell(layout: PasserelleAdaptiveLayout) -> some View {
        switch layout.deviceClass {
        case .iPhoneCompact:
            compactTabShell(layout: layout)
        case .iPhoneDuoUnfolded:
            duoUnfoldedShell(layout: layout)
        case .iPadExpanded:
            iPadExpandedShell(layout: layout)
        }
    }

    // MARK: - iPhone Compact (Floating Liquid Glass TabView)

    @ViewBuilder
    private func compactTabShell(layout: PasserelleAdaptiveLayout) -> some View {
        let tabSelection = Binding<RootTabDestination>(
            get: { selectedDestination },
            set: { next in handleTabSelection(next) }
        )

        TabView(selection: tabSelection) {
            Tab(
                PasserelleL10n.string(forKey: "nav_files"),
                systemImage: "folder.fill",
                value: RootTabDestination.files
            ) {
                NavigationStack {
                    FilesView(
                        viewModel: container.filesViewModel,
                        layout: layout,
                        searchFocusTrigger: searchFocusTrigger
                    )
                }
            }

            Tab(
                PasserelleL10n.string(forKey: "nav_shares"),
                systemImage: "link",
                value: RootTabDestination.shares
            ) {
                NavigationStack {
                    SharesView(
                        viewModel: container.sharesViewModel,
                        layout: layout
                    )
                }
            }

            Tab(
                PasserelleL10n.string(forKey: "nav_settings"),
                systemImage: "gearshape.fill",
                value: RootTabDestination.settings
            ) {
                NavigationStack {
                    SettingsView(
                        viewModel: container.settingsViewModel,
                        layout: layout
                    )
                }
            }
        }
        .modifier(LiquidGlassTabBarMinimizeModifier())
    }

    // MARK: - iPhone Duo Unfolded (Floating Top Segmented Glass Bar + Hinge-Safe Dual-Pane)

    @ViewBuilder
    private func duoUnfoldedShell(layout: PasserelleAdaptiveLayout) -> some View {
        let outerInset = layout.duoHingeGutter > 0 ? CGFloat(PasserelleSpacing.xs) : 0

        NavigationStack {
            activeDestinationContent(layout: layout)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .padding(.horizontal, outerInset)
        .safeAreaInset(edge: .top, spacing: 0) {
            duoFloatingTopBar(layout: layout)
        }
    }

    private func duoFloatingTopBar(layout: PasserelleAdaptiveLayout) -> some View {
        let horizontalPadding = max(CGFloat(PasserelleSpacing.md), CGFloat(layout.duoHingeGutter) * 0.5)

        return PasserelleGlassContainer(spacing: 10) {
            HStack(spacing: 10) {
                duoLeadingEmblem

                Spacer(minLength: 0)

                HStack(spacing: 4) {
                    ForEach(RootTabDestination.allCases, id: \.self) { destination in
                        duoSegmentedPill(for: destination)
                    }
                }
                .padding(4)
                .passerelleGlassCapsule(prominence: .regular)

                Spacer(minLength: 0)

                duoTrailingStatusPill
            }
            .padding(.horizontal, horizontalPadding)
            .padding(.vertical, PasserelleSpacing.xs)
        }
    }

    private var duoLeadingEmblem: some View {
        let iconShape = RoundedRectangle(cornerRadius: 8, style: .continuous)

        return HStack(spacing: PasserelleSpacing.xs) {
            Image("passerelle_logo")
                .resizable()
                .scaledToFill()
                .frame(width: 26, height: 26)
                .clipShape(iconShape)
                .accessibilityHidden(true)

            Text(PasserelleL10n.string(forKey: "app_name"))
                .passerelleTypography(PasserelleTypography.labelLarge)
                .foregroundStyle(colors.onSurface)
                .lineLimit(1)
        }
        .padding(.horizontal, PasserelleSpacing.sm + 2)
        .padding(.vertical, 6)
        .passerelleGlassCapsule(prominence: .regular)
    }

    private func duoSegmentedPill(for destination: RootTabDestination) -> some View {
        let isSelected = selectedDestination == destination

        return Button {
            handleTabSelection(destination)
        } label: {
            HStack(spacing: 6) {
                Image(systemName: destination.systemImage)
                    .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                Text(destination.title)
                    .passerelleTypography(PasserelleTypography.labelMedium)
                    .lineLimit(1)
            }
            .foregroundStyle(isSelected ? colors.onPrimaryContainer : colors.onSurfaceVariant)
            .padding(.horizontal, PasserelleSpacing.sm + 4)
            .padding(.vertical, 6)
            .passerelleGlassCapsule(
                prominence: isSelected ? .tintedPrimary : .clear,
                interactive: true
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(destination.title)
    }

    @ViewBuilder
    private var duoTrailingStatusPill: some View {
        if isAllRootsReadOnly(container.rootFolders) {
            PasserelleReadOnlyPill(
                label: PasserelleL10n.string(forKey: "app_badge_readonly")
            )
        } else if !container.rootFolders.isEmpty {
            Menu {
                ForEach(container.rootFolders, id: \.name) { root in
                    Button {
                        selectedDestination = .files
                        container.openRootFolder(root)
                    } label: {
                        Label(
                            root.name,
                            systemImage: root.isReadOnly ? "lock.doc" : "folder.fill"
                        )
                    }
                }
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: "folder.fill")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(colors.primary)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(colors.onSurfaceVariant)
                }
                .padding(.horizontal, PasserelleSpacing.sm + 2)
                .padding(.vertical, 7)
                .passerelleGlassCapsule(prominence: .regular, interactive: true)
            }
            .accessibilityLabel(PasserelleL10n.string(forKey: "settings_section_folders_title"))
        } else if container.isDemoMode {
            PasserelleStatusPill(
                label: PasserelleL10n.string(forKey: "demo_mode_badge"),
                tone: .primary,
                leadingDot: true
            )
        }
    }

    // MARK: - iPad Expanded (NavigationSplitView + Inspector + Shortcuts)

    @ViewBuilder
    private func iPadExpandedShell(layout: PasserelleAdaptiveLayout) -> some View {
        let filesVm = container.filesViewModel
        let inspectorBinding = Binding<Bool>(
            get: { selectedDestination == .files && filesVm.state.selectedItem != nil },
            set: { isPresented in
                if !isPresented {
                    filesVm.onDismissSelection()
                }
            }
        )

        NavigationSplitView(columnVisibility: $columnVisibility) {
            iPadSidebar
                .navigationSplitViewColumnWidth(min: 220, ideal: 240, max: 260)
        } detail: {
            NavigationStack {
                activeDestinationContent(layout: layout)
                    .frame(maxWidth: CGFloat(layout.maxContentWidth), maxHeight: .infinity)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .navigationSplitViewStyle(.balanced)
        .inspector(isPresented: inspectorBinding) {
            if let item = filesVm.state.selectedItem {
                FileInspectorPanel(
                    item: item,
                    state: filesVm.state,
                    onClose: { filesVm.onDismissSelection() },
                    onQuickShare: { filesVm.createQuickShareAndTriggerNativeShare(for: item) },
                    onCopyLink: { filesVm.copyLink($0) },
                    onShareLink: { filesVm.shareLink($0) },
                    onOpenQr: { filesVm.openQrModal(for: $0) },
                    onExpiryChanged: { filesVm.onExpiryPresetChanged($0) },
                    onQuotaChanged: { filesVm.onQuotaPresetChanged($0) },
                    onCustomQuotaChanged: { filesVm.onCustomQuotaChanged($0) },
                    onPasswordChanged: { filesVm.onSharePasswordChanged($0) },
                    onCustomSlugChanged: { filesVm.onCustomSlugChanged($0) },
                    onAllowFolderBrowseChanged: { filesVm.onAllowFolderBrowseChanged($0) },
                    onCreateShare: { filesVm.createShare() },
                    onDownload: { filesVm.downloadDirect(item) },
                    onPreview: { filesVm.openFilePreview(for: item) },
                    onOpenEditor: { filesVm.openTextEditor(for: item) },
                    onRename: { filesVm.openRenameDialog(for: item) },
                    onDelete: { filesVm.openDeleteDialog(for: [item]) },
                    onOpenParentFolder: { filesVm.openParentFolder(for: item) },
                    onCreateFileRequest: { filesVm.openFileRequestDialog(for: item) }
                )
                .inspectorColumnWidth(min: 300, ideal: 340, max: 380)
            }
        }
        .background {
            keyboardShortcutOverlay
        }
    }

    private var iPadSidebar: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: PasserelleSpacing.sm) {
                    brandHeaderView

                    if isAllRootsReadOnly(container.rootFolders) {
                        PasserelleReadOnlyPill(
                            label: PasserelleL10n.string(forKey: "app_readonly_pill")
                        )
                    }
                }
                .padding(.vertical, PasserelleSpacing.xs)
                .listRowBackground(Color.clear)
            }

            Section {
                ForEach(RootTabDestination.allCases, id: \.self) { destination in
                    let isSelected = selectedDestination == destination
                    Button {
                        handleTabSelection(destination)
                    } label: {
                        Label {
                            Text(destination.title)
                                .passerelleTypography(PasserelleTypography.bodyLarge)
                                .fontWeight(isSelected ? .semibold : .regular)
                                .foregroundStyle(isSelected ? colors.primary : colors.onSurface)
                        } icon: {
                            Image(systemName: destination.systemImage)
                                .foregroundStyle(isSelected ? colors.primary : colors.onSurfaceVariant)
                        }
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(
                        isSelected
                            ? RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.medium), style: .continuous)
                                .fill(colors.primaryContainer.opacity(0.48))
                            : nil
                    )
                }
            }

            if !container.rootFolders.isEmpty {
                Section(PasserelleL10n.string(forKey: "settings_section_folders_title")) {
                    ForEach(container.rootFolders, id: \.name) { root in
                        Button {
                            selectedDestination = .files
                            container.openRootFolder(root)
                        } label: {
                            HStack(spacing: PasserelleSpacing.sm) {
                                Image(systemName: root.isReadOnly ? "lock.doc" : "folder.fill")
                                    .foregroundStyle(colors.primary)
                                Text(root.name)
                                    .passerelleTypography(PasserelleTypography.bodyMedium)
                                    .foregroundStyle(colors.onSurface)
                                    .lineLimit(1)
                                Spacer(minLength: 0)
                                if root.isReadOnly {
                                    PasserelleStatusPill(
                                        label: PasserelleL10n.string(forKey: "app_badge_readonly"),
                                        tone: .neutral
                                    )
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .listStyle(.sidebar)
    }

    @ViewBuilder
    private func activeDestinationContent(layout: PasserelleAdaptiveLayout) -> some View {
        switch selectedDestination {
        case .files:
            FilesView(
                viewModel: container.filesViewModel,
                layout: layout,
                searchFocusTrigger: searchFocusTrigger
            )
        case .shares:
            SharesView(
                viewModel: container.sharesViewModel,
                layout: layout
            )
        case .settings:
            SettingsView(
                viewModel: container.settingsViewModel,
                layout: layout
            )
        }
    }

    private var brandHeaderView: some View {
        PasserelleBrandMark(
            title: PasserelleL10n.string(forKey: "app_name"),
            badgeText: isAllRootsReadOnly(container.rootFolders)
                ? PasserelleL10n.string(forKey: "app_badge_readonly")
                : nil,
            iconSize: 30,
            useGlassBadge: true
        )
    }

    private var keyboardShortcutOverlay: some View {
        Group {
            Button("") {
                handleTabSelection(.files)
            }
            .keyboardShortcut("1", modifiers: .command)

            Button("") {
                handleTabSelection(.shares)
            }
            .keyboardShortcut("2", modifiers: .command)

            Button("") {
                handleTabSelection(.settings)
            }
            .keyboardShortcut("3", modifiers: .command)

            Button("") {
                selectedDestination = .files
                searchFocusTrigger += 1
            }
            .keyboardShortcut("k", modifiers: .command)
        }
        .frame(width: 0, height: 0)
        .opacity(0)
        .accessibilityHidden(true)
    }

    private func handleTabSelection(_ target: RootTabDestination) {
        let currentAppDest: AppDestination = switch selectedDestination {
        case .files: .files(path: container.filesViewModel.state.currentPath)
        case .shares: .shares
        case .settings: .settings
        }
        let targetAppDest: AppDestination = switch target {
        case .files: .files(path: "")
        case .shares: .shares
        case .settings: .settings
        }

        switch resolveTopLevelTabAction(current: currentAppDest, target: targetAppDest) {
        case .popFilesToRoot:
            container.filesViewModel.loadDirectory(path: "")
        case .switchTab:
            selectedDestination = target
        case .noOp:
            break
        }
    }

    private static func isFoldedDuoCover(width: Double, isCompact: Bool) -> Bool {
        isCompact && width < PasserelleLayout.compactMaxWidth && ProcessInfo.processInfo.environment["PASSERELLE_DUO_FOLDED"] == "1"
    }

    private static func isUnfoldedDuo(width: Double, isCompact: Bool) -> Bool {
        if ProcessInfo.processInfo.environment["PASSERELLE_DUO_UNFOLDED"] == "1" {
            return true
        }
        return !isCompact && width >= PasserelleLayout.compactMaxWidth && width < PasserelleLayout.duoMaxWidth
    }
}

enum RootTabDestination: Hashable, CaseIterable {
    case files
    case shares
    case settings

    var title: String {
        switch self {
        case .files: return PasserelleL10n.string(forKey: "nav_files")
        case .shares: return PasserelleL10n.string(forKey: "nav_shares")
        case .settings: return PasserelleL10n.string(forKey: "nav_settings")
        }
    }

    var systemImage: String {
        switch self {
        case .files: return "folder.fill"
        case .shares: return "link"
        case .settings: return "gearshape.fill"
        }
    }
}

/// Applies iOS 26 `.tabBarMinimizeBehavior(.onScrollDown)` cleanly behind compiler & OS availability checks.
private struct LiquidGlassTabBarMinimizeModifier: ViewModifier {
    func body(content: Content) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            content.tabBarMinimizeBehavior(.onScrollDown)
        } else {
            content
        }
        #else
        content
        #endif
    }
}

/// Sleek, unobtrusive Liquid Glass floating pill bar displayed when Demo Mode is active.
struct DemoModeBannerView: View {
    @Environment(\.passerelleColors) private var colors

    let isCompact: Bool
    let onResetDemo: () -> Void
    let onExitDemo: () -> Void

    var body: some View {
        PasserelleGlassContainer(spacing: 8) {
            HStack(spacing: PasserelleSpacing.sm) {
                PasserelleStatusPill(
                    label: PasserelleL10n.string(forKey: "demo_mode_badge"),
                    tone: .primary,
                    leadingDot: true
                )

                if !isCompact {
                    Text(PasserelleL10n.string(forKey: "demo_mode_banner_message_compact"))
                        .passerelleTypography(PasserelleTypography.labelSmall)
                        .foregroundStyle(colors.onSurfaceVariant)
                        .lineLimit(1)
                }

                Button(action: onResetDemo) {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(colors.primary)
                        .frame(width: 26, height: 26)
                        .background(colors.primary.opacity(0.12), in: Circle())
                }
                .buttonStyle(.plain)
                .help(PasserelleL10n.string(forKey: "demo_mode_reset_action"))
                .accessibilityLabel(PasserelleL10n.string(forKey: "demo_mode_reset_action"))

                Button(action: onExitDemo) {
                    Image(systemName: "xmark")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(colors.onSurfaceVariant)
                        .frame(width: 26, height: 26)
                        .background(colors.onSurface.opacity(0.08), in: Circle())
                }
                .buttonStyle(.plain)
                .help(PasserelleL10n.string(forKey: "action_close"))
                .accessibilityLabel(PasserelleL10n.string(forKey: "action_close"))
            }
            .padding(.horizontal, PasserelleSpacing.sm + 2)
            .padding(.vertical, 5)
            .passerelleGlassCapsule(prominence: .tintedPrimary)
        }
        .frame(maxWidth: .infinity, alignment: .center)
        .padding(.horizontal, PasserelleSpacing.md)
        .padding(.vertical, PasserelleSpacing.xs)
    }
}
