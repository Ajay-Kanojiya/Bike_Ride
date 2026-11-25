import UIKit
import CoreLocation
import ComposeApp

#if canImport(GoogleMaps)
import GoogleMaps
#endif

/// Registers all Google Maps iOS SDK (`GMSMapView`) bridges into Compose Multiplatform's
/// `IosGoogleMapRegistry` so every map screen on iOS matches Android parity.
enum GoogleMapsIosBridgeRegistrar {
    static func registerAll() {
        #if canImport(GoogleMaps)
        IosGoogleMapRegistry.shared.routeMapBridge = GMSRouteMapBridge()
        IosGoogleMapRegistry.shared.interactivePickerBridge = GMSInteractiveRoutePickerBridge()
        IosGoogleMapRegistry.shared.searchAreaBridge = GMSSearchAreaMapBridge()
        IosGoogleMapRegistry.shared.liveGroupMapBridge = GMSLiveGroupRideMapBridge()
        #endif
    }
}

#if canImport(GoogleMaps)

private enum MapPalette {
    static let googleNavBlue = UIColor(red: 26 / 255, green: 115 / 255, blue: 232 / 255, alpha: 1)
    static let googleNavBlueBorder = UIColor(red: 13 / 255, green: 71 / 255, blue: 161 / 255, alpha: 1)
    static let hostOrange = UIColor(red: 224 / 255, green: 82 / 255, blue: 22 / 255, alpha: 1)
    static let riderPalette: [UIColor] = [
        UIColor(red: 26 / 255, green: 115 / 255, blue: 232 / 255, alpha: 1), // Google Blue
        UIColor(red: 15 / 255, green: 157 / 255, blue: 88 / 255, alpha: 1),  // Google Green
        UIColor(red: 147 / 255, green: 52 / 255, blue: 230 / 255, alpha: 1), // Vivid Purple
        UIColor(red: 0 / 255, green: 151 / 255, blue: 167 / 255, alpha: 1),  // Deep Cyan
        UIColor(red: 233 / 255, green: 30 / 255, blue: 99 / 255, alpha: 1),  // Magenta
        UIColor(red: 244 / 255, green: 81 / 255, blue: 30 / 255, alpha: 1),  // Deep Orange
    ]

    static func color(for rider: RiderLiveLocation) -> UIColor {
        if rider.role == .host { return hostOrange }
        var hash = 0
        for scalar in rider.userId.unicodeScalars {
            hash = 31 &* hash &+ Int(scalar.value)
        }
        let idx = abs(hash) % riderPalette.count
        return riderPalette[idx]
    }
}

private func makePath(from points: [GeoPoint]) -> GMSMutablePath {
    let path = GMSMutablePath()
    for pt in points {
        path.add(CLLocationCoordinate2D(latitude: pt.lat, longitude: pt.lng))
    }
    return path
}

private func bearingDegrees(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double) -> Double {
    let lat1 = fromLat * .pi / 180.0
    let lat2 = toLat * .pi / 180.0
    let dLng = (toLng - fromLng) * .pi / 180.0
    let y = sin(dLng) * cos(lat2)
    let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
    let deg = atan2(y, x) * 180.0 / .pi
    return (deg + 360.0).truncatingRemainder(dividingBy: 360.0)
}

private func lookAheadCoordinate(from pos: GeoPoint, headingDegrees: Double) -> CLLocationCoordinate2D {
    let rad = headingDegrees * .pi / 180.0
    let dLat = 0.00085 * cos(rad)
    let dLng = (0.00085 * sin(rad)) / max(cos(pos.lat * .pi / 180.0), 0.2)
    return CLLocationCoordinate2D(latitude: pos.lat + dLat, longitude: pos.lng + dLng)
}

