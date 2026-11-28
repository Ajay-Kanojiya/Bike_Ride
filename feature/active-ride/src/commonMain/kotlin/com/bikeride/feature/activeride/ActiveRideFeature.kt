package com.bikeride.feature.activeride

import com.bikeride.core.designsystem.SystemBarIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.Battery1Bar
import androidx.compose.material.icons.filled.Battery3Bar
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.CloudOff
import com.bikeride.core.designsystem.MapLayersButton
import com.bikeride.core.maps.LocalMapLayer
import com.bikeride.core.maps.rememberShareTextLauncher
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import com.bikeride.core.designsystem.PrimaryCtaButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.designsystem.RiderAvatar
import com.bikeride.core.location.KeepScreenOn
import com.bikeride.core.location.createDeviceTelemetryProvider
import com.bikeride.core.location.createVoiceGuide
import com.bikeride.core.location.rememberLocationPermissionRequester
import com.bikeride.core.maps.InviteQrCode
import com.bikeride.core.maps.LiveGroupRideMap
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.NetworkType
import com.bikeride.core.model.RideStatus
import com.bikeride.core.model.RideSummary
import com.bikeride.core.model.SpeedUnit
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import com.bikeride.core.realtime.createPlatformLiveRideChannel
import com.bikeride.core.realtime.LiveRideChannel

// Google Maps navigation banner greens (fixed in light & dark, like Google's own banner).
private val NavGreen = Color(0xFF137333)
private val NavGreenDark = Color(0xFF0D652D)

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

    ActiveRideScreen(state = state, onIntent = viewModel::onIntent, onBack = onBack)
}

