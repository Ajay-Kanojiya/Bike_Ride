package com.bikeride.core.maps

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.MapLayer
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.RiderLiveLocation
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.MapTileIndex
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker as OsmMarker
import org.osmdroid.views.overlay.Polygon as OsmPolygon
import org.osmdroid.views.overlay.Polyline as OsmPolyline

// OpenStreetMap fallback renderer (osmdroid): used automatically when Google Maps isn't available
// (no key / no Play services / key rejected). Keeps the same markers, layers and camera behaviour.

private const val NAV_PUCK_OFFSET_FRACTION = 0.25
private const val DEFAULT_NAV_ZOOM = 17.5
private const val NAV_CAMERA_ANIMATION_MS = 900L

private val OsmStandardTiles = XYTileSource(
    "OpenStreetMap", 0, 19, 256, ".png", arrayOf("https://tile.openstreetmap.org/"), "© OpenStreetMap contributors",
)

/** Esri World Imagery (satellite); its URL order is z/y/x, so the URL is built by hand. */
private val OsmSatelliteTiles = object : OnlineTileSourceBase(
    "EsriWorldImagery", 0, 19, 256, "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
    "Imagery © Esri, Maxar, Earthstar Geographics",
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        "${baseUrl}${MapTileIndex.getZoom(pMapTileIndex)}/${MapTileIndex.getY(pMapTileIndex)}/${MapTileIndex.getX(pMapTileIndex)}"
}

private val OsmTerrainTiles = XYTileSource(
    "OpenTopoMap", 0, 17, 256, ".png",
    arrayOf("https://a.tile.opentopomap.org/", "https://b.tile.opentopomap.org/", "https://c.tile.opentopomap.org/"),
    "© OpenStreetMap contributors, SRTM | © OpenTopoMap (CC-BY-SA)",
)

