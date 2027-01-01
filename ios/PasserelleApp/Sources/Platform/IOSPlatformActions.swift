import Foundation
import PasserelleDomain
#if canImport(UIKit)
import UIKit
#endif

/// Native iOS implementation of `PlatformActions` backed by `UIPasteboard`, `UIActivityViewController`,
/// `UIApplication`, and `UIDevice`.
final class IOSPlatformActions: PlatformActions, @unchecked Sendable {
    let deviceName: String

    private let lock = NSLock()
    private var storedInviteToken: String?
    private var storedBaseUrl: String
    private let sessionStore: (any SessionStore)?

    @MainActor
    init(
        initialInviteToken: String? = nil,
        defaultBaseUrl: String = "",
        sessionStore: (any SessionStore)? = nil
    ) {
        #if canImport(UIKit)
        self.deviceName = UIDevice.current.name
        #else
        self.deviceName = "iOS"
        #endif
        self.storedInviteToken = initialInviteToken
        self.storedBaseUrl = Self.trimTrailingSlashes(defaultBaseUrl)
        self.sessionStore = sessionStore
    }

    var initialInviteToken: String? {
        lock.withLock { storedInviteToken }
    }

    func updateInitialInviteToken(_ token: String?) {
        lock.withLock { storedInviteToken = token }
    }

    func updateBaseUrl(_ url: String) {
        let normalized = Self.trimTrailingSlashes(url)
        lock.withLock { storedBaseUrl = normalized }
    }

    func buildInviteUrl(token: String) -> String {
        let trimmedToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        let encoded = trimmedToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? trimmedToken
        let baseFromSession = sessionStore?.currentSession?.publicBaseUrl
        let resolvedBase = [baseFromSession, lock.withLock { storedBaseUrl }]
            .compactMap { $0 }
            .map(Self.trimTrailingSlashes)
            .first { !$0.isEmpty }

        if let resolvedBase {
            return "\(resolvedBase)/?invite=\(encoded)"
        }
        return "passerelle://invite?token=\(encoded)"
    }

    func copyToClipboard(_ text: String) {
        #if canImport(UIKit)
        Task { @MainActor in
            UIPasteboard.general.string = text
        }
        #else
        _ = text
        #endif
    }

    func shareLink(url: String, title: String) async -> ShareOutcome {
        #if canImport(UIKit)
        let presented = await presentShareSheet(url: url, title: title)
        if presented {
            return .openedNativeSheet
        }
        copyToClipboard(url)
        return .copiedToClipboard
        #else
        copyToClipboard(url)
        return .copiedToClipboard
        #endif
    }

    func openExternalUrl(_ url: String) {
        guard let parsed = URL(string: url) else { return }
        #if canImport(UIKit)
        Task { @MainActor in
            _ = await UIApplication.shared.open(parsed)
        }
        #else
        _ = parsed
        #endif
    }

    #if canImport(UIKit)
    @MainActor
    private func presentShareSheet(url: String, title: String) -> Bool {
        guard let presenter = Self.topViewController() else {
            return false
        }
        let shareItem: Any = URL(string: url) ?? url
        let activityController = UIActivityViewController(
            activityItems: [shareItem],
            applicationActivities: nil
        )
        if !title.isEmpty {
            activityController.setValue(title, forKey: "subject")
        }
        if let popover = activityController.popoverPresentationController {
            popover.sourceView = presenter.view
            popover.sourceRect = CGRect(
                x: presenter.view.bounds.midX,
                y: presenter.view.bounds.midY,
                width: 1,
                height: 1
            )
            popover.permittedArrowDirections = []
        }
        presenter.present(activityController, animated: true)
        return true
    }

    @MainActor
    private static func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .filter { $0.activationState == .foregroundActive || $0.activationState == .foregroundInactive }
        let keyWindow = scenes
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)
            ?? scenes.flatMap(\.windows).first

        var current = keyWindow?.rootViewController
        while let presented = current?.presentedViewController {
            current = presented
        }
        return current
    }
    #endif

    private static func trimTrailingSlashes(_ value: String) -> String {
        var result = value.trimmingCharacters(in: .whitespacesAndNewlines)
        while result.hasSuffix("/") {
            result.removeLast()
        }
        return result
    }
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}
