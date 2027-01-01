import Testing
@testable import PasserelleDesignTokens
@testable import PasserelleDomain
@testable import PasserellePresentation

@Suite("AdaptiveLayoutEngine")
struct AdaptiveLayoutEngineTests {
    @Test("iPhone compact and folded Duo cover resolve to floating glass tab bar with 2 grid columns")
    func compactAndFoldedDuoLayout() {
        let iphone = PasserelleAdaptiveLayout.resolve(width: 393, height: 852)
        #expect(iphone.deviceClass == .iPhoneCompact)
        #expect(iphone.chrome == .floatingGlassTabBar)
        #expect(iphone.usesTwoPaneSettings == false)
        #expect(iphone.usesSplitFileInspector == false)
        #expect(iphone.duoHingeGutter == 0.0)
        #expect(iphone.fileGridColumns == 2)
        #expect(iphone.prefersGlassInspectorDrawer == false)
        #expect(iphone.supportsKeyboardShortcuts == false)
        #expect(iphone.maxContentWidth == PasserelleLayout.maxContentWidth)

        let foldedCover = PasserelleAdaptiveLayout.resolve(
            width: 620,
            height: 820,
            isFoldedDuoCover: true,
            hasHardwareFold: true
        )
        #expect(foldedCover.deviceClass == .iPhoneCompact)
        #expect(foldedCover.chrome == .floatingGlassTabBar)
        #expect(foldedCover.duoHingeGutter == 0.0)
    }

    @Test("Unfolded iPhone Duo resolves to dual-pane rail with 24pt hinge gutter and 2-pane settings")
    func unfoldedDuoLayout() {
        let duo = PasserelleAdaptiveLayout.resolve(
            width: 780,
            height: 840,
            isUnfoldedDuo: true,
            hasHardwareFold: true
        )
        #expect(duo.deviceClass == .iPhoneDuoUnfolded)
        #expect(duo.chrome == .adaptiveDualPaneRail)
        #expect(duo.usesTwoPaneSettings == true)
        #expect(duo.usesSplitFileInspector == true)
        #expect(duo.duoHingeGutter == PasserelleLayout.duoFoldGutter)
        #expect(duo.fileGridColumns == 3)
        #expect(duo.prefersGlassInspectorDrawer == false)
    }

    @Test("iPad expanded resolves to Liquid Glass sidebar, inspector drawer, 2-pane settings, and keyboard shortcuts")
    func iPadExpandedLayout() {
        let ipad = PasserelleAdaptiveLayout.resolve(width: 1194, height: 834)
        #expect(ipad.deviceClass == .iPadExpanded)
        #expect(ipad.chrome == .liquidGlassSidebar)
        #expect(ipad.usesTwoPaneSettings == true)
        #expect(ipad.usesSplitFileInspector == true)
        #expect(ipad.duoHingeGutter == 0.0)
        #expect(ipad.fileGridColumns >= 4)
        #expect(ipad.prefersGlassInspectorDrawer == true)
        #expect(ipad.supportsKeyboardShortcuts == true)
    }

    @Test("Navigation helpers match KMP AppDestinationTest behavior")
    func navigationHelpersMatchKmp() {
        #expect(isFilesDestination(nil) == true)
        #expect(isFilesDestination(.files()) == true)
        #expect(isFilesDestination(.files(path: "Photos")) == true)
        #expect(isFilesDestination(.shares) == false)
        #expect(isFilesDestination(.settings) == false)

        #expect(navBackDepthFor(nil) == 0)
        #expect(navBackDepthFor(.files()) == 0)
        #expect(navBackDepthFor(.files(path: "Photos")) == 1)
        #expect(navBackDepthFor(.files(path: "/Photos/2025/")) == 2)
        #expect(navBackDepthFor(.shares) == 1)
        #expect(navBackDepthFor(.settings) == 1)

        #expect(resolveTopLevelTabAction(current: .files(path: "Photos"), target: .files()) == .popFilesToRoot)
        #expect(resolveTopLevelTabAction(current: .files(), target: .files()) == .noOp)
        #expect(resolveTopLevelTabAction(current: .files(path: "/"), target: .files()) == .noOp)
        #expect(resolveTopLevelTabAction(current: .shares, target: .files()) == .switchTab)
        #expect(resolveTopLevelTabAction(current: .shares, target: .shares) == .noOp)

        #expect(resolveDarkTheme(themeMode: .system, systemDark: false) == false)
        #expect(resolveDarkTheme(themeMode: .system, systemDark: true) == true)
        #expect(resolveDarkTheme(themeMode: .light, systemDark: true) == false)
        #expect(resolveDarkTheme(themeMode: .dark, systemDark: false) == true)

        #expect(abs(topAppBarDividerAlpha(collapsedFraction: 0.0) - 0.45) < 0.0001)
        #expect(abs(topAppBarDividerAlpha(collapsedFraction: 0.5) - 0.225) < 0.0001)
        #expect(abs(topAppBarDividerAlpha(collapsedFraction: 1.5) - 0.0) < 0.0001)

        let rwRoot = RootFolder(id: "1", name: "RW", path: "/rw", isStatic: false, isReadOnly: false)
        let roRoot = RootFolder(id: "2", name: "RO", path: "/ro", isStatic: true, isReadOnly: true)
        #expect(isAllRootsReadOnly([]) == false)
        #expect(isAllRootsReadOnly([roRoot, rwRoot]) == false)
        #expect(isAllRootsReadOnly([roRoot]) == true)

        let nonFoldMedium = PasserelleAdaptiveLayout.resolve(width: 720, height: 1024, hasHardwareFold: false)
        #expect(nonFoldMedium.deviceClass == .iPhoneDuoUnfolded)
        #expect(nonFoldMedium.duoHingeGutter == 0.0)
    }
}
