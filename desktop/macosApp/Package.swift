// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "WakeLamp",
    platforms: [.macOS(.v14)],
    products: [
        .executable(name: "WakeLamp", targets: ["WakeLamp"]),
    ],
    dependencies: [
        .package(url: "https://github.com/rickclephas/KMP-ObservableViewModel.git", exact: "1.1.0"),
    ],
    targets: [
        .executableTarget(
            name: "WakeLamp",
            dependencies: [
                .product(name: "KMPObservableViewModelSwiftUI", package: "KMP-ObservableViewModel"),
            ],
            path: "Sources/WakeLamp"
        ),
    ]
)