/// Draws a custom `UIImage` rider pin matching Android's `LiveGroupRideMap`:
/// rotated directional pointer cone + colored circle with first initial + dark `XX km/h` pill.
private func buildRiderMarkerImage(
    initial: Character,
    speedKmh: Int,
    headingDegrees: Double,
    badgeColor: UIColor
) -> UIImage {
    let width: CGFloat = 76
    let height: CGFloat = 93
    let cx: CGFloat = width / 2
    let cy: CGFloat = 37
    let radius: CGFloat = 19

    let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height))
    return renderer.image { ctx in
        let cg = ctx.cgContext

        // 1. Directional pointer cone rotated to rider's individual heading
        cg.saveGState()
        cg.translateBy(x: cx, y: cy)
        cg.rotate(by: CGFloat(headingDegrees * .pi / 180.0))
        let arrow = UIBezierPath()
        arrow.move(to: CGPoint(x: 0, y: -radius - 13))
        arrow.addLine(to: CGPoint(x: -8, y: -radius + 2))
        arrow.addLine(to: CGPoint(x: 8, y: -radius + 2))
        arrow.close()
        badgeColor.setFill()
        arrow.fill()
        UIColor.white.setStroke()
        arrow.lineWidth = 2
        arrow.stroke()
        cg.restoreGState()

        // 2. Outer white ring with subtle drop shadow + colored circle
        cg.saveGState()
        cg.setShadow(offset: CGSize(width: 0, height: 1.5), blur: 3, color: UIColor.black.withAlphaComponent(0.35).cgColor)
        let ringRect = CGRect(x: cx - radius - 3, y: cy - radius - 3, width: (radius + 3) * 2, height: (radius + 3) * 2)
        UIColor.white.setFill()
        UIBezierPath(ovalIn: ringRect).fill()
        cg.restoreGState()

        let fillRect = CGRect(x: cx - radius, y: cy - radius, width: radius * 2, height: radius * 2)
        badgeColor.setFill()
        UIBezierPath(ovalIn: fillRect).fill()

        // 3. Rider's first initial
        let initialStr = String(initial) as NSString
        let letterAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.boldSystemFont(ofSize: 22),
            .foregroundColor: UIColor.white,
        ]
        let letterSize = initialStr.size(withAttributes: letterAttrs)
        initialStr.draw(
            at: CGPoint(x: cx - letterSize.width / 2, y: cy - letterSize.height / 2),
            withAttributes: letterAttrs
        )

        // 4. Compact dark speedometer pill (`XX km/h`)
        let speedStr = "\(speedKmh) km/h" as NSString
        let speedAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.boldSystemFont(ofSize: 12),
            .foregroundColor: UIColor.white,
        ]
        let textSize = speedStr.size(withAttributes: speedAttrs)
        let pillW = max(textSize.width + 12, 44)
        let pillH: CGFloat = 19
        let pillRect = CGRect(x: cx - pillW / 2, y: cy + radius + 7, width: pillW, height: pillH)
        UIColor(red: 24 / 255, green: 28 / 255, blue: 34 / 255, alpha: 0.88).setFill()
        UIBezierPath(roundedRect: pillRect, cornerRadius: 9).fill()
        speedStr.draw(
            at: CGPoint(x: cx - textSize.width / 2, y: pillRect.midY - textSize.height / 2),
            withAttributes: speedAttrs
        )
    }
}

// MARK: - 1. Static Route Preview Map

private final class GMSRouteMapBridge: NSObject, IosRouteMapBridge {
    func createView() -> UIView {
        let mapView = GMSMapView()
        mapView.settings.compassButton = true
        mapView.isBuildingsEnabled = true
        return mapView
    }

    func updateView(
        view: UIView,
        start: GeoPoint,
        destination: GeoPoint,
        boardingPoints: [BoardingPoint],
        routePoints: [GeoPoint]
    ) {
        guard let mapView = view as? GMSMapView else { return }
        mapView.clear()

        if routePoints.count >= 2 {
            let path = makePath(from: routePoints)
            let border = GMSPolyline(path: path)
            border.strokeColor = MapPalette.googleNavBlueBorder
            border.strokeWidth = 7
            border.map = mapView

            let line = GMSPolyline(path: path)
            line.strokeColor = MapPalette.googleNavBlue
            line.strokeWidth = 4.5
            line.map = mapView
        }

        let startMarker = GMSMarker(position: CLLocationCoordinate2D(latitude: start.lat, longitude: start.lng))
        startMarker.title = "Start"
        startMarker.icon = GMSMarker.markerImage(with: .systemGreen)
        startMarker.map = mapView

        for (idx, bp) in boardingPoints.enumerated() {
            let marker = GMSMarker(position: CLLocationCoordinate2D(latitude: bp.lat, longitude: bp.lng))
            marker.title = "Stop #\(idx + 1): \(bp.address)"
            marker.icon = GMSMarker.markerImage(with: .systemOrange)
            marker.map = mapView
        }

        let destMarker = GMSMarker(position: CLLocationCoordinate2D(latitude: destination.lat, longitude: destination.lng))
        destMarker.title = "Destination"
        destMarker.icon = GMSMarker.markerImage(with: .systemRed)
        destMarker.map = mapView

        var bounds = GMSCoordinateBounds(
            coordinate: CLLocationCoordinate2D(latitude: start.lat, longitude: start.lng),
            coordinate: CLLocationCoordinate2D(latitude: destination.lat, longitude: destination.lng)
        )
        for pt in routePoints {
            bounds = bounds.includingCoordinate(CLLocationCoordinate2D(latitude: pt.lat, longitude: pt.lng))
        }
        mapView.moveCamera(GMSCameraUpdate.fit(bounds, withPadding: 48))
    }
}

