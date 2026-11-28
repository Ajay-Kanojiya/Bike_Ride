package com.bikeride.core.maps

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.RiderLiveLocation

/**
 * Shared Google Encoded Polyline decoder used by both Android & iOS map renderers.
 */
object PolylineDecoder {
    fun decode(encoded: String): List<GeoPoint> {
        if (encoded.isBlank()) return emptyList()
        val points = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0
        var lng = 0

        while (index < encoded.length) {
            var shift = 0
            var result = 0
            var byte: Int
            do {
                byte = encoded[index++].code - 63
                result = result or ((byte and 0x1f) shl shift)
                shift += 5
            } while (byte >= 0x20 && index < encoded.length)
            lat += if (result and 1 != 0) (result shr 1).inv() else (result shr 1)

            shift = 0
            result = 0
            do {
                if (index >= encoded.length) break
                byte = encoded[index++].code - 63
                result = result or ((byte and 0x1f) shl shift)
                shift += 5
            } while (byte >= 0x20 && index < encoded.length)
            lng += if (result and 1 != 0) (result shr 1).inv() else (result shr 1)

            points.add(GeoPoint(lat = lat / 1E5, lng = lng / 1E5))
        }
        return points
    }
}

@Composable
expect fun RideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier = Modifier,
)

/**
 * Static, non-interactive route thumbnail for list cards. Fits the whole route in view;
 * the caller handles taps (e.g. opening ride detail). [compact] draws small start/destination
 * pins only, for tiny thumbnails.
 */
@Composable
expect fun RideRoutePreviewMap(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
)

/**
 * Interactive map picker for Host Ride allowing riders to tap directly on the map
 * to place Start, Destination, and Mid-Route Boarding Points.
 */
@Composable
expect fun InteractiveRoutePickerMap(
    cameraCenter: GeoPoint,
    start: GeoPoint?,
    destination: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    onMapTap: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
    /** When set, the camera moves here (closer zoom) — e.g. a "my location" button. */
    cameraFocus: GeoPoint? = null,
    /** Bump to re-focus [cameraFocus] even if the point hasn't changed. */
    cameraFocusToken: Int = 0,
)

/**
 * Interactive map for Home discovery allowing riders to tap any area and visualize
 * the live search radius circle (default 30 km, resizable).
 */
@Composable
expect fun SearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
)

/**
 * Live group ride map displaying the ride route alongside real-time pins for all
 * approved riders in the group.
 */
@Composable
expect fun LiveGroupRideMap(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    personalRoutePolyline: String = "",
    liveRiders: List<RiderLiveLocation>,
    myLocation: GeoPoint? = null,
    focusOverride: GeoPoint? = null,
    myHeadingDegrees: Float = 0f,
    isNavigationMode: Boolean = false,
    followMyLocation: Boolean = true,
    modifier: Modifier = Modifier,
    useMph: Boolean = false,
    navigationZoom: Double? = null,
    /** Called when the user drags the map, so callers can stop auto-follow and offer "Re-center". */
    onUserPan: () -> Unit = {},
)

/**
 * Renders a scannable QR code for the ride invite payload (`bikeride://join/<CODE>`).
 */
@Composable
expect fun InviteQrCode(
    content: String,
    modifier: Modifier = Modifier,
)