/** Inverts and desaturates light street tiles into a muted dark basemap for dark mode. */
private val OsmDarkFilter = ColorMatrixColorFilter(
    ColorMatrix(
        floatArrayOf(
            -0.75f, 0f, 0f, 0f, 220f,
            0f, -0.75f, 0f, 0f, 220f,
            0f, 0f, -0.75f, 0f, 225f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ).apply { postConcat(ColorMatrix().apply { setSaturation(0.25f) }) },
)

private fun ensureOsmConfigured(context: Context) {
    val cfg = Configuration.getInstance()
    val basePath = context.cacheDir.resolve("osmdroid").apply { mkdirs() }
    cfg.userAgentValue = "BikeRideApp/1.0 (${context.packageName})"
    cfg.osmdroidBasePath = basePath
    cfg.osmdroidTileCache = basePath.resolve("tiles").apply { mkdirs() }
}

private fun MapView.applyLayer(layer: MapLayer, dark: Boolean) {
    val source = when (layer) {
        MapLayer.STANDARD -> OsmStandardTiles
        MapLayer.SATELLITE -> OsmSatelliteTiles
        MapLayer.TERRAIN -> OsmTerrainTiles
    }
    if (tileProvider.tileSource.name() != source.name()) setTileSource(source)
    overlayManager.tilesOverlay.setColorFilter(if (dark && layer == MapLayer.STANDARD) OsmDarkFilter else null)
}

private fun newOsmMapView(context: Context, center: GeoPoint, zoom: Double, interactive: Boolean): MapView {
    ensureOsmConfigured(context)
    return MapView(context).apply {
        setTileSource(OsmStandardTiles)
        isTilesScaledToDpi = true
        setMultiTouchControls(interactive)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        controller.setZoom(zoom)
        controller.setCenter(OsmGeoPoint(center.lat, center.lng))
        if (!interactive) {
            isClickable = false
            // Thumbnail only: swallow touches so the map never pans inside a scrolling list.
            setOnTouchListener { _, _ -> true }
        }
    }
}

private class OsmIcons(context: Context) {
    private val res = context.resources
    val start: Drawable = BitmapDrawable(res, MapMarkerIcons.pin(context, MapsGreen))
    val destination: Drawable = BitmapDrawable(res, MapMarkerIcons.flag(context))
    val stop: Drawable = BitmapDrawable(res, MapMarkerIcons.pin(context, MapsAmber, sizeDp = 24f))
    val center: Drawable = BitmapDrawable(res, MapMarkerIcons.dot(context, MapsBlue))
    val smallStart: Drawable = BitmapDrawable(res, MapMarkerIcons.pin(context, MapsGreen, sizeDp = 16f))
    val smallDestination: Drawable = BitmapDrawable(res, MapMarkerIcons.flag(context, sizeDp = 18f))
}

private fun MapView.addPin(point: GeoPoint, icon: Drawable, title: String, centerAnchor: Boolean = false) {
    overlays.add(
        OsmMarker(this).apply {
            position = OsmGeoPoint(point.lat, point.lng)
            this.icon = icon
            this.title = title
            setAnchor(OsmMarker.ANCHOR_CENTER, if (centerAnchor) OsmMarker.ANCHOR_CENTER else OsmMarker.ANCHOR_BOTTOM)
        },
    )
}

private fun MapView.addRoute(points: List<GeoPoint>, compact: Boolean = false) {
    if (points.size < 2) return
    val osm = points.map { OsmGeoPoint(it.lat, it.lng) }
    overlays.add(OsmPolyline(this).apply {
        setPoints(osm)
        outlinePaint.color = AndroidColor.rgb(13, 71, 161)
        outlinePaint.strokeWidth = if (compact) 6f else 14f
        outlinePaint.strokeCap = Paint.Cap.ROUND
    })
    overlays.add(OsmPolyline(this).apply {
        setPoints(osm)
        outlinePaint.color = MapsBlue
        outlinePaint.strokeWidth = if (compact) 4f else 9f
        outlinePaint.strokeCap = Paint.Cap.ROUND
    })
}

private fun MapView.fitTo(points: List<GeoPoint>, borderPx: Int) {
    if (points.size < 2) return
    val box = BoundingBox.fromGeoPoints(points.map { OsmGeoPoint(it.lat, it.lng) })
    if (width > 0 && height > 0) zoomToBoundingBox(box, false, borderPx) else post { zoomToBoundingBox(box, false, borderPx) }
}

private fun routePoints(encoded: String, start: GeoPoint?, stops: List<BoardingPoint>, dest: GeoPoint?): List<GeoPoint> =
    PolylineDecoder.decode(encoded).ifEmpty {
        buildList {
            start?.let { add(it) }
            stops.forEach { add(GeoPoint(it.lat, it.lng)) }
            dest?.let { add(it) }
        }
    }

/** Shared interactive OSM map: pins, route, optional radius circle, tap handler and a keyed camera. */
@Composable
private fun OsmInteractiveMap(
    cameraCenter: GeoPoint,
    zoom: Double,
    start: GeoPoint?,
    destination: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    points: List<GeoPoint>,
    radiusKm: Int?,
    onMapTap: ((GeoPoint) -> Unit)?,
    modifier: Modifier,
    cameraToken: Int = 0,
) {
    val context = LocalContext.current
    val dark = isDarkMap()
    val layer = LocalMapLayer.current
    val icons = remember(context) { OsmIcons(context) }
    val currentOnMapTap = rememberUpdatedState(onMapTap)
    val cameraKey = remember { arrayOfNulls<Any>(1) }
    val mapView = remember(context) { newOsmMapView(context, cameraCenter, zoom, interactive = true) }
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onPause() }
    }
    AndroidView(
        modifier = modifier.clipToBounds(),
        factory = { mapView },
        update = { view ->
            view.applyLayer(layer, dark)
            val key = listOf(cameraCenter, zoom, cameraToken)
            if (cameraKey[0] != key) {
                val first = cameraKey[0] == null
                cameraKey[0] = key
                view.controller.setZoom(zoom)
                val target = OsmGeoPoint(cameraCenter.lat, cameraCenter.lng)
                if (first) view.controller.setCenter(target) else view.controller.animateTo(target)
            }
            view.overlays.clear()
            if (onMapTap != null) {
                view.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: OsmGeoPoint?): Boolean {
                        if (p != null) currentOnMapTap.value?.invoke(GeoPoint(p.latitude, p.longitude))
                        return true
                    }

                    override fun longPressHelper(p: OsmGeoPoint?): Boolean = false
                }))
            }
            if (radiusKm != null && start != null) {
                view.overlays.add(OsmPolygon(view).apply {
                    setPoints(OsmPolygon.pointsAsCircle(OsmGeoPoint(start.lat, start.lng), radiusKm * 1000.0))
                    fillPaint.color = AndroidColor.argb(28, 26, 115, 232)
                    outlinePaint.color = AndroidColor.argb(200, 26, 115, 232)
                    outlinePaint.strokeWidth = 3f
                    setOnClickListener { _, _, _ -> false }
                })
            }
            view.addRoute(points)
            boardingPoints.forEachIndexed { idx, bp -> view.addPin(GeoPoint(bp.lat, bp.lng), icons.stop, "Stop #${idx + 1}") }
            start?.let {
                if (radiusKm != null) view.addPin(it, icons.center, "Search center ($radiusKm km)", centerAnchor = true)
                else view.addPin(it, icons.start, "Start")
            }
            destination?.let { view.addPin(it, icons.destination, "Destination") }
            view.invalidate()
        },
    )
}

