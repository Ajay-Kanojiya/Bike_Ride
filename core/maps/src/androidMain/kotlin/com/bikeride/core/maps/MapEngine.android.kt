package com.bikeride.core.maps

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.RiderLiveLocation
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class MapEngine { GOOGLE, OSM }

/**
 * Picks the map renderer: Google Maps whenever it can work, OpenStreetMap otherwise, switching
 * automatically so riders never get a blank map.
 *
 * - Google needs a Maps key in the build and Google Play services on the phone.
 * - If a Google map doesn't finish loading within [GOOGLE_LOAD_TIMEOUT_MS] while the phone is online
 *   (bad/restricted key, billing off, quota exhausted), every map switches to OpenStreetMap at once,
 *   and stays on it for [FALLBACK_HOLD_MS] so later screens don't wait again.
 */
internal object MapEngineSelector {
    private const val PREFS = "bikeride_map_engine"
    private const val KEY_GOOGLE_FAILED_AT = "google_failed_at"
    const val GOOGLE_LOAD_TIMEOUT_MS = 10_000L
    private const val FALLBACK_HOLD_MS = 60 * 60 * 1000L

    private val googleFailed = MutableStateFlow<Boolean?>(null)

    fun googleFailedFlow(context: Context): MutableStateFlow<Boolean?> {
        if (googleFailed.value == null) {
            val failedAt = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_GOOGLE_FAILED_AT, 0L)
            googleFailed.value = System.currentTimeMillis() - failedAt < FALLBACK_HOLD_MS
        }
        return googleFailed
    }

    fun reportGoogleFailure(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_GOOGLE_FAILED_AT, System.currentTimeMillis()).apply()
        googleFailed.value = true
    }

    fun isGoogleConfigured(context: Context): Boolean {
        val key = runCatching {
            context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                .metaData?.getString("com.google.android.geo.API_KEY")
        }.getOrNull()
        val hasKey = !key.isNullOrBlank() && !key.startsWith("\${")
        val playServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        return hasKey && playServices
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

@Composable
internal fun rememberMapEngine(): MapEngine {
    val context = LocalContext.current
    val configured = remember(context) { MapEngineSelector.isGoogleConfigured(context) }
    val failed by remember(context) { MapEngineSelector.googleFailedFlow(context).asStateFlow() }.collectAsState()
    return if (configured && failed != true) MapEngine.GOOGLE else MapEngine.OSM
}

/** Call from each Google map: if it never loads while online, fall back to OpenStreetMap everywhere. */
@Composable
internal fun GoogleLoadWatchdog(isLoaded: Boolean) {
    val context = LocalContext.current
    val loaded by rememberUpdatedState(isLoaded)
    LaunchedEffect(Unit) {
        delay(MapEngineSelector.GOOGLE_LOAD_TIMEOUT_MS)
        if (!loaded && MapEngineSelector.isOnline(context)) MapEngineSelector.reportGoogleFailure(context)
    }
}

@Composable
actual fun RideRouteMapView(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
) = when (rememberMapEngine()) {
    MapEngine.GOOGLE -> GoogleRideRouteMapView(start, destination, boardingPoints, encodedPolyline, modifier)
    MapEngine.OSM -> OsmRideRouteMapView(start, destination, boardingPoints, encodedPolyline, modifier)
}

@Composable
actual fun RideRoutePreviewMap(
    start: GeoPoint,
    destination: GeoPoint,
    boardingPoints: List<BoardingPoint>,
    encodedPolyline: String,
    modifier: Modifier,
    compact: Boolean,
) = when (rememberMapEngine()) {
    MapEngine.GOOGLE -> GoogleRideRoutePreviewMap(start, destination, boardingPoints, encodedPolyline, modifier, compact)
    MapEngine.OSM -> OsmRideRoutePreviewMap(start, destination, boardingPoints, encodedPolyline, modifier, compact)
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
    cameraFocus: GeoPoint?,
    cameraFocusToken: Int,
) = when (rememberMapEngine()) {
    MapEngine.GOOGLE -> GoogleInteractiveRoutePickerMap(
        cameraCenter, start, destination, boardingPoints, encodedPolyline, onMapTap, modifier, cameraFocus, cameraFocusToken,
    )
    MapEngine.OSM -> OsmInteractiveRoutePickerMap(
        cameraCenter, start, destination, boardingPoints, encodedPolyline, onMapTap, modifier, cameraFocus, cameraFocusToken,
    )
}

@Composable
actual fun SearchAreaPickerMap(
    center: GeoPoint,
    radiusKm: Int,
    onCenterPicked: (GeoPoint) -> Unit,
    modifier: Modifier,
) = when (rememberMapEngine()) {
    MapEngine.GOOGLE -> GoogleSearchAreaPickerMap(center, radiusKm, onCenterPicked, modifier)
    MapEngine.OSM -> OsmSearchAreaPickerMap(center, radiusKm, onCenterPicked, modifier)
}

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
) = when (rememberMapEngine()) {
    MapEngine.GOOGLE -> GoogleLiveGroupRideMap(
        start, destination, boardingPoints, encodedPolyline, personalRoutePolyline, liveRiders, myLocation,
        focusOverride, myHeadingDegrees, isNavigationMode, followMyLocation, modifier, useMph, navigationZoom, onUserPan,
    )
    MapEngine.OSM -> OsmLiveGroupRideMap(
        start, destination, boardingPoints, encodedPolyline, personalRoutePolyline, liveRiders, myLocation,
        focusOverride, myHeadingDegrees, isNavigationMode, followMyLocation, modifier, useMph, navigationZoom, onUserPan,
    )
}
