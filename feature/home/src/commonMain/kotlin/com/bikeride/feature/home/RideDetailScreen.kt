package com.bikeride.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Signpost
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.bikeride.core.model.RideSummary
import com.bikeride.core.maps.rememberShareTextLauncher
import com.bikeride.core.common.IsoTime
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Mail
import com.bikeride.core.model.RideVisibility
import androidx.compose.foundation.layout.heightIn
import com.bikeride.core.model.RideStatus
import androidx.compose.material.icons.filled.Lock
import com.bikeride.core.designsystem.PillShape
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.common.RideMath
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.MetricPill
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.SectionCard
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.maps.InviteQrCode
import com.bikeride.core.maps.RideRouteMapView
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.JoinMode
import com.bikeride.core.model.ParticipantStatus
import com.bikeride.core.model.RideDetail
import org.koin.compose.viewmodel.koinViewModel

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
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showInviteQr by remember { mutableStateOf(false) }

    LaunchedEffect(rideId) {
        viewModel.onIntent(RideDetailIntent.Load(rideId))
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                RideDetailEffect.RequireKycVerification -> onRequireKyc()
                RideDetailEffect.RideDeleted -> onBack()
            }
        }
    }

    val summary = state.detail?.summary

    if (showInviteQr && summary != null) {
        AlertDialog(
            onDismissRequest = { showInviteQr = false },
            shape = RoundedCornerShape(24.dp),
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
                    Text(
                        text = summary.inviteCode,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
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

    if (showDeleteConfirm && summary != null) {
        val riderCount = (summary.currentRidersCount - 1).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Delete this ride?") },
            text = {
                Text(
                    if (riderCount > 0) {
                        "'${summary.title}' will be cancelled and removed. $riderCount rider(s) who joined or requested will be notified."
                    } else {
                        "'${summary.title}' will be cancelled and removed from Explore."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.onIntent(RideDetailIntent.DeleteRide)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = PillShape,
                ) { Text("Delete ride") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Keep ride") }
            },
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Cancel your spot?") },
            text = { Text("The host will receive an immediate cancellation alert.") },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelConfirm = false
                        viewModel.onIntent(RideDetailIntent.CancelParticipation)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Yes, Cancel") }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text("Keep Spot") }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = summary?.title ?: "Ride Details",
                subtitle = summary?.let { "Hosted by ${it.hostName}" },
                onBack = onBack,
                actions = {
                    if (summary != null) {
                        IconButton(onClick = { viewModel.onIntent(RideDetailIntent.ToggleFavorite) }) {
                            Icon(
                                imageVector = if (summary.isFavorited) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Toggle favorite",
                                tint = if (summary.isFavorited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (state.isLoading || state.detail == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator()
                } else {
                    StatusBanner(
                        message = state.errorMessage ?: "Ride unavailable.",
                        isError = true,
                        modifier = Modifier.padding(24.dp).widthIn(max = 480.dp),
                    )
                }
            }
            return@Scaffold
        }

        val detail = state.detail!!
        val ride = detail.summary

        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            if (layout.isExpanded) {
                // Two-pane tablet/wide layout: sticky route map on left, scrollable details on right
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = layout.horizontalPadding, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .navigationBarsPadding(),
                    ) {
                        RideRouteMapView(
                            start = GeoPoint(ride.startLat, ride.startLng),
                            destination = GeoPoint(ride.destLat, ride.destLng),
                            boardingPoints = ride.boardingPoints,
                            encodedPolyline = ride.encodedPolyline,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        RideDetailBody(
                            detail = detail,
                            state = state,
                            onIntent = viewModel::onIntent,
                            onOpenLiveMap = onOpenLiveMap,
                            onShowInviteQr = { showInviteQr = true },
                            onRequestCancel = { showCancelConfirm = true },
                            onRequestDelete = { showDeleteConfirm = true },
                        )
                    }
                }
            } else {
                // Single-column phone / medium layout
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(horizontal = layout.horizontalPadding, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (layout.isWide) 280.dp else 230.dp),
                        ) {
                            RideRouteMapView(
                                start = GeoPoint(ride.startLat, ride.startLng),
                                destination = GeoPoint(ride.destLat, ride.destLng),
                                boardingPoints = ride.boardingPoints,
                                encodedPolyline = ride.encodedPolyline,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        RideDetailBody(
                            detail = detail,
                            state = state,
                            onIntent = viewModel::onIntent,
                            onOpenLiveMap = onOpenLiveMap,
                            onShowInviteQr = { showInviteQr = true },
                            onRequestCancel = { showCancelConfirm = true },
                            onRequestDelete = { showDeleteConfirm = true },
                        )

                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RideDetailBody(
    detail: RideDetail,
    state: RideDetailUiState,
    onIntent: (RideDetailIntent) -> Unit,
    onOpenLiveMap: (String) -> Unit,
    onShowInviteQr: () -> Unit,
    onRequestCancel: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val ride = detail.summary

    if (ride.visibility == RideVisibility.PRIVATE) PrivateRideNotice(isHost = ride.isViewerHost)

    // Route & Metrics Section
    SectionCard(
        title = "Route & Schedule",
        subtitle = listOfNotNull(
            ride.genderPreference.displayName,
            if (ride.visibility == RideVisibility.PRIVATE) "Private · invite only" else ride.joinMode.label,
        ).joinToString(" · "),
        icon = Icons.Default.Route,
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary)
                    )
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column {
                        Text(
                            text = "START",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(ride.startAddress, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    Column {
                        Text(
                            text = "DESTINATION",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(ride.destAddress, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricPill(
                icon = Icons.Default.Schedule,
                label = "${RideMath.formatDuration(ride.estimatedDurationSec)} · ${RideMath.formatDistanceKm(ride.distanceMeters)}",
            )
            MetricPill(
                icon = Icons.Default.Group,
                label = "${ride.currentRidersCount}/${ride.maxRiders} (${ride.genderBreakdown.formattedSummary()})",
            )
        }
    }

    // Mid-Route Boarding Points Selector
    if (ride.boardingPoints.isNotEmpty() && !ride.isViewerHost) {
        SectionCard(
            title = "Choose Boarding Point",
            subtitle = "Available along the first 60% of the route",
            icon = Icons.Default.Signpost,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val startSelected = state.selectedBoardingPointId == null
                FilterChip(
                    selected = startSelected,
                    onClick = { onIntent(RideDetailIntent.SelectBoardingPoint(null)) },
                    label = { Text("Start: ${ride.startAddress}") },
                    leadingIcon = if (startSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
                ride.boardingPoints.forEach { bp ->
                    val bpSelected = state.selectedBoardingPointId == bp.id
                    FilterChip(
                        selected = bpSelected,
                        onClick = { onIntent(RideDetailIntent.SelectBoardingPoint(bp.id)) },
                        label = { Text("${bp.address} (${(bp.routeProgressRatio * 100).toInt()}%)") },
                        leadingIcon = if (bpSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
        }
    }

    // Host approval tray for pending requests
    if (ride.isViewerHost) {
        val pending = detail.participants.filter { it.status == ParticipantStatus.PENDING }
        if (pending.isNotEmpty()) {
            SectionCard(
                title = "Pending Join Requests (${pending.size})",
                icon = Icons.Default.Group,
            ) {
                pending.forEach { req ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.fullName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    req.gender.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onIntent(RideDetailIntent.DeclineRequest(req.userId)) },
                                    shape = RoundedCornerShape(12.dp),
                                ) { Text("Decline") }
                                Button(
                                    onClick = { onIntent(RideDetailIntent.ApproveRequest(req.userId)) },
                                    shape = RoundedCornerShape(12.dp),
                                ) { Text("Approve") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (ride.isViewerHost) {
        val invited = detail.participants.filter { it.status == ParticipantStatus.INVITED }
        if (invited.isNotEmpty()) {
            SectionCard(
                title = "Invited · waiting (${invited.size})",
                subtitle = "Spots are held until they accept, decline or the invite expires",
                icon = Icons.Default.Mail,
            ) {
                invited.forEach { rider ->
                    Text(
                        "• ${rider.fullName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    state.errorMessage?.let { StatusBanner(message = it, isError = true) }
    state.infoMessage?.let { StatusBanner(message = it, isError = false) }

    val isApprovedMember = ride.isViewerHost ||
        ride.viewerParticipationStatus == ParticipantStatus.APPROVED
    if (isApprovedMember) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryCtaButton(
                text = "Open Live Group Map",
                onClick = { onOpenLiveMap(ride.id) },
                icon = Icons.Default.Navigation,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onShowInviteQr,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.height(54.dp),
            ) {
                Icon(Icons.Default.QrCode2, contentDescription = "Invite QR")
            }
            if (ride.inviteCode.isNotBlank()) {
                val share = rememberShareTextLauncher()
                OutlinedButton(
                    onClick = { share(inviteShareText(ride)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.height(54.dp),
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share invite link")
                }
            }
        }
    }

    if (ride.isViewerHost && ride.status.isDeletable()) {
        OutlinedButton(
            onClick = onRequestDelete,
            enabled = !state.isMutating,
            shape = PillShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Delete ride", style = MaterialTheme.typography.labelLarge)
        }
    }

    if (!ride.isViewerHost && ride.viewerParticipationStatus == ParticipantStatus.INVITED) {
        SectionCard(
            title = "You're invited",
            subtitle = "${ride.hostName} saved a spot for you",
            icon = Icons.Default.Mail,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { onIntent(RideDetailIntent.RespondToInvitation(accept = false)) },
                    enabled = !state.isMutating,
                    shape = PillShape,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Decline") }
                Button(
                    onClick = { onIntent(RideDetailIntent.RespondToInvitation(accept = true)) },
                    enabled = !state.isMutating,
                    shape = PillShape,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Accept") }
            }
        }
    } else if (!ride.isViewerHost) {
        val active = ride.viewerParticipationStatus == ParticipantStatus.APPROVED ||
            ride.viewerParticipationStatus == ParticipantStatus.PENDING
        if (active) {
            OutlinedButton(
                onClick = onRequestCancel,
                enabled = !state.isMutating,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text(
                    text = "Cancel My Spot (Alerts Host)",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        } else if (ride.status == RideStatus.IN_PROGRESS) {
            StatusBanner(
                message = "This ride is already on the road. Ask the host or a rider for the invite link or QR to join.",
                isError = false,
            )
        } else {
            PrimaryCtaButton(
                text = if (ride.joinMode == JoinMode.REQUEST_REQUIRED) "Request to Join Ride" else "Join Ride Now",
                onClick = { onIntent(RideDetailIntent.JoinOrRequest) },
                enabled = ride.currentRidersCount < ride.maxRiders,
                isLoading = state.isMutating,
            )
        }
    }
}

/** Explains what "private" means right where riders look, instead of a tiny tag. */
@Composable
private fun PrivateRideNotice(isHost: Boolean) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Private ride · invite only", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (isHost) {
                        "Hidden from Explore. Only riders with your QR or code can see and join it."
                    } else {
                        "Hidden from Explore. Only people the host shared the QR or code with can see it."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                )
            }
        }
    }
}
