package com.bikeride.core.maps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.MapLayer
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState

internal const val MapsBlue = 0xFF1A73E8.toInt()
internal const val MapsRed = 0xFFEA4335.toInt()
internal const val MapsGreen = 0xFF188038.toInt()
internal const val MapsAmber = 0xFFF9AB00.toInt()

internal val RouteBlue = Color(0xFF1A73E8)
internal val RouteCasing = Color(0xFF0D47A1)
private const val FIT_PADDING_PX = 96
private const val THUMB_FIT_PADDING_PX = 24

internal fun GeoPoint.toLatLng() = LatLng(lat, lng)

@Composable
internal fun isDarkMap(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * Google map settings shared by every map: the rider's chosen layer (Standard / Satellite with labels /
 * Terrain), live traffic where it helps riding decisions, and a night style for the standard map in dark mode.
 */
@Composable
internal fun rememberMapProperties(showTraffic: Boolean): MapProperties {
    val layer = LocalMapLayer.current
    val dark = isDarkMap()
    return remember(layer, dark, showTraffic) {
        MapProperties(
            mapType = when (layer) {
                MapLayer.STANDARD -> MapType.NORMAL
                MapLayer.SATELLITE -> MapType.HYBRID
                MapLayer.TERRAIN -> MapType.TERRAIN
            },
            isTrafficEnabled = showTraffic,
            isBuildingEnabled = true,
            mapStyleOptions = if (dark && layer == MapLayer.STANDARD) MapStyleOptions(NIGHT_STYLE_JSON) else null,
        )
    }
}

/** Google Maps–style marker icons, created once the Maps SDK is initialised. */
internal class MarkerIcons(context: Context) {
    init {
        MapsInitializer.initialize(context)
    }

    val start: BitmapDescriptor = MapMarkerIcons.pin(context, MapsGreen).toDescriptor()
    val destination: BitmapDescriptor = MapMarkerIcons.flag(context).toDescriptor()
    val stop: BitmapDescriptor = MapMarkerIcons.pin(context, MapsAmber, sizeDp = 24f).toDescriptor()
    val center: BitmapDescriptor = MapMarkerIcons.dot(context, MapsBlue).toDescriptor()
    val smallStart: BitmapDescriptor = MapMarkerIcons.pin(context, MapsGreen, sizeDp = 16f).toDescriptor()
    val smallDestination: BitmapDescriptor = MapMarkerIcons.flag(context, sizeDp = 18f).toDescriptor()
}

@Composable
internal fun rememberMarkerIcons(): MarkerIcons {
    val context = LocalContext.current
    return remember(context) { MarkerIcons(context) }
}

internal fun Bitmap.toDescriptor(): BitmapDescriptor = BitmapDescriptorFactory.fromBitmap(this)

/** Marker bitmaps drawn at runtime (no image assets needed). */
internal object MapMarkerIcons {
    /** Destination marker: red pin carrying a white flag, matching the ride progress bar's finish flag. */
    fun flag(context: Context, color: Int = MapsRed, sizeDp: Float = 34f): Bitmap {
        val bmp = pin(context, color, sizeDp, withDot = false)
        val density = context.resources.displayMetrics.density
        val r = bmp.width / 2f - density
        val cy = r + density
        val poleX = bmp.width / 2f - r * 0.3f
        val top = cy - r * 0.52f
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = AndroidColor.WHITE }
        Canvas(bmp).apply {
            drawRect(poleX - r * 0.06f, top, poleX + r * 0.06f, cy + r * 0.55f, white)
            drawPath(
                Path().apply {
                    moveTo(poleX, top)
                    lineTo(poleX + r * 0.78f, top + r * 0.27f)
                    lineTo(poleX, top + r * 0.6f)
                    close()
                },
                white,
            )
        }
        return bmp
    }

    fun pin(context: Context, color: Int, sizeDp: Float = 30f, withDot: Boolean = true): Bitmap {
        val density = context.resources.displayMetrics.density
        val w = (sizeDp * density).toInt()
        val h = (w * 1.35f).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = w / 2f - density
        val cx = w / 2f
        val path = Path().apply {
            addCircle(cx, r + density, r, Path.Direction.CW)
            moveTo(cx - r * 0.62f, r + density + r * 0.78f)
            lineTo(cx, h.toFloat() - density)
            lineTo(cx + r * 0.62f, r + density + r * 0.78f)
            close()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            setShadowLayer(3f * density, 0f, density, AndroidColor.argb(70, 0, 0, 0))
        }
        c.drawPath(path, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
            this.color = AndroidColor.argb(60, 0, 0, 0)
        }
        c.drawPath(path, stroke)
        if (withDot) {
            c.drawCircle(cx, r + density, r * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = AndroidColor.WHITE })
        }
        return bmp
    }

    fun dot(context: Context, color: Int, sizeDp: Float = 18f): Bitmap {
        val density = context.resources.displayMetrics.density
        val s = (sizeDp * density).toInt()
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = s / 2f
        c.drawCircle(cx, cx, cx - density, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = AndroidColor.WHITE
            setShadowLayer(2f * density, 0f, density * 0.5f, AndroidColor.argb(80, 0, 0, 0))
        })
        c.drawCircle(cx, cx, cx - 3.5f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        return bmp
    }
}

