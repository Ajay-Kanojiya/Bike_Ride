package com.bikeride.core.maps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.RiderLiveLocation
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DEFAULT_NAV_ZOOM = 17.5f
private const val NAV_TILT = 45f
private const val NAV_CAMERA_ANIMATION_MS = 900
/** Navigation keeps the rider in the lower part of the screen so more road ahead is visible. */
private const val NAV_PUCK_TOP_PADDING_FRACTION = 0.45f

/** Rider's chosen marker colour (falls back to Google blue for malformed values). */
internal fun riderColorInt(rider: RiderLiveLocation): Int =
    runCatching { AndroidColor.parseColor(rider.markerColorHex) }.getOrDefault(AndroidColor.rgb(26, 115, 232))

/** Emoji glyph for the rider's chosen icon, or their initial for INITIALS. */
internal fun riderBadgeLabel(rider: RiderLiveLocation): String =
    rider.markerIcon.glyph.ifBlank { rider.fullName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "R" }

internal fun bearingDegrees(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Float {
    val lat1 = Math.toRadians(fromLat)
    val lat2 = Math.toRadians(toLat)
    val dLng = Math.toRadians(toLng - fromLng)
    val y = sin(dLng) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
    return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
}

/**
 * Draws a crisp custom rider marker showing:
 * - A rotated directional pointer cone aligned to the rider's individual heading
 * - A badge in the rider's chosen colour with their chosen icon (or initial)
 * - A compact dark speed pill (`XX km/h` / `XX mph`) underneath
 */
internal fun buildRiderMarkerBitmap(
    label: String,
    speedLabel: String,
    headingDegrees: Float,
    badgeColor: Int,
): Bitmap {
    val sizePx = 152
    val heightPx = 186
    val cx = sizePx / 2f
    val cy = 74f
    val radius = 38f

    val bitmap = Bitmap.createBitmap(sizePx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // 1. Directional arrow pointing in the rider's individual heading
    canvas.save()
    canvas.rotate(headingDegrees, cx, cy)
    val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = badgeColor
        style = Paint.Style.FILL
    }
    val arrowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    val arrowPath = Path().apply {
        moveTo(cx, cy - radius - 26f)
        lineTo(cx - 16f, cy - radius + 4f)
        lineTo(cx + 16f, cy - radius + 4f)
        close()
    }
    canvas.drawPath(arrowPath, arrowPaint)
    canvas.drawPath(arrowPath, arrowStroke)
    canvas.restore()

    // 2. Outer white ring + inner colored circle
    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        setShadowLayer(6f, 0f, 3f, AndroidColor.argb(90, 0, 0, 0))
    }
    canvas.drawCircle(cx, cy, radius + 6f, ringPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = badgeColor
    }
    canvas.drawCircle(cx, cy, radius, fillPaint)

    // 3. Rider's icon glyph or first letter
    val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = if (label.length == 1 && label[0].isLetterOrDigit()) 44f else 40f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textY = cy - (letterPaint.descent() + letterPaint.ascent()) / 2f
    canvas.drawText(label, cx, textY, letterPaint)

    // 4. Speed pill underneath
    val speedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 24f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textW = speedTextPaint.measureText(speedLabel)
    val pillW = (textW + 24f).coerceAtLeast(88f)
    val pillTop = cy + radius + 14f
    val pillRect = RectF(cx - pillW / 2f, pillTop, cx + pillW / 2f, pillTop + 38f)
    val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(225, 24, 28, 34)
    }
    canvas.drawRoundRect(pillRect, 18f, 18f, pillBg)
    val speedY = pillRect.centerY() - (speedTextPaint.descent() + speedTextPaint.ascent()) / 2f
    canvas.drawText(speedLabel, cx, speedY, speedTextPaint)

    return bitmap
}

/**
 * Live group ride & turn-by-turn map on Google Maps: group route, my route ahead, every rider's
 * badge (heading, colour, speed), live traffic, and a Google-style tilted navigation camera.
 */
