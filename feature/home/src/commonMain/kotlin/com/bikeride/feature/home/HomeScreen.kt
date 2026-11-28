package com.bikeride.feature.home

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import com.bikeride.core.designsystem.SystemBarIcons
import com.bikeride.core.designsystem.BrandHeaderShape
import com.bikeride.core.designsystem.BrandHeaderBrush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.ButtonDefaults
import com.bikeride.core.model.RideStatus
import com.bikeride.core.designsystem.RideProgressBar
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.BorderStroke
import com.bikeride.core.model.RideVisibility
import com.bikeride.core.designsystem.PrivateBadge
import com.bikeride.core.common.IsoTime
import androidx.compose.material.icons.filled.Mail
import com.bikeride.core.maps.rememberQrScanLauncher
import com.bikeride.core.maps.QrScanResult
import com.bikeride.core.designsystem.PrimaryCtaButton
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Navigation
import com.bikeride.core.designsystem.CompactRideCard
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.foundation.ExperimentalFoundationApi
import com.bikeride.core.model.RideSummary
import androidx.compose.material.icons.filled.Place
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.location.rememberLocationPermissionRequester
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.maps.RideRoutePreviewMap
import kotlin.math.roundToInt
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Composable
fun HomeRoute(
    onOpenRideDetail: (String) -> Unit,
    onOpenActiveRide: (String) -> Unit,
    onSignedOut: () -> Unit,
    onRequireKyc: () -> Unit,
    pendingInviteLink: String? = null,
    onInviteLinkConsumed: () -> Unit = {},
    viewModel: HomeViewModel = koinViewModel(),
) {
    // Ride invite deep link (bikeride://join/CODE) opened from WhatsApp/SMS etc.
    LaunchedEffect(pendingInviteLink) {
        pendingInviteLink?.let { link ->
            onInviteLinkConsumed()
            viewModel.onIntent(HomeIntent.InviteQrScanned(link))
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                HomeEffect.NavigateToAuth -> onSignedOut()
                HomeEffect.RequireKycVerification -> onRequireKyc()
                is HomeEffect.OpenActiveRide -> onOpenActiveRide(effect.rideId)
            }
        }
    }

    // Re-check on every visit so a ride started while away shows the "Resume" card.
    LaunchedEffect(Unit) { viewModel.onIntent(HomeIntent.RefreshActiveRides) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.onIntent(HomeIntent.DismissMessage)
        }
    }

    HomeScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onIntent = viewModel::onIntent,
        onOpenRideDetail = onOpenRideDetail,
        onOpenActiveRide = onOpenActiveRide,
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (HomeIntent) -> Unit,
    onOpenRideDetail: (String) -> Unit,
    onOpenActiveRide: (String) -> Unit,
) {
    val requestLocationPermission = rememberLocationPermissionRequester { granted ->
        onIntent(HomeIntent.LocationPermissionResult(granted))
    }

    LaunchedEffect(Unit) {
        requestLocationPermission()
    }

    val launchQrScanner = rememberQrScanLauncher { result ->
        when (result) {
            is QrScanResult.Scanned -> onIntent(HomeIntent.InviteQrScanned(result.text))
            is QrScanResult.Failed -> onIntent(HomeIntent.ShowMessage(result.message))
            QrScanResult.Cancelled -> Unit
        }
    }

    if (state.isInviteDialogOpen) {
        AlertDialog(
            onDismissRequest = { onIntent(HomeIntent.DismissInviteDialog) },
            shape = RoundedCornerShape(28.dp),
            icon = { Icon(Icons.Default.QrCode2, contentDescription = null) },
            title = { Text("Join a ride") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Scan the host's QR code, or type the invite code they shared.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryCtaButton(
                        text = "Scan QR code",
                        icon = Icons.Default.QrCodeScanner,
                        onClick = {
                            onIntent(HomeIntent.DismissInviteDialog)
                            launchQrScanner()
                        },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        Text("or enter code", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    OutlinedTextField(
                        value = state.inviteCodeInput,
                        onValueChange = { onIntent(HomeIntent.InviteCodeChanged(it.uppercase())) },
                        placeholder = { Text("e.g. BR8K4M2P") },
                        shape = ModernInputShape,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { onIntent(HomeIntent.SubmitInviteCode) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onIntent(HomeIntent.SubmitInviteCode) },
                    enabled = state.inviteCodeInput.isNotBlank(),
                    shape = PillShape,
                ) { Text("Join") }
            },
            dismissButton = {
                TextButton(onClick = { onIntent(HomeIntent.DismissInviteDialog) }) { Text("Cancel") }
            },
        )
    }

    state.pendingExitRide?.let { ride ->
        AlertDialog(
            onDismissRequest = { onIntent(HomeIntent.DismissExitRide) },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Exit this ride?") },
            text = {
                Text("You'll stop sharing your live location for '${ride.title}'. You stay in the ride and can rejoin anytime from Live now.")
            },
            confirmButton = {
                Button(
                    onClick = { onIntent(HomeIntent.ConfirmExitRide) },
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Exit ride") }
            },
            dismissButton = { TextButton(onClick = { onIntent(HomeIntent.DismissExitRide) }) { Text("Stay") } },
        )
    }

    state.pendingEndRide?.let { ride ->
        AlertDialog(
            onDismissRequest = { onIntent(HomeIntent.DismissEndRide) },
            shape = RoundedCornerShape(28.dp),
            title = { Text("End this ride?") },
            text = { Text("'${ride.title}' will be marked complete for everyone and the live map will stop.") },
            confirmButton = {
                Button(onClick = { onIntent(HomeIntent.ConfirmEndRide) }, shape = PillShape) { Text("End ride") }
            },
            dismissButton = { TextButton(onClick = { onIntent(HomeIntent.DismissEndRide) }) { Text("Keep riding") } },
        )
    }

    state.pendingDeleteRide?.let { ride ->
        val riders = (ride.currentRidersCount - 1).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { onIntent(HomeIntent.DismissDeleteRide) },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Delete this ride?") },
            text = {
                Text(
                    if (riders > 0) {
                        "'${ride.title}' will be cancelled and removed. $riders rider(s) who joined will be notified."
                    } else {
                        "'${ride.title}' will be cancelled and removed from Explore."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = { onIntent(HomeIntent.ConfirmDeleteRide) },
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete ride") }
            },
            dismissButton = { TextButton(onClick = { onIntent(HomeIntent.DismissDeleteRide) }) { Text("Keep ride") } },
        )
    }

    if (state.isLocationSheetOpen) {
        LocationSheet(
            state = state,
            onIntent = onIntent,
            onUseMyLocation = {
                onIntent(HomeIntent.DismissLocationSheet)
                requestLocationPermission()
            },
        )
    }

    val rides = when (state.activeTab) {
        HomeFeedTab.NEARBY -> state.nearbyRides
        HomeFeedTab.LIVE -> state.liveRides
        HomeFeedTab.FAVORITES -> state.favoriteRides
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // The blue header draws behind the status bar itself; side navigation bar in landscape only.
        contentWindowInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            HomeHeader(state = state, onIntent = onIntent)
            HomeRideList(
                state = state,
                rides = rides,
                onIntent = onIntent,
                onOpenRideDetail = onOpenRideDetail,
                onOpenActiveRide = onOpenActiveRide,
            )
        }
    }
}

@Composable
private fun HomeHeader(
    state: HomeUiState,
    onIntent: (HomeIntent) -> Unit,
) {
    SystemBarIcons(darkIcons = false)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BrandHeaderBrush, BrandHeaderShape)
            .statusBarsPadding()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = { onIntent(HomeIntent.OpenLocationSheet) },
                shape = PillShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Default.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Rides near",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${state.selectedAreaLabel} · ${state.radiusKm} km",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.Default.ExpandMore,
                        contentDescription = "Change location",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { onIntent(HomeIntent.OpenInviteDialog) }) {
                Icon(
                    Icons.Default.QrCode2,
                    contentDescription = "Join by invite or QR",
                    tint = Color.White,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HomeFeedTab.entries.forEach { tab ->
                val label = when (tab) {
                    HomeFeedTab.NEARBY -> "Upcoming (${state.nearbyRides.size})"
                    HomeFeedTab.LIVE -> "Live (${state.liveRides.size})"
                    HomeFeedTab.FAVORITES -> "Saved (${state.favoriteRides.size})"
                }
                FilterChip(
                    selected = state.activeTab == tab,
                    onClick = { onIntent(HomeIntent.SwitchTab(tab)) },
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            when (tab) {
                                HomeFeedTab.NEARBY -> Icons.Default.Explore
                                HomeFeedTab.LIVE -> Icons.Default.Sensors
                                HomeFeedTab.FAVORITES -> Icons.Default.FavoriteBorder
                            },
                            contentDescription = null,
                            tint = when {
                                tab == HomeFeedTab.LIVE && state.liveRides.isNotEmpty() -> MaterialTheme.colorScheme.error
                                state.activeTab == tab -> MaterialTheme.colorScheme.primary
                                else -> Color.White
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    shape = PillShape,
                    // White-on-blue chips to sit on the brand header; the selected tab is a solid white pill.
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        labelColor = Color.White,
                        selectedContainerColor = Color.White,
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = state.activeTab == tab,
                        borderColor = Color.White.copy(alpha = 0.35f),
                        selectedBorderColor = Color.White,
                    ),
                )
            }
        }
    }
}

