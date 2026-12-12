// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "DesktopPet",
    platforms: [.macOS(.v14)],
    products: [
        .executable(name: "DesktopPet", targets: ["DesktopPet"]),
    ],
    dependencies: [
        .package(url: "https://github.com/rickclephas/KMP-ObservableViewModel.git", exact: "1.1.0"),
    ],
    targets: [
        .executableTarget(
            name: "DesktopPet",
            dependencies: [
                .product(name: "KMPObservableViewModelSwiftUI", package: "KMP-ObservableViewModel"),
            ],
            path: "Sources/DesktopPet"
        ),
    ]
)