private fun routeOrStraightLine(
    encodedPolyline: String,
    start: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    destination: GeoPoint?,
): List<LatLng> = PolylineDecoder.decode(encodedPolyline).ifEmpty {
    buildList {
        start?.let { add(it) }
        boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
        destination?.let { add(it) }
    }
}.map { it.toLatLng() }

private fun boundsOf(points: List<LatLng>): LatLngBounds? {
    if (points.size < 2) return null
    val builder = LatLngBounds.builder()
    points.forEach(builder::include)
    return builder.build()
}

/** Blue route with a darker casing, like Google Maps directions. */
@Composable
internal fun RouteLine(points: List<LatLng>, compact: Boolean = false) {
    if (points.size < 2) return
    Polyline(points = points, color = RouteCasing, width = if (compact) 8f else 18f, zIndex = 1f)
    Polyline(points = points, color = RouteBlue, width = if (compact) 5f else 12f, zIndex = 2f)
}

@Composable
private fun RouteMarkers(
    icons: MarkerIcons,
    start: GeoPoint?,
    destination: GeoPoint?,
    boardingPoints: List<BoardingPoint>,
    compact: Boolean = false,
) {
    boardingPoints.forEachIndexed { idx, bp ->
        Marker(
            state = MarkerState(GeoPoint(bp.lat, bp.lng).toLatLng()),
            icon = icons.stop,
            title = "Stop #${idx + 1}",
            snippet = bp.address,
            anchor = androidx.compose.ui.geometry.Offset(0.5f, 1f),
        )
    }
    start?.let {
        Marker(
            state = MarkerState(it.toLatLng()),
            icon = if (compact) icons.smallStart else icons.start,
            title = "Start",
            anchor = androidx.compose.ui.geometry.Offset(0.5f, 1f),
        )
    }
    destination?.let {
        Marker(
            state = MarkerState(it.toLatLng()),
            icon = if (compact) icons.smallDestination else icons.destination,
            title = "Destination",
            anchor = androidx.compose.ui.geometry.Offset(0.5f, 1f),
        )
    }
}

/** Moves the camera to show the whole route once the map has a size (bounds need layout). */
@Composable
private fun FitRouteEffect(
    cameraState: CameraPositionState,
    mapLoaded: Boolean,
    points: List<LatLng>,
    paddingPx: Int,
    animate: Boolean,
) {
    LaunchedEffect(mapLoaded, points) {
        if (!mapLoaded) return@LaunchedEffect
        val update = boundsOf(points)?.let { CameraUpdateFactory.newLatLngBounds(it, paddingPx) }
            ?: points.firstOrNull()?.let { CameraUpdateFactory.newLatLngZoom(it, 13f) }
            ?: return@LaunchedEffect
        runCatching { if (animate) cameraState.animate(update, 600) else cameraState.move(update) }
    }
}

@Composable
internal fun GoogleRideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
) {
    val icons = rememberMarkerIcons()
    val points = remember(encodedPolyline, start, destination, boardingPoints) {
        routeOrStraightLine(encodedPolyline, start, boardingPoints, destination)
    }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(start.toLatLng(), 11f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    GoogleLoadWatchdog(mapLoaded)
    FitRouteEffect(cameraState, mapLoaded, points, FIT_PADDING_PX, animate = false)
    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        properties = rememberMapProperties(showTraffic = false),
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false),
        onMapLoaded = { mapLoaded = true },
    ) {
        RouteLine(points)
        RouteMarkers(icons, start, destination, boardingPoints)
    }
}

/**
 * Static route thumbnail for list cards (Google "lite mode": a light bitmap, cheap in long lists).
 * The caller handles taps; the map itself ignores them.
 */
@Composable
internal fun GoogleRideRoutePreviewMap(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
    compact: Boolean,
) {
    val icons = rememberMarkerIcons()
    val points = remember(encodedPolyline, start, destination, boardingPoints) {
        routeOrStraightLine(encodedPolyline, start, boardingPoints, destination)
    }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(start.toLatLng(), 10f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    GoogleLoadWatchdog(mapLoaded)
    FitRouteEffect(cameraState, mapLoaded, points, if (compact) THUMB_FIT_PADDING_PX else FIT_PADDING_PX, animate = false)
    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
        properties = rememberMapProperties(showTraffic = false),
        uiSettings = MapUiSettings(
            zoomControlsEnabled = false,
            mapToolbarEnabled = false,
            scrollGesturesEnabled = false,
            zoomGesturesEnabled = false,
            rotationGesturesEnabled = false,
            tiltGesturesEnabled = false,
        ),
        // A click listener stops lite mode from opening the Google Maps app on tap.
        onMapClick = {},
        onMapLoaded = { mapLoaded = true },
    ) {
        RouteLine(points, compact = compact)
        RouteMarkers(icons, start, destination, if (compact) emptyList() else boardingPoints, compact = compact)
    }
}

