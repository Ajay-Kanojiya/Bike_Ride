package com.bikeride.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.RideTileCard
import com.bikeride.core.designsystem.ScreenWidthClass
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.location.rememberLocationPermissionRequester
import com.bikeride.core.maps.SearchAreaPickerMap
import com.bikeride.core.model.RideScopeFilter
import kotlin.math.roundToInt
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Composable
fun HomeRoute(
    onOpenRideDetail: (String) -> Unit,
    onOpenActiveRide: (String) -> Unit,
    onHostRide: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignedOut: () -> Unit,
    onRequireKyc: () -> Unit,
    viewModel: HomeViewModel = koinViewModel(),
) {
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
        onHostRide = onHostRide,
        onOpenProfile = onOpenProfile,
        onOpenSettings = onOpenSettings,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (HomeIntent) -> Unit,
    onOpenRideDetail: (String) -> Unit,
    onHostRide: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val requestLocationPermission = rememberLocationPermissionRequester { granted ->
        onIntent(HomeIntent.LocationPermissionResult(granted))
    }

    LaunchedEffect(Unit) {
        requestLocationPermission()
    }

    if (state.isInviteDialogOpen) {
        AlertDialog(
            onDismissRequest = { onIntent(HomeIntent.DismissInviteDialog) },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Join Ride by Invite / QR") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter the 8-character invite code or scanned QR link to join the group and view live rider locations.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.inviteCodeInput,
                        onValueChange = { onIntent(HomeIntent.InviteCodeChanged(it)) },
                        label = { Text("Invite Code (e.g. BR8K4M2P)") },
                        shape = ModernInputShape,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onIntent(HomeIntent.SubmitInviteCode) },
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Join & Open Live Map")
                }
            },
            dismissButton = {
                TextButton(onClick = { onIntent(HomeIntent.DismissInviteDialog) }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (state.isMapPickerOpen) {
        Dialog(
            onDismissRequest = { onIntent(HomeIntent.DismissMapPicker) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        title = { Text("Choose Search Area & Radius") },
                        navigationIcon = {
                            IconButton(onClick = { onIntent(HomeIntent.DismissMapPicker) }) {
                                Icon(Icons.Default.Close, contentDescription = "Close map picker")
                            }
                        },
                    )
                },
            ) { dialogPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(dialogPadding),
                ) {
                    SearchAreaPickerMap(
                        center = state.pendingMapCenter,
                        radiusKm = state.pendingRadiusKm,
                        onCenterPicked = { onIntent(HomeIntent.UpdateMapPickerCenter(it)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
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
                                    .widthIn(max = 680.dp)
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Pan, zoom & tap anywhere on the map to set your search center.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Search Radius", style = MaterialTheme.typography.titleMedium)
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Text(
                                            text = "${state.pendingRadiusKm} km",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                Slider(
                                    value = state.pendingRadiusKm.toFloat(),
                                    onValueChange = { onIntent(HomeIntent.UpdateMapPickerRadius(it.roundToInt())) },
                                    valueRange = 10f..150f,
                                    steps = 27,
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf(15, 30, 50, 100)) { km ->
                                        FilterChip(
                                            selected = state.pendingRadiusKm == km,
                                            onClick = { onIntent(HomeIntent.UpdateMapPickerRadius(km)) },
                                            label = { Text("$km km") },
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                    }
                                }
                                PrimaryCtaButton(
                                    text = "Apply Area (${state.pendingRadiusKm} km)",
                                    onClick = { onIntent(HomeIntent.ApplyMapPicker) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Column {
                        Text(
                            text = "BikeRide",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${state.selectedAreaLabel} · ${state.radiusKm} km",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onIntent(HomeIntent.OpenInviteDialog) }) {
                        Icon(Icons.Default.QrCode2, contentDescription = "Join by Invite or QR")
                    }
                    IconButton(onClick = onOpenProfile) {
                        Icon(Icons.Default.Person, contentDescription = "Rider Profile")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                    IconButton(onClick = { onIntent(HomeIntent.SignOut) }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign Out")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onHostRide,
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Host Ride", fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            val columns = when (layout.widthClass) {
                ScreenWidthClass.COMPACT -> 1
                ScreenWidthClass.MEDIUM -> 2
                ScreenWidthClass.EXPANDED -> if (layout.maxWidth >= 1120.dp) 3 else 2
            }

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1240.dp),
                ) {
                    // Search + Filters header panel
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = layout.horizontalPadding, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = { onIntent(HomeIntent.SearchQueryChanged(it)) },
                                placeholder = { Text("Search area (${state.radiusKm} km)") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { requestLocationPermission() }) {
                                        Icon(Icons.Default.MyLocation, contentDescription = "Use current location")
                                    }
                                },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalIconButton(
                                onClick = { onIntent(HomeIntent.OpenMapPicker) },
                                modifier = Modifier.size(54.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Default.Map, contentDescription = "Pick area & radius on map")
                            }
                        }

                        if (state.predictions.isNotEmpty()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) {
                                Column {
                                    state.predictions.forEachIndexed { idx, pred ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onIntent(HomeIntent.SelectPrediction(pred)) }
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Text(pred.primaryText, style = MaterialTheme.typography.titleMedium)
                                            if (pred.secondaryText.isNotBlank()) {
                                                Text(
                                                    pred.secondaryText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (idx < state.predictions.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        }
                                    }
                                }
                            }
                        }

                        // Date Range + Ride Scope filter strip (scrolls cleanly on all widths)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DateRangePreset.entries, key = { it.name }) { preset ->
                                FilterChip(
                                    selected = state.datePreset == preset,
                                    onClick = { onIntent(HomeIntent.SelectDatePreset(preset)) },
                                    label = { Text(preset.label) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                            items(RideScopeFilter.entries, key = { it.name }) { scope ->
                                FilterChip(
                                    selected = state.rideScopeFilter == scope,
                                    onClick = { onIntent(HomeIntent.SelectScopeFilter(scope)) },
                                    label = { Text(scope.label) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                )
                            }
                        }

                        // Modern Segmented Pill Switcher for Nearby vs Favorites
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                HomeFeedTab.entries.forEach { tab ->
                                    val selected = state.activeTab == tab
                                    val label = when (tab) {
                                        HomeFeedTab.NEARBY -> "Nearby Rides (${state.nearbyRides.size})"
                                        HomeFeedTab.FAVORITES -> "Favorites (${state.favoriteRides.size})"
                                    }
                                    Surface(
                                        onClick = { onIntent(HomeIntent.SwitchTab(tab)) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shadowElevation = if (selected) 1.dp else 0.dp,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val rides = if (state.activeTab == HomeFeedTab.NEARBY) state.nearbyRides else state.favoriteRides
                    when {
                        state.isLoading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        state.errorMessage != null && rides.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(layout.horizontalPadding),
                                contentAlignment = Alignment.Center,
                            ) {
                                StatusBanner(
                                    message = state.errorMessage,
                                    isError = true,
                                    modifier = Modifier.widthIn(max = 520.dp),
                                )
                            }
                        }
                        rides.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    modifier = Modifier.widthIn(max = 420.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.size(72.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (state.activeTab == HomeFeedTab.NEARBY) Icons.Default.Explore else Icons.Default.FavoriteBorder,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(34.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (state.activeTab == HomeFeedTab.NEARBY) "No rides in this area yet" else "No active favorites",
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = if (state.activeTab == HomeFeedTab.NEARBY) {
                                            "No rides found within ${state.radiusKm} km for ${state.datePreset.label}. Tap 'Host Ride' to start one!"
                                        } else {
                                            "Save upcoming rides to find them here. Expired rides are removed automatically."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = layout.horizontalPadding,
                                    end = layout.horizontalPadding,
                                    top = 8.dp,
                                    bottom = 96.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(
                                    items = rides,
                                    key = { it.id },
                                    contentType = { "ride_tile" },
                                ) { ride ->
                                    RideTileCard(
                                        ride = ride,
                                        onClick = { onOpenRideDetail(ride.id) },
                                        onToggleFavorite = { onIntent(HomeIntent.ToggleFavorite(ride)) },
                                        onPrimaryAction = { onIntent(HomeIntent.PrimaryRideAction(ride)) },
                                    )
                                }
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

val homeModule = module {
    viewModel { HomeViewModel(get(), get(), get(), get(), get()) }
    viewModel { RideDetailViewModel(get()) }
}