/** A host's invitation with a reserved spot; accepting confirms the seat. */
@Composable
private fun InvitationCard(
    ride: RideSummary,
    isResponding: Boolean,
    onOpen: () -> Unit,
    onRespond: (accept: Boolean) -> Unit,
) {
    val time = remember(ride.scheduledAtIso) { IsoTime.formatLocalClockTime(ride.scheduledAtIso) }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Mail, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    "${ride.hostName} invited you",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (ride.visibility == RideVisibility.PRIVATE) PrivateBadge()
            }
            Text(ride.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    "${ride.startAddress.substringBefore(",")} → ${ride.destAddress.substringBefore(",")}",
                    time,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = { onRespond(false) }, enabled = !isResponding) { Text("Decline") }
                Button(onClick = { onRespond(true) }, enabled = !isResponding, shape = PillShape) {
                    Text(if (isResponding) "…" else "Accept")
                }
            }
        }
    }
}

@Composable
private fun ActiveRideAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: androidx.compose.ui.graphics.Color,
    isBusy: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = !isBusy,
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier.heightIn(min = 32.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** A live ride the rider stepped out of: regular ride tile plus a "Rejoin" action (no progress card). */
@Composable
private fun ExitedLiveRideRow(
    ride: RideSummary,
    onOpen: () -> Unit,
    onRejoin: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompactRideCard(
            ride = ride,
            onClick = onOpen,
            onToggleFavorite = onToggleFavorite,
            thumbnail = { thumbModifier ->
                RideRoutePreviewMap(
                    start = GeoPoint(ride.startLat, ride.startLng),
                    destination = GeoPoint(ride.destLat, ride.destLng),
                    boardingPoints = emptyList(),
                    encodedPolyline = ride.encodedPolyline,
                    modifier = thumbModifier,
                    compact = true,
                )
            },
        )
        Button(
            onClick = onRejoin,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        ) {
            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Rejoin live ride")
        }
    }
}