/**
 * Interactive map for Host Ride and Ride now: tap to place a point, with live traffic. The camera
 * shows the whole route when there is one, otherwise the latest point; [cameraFocus] (my-location
 * button) wins and [cameraFocusToken] lets the same spot be re-focused.
 */
@Composable
internal fun GoogleInteractiveRoutePickerMap(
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
    val icons = rememberMarkerIcons()
    val points = remember(encodedPolyline, start, destination, boardingPoints) {
        if (encodedPolyline.isBlank() && (start == null || destination == null)) {
            emptyList()
        } else {
            routeOrStraightLine(encodedPolyline, start, boardingPoints, destination)
        }
    }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(cameraCenter.toLatLng(), 11.5f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    GoogleLoadWatchdog(mapLoaded)
    LaunchedEffect(mapLoaded, cameraFocus, cameraFocusToken, points, destination, start, cameraCenter) {
        if (!mapLoaded) return@LaunchedEffect
        val update = when {
            cameraFocus != null -> CameraUpdateFactory.newLatLngZoom(cameraFocus.toLatLng(), 15.5f)
            boundsOf(points) != null -> CameraUpdateFactory.newLatLngBounds(boundsOf(points)!!, FIT_PADDING_PX)
            else -> CameraUpdateFactory.newLatLngZoom((destination ?: start ?: cameraCenter).toLatLng(), 11.5f)
        }
        runCatching { cameraState.animate(update, 700) }
    }
    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        properties = rememberMapProperties(showTraffic = true),
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, myLocationButtonEnabled = false),
        onMapClick = { onMapTap(GeoPoint(it.latitude, it.longitude)) },
        onMapLoaded = { mapLoaded = true },
    ) {
        RouteLine(points)
        RouteMarkers(icons, start, destination, boardingPoints)
    }
}

/** Home discovery: tap anywhere to move the search centre; the circle shows the radius. */
@Composable
internal fun GoogleSearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier,
) {
    val icons = rememberMarkerIcons()
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(center.toLatLng(), zoomForRadius(radiusKm))
    }
    var mapLoaded by remember { mutableStateOf(false) }
    GoogleLoadWatchdog(mapLoaded)
    LaunchedEffect(mapLoaded, center, radiusKm) {
        if (mapLoaded) runCatching { cameraState.animate(CameraUpdateFactory.newLatLngZoom(center.toLatLng(), zoomForRadius(radiusKm)), 500) }
    }
    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        properties = rememberMapProperties(showTraffic = false),
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false),
        onMapClick = { onCenterPicked(GeoPoint(it.latitude, it.longitude)) },
        onMapLoaded = { mapLoaded = true },
    ) {
        Circle(
            center = center.toLatLng(),
            radius = radiusKm * 1000.0,
            fillColor = RouteBlue.copy(alpha = 0.11f),
            strokeColor = RouteBlue.copy(alpha = 0.78f),
            strokeWidth = 3f,
        )
        Marker(
            state = MarkerState(center.toLatLng()),
            icon = icons.center,
            title = "Search center ($radiusKm km)",
            anchor = androidx.compose.ui.geometry.Offset(0.5f, 0.5f),
        )
    }
}

private fun zoomForRadius(radiusKm: Int): Float = when {
    radiusKm <= 15 -> 10.5f
    radiusKm <= 35 -> 9.3f
    radiusKm <= 75 -> 8.3f
    else -> 7.3f
}

/** Google's standard "night" style, used for the Standard layer in dark mode. */
private const val NIGHT_STYLE_JSON = """[
{"elementType":"geometry","stylers":[{"color":"#242f3e"}]},
{"elementType":"labels.text.stroke","stylers":[{"color":"#242f3e"}]},
{"elementType":"labels.text.fill","stylers":[{"color":"#746855"}]},
{"featureType":"administrative.locality","elementType":"labels.text.fill","stylers":[{"color":"#d59563"}]},
{"featureType":"poi","elementType":"labels.text.fill","stylers":[{"color":"#d59563"}]},
{"featureType":"poi.park","elementType":"geometry","stylers":[{"color":"#263c3f"}]},
{"featureType":"poi.park","elementType":"labels.text.fill","stylers":[{"color":"#6b9a76"}]},
{"featureType":"road","elementType":"geometry","stylers":[{"color":"#38414e"}]},
{"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#212a37"}]},
{"featureType":"road","elementType":"labels.text.fill","stylers":[{"color":"#9ca5b3"}]},
{"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#746855"}]},
{"featureType":"road.highway","elementType":"geometry.stroke","stylers":[{"color":"#1f2835"}]},
{"featureType":"road.highway","elementType":"labels.text.fill","stylers":[{"color":"#f3d19c"}]},
{"featureType":"transit","elementType":"geometry","stylers":[{"color":"#2f3948"}]},
{"featureType":"water","elementType":"geometry","stylers":[{"color":"#17263c"}]},
{"featureType":"water","elementType":"labels.text.fill","stylers":[{"color":"#515c6d"}]},
{"featureType":"water","elementType":"labels.text.stroke","stylers":[{"color":"#17263c"}]}
]"""
