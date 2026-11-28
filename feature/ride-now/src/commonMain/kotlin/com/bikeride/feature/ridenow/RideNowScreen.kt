package com.bikeride.feature.ridenow

import com.bikeride.core.designsystem.SystemBarIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.foundation.shape.CircleShape
import com.bikeride.core.designsystem.MapLayersButton
import com.bikeride.core.maps.LocalMapLayer
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bikeride.core.common.RideMath
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.location.rememberLocationPermissionRequester
import com.bikeride.core.maps.InteractiveRoutePickerMap
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlacePrediction
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private val FallbackCenter = GeoPoint(lat = 18.5204, lng = 73.8567) // Pune, until GPS answers

@Composable
fun RideNowRoute(
    onOpenLiveRide: (rideId: String) -> Unit,
    onRequireKyc: () -> Unit,
    viewModel: RideNowViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestLocation = rememberLocationPermissionRequester { granted ->
        viewModel.onIntent(RideNowIntent.LocationPermissionResult(granted))
    }
    LaunchedEffect(Unit) { requestLocation() }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is RideNowEffect.OpenLiveRide -> onOpenLiveRide(effect.rideId)
                RideNowEffect.RequireKycVerification -> onRequireKyc()
            }
        }
    }
    RideNowScreen(state = state, onIntent = viewModel::onIntent)
}

@Composable
fun RideNowScreen(state: RideNowUiState, onIntent: (RideNowIntent) -> Unit) {
    SystemBarIcons(darkIcons = true)
    Box(modifier = Modifier.fillMaxSize()) {
        InteractiveRoutePickerMap(
            cameraCenter = state.myLocation ?: FallbackCenter,
            start = state.myLocation,
            destination = state.destination?.let { GeoPoint(it.lat, it.lng) },
            boardingPoints = emptyList(),
            encodedPolyline = state.route?.encodedPolyline.orEmpty(),
            onMapTap = { onIntent(RideNowIntent.MapTapped(it)) },
            modifier = Modifier.fillMaxSize(),
            cameraFocus = state.cameraFocus,
            cameraFocusToken = state.cameraFocusToken,
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SearchBar(state, onIntent)
            if (state.predictions.isNotEmpty()) {
                PredictionList(state.predictions, state.predictionDistances, onIntent)
            } else {
                MapLayersButton(
                    current = LocalMapLayer.current,
                    onSelect = { onIntent(RideNowIntent.SelectMapLayer(it)) },
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MyLocationButton(
                isLocating = state.isLocating,
                onClick = { onIntent(RideNowIntent.LocateMe) },
                modifier = Modifier.align(Alignment.End),
            )
            state.errorMessage?.let { ErrorPill(it) { onIntent(RideNowIntent.DismissError) } }
            if (state.destination != null) {
                TripCard(state, onIntent)
            } else {
                HintPill(if (state.isLocating) "Finding your location…" else "Search or tap the map to pick where you're riding")
            }
        }
    }
}

@Composable
private fun SearchBar(state: RideNowUiState, onIntent: (RideNowIntent) -> Unit) {
    Surface(shape = PillShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        TextField(
            value = state.query,
            onValueChange = { onIntent(RideNowIntent.QueryChanged(it)) },
            placeholder = { Text("Where to?", maxLines = 1) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                when {
                    state.isSearching -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    state.query.isNotEmpty() || state.destination != null ->
                        IconButton(onClick = { onIntent(RideNowIntent.ClearDestination) }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear destination")
                        }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PredictionList(
    predictions: List<PlacePrediction>,
    distances: Map<String, String>,
    onIntent: (RideNowIntent) -> Unit,
) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
            items(predictions, key = { it.placeId }, contentType = { "prediction" }) { prediction ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onIntent(RideNowIntent.SelectPrediction(prediction)) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Default.Place, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(prediction.primaryText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val secondary = listOfNotNull(
                                distances[prediction.placeId],
                                prediction.secondaryText.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                        if (secondary.isNotBlank()) {
                            Text(
                                secondary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun TripCard(state: RideNowUiState, onIntent: (RideNowIntent) -> Unit) {
    val destination = state.destination ?: return
    val route = state.route
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        destination.address.substringBefore(","),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            state.isLoadingRoute -> "Finding the best route…"
                            route != null -> "${RideMath.formatDuration(route.defaultEstimatedDurationSec)} · " +
                                "${RideMath.formatDistanceKm(route.distanceMeters)} · group pace"
                            else -> destination.address
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.QrCode2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Friends join with your QR or code once you start",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PrimaryCtaButton(
                text = "Start",
                icon = Icons.Default.Navigation,
                onClick = { onIntent(RideNowIntent.StartRide) },
                enabled = state.canStart,
                isLoading = state.isStarting,
            )
        }
    }
}

/** Google Maps–style "my location" button: re-reads GPS and centres the map on you. */
@Composable
private fun MyLocationButton(isLocating: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        modifier = modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLocating) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.MyLocation, contentDescription = "Show my location", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun HintPill(text: String) {
    Surface(shape = PillShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ErrorPill(text: String, onDismiss: () -> Unit) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.errorContainer,
        shadowElevation = 4.dp,
        modifier = Modifier.clickable(onClick = onDismiss),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onErrorContainer,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

val rideNowModule = module {
    viewModel { RideNowViewModel(get(), get(), get(), get()) }
}
