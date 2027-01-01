import Foundation
import PasserelleDesignTokens
import PasserelleDomain

/// Top-level navigation destinations synchronized with KMP `AppDestination`.
public enum AppDestination: Equatable, Hashable, Codable, Sendable {
    case files(path: String = "")
    case shares
    case settings
}

/// Top-level tab tap semantics matching KMP `TopLevelTabAction`.
public enum TopLevelTabAction: Equatable, Hashable, Sendable {
    case noOp
    case switchTab
    case popFilesToRoot
}

public func isFilesDestination(_ destination: AppDestination?) -> Bool {
    switch destination {
    case .none, .some(.files):
        return true
    case .some(.shares), .some(.settings):
        return false
    }
}

public func isAllRootsReadOnly(_ roots: [RootFolder]) -> Bool {
    !roots.isEmpty && roots.allSatisfy(\.isReadOnly)
}

public func navBackDepthFor(_ destination: AppDestination?) -> Int {
    switch destination {
    case .files(let path):
        return path.split(separator: "/").filter { !$0.isEmpty }.count
    case .shares, .settings:
        return 1
    case .none:
        return 0
    }
}

public func resolveTopLevelTabAction(
    current currentDestination: AppDestination?,
    target targetDestination: AppDestination
) -> TopLevelTabAction {
    if case .files = targetDestination,
       case .files(let currentPath) = currentDestination,
       !currentPath.trimmingCharacters(in: CharacterSet(charactersIn: "/")).isEmpty {
        return .popFilesToRoot
    }
    if case .files = targetDestination,
       case .files = currentDestination {
        return .noOp
    }
    if currentDestination == targetDestination {
        return .noOp
    }
    return .switchTab
}

public func resolveDarkTheme(themeMode: ThemeMode, systemDark: Bool) -> Bool {
    switch themeMode {
    case .system:
        return systemDark
    case .light:
        return false
    case .dark:
        return true
    }
}

public func topAppBarDividerAlpha(collapsedFraction: Double) -> Double {
    let clamped = min(max(collapsedFraction, 0.0), 1.0)
    return 0.45 * (1.0 - clamped)
}

/// Device form-factor classification for iPhone, foldable iPhone Duo, and iPad.
public enum PasserelleDeviceClass: String, Equatable, Hashable, Sendable, CaseIterable {
    case iPhoneCompact
    case iPhoneDuoUnfolded
    case iPadExpanded
}

/// Navigation chrome style adapted to the resolved form factor.
public enum PasserelleNavigationChrome: String, Equatable, Hashable, Sendable, CaseIterable {
    case floatingGlassTabBar
    case adaptiveDualPaneRail
    case liquidGlassSidebar
}

/// Pure, testable layout metrics for adaptive iPhone, iPhone Duo, and iPad presentation.
public struct PasserelleAdaptiveLayout: Equatable, Hashable, Sendable {
    public let deviceClass: PasserelleDeviceClass
    public let chrome: PasserelleNavigationChrome
    public let usesTwoPaneSettings: Bool
    public let usesSplitFileInspector: Bool
    public let duoHingeGutter: Double
    public let fileGridColumns: Int
    public let prefersGlassInspectorDrawer: Bool
    public let supportsKeyboardShortcuts: Bool
    public let maxContentWidth: Double

    public init(
        deviceClass: PasserelleDeviceClass,
        chrome: PasserelleNavigationChrome,
        usesTwoPaneSettings: Bool,
        usesSplitFileInspector: Bool,
        duoHingeGutter: Double,
        fileGridColumns: Int,
        prefersGlassInspectorDrawer: Bool,
        supportsKeyboardShortcuts: Bool,
        maxContentWidth: Double = PasserelleLayout.maxContentWidth
    ) {
        self.deviceClass = deviceClass
        self.chrome = chrome
        self.usesTwoPaneSettings = usesTwoPaneSettings
        self.usesSplitFileInspector = usesSplitFileInspector
        self.duoHingeGutter = duoHingeGutter
        self.fileGridColumns = fileGridColumns
        self.prefersGlassInspectorDrawer = prefersGlassInspectorDrawer
        self.supportsKeyboardShortcuts = supportsKeyboardShortcuts
        self.maxContentWidth = maxContentWidth
    }

    public static func resolve(
        width: Double,
        height: Double,
        isCompactHorizontalSizeClass: Bool = false,
        isFoldedDuoCover: Bool = false,
        isUnfoldedDuo: Bool = false,
        hasHardwareFold: Bool = false,
        hasHardwareKeyboard: Bool = false
    ) -> PasserelleAdaptiveLayout {
        let deviceClass: PasserelleDeviceClass
        if isFoldedDuoCover || (isCompactHorizontalSizeClass && !isUnfoldedDuo) || width < PasserelleLayout.compactMaxWidth {
            deviceClass = .iPhoneCompact
        } else if width < PasserelleLayout.duoMaxWidth {
            deviceClass = .iPhoneDuoUnfolded
        } else {
            deviceClass = .iPadExpanded
        }

        let chrome: PasserelleNavigationChrome
        let usesTwoPaneSettings: Bool
        let usesSplitFileInspector: Bool
        let duoHingeGutter: Double
        let fileGridColumns: Int
        let prefersGlassInspectorDrawer: Bool
        let supportsKeyboardShortcuts: Bool

        switch deviceClass {
        case .iPhoneCompact:
            chrome = .floatingGlassTabBar
            usesTwoPaneSettings = false
            usesSplitFileInspector = false
            duoHingeGutter = 0.0
            fileGridColumns = 2
            prefersGlassInspectorDrawer = false
            supportsKeyboardShortcuts = hasHardwareKeyboard
        case .iPhoneDuoUnfolded:
            chrome = .adaptiveDualPaneRail
            usesTwoPaneSettings = true
            usesSplitFileInspector = true
            duoHingeGutter = (hasHardwareFold || isUnfoldedDuo) ? PasserelleLayout.duoFoldGutter : 0.0
            fileGridColumns = 3
            prefersGlassInspectorDrawer = false
            supportsKeyboardShortcuts = hasHardwareKeyboard
        case .iPadExpanded:
            chrome = .liquidGlassSidebar
            usesTwoPaneSettings = true
            usesSplitFileInspector = true
            duoHingeGutter = 0.0
            let effectiveWidth = min(width, PasserelleLayout.maxContentWidth)
            fileGridColumns = max(4, Int(effectiveWidth / 240.0))
            prefersGlassInspectorDrawer = true
            supportsKeyboardShortcuts = true
        }

        _ = height
        return PasserelleAdaptiveLayout(
            deviceClass: deviceClass,
            chrome: chrome,
            usesTwoPaneSettings: usesTwoPaneSettings,
            usesSplitFileInspector: usesSplitFileInspector,
            duoHingeGutter: duoHingeGutter,
            fileGridColumns: fileGridColumns,
            prefersGlassInspectorDrawer: prefersGlassInspectorDrawer,
            supportsKeyboardShortcuts: supportsKeyboardShortcuts,
            maxContentWidth: PasserelleLayout.maxContentWidth
        )
    }
}