@Composable
internal fun GoogleLiveGroupRideMap(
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
    val icons = rememberMarkerIcons()
    val groupRoutePoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                add(start)
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                add(destination)
            }
        }.map { it.toLatLng() }
    }
    val personalRoutePoints = remember(personalRoutePolyline, myLocation, destination) {
        PolylineDecoder.decode(personalRoutePolyline).ifEmpty {
            if (myLocation != null) listOf(myLocation, destination) else emptyList()
        }.map { it.toLatLng() }
    }
    val latestOnUserPan = rememberUpdatedState(onUserPan)
    val initialCenter = myLocation ?: liveRiders.firstOrNull()?.let { GeoPoint(it.lat, it.lng) } ?: start
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initialCenter.toLatLng(), if (isNavigationMode) DEFAULT_NAV_ZOOM else 13.5f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    GoogleLoadWatchdog(mapLoaded)

    // A drag/pinch by the rider stops auto-follow so they can look around ("Re-center" brings it back).
    LaunchedEffect(cameraState.isMoving) {
        if (cameraState.isMoving && cameraState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) {
            latestOnUserPan.value()
        }
    }

    LaunchedEffect(mapLoaded, focusOverride, followMyLocation, myLocation, myHeadingDegrees, isNavigationMode, navigationZoom) {
        if (!mapLoaded) return@LaunchedEffect
        val target = when {
            focusOverride != null -> CameraPosition(focusOverride.toLatLng(), 16f, 0f, 0f)
            followMyLocation && myLocation != null && isNavigationMode ->
                CameraPosition(myLocation.toLatLng(), navigationZoom?.toFloat() ?: DEFAULT_NAV_ZOOM, NAV_TILT, myHeadingDegrees)
            followMyLocation && myLocation != null -> CameraPosition(myLocation.toLatLng(), 14.5f, 0f, 0f)
            else -> return@LaunchedEffect
        }
        runCatching { cameraState.animate(CameraUpdateFactory.newCameraPosition(target), NAV_CAMERA_ANIMATION_MS) }
    }

    BoxWithConstraints(modifier = modifier) {
        val topPadding = if (isNavigationMode && followMyLocation && focusOverride == null) {
            maxHeight * NAV_PUCK_TOP_PADDING_FRACTION
        } else {
            0.dp
        }
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraState,
            properties = rememberMapProperties(showTraffic = true),
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                mapToolbarEnabled = false,
                myLocationButtonEnabled = false,
                compassEnabled = !isNavigationMode,
            ),
            contentPadding = PaddingValues(top = topPadding),
            onMapLoaded = { mapLoaded = true },
        ) {
            if (groupRoutePoints.size >= 2) {
                Polyline(points = groupRoutePoints, color = RouteCasing.copy(alpha = 0.45f), width = 18f, zIndex = 1f)
                Polyline(points = groupRoutePoints, color = RouteBlue.copy(alpha = 0.65f), width = 12f, zIndex = 2f)
            }
            if (personalRoutePoints.size >= 2) {
                Polyline(points = personalRoutePoints, color = RouteCasing, width = 22f, zIndex = 3f)
                Polyline(points = personalRoutePoints, color = RouteBlue, width = 15f, zIndex = 4f)
            }
            boardingPoints.forEachIndexed { idx, bp ->
                Marker(
                    state = MarkerState(GeoPoint(bp.lat, bp.lng).toLatLng()),
                    icon = icons.stop,
                    title = "Stop #${idx + 1}",
                    snippet = bp.address,
                    anchor = Offset(0.5f, 1f),
                )
            }
            Marker(state = MarkerState(start.toLatLng()), icon = icons.start, title = "Start", anchor = Offset(0.5f, 1f))
            Marker(
                state = MarkerState(destination.toLatLng()),
                icon = icons.destination,
                title = "Destination",
                anchor = Offset(0.5f, 1f),
            )
            liveRiders.forEach { rider ->
                key(rider.userId) { RiderMarker(rider, destination, useMph) }
            }
        }
    }
}

@Composable
private fun RiderMarker(rider: RiderLiveLocation, destination: GeoPoint, useMph: Boolean) {
    val heading = rider.heading?.toFloat() ?: bearingDegrees(rider.lat, rider.lng, destination.lat, destination.lng)
    val mps = (rider.speedMps ?: 0.0).coerceAtLeast(0.0)
    val speedText = if (useMph) "${(mps * 2.236936).toInt()} mph" else "${(mps * 3.6).toInt()} km/h"
    // Heading rounded to 5° so the bitmap is only redrawn when the arrow visibly turns.
    val headingBucket = ((heading / 5f).roundToInt() * 5) % 360
    val label = riderBadgeLabel(rider)
    val color = riderColorInt(rider)
    val icon = remember(label, speedText, headingBucket, color) {
        buildRiderMarkerBitmap(label, speedText, headingBucket.toFloat(), color).toDescriptor()
    }
    val markerState = remember { MarkerState(GeoPoint(rider.lat, rider.lng).toLatLng()) }
    markerState.position = GeoPoint(rider.lat, rider.lng).toLatLng()
    Marker(
        state = markerState,
        icon = icon,
        title = "${rider.fullName} (${if (rider.role == ParticipantRole.HOST) "Host" else "Rider"})",
        snippet = "$speedText · Heading ${heading.toInt()}°",
        anchor = Offset(0.5f, 0.42f),
        zIndex = 10f,
    )
}

@Composable
actual fun InviteQrCode(
    content: String,
    modifier: Modifier,
) {
    val matrix = remember(content) {
        runCatching {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 64, 64)
        }.getOrNull()
    }

    ComposeCanvas(
        modifier = modifier
            .background(Color.White)
            .padding(12.dp)
    ) {
        val m = matrix ?: return@ComposeCanvas
        val cellW = size.width / m.width
        val cellH = size.height / m.height
        for (x in 0 until m.width) {
            for (y in 0 until m.height) {
                if (m[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.5f, cellH + 0.5f),
                    )
                }
            }
        }
    }
}
