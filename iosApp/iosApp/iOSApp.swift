import SwiftUI
import ComposeApp

#if canImport(GoogleMaps)
import GoogleMaps
#endif

/// Entry point targeting iOS 16.0+ (covers iPhone XR and newer without Compose/Skiko bottlenecks).
/// Add `GoogleMaps` via Swift Package Manager (`https://github.com/googlemaps/ios-maps-sdk`)
/// and set `GMSApiKey` in `Info.plist` (or `MAPS_API_KEY` env var in your Xcode Run Scheme).
@main
struct iOSApp: App {
    init() {
        #if canImport(GoogleMaps)
        if let apiKey = (Bundle.main.object(forInfoDictionaryKey: "GMSApiKey") as? String)
            ?? ProcessInfo.processInfo.environment["MAPS_API_KEY"],
           !apiKey.isEmpty {
            GMSServices.provideAPIKey(apiKey)
        }
        #endif

        GoogleMapsIosBridgeRegistrar.registerAll()

        // Wire FirebaseAuth & GooglePlaces Swift bridges here once those SPM packages are linked:
        // IosFirebaseRegistry.shared.bridge = SwiftFirebaseAuthBridge()
        // IosGooglePlacesRegistry.shared.bridge = SwiftGooglePlacesBridge()
    }

    var body: some Scene {
        WindowGroup {
            ComposeRootView()
                .ignoresSafeArea(.keyboard)
        }
    }
}

private struct ComposeRootView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let baseUrl = (Bundle.main.object(forInfoDictionaryKey: "API_BASE_URL") as? String)
            ?? ProcessInfo.processInfo.environment["API_BASE_URL"]
            ?? "http://192.168.1.151:8000"
        return MainViewControllerKt.MainViewController(apiBaseUrl: baseUrl)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
