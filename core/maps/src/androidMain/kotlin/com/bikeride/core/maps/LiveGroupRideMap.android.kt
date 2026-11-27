package com.bikeride.core.maps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.RiderLiveLocation
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker as OsmMarker
import org.osmdroid.views.overlay.Polyline as OsmPolyline

private val RiderPalette = intArrayOf(
    AndroidColor.rgb(26, 115, 232), // Blue
    AndroidColor.rgb(15, 157, 88),  // Green
    AndroidColor.rgb(147, 52, 230), // Vivid Purple
    AndroidColor.rgb(0, 151, 167),  // Deep Cyan
    AndroidColor.rgb(233, 30, 99),  // Magenta
    AndroidColor.rgb(244, 81, 30),  // Deep Orange
)

private fun riderColorInt(rider: RiderLiveLocation): Int {
    if (rider.role == ParticipantRole.HOST) return AndroidColor.rgb(224, 79, 22)
    val idx = (rider.userId.hashCode() and 0x7fffffff) % RiderPalette.size
    return RiderPalette[idx]
}

private fun bearingDegrees(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Float {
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
 * - A colored circular badge with the rider's First Initial
 * - A compact dark speedometer pill (`XX km/h`) underneath
 */
private fun buildRiderMarkerBitmap(
    initial: Char,
    speedKmh: Int,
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

    // 3. Rider's First Letter
    val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 44f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textY = cy - (letterPaint.descent() + letterPaint.ascent()) / 2f
    canvas.drawText(initial.toString(), cx, textY, letterPaint)

    // 4. Speed pill underneath (`48 km/h`)
    val speedLabel = "$speedKmh km/h"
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
 * Free OpenStreetMap + CARTO Voyager live group ride & turn-by-turn navigation map.
 */
@Composable
actual fun LiveGroupRideMap(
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
) {
    val groupRoutePoints = remember(encodedPolyline, start, destination, boardingPoints) {
        PolylineDecoder.decode(encodedPolyline).ifEmpty {
            buildList {
                add(start)
                boardingPoints.forEach { add(GeoPoint(it.lat, it.lng)) }
                add(destination)
            }
        }
    }
    val personalRoutePoints = remember(personalRoutePolyline, myLocation, destination) {
        PolylineDecoder.decode(personalRoutePolyline).ifEmpty {
            if (myLocation != null) listOf(myLocation, destination) else emptyList()
        }
    }

    val context = LocalContext.current
    val initialCenter = myLocation ?: liveRiders.firstOrNull()?.let { GeoPoint(it.lat, it.lng) } ?: start
    val mapView = remember(context) {
        ensureOsmConfigured(context)
        MapView(context).apply {
            setTileSource(FreeOsmTileSource)
            isTilesScaledToDpi = true
            setMultiTouchControls(true)
            controller.setZoom(if (isNavigationMode) 17.5 else 13.5)
            controller.setCenter(OsmGeoPoint(initialCenter.lat, initialCenter.lng))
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

            if (groupRoutePoints.size >= 2) {
                val border = OsmPolyline(view).apply {
                    setPoints(groupRoutePoints.map { OsmGeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.argb(120, 13, 71, 161)
                    outlinePaint.strokeWidth = 18f
                }
                val ribbon = OsmPolyline(view).apply {
                    setPoints(groupRoutePoints.map { OsmGeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.argb(170, 26, 115, 232)
                    outlinePaint.strokeWidth = 12f
                }
                view.overlays.add(border)
                view.overlays.add(ribbon)
            }

            if (personalRoutePoints.size >= 2) {
                val border = OsmPolyline(view).apply {
                    setPoints(personalRoutePoints.map { OsmGeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.rgb(13, 71, 161)
                    outlinePaint.strokeWidth = 22f
                }
                val ribbon = OsmPolyline(view).apply {
                    setPoints(personalRoutePoints.map { OsmGeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.rgb(26, 115, 232)
                    outlinePaint.strokeWidth = 15f
                }
                view.overlays.add(border)
                view.overlays.add(ribbon)
            }

            val startMarker = OsmMarker(view).apply {
                position = OsmGeoPoint(start.lat, start.lng)
                title = "Start"
                setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
            }
            view.overlays.add(startMarker)

            boardingPoints.forEachIndexed { idx, bp ->
                val stopMarker = OsmMarker(view).apply {
                    position = OsmGeoPoint(bp.lat, bp.lng)
                    title = "Stop #${idx + 1}: ${bp.address}"
                    setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
                }
                view.overlays.add(stopMarker)
            }

            val destMarker = OsmMarker(view).apply {
                position = OsmGeoPoint(destination.lat, destination.lng)
                title = "Destination"
                setAnchor(OsmMarker.ANCHOR_CENTER, OsmMarker.ANCHOR_BOTTOM)
            }
            view.overlays.add(destMarker)

            liveRiders.forEach { rider ->
                val heading = rider.heading?.toFloat()
                    ?: bearingDegrees(rider.lat, rider.lng, destination.lat, destination.lng)
                val speedKmh = ((rider.speedMps ?: 0.0) * 3.6).toInt().coerceAtLeast(0)
                val initial = rider.fullName.trim().firstOrNull()?.uppercaseChar() ?: 'R'
                val bmp = buildRiderMarkerBitmap(
                    initial = initial,
                    speedKmh = speedKmh,
                    headingDegrees = heading,
                    badgeColor = riderColorInt(rider),
                )
                val riderMarker = OsmMarker(view).apply {
                    position = OsmGeoPoint(rider.lat, rider.lng)
                    title = "${rider.fullName} (${if (rider.role == ParticipantRole.HOST) "Host" else "Rider"})"
                    snippet = "$speedKmh km/h · Heading ${heading.toInt()}°"
                    icon = BitmapDrawable(view.resources, bmp)
                    setAnchor(0.5f, 0.42f)
                }
                view.overlays.add(riderMarker)
            }

            if (focusOverride != null) {
                view.mapOrientation = 0f
                view.controller.setZoom(16.0)
                view.controller.animateTo(OsmGeoPoint(focusOverride.lat, focusOverride.lng))
            } else if (followMyLocation && myLocation != null) {
                view.mapOrientation = if (isNavigationMode) -myHeadingDegrees else 0f
                view.controller.setZoom(if (isNavigationMode) 17.5 else 14.5)
                view.controller.animateTo(OsmGeoPoint(myLocation.lat, myLocation.lng))
            }

            view.invalidate()
        },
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
