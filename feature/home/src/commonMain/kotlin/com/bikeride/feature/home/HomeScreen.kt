package com.bikeride.feature.home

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.designsystem.RideTileCard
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
            title = { Text("Join Ride by QR / Invite Code") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the 8-character invite code or scanned QR link to join the group and view live rider locations.")
                    OutlinedTextField(
                        value = state.inviteCodeInput,
                        onValueChange = { onIntent(HomeIntent.InviteCodeChanged(it)) },
                        label = { Text("Invite Code (e.g. BR8K4M2P)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onIntent(HomeIntent.SubmitInviteCode) }) {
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
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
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
                    Surface(shadowElevation = 6.dp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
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
                                Text(
                                    text = "${state.pendingRadiusKm} km",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = state.pendingRadiusKm.toFloat(),
                                onValueChange = { onIntent(HomeIntent.UpdateMapPickerRadius(it.roundToInt())) },
                                valueRange = 10f..150f,
                                steps = 27,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(15, 30, 50, 100).forEach { km ->
                                    FilterChip(
                                        selected = state.pendingRadiusKm == km,
                                        onClick = { onIntent(HomeIntent.UpdateMapPickerRadius(km)) },
                                        label = { Text("$km km") },
                                    )
                                }
                            }
                            Button(
                                onClick = { onIntent(HomeIntent.ApplyMapPicker) },
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                Text("Apply Area (${state.pendingRadiusKm} km)")
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("BikeRide", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${state.selectedAreaLabel} · ${state.radiusKm} km radius",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Host Ride") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Places Search Box + Map Area/Radius Picker button
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        onClick = { onIntent(HomeIntent.OpenMapPicker) },
                    ) {
                        Icon(Icons.Default.Map, contentDescription = "Pick area & radius on map")
                    }
                }

                if (state.predictions.isNotEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Column {
                            state.predictions.forEachIndexed { idx, pred ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onIntent(HomeIntent.SelectPrediction(pred)) }
                                        .padding(12.dp)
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
                                if (idx < state.predictions.lastIndex) HorizontalDivider()
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Date Range selector (Defaults to Today)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DateRangePreset.entries, key = { it.name }) { preset ->
                        FilterChip(
                            selected = state.datePreset == preset,
                            onClick = { onIntent(HomeIntent.SelectDatePreset(preset)) },
                            label = { Text(preset.label) },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // In-State / Out-of-State filter UI (MVP UI element, post-MVP backend hook ready)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RideScopeFilter.entries.forEach { scope ->
                        FilterChip(
                            selected = state.rideScopeFilter == scope,
                            onClick = { onIntent(HomeIntent.SelectScopeFilter(scope)) },
                            label = { Text(scope.label) },
                        )
                    }
                }
            }

            TabRow(selectedTabIndex = state.activeTab.ordinal) {
                Tab(
                    selected = state.activeTab == HomeFeedTab.NEARBY,
                    onClick = { onIntent(HomeIntent.SwitchTab(HomeFeedTab.NEARBY)) },
                    text = { Text("Nearby Rides") },
                )
                Tab(
                    selected = state.activeTab == HomeFeedTab.FAVORITES,
                    onClick = { onIntent(HomeIntent.SwitchTab(HomeFeedTab.FAVORITES)) },
                    text = { Text("Favorites") },
                )
            }

            val rides = if (state.activeTab == HomeFeedTab.NEARBY) state.nearbyRides else state.favoriteRides
            when {
                state.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.errorMessage != null && rides.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                    }
                }
                rides.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (state.activeTab == HomeFeedTab.NEARBY) {
                                "No rides found within ${state.radiusKm} km for ${state.datePreset.label}. Tap 'Host Ride' to start one!"
                            } else {
                                "No active favorite rides. Expired rides are removed automatically."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(rides, key = { it.id }) { ride ->
                            RideTileCard(
                                ride = ride,
                                onClick = { onOpenRideDetail(ride.id) },
                                onToggleFavorite = { onIntent(HomeIntent.ToggleFavorite(ride)) },
                                onPrimaryAction = { onIntent(HomeIntent.PrimaryRideAction(ride)) },
                            )
                        }
                        item { Spacer(Modifier.height(72.dp)) }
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
