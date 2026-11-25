package com.bikeride.core.maps

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker as OsmMarker
import org.osmdroid.views.overlay.Polygon as OsmPolygon
import org.osmdroid.views.overlay.Polyline as OsmPolyline

internal val CartoVoyagerTileSource = XYTileSource(
    "CartoVoyager",
    0,
    20,
    256,
    "@2x.png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://d.basemaps.cartocdn.com/rastertiles/voyager/",
    ),
    "© OpenStreetMap contributors © CARTO",
)

internal fun hasGoogleMapsApiKey(context: Context): Boolean = runCatching {
    val appInfo = context.packageManager.getApplicationInfo(
        context.packageName,
        PackageManager.GET_META_DATA,
    )
    !appInfo.metaData?.getString("com.google.android.geo.API_KEY").isNullOrBlank()
}.getOrDefault(false)

internal fun ensureOsmConfigured(context: Context) {
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = context.packageName
    cfg.osmdroidBasePath = context.cacheDir.resolve("osmdroid")
    cfg.osmdroidTileCache = context.cacheDir.resolve("osmdroid/tiles")
}

@Composable
actual fun RideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val useGoogleMaps = remember(context) { hasGoogleMapsApiKey(context) }
    val decodedPoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                add(start)
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                add(destination)
            }
        }
    }

    if (!useGoogleMaps) {
        OsmInteractiveMap(
            cameraCenter = start,
            zoom = 11.0,
            start = start,
            destination = destination,
            boardingPoints = boardingPoints,
            routePoints = decodedPoints,
            radiusKm = null,
            onMapTap = null,
            modifier = modifier,
        )
        return
    }

    val startLatLng = remember(start) { LatLng(start.lat, start.lng) }
    val destLatLng = remember(destination) { LatLng(destination.lat, destination.lng) }
    val routeLatLngs = remember(decodedPoints) { decodedPoints.map { LatLng(it.lat, it.lng) } }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(startLatLng, 10f)
    }

    GoogleMap(modifier = modifier, cameraPositionState = cameraState) {
        Marker(state = MarkerState(position = startLatLng), title = "Start")
        boardingPoints.forEachIndexed { idx, bp ->
            Marker(
                state = MarkerState(position = LatLng(bp.lat, bp.lng)),
                title = "Boarding Stop #${idx + 1}",
                snippet = "${bp.address} (${(bp.routeProgressRatio * 100).toInt()}% of route)",
            )
        }
        Marker(state = MarkerState(position = destLatLng), title = "Destination")
        if (routeLatLngs.size >= 2) {
            Polyline(points = routeLatLngs, color = MaterialTheme.colorScheme.primary, width = 10f)
        }
    }
}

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
    val context = LocalContext.current
    val useGoogleMaps = remember(context) { hasGoogleMapsApiKey(context) }
    val decodedPoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                start?.let { add(it) }
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                destination?.let { add(it) }
            }
        }
    }

    if (!useGoogleMaps) {
        OsmInteractiveMap(
            cameraCenter = destination ?: start ?: cameraCenter,
            zoom = 11.5,
            start = start,
            destination = destination,
            boardingPoints = boardingPoints,
            routePoints = decodedPoints,
            radiusKm = null,
            onMapTap = onMapTap,
            modifier = modifier,
        )
        return
    }

    val initialTarget = remember(cameraCenter) { LatLng(cameraCenter.lat, cameraCenter.lng) }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initialTarget, 11f)
    }
    LaunchedEffect(start, destination) {
        val focusPoint = destination ?: start
        if (focusPoint != null) {
            cameraState.animate(
                CameraUpdateFactory.newLatLngZoom(LatLng(focusPoint.lat, focusPoint.lng), 11f)
            )
        }
    }
    val routeLatLngs = remember(decodedPoints) { decodedPoints.map { LatLng(it.lat, it.lng) } }

    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        onMapClick = { latLng -> onMapTap(GeoPoint(lat = latLng.latitude, lng = latLng.longitude)) },
    ) {
        start?.let {
            Marker(
                state = MarkerState(position = LatLng(it.lat, it.lng)),
                title = "Start",
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN),
            )
        }
        boardingPoints.forEachIndexed { idx, bp ->
            Marker(
                state = MarkerState(position = LatLng(bp.lat, bp.lng)),
                title = "Boarding Stop #${idx + 1}",
                snippet = "${bp.address} (${(bp.routeProgressRatio * 100).toInt()}% of route)",
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE),
            )
        }
        destination?.let {
            Marker(
                state = MarkerState(position = LatLng(it.lat, it.lng)),
                title = "Destination",
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED),
            )
        }
        if (routeLatLngs.size >= 2) {
            Polyline(points = routeLatLngs, color = MaterialTheme.colorScheme.primary, width = 10f)
        }
    }
}

