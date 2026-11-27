package com.bikeride.feature.activeride

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import com.bikeride.core.designsystem.BikeRideTopBar
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.common.RideMath
import com.bikeride.core.location.LiveGpsFix
import com.bikeride.core.location.LocationProvider
import com.bikeride.core.location.rememberLocationPermissionRequester
import com.bikeride.core.maps.InviteQrCode
import com.bikeride.core.maps.LiveGroupRideMap
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.NavigationStep
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.RideDetail
import com.bikeride.core.model.RideStatus
import com.bikeride.core.model.RiderLiveLocation
import com.bikeride.core.network.BikeRideApi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Immutable
data class ActiveRideUiState(
    val detail: RideDetail? = null,
    val liveRiders: List<RiderLiveLocation> = emptyList(),
    val myLocation: GeoPoint? = null,
    val myHeadingDegrees: Float = 0f,
    val mySpeedKmh: Int = 0,
    val personalRoutePolyline: String = "",
    val navigationSteps: List<NavigationStep> = emptyList(),
    val remainingDistanceMeters: Int? = null,
    val remainingDurationSec: Int? = null,
    val focusOverride: GeoPoint? = null,
    val followMyLocation: Boolean = true,
    val isSharingLocation: Boolean = true,
    val showInviteDialog: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
)

sealed interface ActiveRideIntent {
    data class StartSession(val rideId: String) : ActiveRideIntent
    data object ToggleSharing : ActiveRideIntent
    data object RecenterCamera : ActiveRideIntent
    data class FocusRider(val point: GeoPoint) : ActiveRideIntent
    data object OpenInviteDialog : ActiveRideIntent
    data object DismissInviteDialog : ActiveRideIntent
    data object HostStartRide : ActiveRideIntent
    data object HostCompleteRide : ActiveRideIntent
}

sealed interface ActiveRideEffect

