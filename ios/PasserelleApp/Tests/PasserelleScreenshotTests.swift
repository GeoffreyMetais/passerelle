#if canImport(SwiftUI) && canImport(UIKit)
@testable import PasserelleApp
import PasserelleDesignSystem
import PasserelleDesignTokens
import PasserelleDomain
import PasserellePresentation
import SwiftUI
import UIKit
import XCTest

@MainActor
final class PasserelleScreenshotTests: XCTestCase {
    func testCaptureAllFormFactorScreenshots() async throws {
        var capturedURLs: [URL] = []

        // 1. iPhone Auth (Light)
        let authContainer = AppContainer(isDemoMode: false)
        try await Task.sleep(for: .milliseconds(150))
        authContainer.authViewModel.onServerUrlChanged("https://share.passerelle.app")
        authContainer.authViewModel.onUsernameChanged("alexandre")

        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: authContainer),
                size: CGSize(width: 393, height: 852),
                horizontalSizeClass: .compact,
                interfaceStyle: .light,
                fileName: "iphone-auth-light.png"
            )
        )

        // Prepare populated Demo Mode container
        let demoContainer = AppContainer(isDemoMode: true)
        demoContainer.resetDemo()
        try await Task.sleep(for: .milliseconds(450))

        demoContainer.filesViewModel.onDismissSelection()
        demoContainer.filesViewModel.loadDirectory(path: "media/Photos")
        try await Task.sleep(for: .milliseconds(450))

        // 2. iPhone Files in populated Photos folder (Light)
        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: demoContainer, initialDestination: .files),
                size: CGSize(width: 393, height: 852),
                horizontalSizeClass: .compact,
                interfaceStyle: .light,
                fileName: "iphone-files-light.png"
            )
        )

        // 3. iPhone Shares (Dark)
        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: demoContainer, initialDestination: .shares),
                size: CGSize(width: 393, height: 852),
                horizontalSizeClass: .compact,
                interfaceStyle: .dark,
                fileName: "iphone-shares-dark.png"
            )
        )

        // Select first file for dual-pane & iPad inspector screenshots
        let firstFile = demoContainer.filesViewModel.state.entries.first(where: { !$0.isDirectory })
            ?? demoContainer.filesViewModel.state.entries.first
        let selectedItem = try XCTUnwrap(firstFile, "Expected demo entries in media/Photos")
        demoContainer.filesViewModel.onInspectItem(selectedItem)
        try await Task.sleep(for: .milliseconds(250))

        // 4. iPhone Duo Unfolded Files + Live Inspector (Light)
        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: demoContainer, initialDestination: .files),
                size: CGSize(width: 760, height: 820),
                horizontalSizeClass: .regular,
                interfaceStyle: .light,
                fileName: "iphone-duo-files-light.png"
            )
        )

        // 5. iPhone Duo Unfolded Settings two-pane (Dark)
        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: demoContainer, initialDestination: .settings),
                size: CGSize(width: 760, height: 820),
                horizontalSizeClass: .regular,
                interfaceStyle: .dark,
                fileName: "iphone-duo-settings-dark.png"
            )
        )

        // 6. iPad Expanded NavigationSplitView + Files + Inspector (Light)
        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: demoContainer, initialDestination: .files),
                size: CGSize(width: 1194, height: 834),
                horizontalSizeClass: .regular,
                interfaceStyle: .light,
                fileName: "ipad-files-inspector-light.png"
            )
        )

        // 7. iPad Expanded Shares (Dark)
        capturedURLs.append(
            try await renderSnapshot(
                view: PasserelleRootView(container: demoContainer, initialDestination: .shares),
                size: CGSize(width: 1194, height: 834),
                horizontalSizeClass: .regular,
                interfaceStyle: .dark,
                fileName: "ipad-shares-dark.png"
            )
        )

        XCTAssertEqual(capturedURLs.count, 7)
        for url in capturedURLs {
            XCTAssertTrue(FileManager.default.fileExists(atPath: url.path), "Missing screenshot at \(url.path)")
        }
    }

    private func renderSnapshot<V: View>(
        view: V,
        size: CGSize,
        horizontalSizeClass: UIUserInterfaceSizeClass,
        interfaceStyle: UIUserInterfaceStyle,
        fileName: String
    ) async throws -> URL {
        let swiftUISizeClass: SwiftUI.UserInterfaceSizeClass = horizontalSizeClass == .compact ? .compact : .regular
        let themedView = view
            .frame(width: size.width, height: size.height)
            .environment(\.horizontalSizeClass, swiftUISizeClass)
            .passerelleTheme(preferredColorScheme: interfaceStyle == .dark ? .dark : .light)

        let controller = UIHostingController(rootView: themedView)
        controller.traitOverrides.horizontalSizeClass = horizontalSizeClass
        controller.overrideUserInterfaceStyle = interfaceStyle
        controller.view.frame = CGRect(origin: .zero, size: size)

        let windowScene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive }
            ?? UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first

        let window: UIWindow
        if let windowScene {
            window = UIWindow(windowScene: windowScene)
        } else {
            window = UIWindow(frame: CGRect(origin: .zero, size: size))
        }

        defer {
            window.isHidden = true
            window.rootViewController = nil
        }

        window.frame = CGRect(origin: .zero, size: size)
        window.bounds = CGRect(origin: .zero, size: size)
        window.clipsToBounds = true
        window.overrideUserInterfaceStyle = interfaceStyle
        window.traitOverrides.horizontalSizeClass = horizontalSizeClass
        window.rootViewController = controller
        window.makeKeyAndVisible()

        controller.view.frame = CGRect(origin: .zero, size: size)
        window.setNeedsLayout()
        window.layoutIfNeeded()
        controller.view.setNeedsLayout()
        controller.view.layoutIfNeeded()
        try await Task.sleep(for: .milliseconds(400))
        window.setNeedsLayout()
        window.layoutIfNeeded()
        controller.view.layoutIfNeeded()

        let format = UIGraphicsImageRendererFormat()
        format.scale = 2.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(bounds: CGRect(origin: .zero, size: size), format: format)
        let image = renderer.image { _ in
            controller.view.drawHierarchy(in: CGRect(origin: .zero, size: size), afterScreenUpdates: true)
        }

        let pngData = try XCTUnwrap(image.pngData(), "Failed to encode PNG for \(fileName)")
        XCTAssertGreaterThan(
            pngData.count,
            10_000,
            "Screenshot \(fileName) was unexpectedly small (\(pngData.count) bytes)"
        )

        let outputDirectory = resolveOutputDirectory()
        try FileManager.default.createDirectory(at: outputDirectory, withIntermediateDirectories: true)
        let outputURL = outputDirectory.appendingPathComponent(fileName)
        try pngData.write(to: outputURL, options: .atomic)

        let attachment = XCTAttachment(image: image)
        attachment.name = fileName
        attachment.lifetime = .keepAlways
        add(attachment)

        return outputURL
    }

    private func resolveOutputDirectory() -> URL {
        if let configuredPath = ProcessInfo.processInfo.environment["PASSERELLE_SCREENSHOT_DIR"],
           !configuredPath.isEmpty {
            return URL(fileURLWithPath: configuredPath, isDirectory: true)
        }
        return URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
            .appendingPathComponent("passerelle-screenshots", isDirectory: true)
    }
}
#endif
