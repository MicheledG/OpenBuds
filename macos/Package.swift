// swift-tools-version: 5.10
import PackageDescription

let package = Package(
    name: "OpenBuds",
    platforms: [.macOS(.v14)],
    products: [
        .executable(name: "OpenBuds", targets: ["OpenBuds"]),
        .executable(name: "openbuds-probe", targets: ["openbuds-probe"]),
    ],
    targets: [
        .target(name: "OpenBudsKit"),
        .target(name: "OpenBudsBluetooth", dependencies: ["OpenBudsKit"]),
        .executableTarget(name: "openbuds-probe", dependencies: ["OpenBudsKit", "OpenBudsBluetooth"]),
        .executableTarget(name: "OpenBuds", dependencies: ["OpenBudsKit", "OpenBudsBluetooth"]),
        .testTarget(name: "OpenBudsKitTests", dependencies: ["OpenBudsKit"]),
    ]
)
