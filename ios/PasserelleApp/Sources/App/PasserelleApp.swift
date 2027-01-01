import Foundation
import PasserelleDesignSystem
import PasserelleDomain
import SwiftUI

/// Entry point for the native Passerelle iOS & iPadOS application.
@main
struct PasserelleApp: App {
    @State private var container: AppContainer

    init() {
        let isDemoMode = Self.resolveInitialDemoMode()
        _container = State(initialValue: AppContainer(isDemoMode: isDemoMode))
    }

    var body: some Scene {
        WindowGroup {
            PasserelleRootView(container: container)
                .passerelleTheme(preferredColorScheme: resolvedPreferredColorScheme)
                .onOpenURL { url in
                    container.handleIncomingUrl(url)
                }
        }
    }

    private var resolvedPreferredColorScheme: ColorScheme? {
        switch container.themeMode {
        case .system:
            return nil
        case .light:
            return .light
        case .dark:
            return .dark
        }
    }

    private static func resolveInitialDemoMode() -> Bool {
        let processInfo = ProcessInfo.processInfo
        if processInfo.arguments.contains("--demo") {
            return true
        }
        return processInfo.environment["PASSERELLE_DEMO_MODE"] == "1"
    }
}
