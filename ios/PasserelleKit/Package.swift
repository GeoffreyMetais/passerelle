// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "PasserelleKit",
    platforms: [
        .iOS(.v18),
        .macOS(.v15),
    ],
    products: [
        .library(
            name: "PasserelleDesignTokens",
            targets: ["PasserelleDesignTokens"]
        ),
    ],
    targets: [
        .target(
            name: "PasserelleDesignTokens"
        ),
        .testTarget(
            name: "PasserelleDesignTokensTests",
            dependencies: ["PasserelleDesignTokens"]
        ),
    ]
)
