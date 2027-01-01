// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "PasserelleKit",
    defaultLocalization: "fr",
    platforms: [
        .iOS(.v18),
        .macOS(.v15),
    ],
    products: [
        .library(
            name: "PasserelleDesignTokens",
            targets: ["PasserelleDesignTokens"]
        ),
        .library(
            name: "PasserelleDomain",
            targets: ["PasserelleDomain"]
        ),
        .library(
            name: "PasserelleData",
            targets: ["PasserelleData"]
        ),
        .library(
            name: "PasserellePresentation",
            targets: ["PasserellePresentation"]
        ),
    ],
    targets: [
        .target(
            name: "PasserelleDesignTokens"
        ),
        .target(
            name: "PasserelleDomain"
        ),
        .target(
            name: "PasserelleData",
            dependencies: ["PasserelleDomain"]
        ),
        .target(
            name: "PasserellePresentation",
            dependencies: ["PasserelleDomain", "PasserelleDesignTokens"],
            resources: [.process("Resources")]
        ),
        .testTarget(
            name: "PasserelleDesignTokensTests",
            dependencies: ["PasserelleDesignTokens"]
        ),
        .testTarget(
            name: "PasserelleDomainTests",
            dependencies: ["PasserelleDomain"]
        ),
        .testTarget(
            name: "PasserelleDataTests",
            dependencies: ["PasserelleData", "PasserelleDomain"]
        ),
        .testTarget(
            name: "PasserellePresentationTests",
            dependencies: ["PasserellePresentation", "PasserelleDomain", "PasserelleDesignTokens"]
        ),
    ]
)