@Composable
fun ActiveRideScreen(
    state: ActiveRideUiState,
    onIntent: (ActiveRideIntent) -> Unit,
    onBack: () -> Unit,
) {
    val summary = state.detail?.summary
    val isNavigating = state.isNavigationActive && summary != null
    if (isNavigating) {
        KeepScreenOn()
        // Full-screen map while navigating (the blue header is hidden): dark status-bar icons.
        SystemBarIcons(darkIcons = true)
    }

    if (state.showInviteDialog && summary != null) InviteDialog(summary, onIntent)
    if (state.showRidersSheet) RidersSheet(state, onIntent)
    if (state.showMySheet) MyRideSheet(state, onIntent)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (!isNavigating) {
                BikeRideTopBar(
                    title = summary?.title ?: "Live group ride",
                    subtitle = "${state.riderRows.size} rider(s) live · ${summary?.status?.name?.lowercase()?.replace('_', ' ') ?: ""}",
                    onBack = onBack,
                    actions = {
                        if (summary != null) {
                            IconButton(onClick = { onIntent(ActiveRideIntent.OpenInviteDialog) }) {
                                Icon(Icons.Default.QrCode2, contentDescription = "Show invite QR code")
                            }
                        }
                        MyAvatarButton(state, onIntent, modifier = Modifier.padding(end = 8.dp))
                    },
                )
            }
        },
    ) { padding ->
        if (state.isLoading || summary == null) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.isLoading) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        state.loadingMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Text(state.errorMessage ?: "Unable to load live ride.")
                }
            }
            return@Scaffold
        }

        // Map fills the whole screen; banner, controls and trip details float over it (Google Maps style).
        Box(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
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
                useMph = state.settings.speedUnit == SpeedUnit.MPH,
                navigationZoom = state.navigationZoom,
                onUserPan = { onIntent(ActiveRideIntent.UserPannedMap) },
                modifier = Modifier.fillMaxSize(),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                    .then(if (isNavigating) Modifier.statusBarsPadding() else Modifier)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isNavigating) NavigationBanner(state, onBack, onIntent)
                        val routeStatus = when {
                            isNavigating && state.isRerouting -> "Rerouting…"
                            isNavigating && state.navigation?.isOffRoute == true -> "Off route"
                            state.isOffRideRoute -> "Off the ride route"
                            else -> null
                        }
                        if (!state.isLiveConnected) OfflinePill()
                        state.liveStatusMessage?.takeIf { state.isLiveConnected }?.let { status ->
                            Surface(shape = PillShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                                Text(
                                    status,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                        if (routeStatus != null) {
                            Surface(shape = PillShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                                Text(
                                    routeStatus,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                    // Top-right map controls: group riders + my speed.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RidersButton(count = state.riderRows.size) { onIntent(ActiveRideIntent.OpenRidersSheet) }
                        if (summary.inviteCode.isNotBlank()) {
                            MapRoundButton(Icons.Default.PersonAdd, "Add riders (QR / code)") {
                                onIntent(ActiveRideIntent.OpenInviteDialog)
                            }
                        }
                        MapLayersButton(
                            current = LocalMapLayer.current,
                            onSelect = { onIntent(ActiveRideIntent.SelectMapLayer(it)) },
                        )
                        SpeedBadge(speed = state.mySpeed, unitLabel = state.settings.speedUnit.label)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                // Re-center pill (only after the user pans away).
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!state.followMyLocation) {
                        Surface(
                            onClick = { onIntent(ActiveRideIntent.RecenterCamera) },
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Default.Navigation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text("Re-center", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                BottomPanel(state, summary, isNavigating, onIntent)
            }
        }
    }
}

@Composable
private fun NavigationBanner(state: ActiveRideUiState, onBack: () -> Unit, onIntent: (ActiveRideIntent) -> Unit) {
    val nav = state.navigation
    Column(modifier = Modifier.widthIn(max = 300.dp)) {
        Surface(
            color = NavGreen,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Icon(maneuverIcon(nav?.maneuver), contentDescription = null, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp, end = 10.dp, top = 2.dp, bottom = 2.dp)) {
                    Text(text = nav?.distanceText ?: "Locating…", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(
                        text = nav?.instruction ?: "Waiting for GPS to start turn-by-turn",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val thenInstruction = nav?.thenInstruction
        if (!thenInstruction.isNullOrBlank()) {
            Surface(
                color = NavGreenDark,
                contentColor = Color.White,
                shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                shadowElevation = 4.dp,
                modifier = Modifier.padding(start = 16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Then", style = MaterialTheme.typography.labelSmall)
                    Icon(maneuverIcon(nav.thenManeuver), contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(
                        thenInstruction,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomPanel(
    state: ActiveRideUiState,
    summary: RideSummary,
    isNavigating: Boolean,
    onIntent: (ActiveRideIntent) -> Unit,
) {
    Surface(
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = if (isNavigating) Modifier.widthIn(max = 300.dp) else Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .padding(start = 14.dp, end = 4.dp, top = if (isNavigating) 2.dp else 8.dp, bottom = if (isNavigating) 2.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        val nav = state.navigation
                        if (isNavigating && nav != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(nav.remainingDurationText, style = MaterialTheme.typography.titleMedium, color = NavGreen, maxLines = 1)
                                Text(
                                    "${nav.remainingDistanceText} · ${nav.arrivalTimeText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                text = when (summary.status) {
                                    RideStatus.SCHEDULED -> "Ride not started yet"
                                    RideStatus.IN_PROGRESS -> if (isNavigating) "Finding your route…" else "Ride in progress"
                                    RideStatus.COMPLETED -> "Ride completed"
                                    RideStatus.CANCELLED -> "Ride cancelled"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "To ${summary.destAddress.substringBefore(",")}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (isNavigating) {
                        IconButton(onClick = { onIntent(ActiveRideIntent.StopNavigation) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Exit navigation", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }

                val canNavigate = summary.status == RideStatus.SCHEDULED || summary.status == RideStatus.IN_PROGRESS
                if (!isNavigating && canNavigate) {
                    PrimaryCtaButton(
                        text = "Start navigation",
                        icon = Icons.Default.Navigation,
                        onClick = { onIntent(ActiveRideIntent.StartNavigation) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RidersSheet(state: ActiveRideUiState, onIntent: (ActiveRideIntent) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = { onIntent(ActiveRideIntent.DismissRidersSheet) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Text(
            "Riders (${state.riderRows.size})",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        if (state.riderRows.isEmpty()) {
            Text(
                "Waiting for riders to share their location…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(state.riderRows, key = { it.userId }, contentType = { "rider" }) { rider ->
                RiderListItem(rider, state.settings.speedUnit) {
                    onIntent(ActiveRideIntent.FocusRider(rider.location))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 76.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RiderListItem(rider: RiderRow, unit: SpeedUnit, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick).alpha(if (rider.isStale) 0.55f else 1f),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        leadingContent = {
            RiderAvatar(
                name = rider.name,
                markerIcon = rider.markerIcon,
                markerColorHex = rider.markerColorHex,
                size = 44.dp,
            )
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(rider.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (rider.isHost) {
                    Surface(shape = PillShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            "Host",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        supportingContent = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("${rider.speed} ${unit.label}", style = MaterialTheme.typography.bodyMedium)
                rider.networkText?.let { net ->
                    IconLabel(networkIcon(rider.networkType), net)
                }
                rider.batteryPct?.let { pct ->
                    IconLabel(
                        batteryIcon(pct),
                        "$pct%",
                        tint = if (pct <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                rider.lastSeenText?.let {
                    Text(
                        if (rider.isStale) "Last seen $it" else it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (rider.isStale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = rider.relativeText?.let { rel ->
            { Text(rel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        },
    )
}

@Composable
private fun IconLabel(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = tint)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyRideSheet(state: ActiveRideUiState, onIntent: (ActiveRideIntent) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = { onIntent(ActiveRideIntent.DismissMySheet) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RiderAvatar(
                    name = state.myName.ifBlank { "Me" },
                    markerIcon = state.myMarkerIcon,
                    markerColorHex = state.myMarkerColorHex,
                    size = 52.dp,
                )
                Column {
                    Text(state.myName.ifBlank { "You" }, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${state.mySpeed} ${state.settings.speedUnit.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
            Text(
                "While this ride is active your live location, speed, battery and network are shared with riders in this group.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Voice guidance, units and your map icon can be changed in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InviteDialog(summary: RideSummary, onIntent: (ActiveRideIntent) -> Unit) {
    val share = rememberShareTextLauncher()
    val from = summary.startAddress.substringBefore(",")
    val to = summary.destAddress.substringBefore(",")
    AlertDialog(
        onDismissRequest = { onIntent(ActiveRideIntent.DismissInviteDialog) },
        title = { Text("Add riders") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "$from → $to",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                InviteQrCode(content = "bikeride://join/${summary.inviteCode}", modifier = Modifier.size(210.dp))
                Text(summary.inviteCode, style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Scanning joins this trip: same destination, their own turn-by-turn, and everyone on one live map.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    share(
                        "Ride with me on BikeRide 🏍 $from → $to (live now)\n\n" +
                            "Open: bikeride://join/${summary.inviteCode}\nOr enter code ${summary.inviteCode} in the app",
                    )
                },
                shape = PillShape,
            ) { Text("Share link") }
        },
        dismissButton = {
            TextButton(onClick = { onIntent(ActiveRideIntent.DismissInviteDialog) }) { Text("Done") }
        },
    )
}

/** Google Maps–style current speed: plain number + unit in a white circle (no analog dial). */
@Composable
private fun SpeedBadge(speed: Int, unitLabel: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier.size(52.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("$speed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                unitLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Same footprint as [RidersButton], for secondary floating map actions. */
@Composable
private fun MapRoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MyAvatarButton(state: ActiveRideUiState, onIntent: (ActiveRideIntent) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = { onIntent(ActiveRideIntent.OpenMySheet) },
        shape = CircleShape,
        shadowElevation = 3.dp,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        RiderAvatar(
            name = state.myName.ifBlank { "Me" },
            markerIcon = state.myMarkerIcon,
            markerColorHex = state.myMarkerColorHex,
            size = 40.dp,
        )
    }
}

/** Round group button (same footprint as the avatar) with a rider-count badge. */
@Composable
private fun RidersButton(count: Int, onClick: () -> Unit) {
    BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 3.dp,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Groups,
                    contentDescription = "Riders ($count)",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun maneuverIcon(maneuver: String?): ImageVector {
    val m = maneuver?.uppercase().orEmpty()
    return when {
        m.isEmpty() -> Icons.Default.Navigation
        "UTURN" in m || "U_TURN" in m -> Icons.Default.UTurnLeft
        "ROUNDABOUT" in m -> Icons.Default.RoundaboutRight
        "LEFT" in m -> Icons.Default.TurnLeft
        "RIGHT" in m -> Icons.Default.TurnRight
        "MERGE" in m -> Icons.Default.Merge
        "ARRIVE" in m || "DESTINATION" in m -> Icons.Default.Flag
        else -> Icons.Default.Straight
    }
}

private fun networkIcon(type: NetworkType?): ImageVector = when (type) {
    NetworkType.WIFI -> Icons.Default.Wifi
    NetworkType.OFFLINE -> Icons.Default.SignalCellularOff
    else -> Icons.Default.SignalCellularAlt
}

private fun batteryIcon(pct: Int): ImageVector = when {
    pct > 80 -> Icons.Default.BatteryFull
    pct > 55 -> Icons.Default.Battery5Bar
    pct > 30 -> Icons.Default.Battery3Bar
    pct > 15 -> Icons.Default.Battery1Bar
    else -> Icons.Default.BatteryAlert
}

val activeRideModule = module {
    single<LiveRideChannel> { createPlatformLiveRideChannel() }
    viewModel { ActiveRideViewModel(get(), get(), get(), createDeviceTelemetryProvider(), createVoiceGuide(), get()) }
}

/** Shown while there is no signal: navigation keeps working from GPS; sharing resumes automatically. */
@Composable
private fun OfflinePill() {
    Surface(shape = PillShape, color = MaterialTheme.colorScheme.errorContainer, shadowElevation = 3.dp) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Default.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                "No signal · navigation continues, group sees your last spot",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
            )
        }
    }
}
