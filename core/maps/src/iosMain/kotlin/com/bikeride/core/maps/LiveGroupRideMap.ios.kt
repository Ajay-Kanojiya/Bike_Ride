package com.bikeride.core.maps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.RiderLiveLocation
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.Foundation.setValue
import platform.MapKit.MKMapCamera
import platform.MapKit.MKMapView
import platform.MapKit.MKPointAnnotation
import platform.UIKit.UIColor
import platform.UIKit.UIImage
import platform.UIKit.UIImageView
import platform.UIKit.UIViewContentMode

@OptIn(ExperimentalForeignApi::class)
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
    useMph: Boolean,
    navigationZoom: Double?,
    onUserPan: () -> Unit,
) {
    val bridge = IosGoogleMapRegistry.liveGroupMapBridge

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

    val renderState = remember(
        start,
        destination,
        boardingPoints,
        groupRoutePoints,
        personalRoutePoints,
        liveRiders,
        myLocation,
        focusOverride,
        myHeadingDegrees,
        isNavigationMode,
        followMyLocation,
    ) {
        LiveGroupMapRenderState(
            start = start,
            destination = destination,
            boardingPoints = boardingPoints,
            groupRoutePoints = groupRoutePoints,
            personalRoutePoints = personalRoutePoints,
            liveRiders = liveRiders,
            myLocation = myLocation,
            focusOverride = focusOverride,
            myHeadingDegrees = myHeadingDegrees,
            isNavigationMode = isNavigationMode,
            followMyLocation = followMyLocation,
        )
    }

    if (bridge != null) {
        UIKitView(
            modifier = modifier,
            factory = { bridge.createView() },
            update = { view -> bridge.updateView(view, renderState) },
        )
    } else {
        // Free built-in Apple MapKit fallback with 3D navigation camera & live rider pins
        val layer = LocalMapLayer.current
        UIKitView(
            modifier = modifier,
            factory = {
                MKMapView().apply {
                    showsCompass = true
                    showsBuildings = true
                }
            },
            update = { mapView ->
                mapView.applyMapLayer(layer)
                mapView.showsTraffic = isNavigationMode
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
                liveRiders.forEach { rider ->
                    val speedKmh = ((rider.speedMps ?: 0.0) * 3.6).toInt().coerceAtLeast(0)
                    mapView.addAnnotation(
                        MKPointAnnotation().apply {
                            setCoordinate(CLLocationCoordinate2DMake(rider.lat, rider.lng))
                            setTitle("${rider.fullName} (${if (rider.role == ParticipantRole.HOST) "Host" else "Rider"})")
                            setSubtitle("$speedKmh km/h")
                        }
                    )
                }

                val target = focusOverride
                    ?: (if (followMyLocation) myLocation else null)
                    ?: liveRiders.firstOrNull()?.let { GeoPoint(it.lat, it.lng) }
                    ?: start
                val camera = MKMapCamera.cameraLookingAtCenterCoordinate(
                    centerCoordinate = CLLocationCoordinate2DMake(target.lat, target.lng),
                    fromDistance = if (focusOverride != null) 800.0 else if (isNavigationMode) 450.0 else 4_500.0,
                    pitch = if (focusOverride == null && isNavigationMode) 60.0 else 0.0,
                    heading = if (focusOverride == null && isNavigationMode) myHeadingDegrees.toDouble() else 0.0,
                )
                mapView.setCamera(camera, animated = true)
            },
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun generateIosQrCodeImage(content: String): UIImage? {
    val nsString = content as NSString
    val data = nsString.dataUsingEncoding(NSUTF8StringEncoding) ?: return null
    val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: return null
    filter.setValue(data, forKey = "inputMessage")
    filter.setValue("M", forKey = "inputCorrectionLevel")
    val outputImage = filter.outputImage ?: return null
    val scaled = outputImage.imageByApplyingTransform(CGAffineTransformMakeScale(12.0, 12.0))
    val context = CIContext.context()
    val cgImage = context.createCGImage(scaled, fromRect = scaled.extent) ?: return null
    return UIImage.imageWithCGImage(cgImage)
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun InviteQrCode(
    content: String,
    modifier: Modifier,
) {
    val qrImage = remember(content) { generateIosQrCodeImage(content) }
    if (qrImage != null) {
        UIKitView(
            modifier = modifier
                .background(Color.White)
                .padding(12.dp),
            factory = {
                UIImageView().apply {
                    backgroundColor = UIColor.whiteColor
                    contentMode = UIViewContentMode.UIViewContentModeScaleAspectFit
                    image = qrImage
                }
            },
            update = { imageView ->
                imageView.image = qrImage
            },
        )
    } else {
        Box(
            modifier = modifier.background(Color.White).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = content,
                style = MaterialTheme.typography.titleMedium,
                color = Color.Black,
            )
        }
    }
}