// MARK: - 2. Interactive Route Picker Map

private final class InteractivePickerMapView: GMSMapView, GMSMapViewDelegate {
    var onMapTap: ((GeoPoint) -> Void)?
    var hasCenteredInitially = false

    func mapView(_ mapView: GMSMapView, didTapAt coordinate: CLLocationCoordinate2D) {
        onMapTap?(GeoPoint(lat: coordinate.latitude, lng: coordinate.longitude))
    }
}

private final class GMSInteractiveRoutePickerBridge: NSObject, IosInteractiveRoutePickerBridge {
    func createView(onMapTap: @escaping (GeoPoint) -> Void) -> UIView {
        let mapView = InteractivePickerMapView()
        mapView.onMapTap = onMapTap
        mapView.delegate = mapView
        mapView.settings.compassButton = true
        mapView.isBuildingsEnabled = true
        return mapView
    }

    func updateView(
        view: UIView,
        cameraCenter: GeoPoint,
        start: GeoPoint?,
        destination: GeoPoint?,
        boardingPoints: [BoardingPoint],
        routePoints: [GeoPoint]
    ) {
        guard let mapView = view as? InteractivePickerMapView else { return }
        mapView.clear()

        if !mapView.hasCenteredInitially {
            mapView.hasCenteredInitially = true
            mapView.camera = GMSCameraPosition(
                latitude: cameraCenter.lat,
                longitude: cameraCenter.lng,
                zoom: 12.5
            )
        }

        if routePoints.count >= 2 {
            let path = makePath(from: routePoints)
            let line = GMSPolyline(path: path)
            line.strokeColor = MapPalette.googleNavBlue
            line.strokeWidth = 5
            line.map = mapView
        }

        if let start {
            let marker = GMSMarker(position: CLLocationCoordinate2D(latitude: start.lat, longitude: start.lng))
            marker.title = "Start"
            marker.icon = GMSMarker.markerImage(with: .systemGreen)
            marker.map = mapView
        }

        for (idx, bp) in boardingPoints.enumerated() {
            let marker = GMSMarker(position: CLLocationCoordinate2D(latitude: bp.lat, longitude: bp.lng))
            marker.title = "Stop #\(idx + 1): \(bp.address)"
            marker.icon = GMSMarker.markerImage(with: .systemOrange)
            marker.map = mapView
        }

        if let destination {
            let marker = GMSMarker(position: CLLocationCoordinate2D(latitude: destination.lat, longitude: destination.lng))
            marker.title = "Destination"
            marker.icon = GMSMarker.markerImage(with: .systemRed)
            marker.map = mapView
        }
    }
}

// MARK: - 3. Search Area Radius Picker Map

private final class SearchAreaMapView: GMSMapView, GMSMapViewDelegate {
    var onCenterPicked: ((GeoPoint) -> Void)?

    func mapView(_ mapView: GMSMapView, didTapAt coordinate: CLLocationCoordinate2D) {
        onCenterPicked?(GeoPoint(lat: coordinate.latitude, lng: coordinate.longitude))
    }
}

private final class GMSSearchAreaMapBridge: NSObject, IosSearchAreaMapBridge {
    func createView(onCenterPicked: @escaping (GeoPoint) -> Void) -> UIView {
        let mapView = SearchAreaMapView()
        mapView.onCenterPicked = onCenterPicked
        mapView.delegate = mapView
        mapView.settings.compassButton = true
        return mapView
    }

