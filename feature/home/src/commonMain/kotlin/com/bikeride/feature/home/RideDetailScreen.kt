package com.bikeride.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.common.RideMath
import com.bikeride.core.maps.InviteQrCode
import com.bikeride.core.maps.RideRouteMapView
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.JoinMode
import com.bikeride.core.model.ParticipantStatus
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideDetailRoute(
    rideId: String,
    onBack: () -> Unit,
    onOpenLiveMap: (String) -> Unit,
    onRequireKyc: () -> Unit,
    viewModel: RideDetailViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showCancelConfirm by remember { mutableStateOf(false) }
    var showInviteQr by remember { mutableStateOf(false) }

    LaunchedEffect(rideId) {
        viewModel.onIntent(RideDetailIntent.Load(rideId))
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect {
            if (it is RideDetailEffect.RequireKycVerification) onRequireKyc()
        }
    }

    val summary = state.detail?.summary

    if (showInviteQr && summary != null) {
        AlertDialog(
            onDismissRequest = { showInviteQr = false },
            title = { Text("Ride Invite & QR Code") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InviteQrCode(
                        content = "bikeride://join/${summary.inviteCode}",
                        modifier = Modifier.size(200.dp),
                    )
                    Text(summary.inviteCode, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Share this QR or code so riders can join and see live locations on the map.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showInviteQr = false }) { Text("Done") }
            },
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("Cancel your spot?") },
            text = { Text("The host will receive an immediate cancellation alert.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelConfirm = false
                        viewModel.onIntent(RideDetailIntent.CancelParticipation)
                    }
                ) { Text("Yes, Cancel") }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text("Keep Spot") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(summary?.title ?: "Ride Details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (summary != null) {
                        IconButton(onClick = { viewModel.onIntent(RideDetailIntent.ToggleFavorite) }) {
                            Icon(
                                imageVector = if (summary.isFavorited) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Toggle favorite",
                            )
                        }
                    }
                },
            )
        }
    ) { padding ->
        if (state.isLoading || state.detail == null) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.isLoading) CircularProgressIndicator()
                else Text(state.errorMessage ?: "Ride unavailable.")
            }
            return@Scaffold
        }

        val detail = state.detail!!
        val ride = detail.summary

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            RideRouteMapView(
                start = GeoPoint(ride.startLat, ride.startLng),
                destination = GeoPoint(ride.destLat, ride.destLng),
                boardingPoints = ride.boardingPoints,
                encodedPolyline = ride.encodedPolyline,
                modifier = Modifier.fillMaxWidth().height(230.dp),
            )

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Route", style = MaterialTheme.typography.titleMedium)
                Text("${ride.startAddress} -> ${ride.destAddress}")
                Text(
                    text = "Est. Journey Time: ${RideMath.formatDuration(ride.estimatedDurationSec)} · ${RideMath.formatDistanceKm(ride.distanceMeters)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Group: ${ride.currentRidersCount}/${ride.maxRiders} (${ride.genderBreakdown.formattedSummary()}) · ${ride.genderPreference.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (ride.boardingPoints.isNotEmpty() && !ride.isViewerHost) {
                    Text("Choose Boarding Point (First 60% of Route)", style = MaterialTheme.typography.titleMedium)
                    FilterChip(
                        selected = state.selectedBoardingPointId == null,
                        onClick = { viewModel.onIntent(RideDetailIntent.SelectBoardingPoint(null)) },
                        label = { Text("Start: ${ride.startAddress}") },
                    )
                    ride.boardingPoints.forEach { bp ->
                        FilterChip(
                            selected = state.selectedBoardingPointId == bp.id,
                            onClick = { viewModel.onIntent(RideDetailIntent.SelectBoardingPoint(bp.id)) },
                            label = { Text("${bp.address} (${(bp.routeProgressRatio * 100).toInt()}%)") },
                        )
                    }
                }

                // Host approval tray for pending requests
                if (ride.isViewerHost) {
                    val pending = detail.participants.filter { it.status == ParticipantStatus.PENDING }
                    if (pending.isNotEmpty()) {
                        Text("Pending Join Requests (${pending.size})", style = MaterialTheme.typography.titleMedium)
                        pending.forEach { req ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(req.fullName, style = MaterialTheme.typography.titleMedium)
                                        Text(req.gender.displayName, style = MaterialTheme.typography.labelMedium)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { viewModel.onIntent(RideDetailIntent.DeclineRequest(req.userId)) }
                                        ) { Text("Decline") }
                                        Button(
                                            onClick = { viewModel.onIntent(RideDetailIntent.ApproveRequest(req.userId)) }
                                        ) { Text("Approve") }
                                    }
                                }
                            }
                        }
                    }
                }

                state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                state.infoMessage?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }

                val isApprovedMember = ride.isViewerHost ||
                    ride.viewerParticipationStatus == ParticipantStatus.APPROVED
                if (isApprovedMember) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { onOpenLiveMap(ride.id) },
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) {
                            Text("Open Live Group Map")
                        }
                        OutlinedButton(
                            onClick = { showInviteQr = true },
                            modifier = Modifier.height(50.dp),
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = "Invite QR")
                        }
                    }
                }

                if (!ride.isViewerHost) {
                    val active = ride.viewerParticipationStatus == ParticipantStatus.APPROVED ||
                        ride.viewerParticipationStatus == ParticipantStatus.PENDING
                    Spacer(Modifier.height(4.dp))
                    if (active) {
                        OutlinedButton(
                            onClick = { showCancelConfirm = true },
                            enabled = !state.isMutating,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            Text("Cancel My Spot (Alerts Host)")
                        }
                    } else {
                        Button(
                            onClick = { viewModel.onIntent(RideDetailIntent.JoinOrRequest) },
                            enabled = !state.isMutating && ride.currentRidersCount < ride.maxRiders,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            Text(
                                if (ride.joinMode == JoinMode.REQUEST_REQUIRED) "Request to Join Ride"
                                else "Join Ride Now"
                            )
                        }
                    }
                }
            }
        }
    }
}
