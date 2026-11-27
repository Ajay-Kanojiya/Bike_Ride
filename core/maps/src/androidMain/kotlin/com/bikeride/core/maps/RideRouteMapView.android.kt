package com.bikeride.core.maps

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker as OsmMarker
import org.osmdroid.views.overlay.Polygon as OsmPolygon
import org.osmdroid.views.overlay.Polyline as OsmPolyline

/**
 * Free, zero-API-key OpenStreetMap Standard tiles.
 */
internal val FreeOsmTileSource = XYTileSource(
    "OpenStreetMap",
    0,
    19,
    256,
    ".png",
    arrayOf("https://tile.openstreetmap.org/"),
    "© OpenStreetMap contributors",
)

internal fun ensureOsmConfigured(context: Context) {
    val cfg = Configuration.getInstance()
    val basePath = context.cacheDir.resolve("osmdroid").apply { mkdirs() }
    val tileCache = basePath.resolve("tiles").apply { mkdirs() }
    cfg.userAgentValue = "BikeRideApp/1.0 (${context.packageName})"
    cfg.osmdroidBasePath = basePath
    cfg.osmdroidTileCache = tileCache
}

@Composable
actual fun RideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
) {
    val decodedPoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                add(start)
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                add(destination)
            }
        }
    }
    val midpoint = remember(start, destination) {
        GeoPoint(
            lat = (start.lat + destination.lat) / 2.0,
            lng = (start.lng + destination.lng) / 2.0,
        )
    }

    OsmInteractiveMap(
        cameraCenter = midpoint,
        zoom = 11.0,
        start = start,
        destination = destination,
        boardingPoints = boardingPoints,
        routePoints = decodedPoints,
        radiusKm = null,
        onMapTap = null,
        modifier = modifier,
    )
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
    val decodedPoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                start?.let { add(it) }
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                destination?.let { add(it) }
            }
        }
    }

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
}

@Composable
actual fun SearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier,
) {
    val zoomLevel = remember(radiusKm) {
        when {
            radiusKm <= 15 -> 11.5
            radiusKm <= 35 -> 10.2
            radiusKm <= 75 -> 9.0
            else -> 8.0
        }
    }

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
}

/**
 * Free OpenStreetMap renderer using OSMDroid + CARTO Voyager tiles (zero API key / zero billing).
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
    val context = LocalContext.current
    val mapView = remember(context) {
        ensureOsmConfigured(context)
        MapView(context).apply {
            setTileSource(FreeOsmTileSource)
            isTilesScaledToDpi = true
            setMultiTouchControls(true)
            controller.setZoom(zoom)
            controller.setCenter(OsmGeoPoint(cameraCenter.lat, cameraCenter.lng))
        }
    }

    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { mapView },
        update = { view ->
            view.overlays.clear()

            if (onMapTap != null) {
                view.overlays.add(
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
                val circle = OsmPolygon(view).apply {
                    points = OsmPolygon.pointsAsCircle(
                        OsmGeoPoint(start.lat, start.lng),
                        radiusKm * 1000.0,
                    )
                    fillPaint.color = AndroidColor.argb(42, 224, 79, 22)
                    outlinePaint.color = AndroidColor.rgb(224, 79, 22)
                    outlinePaint.strokeWidth = 4f
                }
                view.overlays.add(circle)
                view.controller.setZoom(zoom)
                view.controller.animateTo(OsmGeoPoint(start.lat, start.lng))
            }

            if (routePoints.size >= 2) {
                val line = OsmPolyline(view).apply {
                    setPoints(routePoints.map { OsmGeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.rgb(224, 79, 22)
                    outlinePaint.strokeWidth = 9f
                }
                view.overlays.add(line)
            }

            start?.let {
                val m = OsmMarker(view).apply {
                    position = OsmGeoPoint(it.lat, it.lng)
                    title = if (radiusKm != null) "Search Center ($radiusKm km)" else "Start"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                view.overlays.add(m)
            }

            boardingPoints.forEachIndexed { idx, bp ->
                val m = OsmMarker(view).apply {
                    position = OsmGeoPoint(bp.lat, bp.lng)
                    title = "Stop #${idx + 1}: ${bp.address}"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                view.overlays.add(m)
            }

            destination?.let {
                val m = OsmMarker(view).apply {
                    position = OsmGeoPoint(it.lat, it.lng)
                    title = "Destination"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                view.overlays.add(m)
            }

            view.invalidate()
        },
    )
}
