package com.bikeride.core.maps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.RiderLiveLocation
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKCoordinateRegionMakeWithDistance
import platform.MapKit.MKMapView
import platform.MapKit.MKPointAnnotation
import platform.UIKit.UIView

/**
 * Snapshot passed to the Swift `GMSMapView` bridge on every recomposition so live
 * navigation camera, polylines, and rider pins update smoothly without recreating the map.
 */
data class LiveGroupMapRenderState(
    val start: GeoPoint,
    val destination: GeoPoint,
    val boardingPoints: List<BoardingPoint>,
    val groupRoutePoints: List<GeoPoint>,
    val personalRoutePoints: List<GeoPoint>,
    val liveRiders: List<RiderLiveLocation>,
    val myLocation: GeoPoint?,
    val focusOverride: GeoPoint?,
    val myHeadingDegrees: Float,
    val isNavigationMode: Boolean,
    val followMyLocation: Boolean,
)

interface IosRouteMapBridge {
    fun createView(): UIView
    fun updateView(
        view: UIView,
        start: GeoPoint,
        destination: GeoPoint,
        boardingPoints: List<BoardingPoint>,
        routePoints: List<GeoPoint>,
    )
}

interface IosInteractiveRoutePickerBridge {
    fun createView(onMapTap: (GeoPoint) -> Unit): UIView
    fun updateView(
        view: UIView,
        cameraCenter: GeoPoint,
        start: GeoPoint?,
        destination: GeoPoint?,
        boardingPoints: List<BoardingPoint>,
        routePoints: List<GeoPoint>,
    )
}

interface IosSearchAreaMapBridge {
    fun createView(onCenterPicked: (GeoPoint) -> Unit): UIView
    fun updateView(
        view: UIView,
        center: GeoPoint,
        radiusKm: Int,
    )
}

interface IosLiveGroupRideMapBridge {
    fun createView(): UIView
    fun updateView(
        view: UIView,
        state: LiveGroupMapRenderState,
    )
}

/**
 * Bridges registered in Swift (`GoogleMapsIosBridge.swift` / `iOSApp.swift`) returning
 * configured `GMSMapView` instances so iOS renders the native Google Maps iOS SDK
 * inside Compose Multiplatform with smooth incremental updates.
 */
