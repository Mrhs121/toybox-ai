// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "HuePick",
    platforms: [.macOS(.v14)],
    products: [
        .executable(name: "HuePick", targets: ["HuePick"])
    ],
    targets: [
        .target(
            name: "HuePickCore",
            path: "Sources/HuePickCore"
        ),
        .executableTarget(
            name: "HuePick",
            dependencies: ["HuePickCore"],
            path: "Sources/HuePick",
            exclude: ["Resources"]
        ),
        .testTarget(
            name: "HuePickCoreTests",
            dependencies: ["HuePickCore"],
            path: "Tests/HuePickCoreTests"
        )
    ]
)