    func updateView(view: UIView, center: GeoPoint, radiusKm: Int32) {
        guard let mapView = view as? SearchAreaMapView else { return }
        mapView.clear()

        let coord = CLLocationCoordinate2D(latitude: center.lat, longitude: center.lng)
        let marker = GMSMarker(position: coord)
        marker.title = "Search Center (\(radiusKm) km)"
        marker.icon = GMSMarker.markerImage(with: MapPalette.googleNavBlue)
        marker.map = mapView

        let circle = GMSCircle(position: coord, radius: CLLocationDistance(radiusKm) * 1000.0)
        circle.fillColor = MapPalette.googleNavBlue.withAlphaComponent(0.14)
        circle.strokeColor = MapPalette.googleNavBlue
        circle.strokeWidth = 2
        circle.map = mapView

        let zoom: Float = radiusKm <= 10 ? 11.5 : (radiusKm <= 30 ? 9.8 : (radiusKm <= 60 ? 8.8 : 7.8))
        mapView.animate(to: GMSCameraPosition(target: coord, zoom: zoom))
    }
}

// MARK: - 4. Live Group Navigation Map (1:1 Parity with Android LiveGroupRideMap)

private final class LiveGroupGMSMapView: GMSMapView {
    var groupBorderPolyline: GMSPolyline?
    var groupPolyline: GMSPolyline?
    var personalBorderPolyline: GMSPolyline?
    var personalPolyline: GMSPolyline?
    var staticMarkers: [GMSMarker] = []
    var riderMarkers: [String: GMSMarker] = [:]
    var riderMarkerSignature: [String: String] = [:]
    var lastStaticSignature: String = ""
    var hasInitializedCamera = false
}

private final class GMSLiveGroupRideMapBridge: NSObject, IosLiveGroupRideMapBridge {
    func createView() -> UIView {
        let mapView = LiveGroupGMSMapView()
        mapView.isBuildingsEnabled = true
        mapView.settings.compassButton = true
        mapView.settings.rotateGestures = true
        mapView.settings.tiltGestures = true
        return mapView
    }

