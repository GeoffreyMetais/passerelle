import Foundation
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI

/// Top-level adaptive navigation shell switching cleanly across iPhone Compact,
/// iPhone Duo Unfolded (hinge-safe dual-pane), and iPad Expanded (`NavigationSplitView` + Inspector).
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

            VStack(spacing: 0) {
                if container.isDemoMode {
                    DemoModeBannerView(
                        isCompact: layout.deviceClass == .iPhoneCompact,
                        onResetDemo: { container.resetDemo() },
                        onExitDemo: { container.exitDemoMode() }
                    )
                }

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
            .background(colors.background.ignoresSafeArea())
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

        let tabView = TabView(selection: tabSelection) {
            NavigationStack {
                FilesView(
                    viewModel: container.filesViewModel,
                    layout: layout,
                    searchFocusTrigger: searchFocusTrigger
                )
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        brandHeaderView
                    }
                }
            }
            .tabItem {
                Label(PasserelleL10n.string(forKey: "nav_files"), systemImage: "folder.fill")
            }
            .tag(RootTabDestination.files)

            NavigationStack {
                SharesView(
                    viewModel: container.sharesViewModel,
                    layout: layout
                )
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        brandHeaderView
                    }
                }
            }
            .tabItem {
                Label(PasserelleL10n.string(forKey: "nav_shares"), systemImage: "link")
            }
            .tag(RootTabDestination.shares)

            NavigationStack {
                SettingsView(
                    viewModel: container.settingsViewModel,
                    layout: layout
                )
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        brandHeaderView
                    }
                }
            }
            .tabItem {
                Label(PasserelleL10n.string(forKey: "nav_settings"), systemImage: "gearshape.fill")
            }
            .tag(RootTabDestination.settings)
        }

        tabView.modifier(LiquidGlassTabBarMinimizeModifier())
    }

    // MARK: - iPhone Duo Unfolded (Floating Rail + Hinge-Safe Dual-Pane)

    @ViewBuilder
    private func duoUnfoldedShell(layout: PasserelleAdaptiveLayout) -> some View {
        let railLeadingPadding = layout.duoHingeGutter > 0 ? PasserelleSpacing.sm : PasserelleSpacing.xs
        HStack(spacing: 0) {
            floatingNavigationRail(layout: layout)
                .padding(.vertical, PasserelleSpacing.md)
                .padding(.leading, railLeadingPadding)

            activeDestinationContent(layout: layout)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func floatingNavigationRail(layout: PasserelleAdaptiveLayout) -> some View {
        PasserelleGlassContainer(spacing: PasserelleSpacing.sm) {
            VStack(spacing: PasserelleSpacing.md) {
                PasserelleBrandMark(
                    title: "",
                    badgeText: isAllRootsReadOnly(container.rootFolders)
                        ? PasserelleL10n.string(forKey: "app_badge_readonly")
                        : nil,
                    iconSize: 34,
                    useGlassBadge: true
                )

                Divider()
                    .frame(width: 44)

                ForEach(RootTabDestination.allCases, id: \.self) { destination in
                    railButton(for: destination)
                }

                if !container.rootFolders.isEmpty {
                    Divider()
                        .frame(width: 44)

                    ScrollView(.vertical, showsIndicators: false) {
                        VStack(spacing: PasserelleSpacing.xs) {
                            ForEach(container.rootFolders, id: \.name) { root in
                                Button {
                                    selectedDestination = .files
                                    container.openRootFolder(root)
                                } label: {
                                    Image(systemName: root.isReadOnly ? "folder.fill.badge.questionmark" : "folder.fill")
                                        .font(.system(size: 16, weight: .medium))
                                        .foregroundStyle(colors.onSurfaceVariant)
                                        .frame(width: 42, height: 38)
                                }
                                .buttonStyle(.plain)
                                .help(root.name)
                                .accessibilityLabel(root.name)
                            }
                        }
                    }
                }

                Spacer(minLength: 0)
            }
            .padding(.vertical, PasserelleSpacing.md)
            .padding(.horizontal, PasserelleSpacing.xs)
            .frame(width: 82)
            .passerelleGlassSurface(
                prominence: .regular,
                cornerRadius: CGFloat(PasserelleShapes.extraLarge)
            )
        }
    }

    private func railButton(for destination: RootTabDestination) -> some View {
        let isSelected = selectedDestination == destination
        return Button {
            handleTabSelection(destination)
        } label: {
            VStack(spacing: 4) {
                Image(systemName: destination.systemImage)
                    .font(.system(size: 18, weight: isSelected ? .semibold : .medium))
                Text(destination.title)
                    .passerelleTypography(PasserelleTypography.labelSmall)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .foregroundStyle(isSelected ? colors.onPrimaryContainer : colors.onSurfaceVariant)
            .frame(width: 68, height: 54)
            .passerelleGlassSurface(
                prominence: isSelected ? .tintedPrimary : .clear,
                cornerRadius: CGFloat(PasserelleShapes.medium),
                interactive: true
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(destination.title)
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
            activeDestinationContent(layout: layout)
                .frame(maxWidth: CGFloat(layout.maxContentWidth), maxHeight: .infinity)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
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
                    Button {
                        handleTabSelection(destination)
                    } label: {
                        HStack(spacing: PasserelleSpacing.sm) {
                            Image(systemName: destination.systemImage)
                                .foregroundStyle(
                                    selectedDestination == destination ? colors.primary : colors.onSurfaceVariant
                                )
                            Text(destination.title)
                                .passerelleTypography(PasserelleTypography.labelLarge)
                                .foregroundStyle(colors.onSurface)
                            Spacer()
                        }
                        .padding(.vertical, 6)
                        .padding(.horizontal, PasserelleSpacing.xs)
                        .background {
                            if selectedDestination == destination {
                                RoundedRectangle(cornerRadius: CGFloat(PasserelleShapes.small), style: .continuous)
                                    .fill(colors.primaryContainer.opacity(0.65))
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(Color.clear)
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
                                Spacer()
                                if root.isReadOnly {
                                    PasserelleStatusPill(
                                        label: PasserelleL10n.string(forKey: "app_badge_readonly"),
                                        tone: .neutral
                                    )
                                }
                            }
                        }
                        .buttonStyle(.plain)
                        .listRowBackground(Color.clear)
                    }
                }
            }
        }
        .listStyle(.sidebar)
        .scrollContentBackground(.hidden)
        .passerelleGlassSurface(prominence: .clear, cornerRadius: 0)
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

/// Liquid Glass banner displayed when Demo Mode is active, allowing one-tap reset.
struct DemoModeBannerView: View {
    @Environment(\.passerelleColors) private var colors

    let isCompact: Bool
    let onResetDemo: () -> Void
    let onExitDemo: () -> Void

    var body: some View {
        HStack(spacing: PasserelleSpacing.sm) {
            PasserelleStatusPill(
                label: PasserelleL10n.string(forKey: "demo_mode_badge"),
                tone: .primary,
                leadingDot: true
            )

            Text(
                PasserelleL10n.string(
                    forKey: isCompact ? "demo_mode_banner_message_compact" : "demo_mode_banner_message"
                )
            )
            .passerelleTypography(PasserelleTypography.labelMedium)
            .foregroundStyle(colors.onSecondaryContainer)
            .lineLimit(1)

            Spacer(minLength: 0)

            Button(action: onResetDemo) {
                HStack(spacing: PasserelleSpacing.xs) {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 12, weight: .semibold))
                    Text(PasserelleL10n.string(forKey: "demo_mode_reset_action"))
                        .passerelleTypography(PasserelleTypography.labelMedium)
                        .lineLimit(1)
                }
                .foregroundStyle(colors.primary)
                .padding(.horizontal, PasserelleSpacing.sm)
                .padding(.vertical, 4)
            }
            .buttonStyle(.plain)

            Button(action: onExitDemo) {
                Image(systemName: "xmark.circle.fill")
                    .font(.system(size: 15))
                    .foregroundStyle(colors.onSecondaryContainer.opacity(0.75))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(PasserelleL10n.string(forKey: "action_close"))
        }
        .padding(.horizontal, PasserelleSpacing.md)
        .padding(.vertical, PasserelleSpacing.xs + 2)
        .passerelleGlassSurface(prominence: .tintedPrimary, cornerRadius: CGFloat(PasserelleShapes.medium))
        .padding(.horizontal, PasserelleSpacing.sm)
        .padding(.top, PasserelleSpacing.xs)
    }
}
