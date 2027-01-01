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
        .library(
            name: "PasserelleDomain",
            targets: ["PasserelleDomain"]
        ),
        .library(
            name: "PasserelleData",
            targets: ["PasserelleData"]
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
    ]
)
