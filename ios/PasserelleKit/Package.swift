// swift-tools-version: 6.4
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
        .library(
            name: "PasserelleDesignSystem",
            targets: ["PasserelleDesignSystem"]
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
        .target(
            name: "PasserelleDesignSystem",
            dependencies: ["PasserelleDesignTokens", "PasserellePresentation"]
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
        .testTarget(
            name: "PasserelleDesignSystemTests",
            dependencies: ["PasserelleDesignSystem", "PasserelleDesignTokens"]
        ),
        .testTarget(
            name: "PasserelleParityTests",
            dependencies: [
                "PasserelleDesignTokens",
                "PasserelleDomain",
                "PasserelleData",
                "PasserellePresentation",
                "PasserelleDesignSystem",
            ]
        ),
    ]
)