object IosGoogleMapRegistry {
    var routeMapBridge: IosRouteMapBridge? = null
    var interactivePickerBridge: IosInteractiveRoutePickerBridge? = null
    var searchAreaBridge: IosSearchAreaMapBridge? = null
    var liveGroupMapBridge: IosLiveGroupRideMapBridge? = null
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun RideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
) {
    val bridge = IosGoogleMapRegistry.routeMapBridge
    val routePoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                add(start)
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                add(destination)
            }
        }
    }

    if (bridge != null) {
        UIKitView(
            modifier = modifier,
            factory = { bridge.createView() },
            update = { view ->
                bridge.updateView(
                    view = view,
                    start = start,
                    destination = destination,
                    boardingPoints = boardingPoints,
                    routePoints = routePoints,
                )
            },
        )
    } else {
        // Free built-in Apple MapKit fallback (zero API key / zero billing)
        UIKitView(
            modifier = modifier,
            factory = {
                MKMapView().apply {
                    showsCompass = true
                    showsBuildings = true
                }
            },
            update = { mapView ->
                mapView.removeAnnotations(mapView.annotations)
                mapView.addAnnotation(
                    MKPointAnnotation().apply {
                        setCoordinate(CLLocationCoordinate2DMake(start.lat, start.lng))
                        setTitle("Start")
                    }
                )
                boardingPoints.forEachIndexed { idx, bp ->
                    mapView.addAnnotation(
                        MKPointAnnotation().apply {
                            setCoordinate(CLLocationCoordinate2DMake(bp.lat, bp.lng))
                            setTitle("Stop #${idx + 1}")
                            setSubtitle(bp.address)
                        }
                    )
                }
                mapView.addAnnotation(
                    MKPointAnnotation().apply {
                        setCoordinate(CLLocationCoordinate2DMake(destination.lat, destination.lng))
                        setTitle("Destination")
                    }
                )
                val midLat = (start.lat + destination.lat) / 2.0
                val midLng = (start.lng + destination.lng) / 2.0
                mapView.setRegion(
                    MKCoordinateRegionMakeWithDistance(
                        CLLocationCoordinate2DMake(midLat, midLng),
                        15_000.0,
                        15_000.0,
                    ),
                    animated = true,
                )
            },
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun InteractiveRoutePickerMap(
    cameraCenter: GeoPoint,
    start: GeoPoint?,
    destination: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    onMapTap: (GeoPoint) -> Unit,
    modifier: Modifier,
) {
    val bridge = IosGoogleMapRegistry.interactivePickerBridge
    val latestOnMapTap = rememberUpdatedState(onMapTap)
    val routePoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                if (start != null) add(start)
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                if (destination != null) add(destination)
            }
        }
    }

    if (bridge != null) {
        UIKitView(
            modifier = modifier,
            factory = { bridge.createView { point -> latestOnMapTap.value(point) } },
            update = { view ->
                bridge.updateView(
                    view = view,
                    cameraCenter = cameraCenter,
                    start = start,
                    destination = destination,
                    boardingPoints = boardingPoints,
                    routePoints = routePoints,
                )
            },
        )
    } else {
        UIKitView(
            modifier = modifier,
            factory = {
                MKMapView().apply {
                    showsCompass = true
                    showsBuildings = true
                    setRegion(
                        MKCoordinateRegionMakeWithDistance(
                            CLLocationCoordinate2DMake(cameraCenter.lat, cameraCenter.lng),
                            12_000.0,
                            12_000.0,
                        ),
                        animated = false,
                    )
                }
            },
            update = { mapView ->
                mapView.removeAnnotations(mapView.annotations)
                start?.let {
                    mapView.addAnnotation(
                        MKPointAnnotation().apply {
                            setCoordinate(CLLocationCoordinate2DMake(it.lat, it.lng))
                            setTitle("Start")
                        }
                    )
                }
                boardingPoints.forEachIndexed { idx, bp ->
                    mapView.addAnnotation(
                        MKPointAnnotation().apply {
                            setCoordinate(CLLocationCoordinate2DMake(bp.lat, bp.lng))
                            setTitle("Stop #${idx + 1}")
                            setSubtitle(bp.address)
                        }
                    )
                }
                destination?.let {
                    mapView.addAnnotation(
                        MKPointAnnotation().apply {
                            setCoordinate(CLLocationCoordinate2DMake(it.lat, it.lng))
                            setTitle("Destination")
                        }
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun SearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier,
) {
    val bridge = IosGoogleMapRegistry.searchAreaBridge
    val latestOnCenterPicked = rememberUpdatedState(onCenterPicked)

    if (bridge != null) {
        UIKitView(
            modifier = modifier,
            factory = { bridge.createView { point -> latestOnCenterPicked.value(point) } },
            update = { view ->
                bridge.updateView(
                    view = view,
                    center = center,
                    radiusKm = radiusKm,
                )
            },
        )
    } else {
        UIKitView(
            modifier = modifier,
            factory = {
                MKMapView().apply {
                    showsCompass = true
                }
            },
            update = { mapView ->
                mapView.removeAnnotations(mapView.annotations)
                mapView.addAnnotation(
                    MKPointAnnotation().apply {
                        setCoordinate(CLLocationCoordinate2DMake(center.lat, center.lng))
                        setTitle("Search Center ($radiusKm km)")
                    }
                )
                val spanMeters = (radiusKm * 2_200.0).coerceAtLeast(5_000.0)
                mapView.setRegion(
                    MKCoordinateRegionMakeWithDistance(
                        CLLocationCoordinate2DMake(center.lat, center.lng),
                        spanMeters,
                        spanMeters,
                    ),
                    animated = true,
                )
            },
        )
    }
}