    func updateView(view: UIView, state: LiveGroupMapRenderState) {
        guard let mapView = view as? LiveGroupGMSMapView else { return }

        mapView.isTrafficEnabled = state.isNavigationMode

        // 1. Update static route + start/stop/destination markers only when route changes
        let staticSig = "\(state.start.lat),\(state.start.lng)|\(state.destination.lat),\(state.destination.lng)|\(state.boardingPoints.count)|\(state.groupRoutePoints.count)"
        if mapView.lastStaticSignature != staticSig {
            mapView.lastStaticSignature = staticSig

            mapView.groupBorderPolyline?.map = nil
            mapView.groupPolyline?.map = nil
            if state.groupRoutePoints.count >= 2 {
                let groupPath = makePath(from: state.groupRoutePoints)
                let border = GMSPolyline(path: groupPath)
                border.strokeColor = MapPalette.googleNavBlueBorder.withAlphaComponent(0.45)
                border.strokeWidth = 8
                border.map = mapView
                mapView.groupBorderPolyline = border

                let ribbon = GMSPolyline(path: groupPath)
                ribbon.strokeColor = MapPalette.googleNavBlue.withAlphaComponent(0.60)
                ribbon.strokeWidth = 5
                ribbon.map = mapView
                mapView.groupPolyline = ribbon
            }

            mapView.staticMarkers.forEach { $0.map = nil }
            mapView.staticMarkers.removeAll()

            let startMarker = GMSMarker(position: CLLocationCoordinate2D(latitude: state.start.lat, longitude: state.start.lng))
            startMarker.title = "Start"
            startMarker.icon = GMSMarker.markerImage(with: .systemGreen)
            startMarker.map = mapView
            mapView.staticMarkers.append(startMarker)

            for (idx, bp) in state.boardingPoints.enumerated() {
                let stopMarker = GMSMarker(position: CLLocationCoordinate2D(latitude: bp.lat, longitude: bp.lng))
                stopMarker.title = "Stop #\(idx + 1): \(bp.address)"
                stopMarker.icon = GMSMarker.markerImage(with: .systemOrange)
                stopMarker.map = mapView
                mapView.staticMarkers.append(stopMarker)
            }

            let destMarker = GMSMarker(position: CLLocationCoordinate2D(latitude: state.destination.lat, longitude: state.destination.lng))
            destMarker.title = "Destination"
            destMarker.icon = GMSMarker.markerImage(with: .systemRed)
            destMarker.map = mapView
            mapView.staticMarkers.append(destMarker)
        }

        // 2. Update rider's personal active route ribbon
        mapView.personalBorderPolyline?.map = nil
        mapView.personalPolyline?.map = nil
        if state.personalRoutePoints.count >= 2 {
            let personalPath = makePath(from: state.personalRoutePoints)
            let border = GMSPolyline(path: personalPath)
            border.strokeColor = MapPalette.googleNavBlueBorder
            border.strokeWidth = 9.5
            border.zIndex = 1
            border.map = mapView
            mapView.personalBorderPolyline = border

            let ribbon = GMSPolyline(path: personalPath)
            ribbon.strokeColor = MapPalette.googleNavBlue
            ribbon.strokeWidth = 6.5
            ribbon.zIndex = 2
            ribbon.map = mapView
            mapView.personalPolyline = ribbon
        }

        // 3. Reconcile live rider markers smoothly in-place
        let activeIds = Set(state.liveRiders.map { $0.userId })
        for (userId, marker) in mapView.riderMarkers where !activeIds.contains(userId) {
            marker.map = nil
            mapView.riderMarkers.removeValue(forKey: userId)
            mapView.riderMarkerSignature.removeValue(forKey: userId)
        }

        for rider in state.liveRiders {
            let coord = CLLocationCoordinate2D(latitude: rider.lat, longitude: rider.lng)
            let heading = rider.heading?.doubleValue
                ?? bearingDegrees(
                    fromLat: rider.lat,
                    fromLng: rider.lng,
                    toLat: state.destination.lat,
                    toLng: state.destination.lng
                )
            let speedKmh = max(0, Int((rider.speedMps?.doubleValue ?? 0.0) * 3.6))
            let trimmed = rider.fullName.trimmingCharacters(in: .whitespacesAndNewlines)
            let initial = trimmed.first.map { Character(String($0).uppercased()) } ?? "R"
            let headingBucket = Int(heading / 8.0)
            let iconSig = "\(initial)-\(speedKmh)-\(headingBucket)-\(rider.role == .host)"

            let marker: GMSMarker
            if let existing = mapView.riderMarkers[rider.userId] {
                marker = existing
                marker.position = coord
            } else {
                marker = GMSMarker(position: coord)
                marker.groundAnchor = CGPoint(x: 0.5, y: 0.42)
                marker.zIndex = rider.role == .host ? 10 : 5
                marker.map = mapView
                mapView.riderMarkers[rider.userId] = marker
            }

            marker.title = "\(rider.fullName) (\(rider.role == .host ? "Host" : "Rider"))"
            marker.snippet = "\(speedKmh) km/h · Heading \(Int(heading))°"

            if mapView.riderMarkerSignature[rider.userId] != iconSig {
                mapView.riderMarkerSignature[rider.userId] = iconSig
                marker.icon = buildRiderMarkerImage(
                    initial: initial,
                    speedKmh: speedKmh,
                    headingDegrees: heading,
                    badgeColor: MapPalette.color(for: rider)
                )
            }
        }

        // 4. Camera update: focus tapped rider, or 3D Google Maps navigation look-ahead, or initial center
        if let focus = state.focusOverride {
            let camera = GMSCameraPosition(
                target: CLLocationCoordinate2D(latitude: focus.lat, longitude: focus.lng),
                zoom: 16.0,
                bearing: 0,
                viewingAngle: 0
            )
            mapView.animate(to: camera)
            mapView.hasInitializedCamera = true
        } else if state.followMyLocation, let myLoc = state.myLocation {
            let heading = Double(state.myHeadingDegrees)
            let target = state.isNavigationMode
                ? lookAheadCoordinate(from: myLoc, headingDegrees: heading)
                : CLLocationCoordinate2D(latitude: myLoc.lat, longitude: myLoc.lng)
            let camera = GMSCameraPosition(
                target: target,
                zoom: state.isNavigationMode ? 18.2 : 14.5,
                bearing: state.isNavigationMode ? heading : 0,
                viewingAngle: state.isNavigationMode ? 60 : 0
            )
            if mapView.hasInitializedCamera {
                mapView.animate(to: camera)
            } else {
                mapView.camera = camera
                mapView.hasInitializedCamera = true
            }
        } else if !mapView.hasInitializedCamera {
            let initial = state.myLocation
                ?? state.liveRiders.first.map { GeoPoint(lat: $0.lat, lng: $0.lng) }
                ?? state.start
            mapView.camera = GMSCameraPosition(
                target: CLLocationCoordinate2D(latitude: initial.lat, longitude: initial.lng),
                zoom: state.isNavigationMode ? 18.2 : 13.5,
                bearing: state.isNavigationMode ? Double(state.myHeadingDegrees) : 0,
                viewingAngle: state.isNavigationMode ? 60 : 0
            )
            mapView.hasInitializedCamera = true
        }
    }
}

#endif