@Composable
internal fun OsmRideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
) {
    val points = remember(encodedPolyline, start, destination, boardingPoints) {
        routePoints(encodedPolyline, start, boardingPoints, destination)
    }
    val midpoint = remember(start, destination) { GeoPoint((start.lat + destination.lat) / 2, (start.lng + destination.lng) / 2) }
    OsmInteractiveMap(midpoint, 11.0, start, destination, boardingPoints, points, null, null, modifier)
}

@Composable
internal fun OsmRideRoutePreviewMap(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
    compact: Boolean,
) {
    val context = LocalContext.current
    val dark = isDarkMap()
    val icons = remember(context) { OsmIcons(context) }
    val points = remember(encodedPolyline, start, destination, boardingPoints) {
        routePoints(encodedPolyline, start, boardingPoints, destination)
    }
    val mapView = remember(context) { newOsmMapView(context, start, 10.0, interactive = false) }
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onDetach() }
    }
    AndroidView(
        modifier = modifier.clipToBounds(),
        factory = { mapView },
        update = { view ->
            view.overlayManager.tilesOverlay.setColorFilter(if (dark) OsmDarkFilter else null)
            view.overlays.clear()
            view.addRoute(points, compact)
            if (compact) {
                view.addPin(start, icons.smallStart, "Start")
                view.addPin(destination, icons.smallDestination, "Destination")
            } else {
                boardingPoints.forEach { view.addPin(GeoPoint(it.lat, it.lng), icons.stop, "Stop") }
                view.addPin(start, icons.start, "Start")
                view.addPin(destination, icons.destination, "Destination")
            }
            val density = context.resources.displayMetrics.density
            view.fitTo(points, ((if (compact) 10 else 28) * density).toInt())
            view.invalidate()
        },
    )
}

@Composable
internal fun OsmInteractiveRoutePickerMap(
    cameraCenter: GeoPoint,
    start: GeoPoint?,
    destination: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    onMapTap: (GeoPoint) -> Unit,
    modifier: Modifier,
    cameraFocus: GeoPoint?,
    cameraFocusToken: Int,
) {
    val points = remember(encodedPolyline, start, destination, boardingPoints) {
        if (encodedPolyline.isBlank() && (start == null || destination == null)) emptyList()
        else routePoints(encodedPolyline, start, boardingPoints, destination)
    }
    OsmInteractiveMap(
        cameraCenter = cameraFocus ?: destination ?: start ?: cameraCenter,
        zoom = if (cameraFocus != null) 15.5 else 11.5,
        start = start,
        destination = destination,
        boardingPoints = boardingPoints,
        points = points,
        radiusKm = null,
        onMapTap = onMapTap,
        modifier = modifier,
        cameraToken = cameraFocusToken,
    )
}

@Composable
internal fun OsmSearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier,
) {
    val zoom = when {
        radiusKm <= 15 -> 10.5
        radiusKm <= 35 -> 9.3
        radiusKm <= 75 -> 8.3
        else -> 7.3
    }
    OsmInteractiveMap(center, zoom, center, null, emptyList(), emptyList(), radiusKm, onCenterPicked, modifier)
}