/** Google Maps–style "trip in progress" card so riders can return to live navigation. */
@Composable
private fun ActiveRideCard(
    ride: RideSummary,
    progress: Float?,
    isOffRoute: Boolean,
    isBusy: Boolean,
    onResume: () -> Unit,
    onIntent: (HomeIntent) -> Unit,
) {
    var showInvite by remember { mutableStateOf(false) }
    if (showInvite) InviteRidersDialog(ride, onDismiss = { showInvite = false })
    Surface(
        onClick = onResume,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Default.Navigation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when {
                            progress != null && !isOffRoute -> "Ride in progress · ${(progress * 100).toInt()}% done"
                            isOffRoute -> "Ride in progress · off route"
                            else -> "Ride in progress"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "${ride.startAddress.substringBefore(",")} → ${ride.destAddress.substringBefore(",")}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(onClick = onResume, shape = PillShape) { Text("Resume") }
            }
            RideProgressBar(fraction = progress ?: 0f, bikeColorHex = "#1A73E8", modifier = Modifier.padding(end = 4.dp))
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (ride.inviteCode.isNotBlank()) {
                    ActiveRideAction("Invite", Icons.Default.PersonAdd, MaterialTheme.colorScheme.primary, isBusy) {
                        showInvite = true
                    }
                }
                if (ride.isViewerHost) {
                    ActiveRideAction("End ride", Icons.Default.Flag, MaterialTheme.colorScheme.primary, isBusy) {
                        onIntent(HomeIntent.RequestEndRide(ride))
                    }
                    ActiveRideAction("Delete", Icons.Default.DeleteOutline, MaterialTheme.colorScheme.error, isBusy) {
                        onIntent(HomeIntent.RequestDeleteRide(ride))
                    }
                } else {
                    ActiveRideAction("Exit ride", Icons.AutoMirrored.Filled.ExitToApp, MaterialTheme.colorScheme.error, isBusy) {
                        onIntent(HomeIntent.RequestExitRide(ride))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LocationSheet(
    state: HomeUiState,
    onIntent: (HomeIntent) -> Unit,
    onUseMyLocation: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = { onIntent(HomeIntent.DismissLocationSheet) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Location", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { onIntent(HomeIntent.SearchQueryChanged(it)) },
                placeholder = { Text("Search a city or area", maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = PillShape,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.predictions.isNotEmpty()) {
                Column {
                    state.predictions.forEach { pred ->
                        ListItem(
                            headlineContent = { Text(pred.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = pred.secondaryText.takeIf { it.isNotBlank() }?.let { secondary ->
                                { Text(secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            },
                            leadingContent = { Icon(Icons.Default.Place, contentDescription = null) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.clickable { onIntent(HomeIntent.SelectPrediction(pred)) },
                        )
                    }
                }
            } else {
                ListItem(
                    headlineContent = { Text("Use my current location") },
                    leadingContent = {
                        Icon(Icons.Default.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.clickable(onClick = onUseMyLocation),
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Search radius", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "${state.pendingRadiusKm} km",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = state.pendingRadiusKm.toFloat(),
                onValueChange = { onIntent(HomeIntent.RadiusChanged(it.roundToInt())) },
                onValueChangeFinished = { onIntent(HomeIntent.RadiusChangeFinished) },
                valueRange = 10f..150f,
                steps = 27,
            )
        }
    }
}

/** Single scrolling list (active ride, invitations, then rides) so short/landscape screens never squash. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRideList(
    state: HomeUiState,
    rides: List<RideSummary>,
    onIntent: (HomeIntent) -> Unit,
    onOpenRideDetail: (String) -> Unit,
    onOpenActiveRide: (String) -> Unit,
) {
    val sections = remember(rides, state.activeTab) {
        if (state.activeTab == HomeFeedTab.LIVE) {
            listOf(RideDaySection("On the road now", rides)).filter { it.rides.isNotEmpty() }
        } else {
            groupRidesByDay(rides)
        }
    }
    val listState = rememberLazyListState()
    // Active-ride / invitation cards arrive after the ride list; LazyColumn would keep its anchor and hide
    // them just above the viewport, so jump back to the top unless the user has scrolled further down.
    val pinnedCardCount = (if (state.activeRide != null && !state.hasExitedActiveRide) 1 else 0) + state.invitations.size
    LaunchedEffect(pinnedCardCount) {
        if (pinnedCardCount > 0 && listState.firstVisibleItemIndex <= pinnedCardCount) listState.animateScrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
    ) {
        state.activeRide?.takeIf { !state.hasExitedActiveRide }?.let { ride ->
            item(key = "active_${ride.id}", contentType = "active_ride") {
                ActiveRideCard(
                    ride = ride,
                    progress = state.activeRideProgress,
                    isOffRoute = state.isOffActiveRoute,
                    isBusy = state.isUpdatingActiveRide,
                    onResume = { onOpenActiveRide(ride.id) },
                    onIntent = onIntent,
                )
            }
        }
        state.activeRide?.takeIf { state.hasExitedActiveRide }?.let { ride ->
            item(key = "live_now_header", contentType = "day_header") {
                Text(
                    text = "Live now",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                )
            }
            item(key = "live_now_${ride.id}", contentType = "live_now") {
                ExitedLiveRideRow(
                    ride = ride,
                    onOpen = { onOpenRideDetail(ride.id) },
                    onRejoin = { onIntent(HomeIntent.RejoinRide(ride)) },
                    onToggleFavorite = { onIntent(HomeIntent.ToggleFavorite(ride)) },
                )
            }
        }
        items(state.invitations, key = { "invite_${it.id}" }, contentType = { "invitation" }) { ride ->
            InvitationCard(
                ride = ride,
                isResponding = state.respondingInvitationId == ride.id,
                onOpen = { onOpenRideDetail(ride.id) },
                onRespond = { accept -> onIntent(HomeIntent.RespondToInvitation(ride.id, accept)) },
            )
        }

        when {
            state.isLoading -> item(key = "loading", contentType = "status") {
                Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.errorMessage != null && rides.isEmpty() -> item(key = "error", contentType = "status") {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                    StatusBanner(message = state.errorMessage, isError = true, modifier = Modifier.widthIn(max = 520.dp))
                }
            }
            rides.isEmpty() -> item(key = "empty", contentType = "status") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (state.activeTab) {
                                    HomeFeedTab.NEARBY -> Icons.Default.Explore
                                    HomeFeedTab.LIVE -> Icons.Default.Sensors
                                    HomeFeedTab.FAVORITES -> Icons.Default.FavoriteBorder
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    Text(
                        text = when (state.activeTab) {
                            HomeFeedTab.NEARBY -> "No upcoming rides nearby"
                            HomeFeedTab.LIVE -> "No rides on the road nearby"
                            HomeFeedTab.FAVORITES -> "No saved rides"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = when (state.activeTab) {
                            HomeFeedTab.NEARBY -> "Try a bigger radius or another location — or host the first ride."
                            HomeFeedTab.LIVE -> "Public rides that have already started near you show up here."
                            HomeFeedTab.FAVORITES -> "Save upcoming rides to find them here. Expired rides are removed automatically."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            else -> sections.forEach { section ->
                stickyHeader(key = "header_${section.label}", contentType = "day_header") {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                        )
                    }
                }
                items(items = section.rides, key = { it.id }, contentType = { "ride_row" }) { ride ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        CompactRideCard(
                            ride = ride,
                            onClick = { onOpenRideDetail(ride.id) },
                            onToggleFavorite = { onIntent(HomeIntent.ToggleFavorite(ride)) },
                            onDelete = if (ride.isViewerHost && ride.status.isDeletable()) {
                                { onIntent(HomeIntent.RequestDeleteRide(ride)) }
                            } else {
                                null
                            },
                            modifier = Modifier.widthIn(max = 720.dp),
                            thumbnail = { thumbModifier ->
                                RideRoutePreviewMap(
                                    start = GeoPoint(ride.startLat, ride.startLng),
                                    destination = GeoPoint(ride.destLat, ride.destLng),
                                    boardingPoints = emptyList(),
                                    encodedPolyline = ride.encodedPolyline,
                                    modifier = thumbModifier,
                                    compact = true,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

val homeModule = module {
    viewModel { HomeViewModel(get(), get(), get(), get(), get(), get()) }
    viewModel { RideDetailViewModel(get()) }
}