@Composable
actual fun SearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val useGoogleMaps = remember(context) { hasGoogleMapsApiKey(context) }
    val zoomLevel = remember(radiusKm) {
        when {
            radiusKm <= 15 -> 11.5
            radiusKm <= 35 -> 10.2
            radiusKm <= 75 -> 9.0
            else -> 8.0
        }
    }

    if (!useGoogleMaps) {
        OsmInteractiveMap(
            cameraCenter = center,
            zoom = zoomLevel,
            start = center,
            destination = null,
            boardingPoints = emptyList(),
            routePoints = emptyList(),
            radiusKm = radiusKm,
            onMapTap = onCenterPicked,
            modifier = modifier,
        )
        return
    }

    val targetLatLng = remember(center) { LatLng(center.lat, center.lng) }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(targetLatLng, zoomLevel.toFloat())
    }
    LaunchedEffect(center, radiusKm) {
        cameraState.animate(CameraUpdateFactory.newLatLngZoom(targetLatLng, zoomLevel.toFloat()))
    }
    val primaryColor = MaterialTheme.colorScheme.primary

    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        onMapClick = { latLng -> onCenterPicked(GeoPoint(lat = latLng.latitude, lng = latLng.longitude)) },
    ) {
        Marker(state = MarkerState(position = targetLatLng), title = "Search Center ($radiusKm km)")
        Circle(
            center = targetLatLng,
            radius = radiusKm * 1000.0,
            fillColor = primaryColor.copy(alpha = 0.16f),
            strokeColor = primaryColor,
            strokeWidth = 4f,
        )
    }
}

/**
 * Zero-key OpenStreetMap renderer used automatically whenever Google Maps API key is unset.
 */
@Composable
private fun OsmInteractiveMap(
    cameraCenter: GeoPoint,
    zoom: Double,
    start: GeoPoint?,
    destination: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    routePoints: List<GeoPoint>,
    radiusKm: Int?,
    onMapTap: ((GeoPoint) -> Unit)?,
    modifier: Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            ensureOsmConfigured(ctx)
            MapView(ctx).apply {
                setTileSource(CartoVoyagerTileSource)
                isTilesScaledToDpi = true
                setMultiTouchControls(true)
                controller.setZoom(zoom)
                controller.setCenter(OsmGeoPoint(cameraCenter.lat, cameraCenter.lng))
            }
        },
        update = { mapView ->
            mapView.overlays.clear()

            if (onMapTap != null) {
                mapView.overlays.add(
                    MapEventsOverlay(
                        object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: OsmGeoPoint?): Boolean {
                                if (p != null) onMapTap(GeoPoint(p.latitude, p.longitude))
                                return true
                            }

                            override fun longPressHelper(p: OsmGeoPoint?): Boolean = false
                        }
                    )
                )
            }

            if (radiusKm != null && start != null) {
                val circle = OsmPolygon(mapView).apply {
                    points = OsmPolygon.pointsAsCircle(
                        OsmGeoPoint(start.lat, start.lng),
                        radiusKm * 1000.0,
                    )
                    fillPaint.color = AndroidColor.argb(42, 224, 82, 22)
                    outlinePaint.color = AndroidColor.rgb(224, 82, 22)
                    outlinePaint.strokeWidth = 4f
                }
                mapView.overlays.add(circle)
                mapView.controller.setZoom(zoom)
                mapView.controller.animateTo(OsmGeoPoint(start.lat, start.lng))
            }

            if (routePoints.size >= 2) {
                val line = OsmPolyline(mapView).apply {
                    setPoints(routePoints.map { OsmGeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.rgb(224, 82, 22)
                    outlinePaint.strokeWidth = 9f
                }
                mapView.overlays.add(line)
            }

            start?.let {
                val m = OsmMarker(mapView).apply {
                    position = OsmGeoPoint(it.lat, it.lng)
                    title = if (radiusKm != null) "Search Center ($radiusKm km)" else "Start"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                mapView.overlays.add(m)
            }

            boardingPoints.forEachIndexed { idx, bp ->
                val m = OsmMarker(mapView).apply {
                    position = OsmGeoPoint(bp.lat, bp.lng)
                    title = "Stop #${idx + 1}: ${bp.address}"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                mapView.overlays.add(m)
            }

            destination?.let {
                val m = OsmMarker(mapView).apply {
                    position = OsmGeoPoint(it.lat, it.lng)
                    title = "Destination"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                mapView.overlays.add(m)
            }

            // Do not force-reset zoom/pan on every recomposition so users can zoom & pan freely
            mapView.invalidate()
        },
    )
}
