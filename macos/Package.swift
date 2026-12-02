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
        .executableTarget(
            name: "openbuds-probe",
            dependencies: ["OpenBudsKit", "OpenBudsBluetooth"],
            // An embedded Info.plist with a Bluetooth usage description lets
            // macOS prompt for the probe itself (see Responsibility.swift).
            linkerSettings: [.unsafeFlags([
                "-Xlinker", "-sectcreate", "-Xlinker", "__TEXT", "-Xlinker", "__info_plist",
                "-Xlinker", Context.packageDirectory + "/Resources/probe-Info.plist",
            ])]
        ),
        .target(name: "OpenBudsUI", dependencies: ["OpenBudsKit"]),
        .executableTarget(name: "OpenBuds", dependencies: ["OpenBudsKit", "OpenBudsBluetooth", "OpenBudsUI"]),
        .testTarget(name: "OpenBudsKitTests", dependencies: ["OpenBudsKit"]),
        .testTarget(name: "OpenBudsUITests", dependencies: ["OpenBudsUI", "OpenBudsKit"]),
    ]
)