class ActiveRideViewModel(
    private val api: BikeRideApi,
    private val locationProvider: LocationProvider,
) : MviViewModel<ActiveRideUiState, ActiveRideIntent, ActiveRideEffect>(ActiveRideUiState()) {

    private var syncJob: Job? = null
    private var activeRideId: String? = null
    private var lastFix: LiveGpsFix? = null
    private var lastFixEpochMs: Long = 0L
    private var lastRouteRefreshEpochMs: Long = 0L

    override fun onIntent(intent: ActiveRideIntent) {
        when (intent) {
            is ActiveRideIntent.StartSession -> startSession(intent.rideId)
            ActiveRideIntent.ToggleSharing -> updateState { it.copy(isSharingLocation = !it.isSharingLocation) }
            ActiveRideIntent.RecenterCamera -> updateState { it.copy(followMyLocation = true, focusOverride = null) }
            is ActiveRideIntent.FocusRider -> updateState { it.copy(followMyLocation = false, focusOverride = intent.point) }
            ActiveRideIntent.OpenInviteDialog -> updateState { it.copy(showInviteDialog = true) }
            ActiveRideIntent.DismissInviteDialog -> updateState { it.copy(showInviteDialog = false) }
            ActiveRideIntent.HostStartRide -> updateRideStatus(start = true)
            ActiveRideIntent.HostCompleteRide -> updateRideStatus(start = false)
        }
    }

    private fun startSession(rideId: String) {
        if (activeRideId == rideId && syncJob?.isActive == true) return
        activeRideId = rideId
        syncJob?.cancel()

        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            when (val res = api.getRideDetail(rideId)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        detail = res.data,
                        remainingDistanceMeters = res.data.summary.distanceMeters,
                        remainingDurationSec = res.data.summary.estimatedDurationSec,
                        isLoading = false,
                    )
                }
                is AppResult.Error -> {
                    updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
                    return@launch
                }
            }
            startLiveLocationLoop(rideId)
        }
    }

    private fun startLiveLocationLoop(rideId: String) {
        syncJob = viewModelScope.launch {
            while (isActive) {
                val nowMs = Clock.System.now().toEpochMilliseconds()
                if (currentState.isSharingLocation) {
                    val gps = locationProvider.getLiveGpsFix()
                    if (gps is AppResult.Success) {
                        val fix = gps.data
                        val prev = lastFix
                        val dtSec = ((nowMs - lastFixEpochMs) / 1000.0).coerceAtLeast(1.0)
                        val computedSpeedMps = fix.speedMps ?: if (prev != null) {
                            val distM = haversineMeters(prev.lat, prev.lng, fix.lat, fix.lng)
                            if (distM > 2.0) distM / dtSec else 0.0
                        } else {
                            0.0
                        }
                        val summary = currentState.detail?.summary
                        val computedHeading = fix.headingDegrees ?: when {
                            prev != null && haversineMeters(prev.lat, prev.lng, fix.lat, fix.lng) > 3.0 ->
                                bearingDeg(prev.lat, prev.lng, fix.lat, fix.lng)
                            summary != null ->
                                bearingDeg(fix.lat, fix.lng, summary.destLat, summary.destLng)
                            else -> 0.0
                        }

                        lastFix = fix
                        lastFixEpochMs = nowMs

                        updateState {
                            it.copy(
                                myLocation = fix.toGeoPoint(),
                                myHeadingDegrees = computedHeading.toFloat(),
                                mySpeedKmh = (computedSpeedMps * 3.6).toInt().coerceAtLeast(0),
                            )
                        }

                        api.publishLiveLocation(
                            rideId = rideId,
                            lat = fix.lat,
                            lng = fix.lng,
                            heading = computedHeading,
                            speedMps = computedSpeedMps,
                        )

                        // Refresh personal Google Maps direction route every 20s from rider's live GPS -> Destination
                        if (summary != null && (nowMs - lastRouteRefreshEpochMs > 20_000L || currentState.personalRoutePolyline.isBlank())) {
                            lastRouteRefreshEpochMs = nowMs
                            val personalPreview = api.previewRoute(
                                start = PlaceLocation("me", "My Location", fix.lat, fix.lng),
                                destination = PlaceLocation("dest", summary.destAddress, summary.destLat, summary.destLng),
                                boardingPoints = emptyList(),
                            )
                            if (personalPreview is AppResult.Success) {
                                updateState {
                                    it.copy(
                                        personalRoutePolyline = personalPreview.data.encodedPolyline,
                                        navigationSteps = personalPreview.data.steps,
                                        remainingDistanceMeters = personalPreview.data.distanceMeters,
                                        remainingDurationSec = personalPreview.data.googleDurationSec,
                                    )
                                }
                            }
                        }
                    }
                }
                when (val live = api.getLiveLocations(rideId)) {
                    is AppResult.Success -> updateState { it.copy(liveRiders = live.data, errorMessage = null) }
                    is AppResult.Error -> updateState { it.copy(errorMessage = live.error.message) }
                }
                delay(3000)
            }
        }
    }

    private fun updateRideStatus(start: Boolean) {
        val rideId = activeRideId ?: return
        viewModelScope.launch {
            val res = if (start) api.startRide(rideId) else api.completeRide(rideId)
            when (res) {
                is AppResult.Success -> updateState {
                    it.copy(detail = res.data, followMyLocation = start)
                }
                is AppResult.Error -> updateState { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    override fun onCleared() {
        syncJob?.cancel()
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveRideRoute(
    rideId: String,
    onBack: () -> Unit,
    viewModel: ActiveRideViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestLocationPermission = rememberLocationPermissionRequester { }

    LaunchedEffect(rideId) {
        requestLocationPermission()
        viewModel.onIntent(ActiveRideIntent.StartSession(rideId))
    }

    val summary = state.detail?.summary
    val isNavigating = summary?.status == RideStatus.IN_PROGRESS

    if (state.showInviteDialog && summary != null) {
        val qrPayload = "bikeride://join/${summary.inviteCode}"
        AlertDialog(
            onDismissRequest = { viewModel.onIntent(ActiveRideIntent.DismissInviteDialog) },
            title = { Text("Invite Riders via QR / Code") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    InviteQrCode(
                        content = qrPayload,
                        modifier = Modifier.size(210.dp),
                    )
                    Text(
                        text = summary.inviteCode,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Riders who join with this QR or code immediately appear on this live navigation map.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.onIntent(ActiveRideIntent.DismissInviteDialog) }) {
                    Text("Done")
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!isNavigating) {
                BikeRideTopBar(
                    title = summary?.title ?: "Live Group Ride",
                    subtitle = "${state.liveRiders.size} rider(s) live · ${summary?.status?.name ?: ""}",
                    onBack = onBack,
                    actions = {
                        if (summary != null) {
                            IconButton(onClick = { viewModel.onIntent(ActiveRideIntent.OpenInviteDialog) }) {
                                Icon(Icons.Default.QrCode2, contentDescription = "Show Invite QR Code")
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        if (state.isLoading || summary == null) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.isLoading) CircularProgressIndicator()
                else Text(state.errorMessage ?: "Unable to load live ride.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Google Maps Turn-by-Turn Directions top banner when group ride has started
            if (isNavigating) {
                val primaryStep = state.navigationSteps.firstOrNull { it.distanceMeters > 0 }
                    ?: state.navigationSteps.firstOrNull()
                val nextStep = state.navigationSteps.drop(1).firstOrNull()
                val stepDistanceText = primaryStep?.let { st ->
                    if (st.distanceMeters >= 1000) RideMath.formatDistanceKm(st.distanceMeters)
                    else "${st.distanceMeters} m"
                } ?: (state.remainingDistanceMeters?.let { RideMath.formatDistanceKm(it) } ?: "--")
                val maneuverIcon = when {
                    primaryStep == null -> Icons.Default.Navigation
                    primaryStep.maneuver.contains("LEFT", ignoreCase = true) -> Icons.Default.TurnLeft
                    primaryStep.maneuver.contains("RIGHT", ignoreCase = true) -> Icons.Default.TurnRight
                    primaryStep.maneuver.contains("ROUNDABOUT", ignoreCase = true) -> Icons.Default.RoundaboutRight
                    primaryStep.maneuver.contains("MERGE", ignoreCase = true) -> Icons.Default.Merge
                    primaryStep.maneuver.contains("ARRIVE", ignoreCase = true) -> Icons.Default.Flag
                    else -> Icons.Default.Straight
                }

                Column {
                    Surface(
                        color = Color(0xFF0F7A5A),
                        contentColor = Color.White,
                        shadowElevation = 6.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            Icon(maneuverIcon, contentDescription = null, modifier = Modifier.size(36.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stepDistanceText,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = primaryStep?.instruction ?: "Head toward ${summary.destAddress}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.95f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { viewModel.onIntent(ActiveRideIntent.OpenInviteDialog) }) {
                                Icon(Icons.Default.QrCode2, contentDescription = "Invite QR", tint = Color.White)
                            }
                        }
                    }
                    if (nextStep != null) {
                        Surface(
                            color = Color(0xFF0B5D44),
                            contentColor = Color.White,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Then: ${nextStep.instruction}",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                val remEta = state.remainingDurationSec?.let { RideMath.formatDuration(it) } ?: "--"
                                val remDist = state.remainingDistanceMeters?.let { RideMath.formatDistanceKm(it) } ?: "--"
                                Text(
                                    text = "$remEta · $remDist",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                LiveGroupRideMap(
                    start = GeoPoint(summary.startLat, summary.startLng),
                    destination = GeoPoint(summary.destLat, summary.destLng),
                    boardingPoints = summary.boardingPoints,
                    encodedPolyline = summary.encodedPolyline,
                    personalRoutePolyline = state.personalRoutePolyline,
                    liveRiders = state.liveRiders,
                    myLocation = state.myLocation,
                    focusOverride = state.focusOverride,
                    myHeadingDegrees = state.myHeadingDegrees,
                    isNavigationMode = isNavigating,
                    followMyLocation = state.followMyLocation,
                    modifier = Modifier.fillMaxSize(),
                )

                // Live Speedometer HUD (bottom-left over map, like Google Maps Navigation)
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xE6181C22),
                    contentColor = Color.White,
                    shadowElevation = 6.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "${state.mySpeedKmh}",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "km/h",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }

                // Re-center Navigation FAB (bottom-right over map)
                FloatingActionButton(
                    onClick = { viewModel.onIntent(ActiveRideIntent.RecenterCamera) },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp),
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Re-center navigation")
                }
            }

            // Bottom Pack Telemetry Tray (First-letter badge + Speed + Ahead / Behind relative to you)
            Surface(
                shadowElevation = 8.dp,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 760.dp)
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                    val myDistToDest = state.myLocation?.let {
                        haversineMeters(it.lat, it.lng, summary.destLat, summary.destLng)
                    }

                    if (state.liveRiders.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.liveRiders, key = { it.userId }) { rider ->
                                val speedKmh = ((rider.speedMps ?: 0.0) * 3.6).toInt().coerceAtLeast(0)
                                val riderDistToDest = haversineMeters(rider.lat, rider.lng, summary.destLat, summary.destLng)
                                val positionTag = if (myDistToDest != null) {
                                    val diffMeters = myDistToDest - riderDistToDest
                                    when {
                                        abs(diffMeters) < 120.0 -> "With you"
                                        diffMeters > 0 -> "${((diffMeters / 100.0).toInt() / 10.0)} km ahead"
                                        else -> "${((abs(diffMeters) / 100.0).toInt() / 10.0)} km behind"
                                    }
                                } else {
                                    if (rider.role == ParticipantRole.HOST) "Host" else "Live"
                                }

                                Card(
                                    modifier = Modifier.clickable {
                                        viewModel.onIntent(
                                            ActiveRideIntent.FocusRider(GeoPoint(rider.lat, rider.lng))
                                        )
                                    },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (rider.role == ParticipantRole.HOST) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.secondary
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = rider.fullName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "R",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = "${rider.fullName} · $speedKmh km/h",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = positionTag,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Waiting for GPS pins from joined riders...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    state.errorMessage?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.onIntent(ActiveRideIntent.ToggleSharing) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Text(if (state.isSharingLocation) "Pause GPS" else "Resume GPS")
                        }
                        if (summary.isViewerHost) {
                            if (summary.status == RideStatus.SCHEDULED) {
                                Button(
                                    onClick = { viewModel.onIntent(ActiveRideIntent.HostStartRide) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) { Text("Start Group Ride") }
                            } else if (summary.status == RideStatus.IN_PROGRESS) {
                                Button(
                                    onClick = { viewModel.onIntent(ActiveRideIntent.HostCompleteRide) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) { Text("End Ride") }
                            }
                        } else {
                            Button(
                                onClick = { viewModel.onIntent(ActiveRideIntent.OpenInviteDialog) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text("Invite QR") }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
                }
            }
        }
    }
}

private fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val r = 6371008.8
    val p1 = lat1 * PI / 180.0
    val p2 = lat2 * PI / 180.0
    val dp = (lat2 - lat1) * PI / 180.0
    val dl = (lng2 - lng1) * PI / 180.0
    val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
    return 2 * r * atan2(sqrt(a), sqrt(1 - a))
}

private fun bearingDeg(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val p1 = lat1 * PI / 180.0
    val p2 = lat2 * PI / 180.0
    val dl = (lng2 - lng1) * PI / 180.0
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    return (atan2(y, x) * 180.0 / PI + 360.0) % 360.0
}

val activeRideModule = module {
    viewModel { ActiveRideViewModel(get(), get()) }
}