@Composable
internal fun OsmLiveGroupRideMap(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    personalRoutePolyline: String,
    liveRiders: List<RiderLiveLocation>,
    myLocation: GeoPoint?,
    focusOverride: GeoPoint?,
    myHeadingDegrees: Float,
    isNavigationMode: Boolean,
    followMyLocation: Boolean,
    modifier: Modifier,
    useMph: Boolean,
    navigationZoom: Double?,
    onUserPan: () -> Unit,
) {
    val context = LocalContext.current
    val layer = LocalMapLayer.current
    val icons = remember(context) { OsmIcons(context) }
    val latestOnUserPan = rememberUpdatedState(onUserPan)
    val groupRoute = remember(encodedPolyline, start, destination, boardingPoints) {
        routePoints(encodedPolyline, start, boardingPoints, destination)
    }
    val personalRoute = remember(personalRoutePolyline, myLocation, destination) {
        PolylineDecoder.decode(personalRoutePolyline).ifEmpty { if (myLocation != null) listOf(myLocation, destination) else emptyList() }
    }
    val initialCenter = myLocation ?: liveRiders.firstOrNull()?.let { GeoPoint(it.lat, it.lng) } ?: start
    val mapView = remember(context) {
        newOsmMapView(context, initialCenter, if (isNavigationMode) DEFAULT_NAV_ZOOM else 13.5, interactive = true)
    }
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onPause() }
    }
    AndroidView(
        // Rotated navigation-mode tiles overdraw their bounds; clip so the turn banner stays visible.
        modifier = modifier
            .clipToBounds()
            // Observe (never consume) touches: a drag beyond touch slop means the rider is exploring the map.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: continue
                        val origin = down.position
                        var reported = false
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            if (!reported && (change.position - origin).getDistance() > viewConfiguration.touchSlop) {
                                reported = true
                                latestOnUserPan.value()
                            }
                        }
                    }
                }
            },
        factory = { mapView },
        update = { view ->
            view.applyLayer(layer, dark = false)
            view.overlays.clear()
            if (groupRoute.size >= 2) {
                val pts = groupRoute.map { OsmGeoPoint(it.lat, it.lng) }
                view.overlays.add(OsmPolyline(view).apply {
                    setPoints(pts)
                    outlinePaint.color = AndroidColor.argb(120, 13, 71, 161)
                    outlinePaint.strokeWidth = 18f
                })
                view.overlays.add(OsmPolyline(view).apply {
                    setPoints(pts)
                    outlinePaint.color = AndroidColor.argb(170, 26, 115, 232)
                    outlinePaint.strokeWidth = 12f
                })
            }
            if (personalRoute.size >= 2) {
                val pts = personalRoute.map { OsmGeoPoint(it.lat, it.lng) }
                view.overlays.add(OsmPolyline(view).apply {
                    setPoints(pts)
                    outlinePaint.color = AndroidColor.rgb(13, 71, 161)
                    outlinePaint.strokeWidth = 22f
                })
                view.overlays.add(OsmPolyline(view).apply {
                    setPoints(pts)
                    outlinePaint.color = MapsBlue
                    outlinePaint.strokeWidth = 15f
                })
            }
            view.addPin(start, icons.start, "Start")
            boardingPoints.forEachIndexed { idx, bp -> view.addPin(GeoPoint(bp.lat, bp.lng), icons.stop, "Stop #${idx + 1}") }
            view.addPin(destination, icons.destination, "Destination")
            liveRiders.forEach { rider ->
                val heading = rider.heading?.toFloat() ?: bearingDegrees(rider.lat, rider.lng, destination.lat, destination.lng)
                val mps = (rider.speedMps ?: 0.0).coerceAtLeast(0.0)
                val speedText = if (useMph) "${(mps * 2.236936).toInt()} mph" else "${(mps * 3.6).toInt()} km/h"
                val bmp = buildRiderMarkerBitmap(riderBadgeLabel(rider), speedText, heading, riderColorInt(rider))
                view.overlays.add(OsmMarker(view).apply {
                    position = OsmGeoPoint(rider.lat, rider.lng)
                    title = "${rider.fullName} (${if (rider.role == ParticipantRole.HOST) "Host" else "Rider"})"
                    snippet = "$speedText · Heading ${heading.toInt()}°"
                    icon = BitmapDrawable(view.resources, bmp)
                    setAnchor(0.5f, 0.42f)
                })
            }
            if (focusOverride != null) {
                view.setMapCenterOffset(0, 0)
                view.mapOrientation = 0f
                view.controller.setZoom(16.0)
                view.controller.animateTo(OsmGeoPoint(focusOverride.lat, focusOverride.lng))
            } else if (followMyLocation && myLocation != null) {
                val here = OsmGeoPoint(myLocation.lat, myLocation.lng)
                if (isNavigationMode) {
                    // Keep the rider low on screen to show more road ahead; zoom & rotation glide together.
                    view.setMapCenterOffset(0, (view.height * NAV_PUCK_OFFSET_FRACTION).toInt())
                    view.controller.animateTo(here, navigationZoom ?: DEFAULT_NAV_ZOOM, NAV_CAMERA_ANIMATION_MS, -myHeadingDegrees)
                } else {
                    view.setMapCenterOffset(0, 0)
                    view.mapOrientation = 0f
                    view.controller.setZoom(14.5)
                    view.controller.animateTo(here)
                }
            }
            view.invalidate()
        },
    )
}
