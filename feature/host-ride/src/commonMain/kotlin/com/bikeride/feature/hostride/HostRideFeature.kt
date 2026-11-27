package com.bikeride.feature.hostride

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditRoad
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.common.RideMath
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.CenteredResponsiveColumn
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.SectionCard
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.location.LocationProvider
import com.bikeride.core.maps.InteractiveRoutePickerMap
import com.bikeride.core.maps.PlacesSearchClient
import com.bikeride.core.maps.RideRouteMapView
import com.bikeride.core.model.BoardingPoint
import com.bikeride.core.model.GenderPreference
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.JoinMode
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.model.RoutePreview
import com.bikeride.core.network.BikeRideApi
import com.bikeride.core.network.CreateRideRequestDto
import com.bikeride.core.network.toDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

enum class PlaceFieldTarget(val label: String) {
    START("Start Location"),
    DESTINATION("Destination"),
    BOARDING("Mid-Route Boarding Stop"),
}

@Immutable
data class HostRideUiState(
    val title: String = "",
    val mapCenter: GeoPoint = GeoPoint(lat = 12.9716, lng = 77.5946),
    val userState: String? = null,
    val userCountry: String? = null,
    val startQuery: String = "",
    val destQuery: String = "",
    val boardingQuery: String = "",
    val activePlaceField: PlaceFieldTarget? = null,
    val predictions: List<PlacePrediction> = emptyList(),
    val startPlace: PlaceLocation? = null,
    val destPlace: PlaceLocation? = null,
    val boardingPoints: List<PlaceLocation> = emptyList(),
    val routePreview: RoutePreview? = null,
    // Dedicated one-at-a-time modal map picker state
    val mapPickerTarget: PlaceFieldTarget? = null,
    val pendingPinLocation: PlaceLocation? = null,
    val isResolvingPin: Boolean = false,
    val customDurationMinutesText: String = "",
    val hasUserEditedDuration: Boolean = false,
    val scheduledDateText: String = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString(),
    val scheduledTimeText: String = "06:30",
    val maxRidersText: String = "8",
    val genderPreference: GenderPreference = GenderPreference.ANY,
    val requireApproval: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface HostRideIntent {
    data class TitleChanged(val value: String) : HostRideIntent
    data class OpenMapPicker(val target: PlaceFieldTarget) : HostRideIntent
    data object DismissMapPicker : HostRideIntent
    data class MapTappedInPicker(val point: GeoPoint) : HostRideIntent
    data object ConfirmMapPin : HostRideIntent
    data class PlaceQueryChanged(val target: PlaceFieldTarget, val query: String) : HostRideIntent
    data class SelectPrediction(val prediction: PlacePrediction) : HostRideIntent
    data class RemoveBoardingPoint(val index: Int) : HostRideIntent
    data class CustomDurationChanged(val minutesText: String) : HostRideIntent
    data class DateChanged(val value: String) : HostRideIntent
    data class TimeChanged(val value: String) : HostRideIntent
    data class MaxRidersChanged(val value: String) : HostRideIntent
    data class GenderPreferenceSelected(val preference: GenderPreference) : HostRideIntent
    data class RequireApprovalChanged(val required: Boolean) : HostRideIntent
    data object PublishRide : HostRideIntent
}

sealed interface HostRideEffect {
    data class RideCreated(val rideId: String) : HostRideEffect
    data object RequireKycVerification : HostRideEffect
}

class HostRideViewModel(
    private val api: BikeRideApi,
    private val locationProvider: LocationProvider,
    private val placesClient: PlacesSearchClient,
) : MviViewModel<HostRideUiState, HostRideIntent, HostRideEffect>(HostRideUiState()) {

    private var searchJob: Job? = null
    private var sessionToken: String = "host-${Clock.System.now().toEpochMilliseconds()}"

    init {
        viewModelScope.launch {
            val loc = locationProvider.getCurrentLocation()
            if (loc is AppResult.Success) {
                updateState { it.copy(mapCenter = loc.data) }
                val rev = api.reverseGeocode(loc.data.lat, loc.data.lng)
                if (rev is AppResult.Success) {
                    updateState { it.copy(userState = rev.data.stateCode, userCountry = rev.data.country) }
                }
            }
        }
    }

    override fun onIntent(intent: HostRideIntent) {
        when (intent) {
            is HostRideIntent.TitleChanged -> updateState { it.copy(title = intent.value, errorMessage = null) }
            is HostRideIntent.OpenMapPicker -> openMapPicker(intent.target)
            HostRideIntent.DismissMapPicker -> updateState {
                it.copy(mapPickerTarget = null, pendingPinLocation = null, isResolvingPin = false)
            }
            is HostRideIntent.MapTappedInPicker -> handlePickerMapTap(intent.point)
            HostRideIntent.ConfirmMapPin -> confirmMapPin()
            is HostRideIntent.PlaceQueryChanged -> handlePlaceQuery(intent.target, intent.query)
            is HostRideIntent.SelectPrediction -> selectPrediction(intent.prediction)
            is HostRideIntent.RemoveBoardingPoint -> {
                updateState {
                    it.copy(boardingPoints = it.boardingPoints.filterIndexed { idx, _ -> idx != intent.index })
                }
                refreshRoutePreview()
            }
            is HostRideIntent.CustomDurationChanged -> updateState {
                val filtered = intent.minutesText.filter(Char::isDigit)
                it.copy(customDurationMinutesText = filtered, hasUserEditedDuration = filtered.isNotBlank())
            }
            is HostRideIntent.DateChanged -> updateState { it.copy(scheduledDateText = intent.value) }
            is HostRideIntent.TimeChanged -> updateState { it.copy(scheduledTimeText = intent.value) }
            is HostRideIntent.MaxRidersChanged -> updateState { it.copy(maxRidersText = intent.value.filter(Char::isDigit)) }
            is HostRideIntent.GenderPreferenceSelected -> updateState { it.copy(genderPreference = intent.preference) }
            is HostRideIntent.RequireApprovalChanged -> updateState { it.copy(requireApproval = intent.required) }
            HostRideIntent.PublishRide -> publishRide()
        }
    }

    private fun openMapPicker(target: PlaceFieldTarget) {
        val state = currentState
        if (target == PlaceFieldTarget.DESTINATION && state.startPlace == null) {
            updateState { it.copy(errorMessage = "Please select and fix your Start Location first.") }
            return
        }
        if (target == PlaceFieldTarget.BOARDING && (state.startPlace == null || state.destPlace == null)) {
            updateState { it.copy(errorMessage = "Please select both Start and Destination before adding stops.") }
            return
        }
        val existingPin = when (target) {
            PlaceFieldTarget.START -> state.startPlace
            PlaceFieldTarget.DESTINATION -> state.destPlace
            PlaceFieldTarget.BOARDING -> null
        }
        updateState {
            it.copy(
                mapPickerTarget = target,
                pendingPinLocation = existingPin,
                isResolvingPin = false,
                errorMessage = null,
            )
        }
    }

    private fun handlePickerMapTap(point: GeoPoint) {
        // Show the tapped pin immediately without waiting for network
        val immediatePlaceholder = PlaceLocation(
            placeId = "pin_${point.lat}_${point.lng}",
            address = "Resolving address...",
            lat = point.lat,
            lng = point.lng,
        )
        updateState { it.copy(pendingPinLocation = immediatePlaceholder, isResolvingPin = true) }

        viewModelScope.launch {
            val resolved = when (val res = api.reverseGeocode(point.lat, point.lng)) {
                is AppResult.Success -> res.data
                is AppResult.Error -> PlaceLocation(
                    placeId = "pin_${point.lat}_${point.lng}",
                    address = "Pinned (${((point.lat * 10000).toInt() / 10000.0)}, ${((point.lng * 10000).toInt() / 10000.0)})",
                    lat = point.lat,
                    lng = point.lng,
                )
            }
            updateState { it.copy(pendingPinLocation = resolved, isResolvingPin = false) }
        }
    }

    private fun confirmMapPin() {
        val target = currentState.mapPickerTarget ?: return
        val location = currentState.pendingPinLocation ?: return
        applyPickedLocation(target, location)
        updateState { it.copy(mapPickerTarget = null, pendingPinLocation = null, isResolvingPin = false) }
    }

    private fun handlePlaceQuery(target: PlaceFieldTarget, query: String) {
        updateState {
            when (target) {
                PlaceFieldTarget.START -> it.copy(startQuery = query, activePlaceField = target)
                PlaceFieldTarget.DESTINATION -> it.copy(destQuery = query, activePlaceField = target)
                PlaceFieldTarget.BOARDING -> it.copy(boardingQuery = query, activePlaceField = target)
            }
        }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            updateState { it.copy(predictions = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            val state = currentState
            when (
                val res = placesClient.autocomplete(
                    query = query,
                    biasCenter = state.mapCenter,
                    userState = state.userState,
                    userCountry = state.userCountry,
                )
            ) {
                is AppResult.Success -> updateState { it.copy(predictions = res.data) }
                is AppResult.Error -> updateState { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    private fun selectPrediction(prediction: PlacePrediction) {
        val target = currentState.activePlaceField ?: return
        viewModelScope.launch {
            val predLat = prediction.lat
            val predLng = prediction.lng
            val location = if (predLat != null && predLng != null) {
                PlaceLocation(
                    placeId = prediction.placeId,
                    address = prediction.fullAddress,
                    lat = predLat,
                    lng = predLng,
                    stateCode = prediction.stateCode,
                )
            } else {
                when (val det = placesClient.fetchPlaceDetails(prediction.placeId)) {
                    is AppResult.Success -> det.data
                    is AppResult.Error -> {
                        updateState { it.copy(errorMessage = det.error.message, predictions = emptyList()) }
                        return@launch
                    }
                }
            }
            applyPickedLocation(target, location)
        }
    }

    private fun applyPickedLocation(target: PlaceFieldTarget, location: PlaceLocation) {
        updateState { state ->
            when (target) {
                PlaceFieldTarget.START -> state.copy(
                    startPlace = location,
                    startQuery = location.address,
                    predictions = emptyList(),
                    activePlaceField = null,
                    errorMessage = null,
                )
                PlaceFieldTarget.DESTINATION -> state.copy(
                    destPlace = location,
                    destQuery = location.address,
                    predictions = emptyList(),
                    activePlaceField = null,
                    errorMessage = null,
                )
                PlaceFieldTarget.BOARDING -> state.copy(
                    boardingPoints = state.boardingPoints + location,
                    boardingQuery = "",
                    predictions = emptyList(),
                    activePlaceField = null,
                    errorMessage = null,
                )
            }
        }
        refreshRoutePreview()
    }

    private fun refreshRoutePreview() {
        val start = currentState.startPlace ?: return
        val dest = currentState.destPlace ?: return
        viewModelScope.launch {
            when (val res = api.previewRoute(start, dest, currentState.boardingPoints)) {
                is AppResult.Success -> {
                    val defaultMinutes = (res.data.defaultEstimatedDurationSec + 30) / 60
                    updateState { state ->
                        state.copy(
                            routePreview = res.data,
                            customDurationMinutesText = if (state.hasUserEditedDuration) {
                                state.customDurationMinutesText
                            } else {
                                defaultMinutes.toString()
                            },
                        )
                    }
                }
                is AppResult.Error -> updateState { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    private fun publishRide() {
        val state = currentState
        val start = state.startPlace
        val dest = state.destPlace
        val maxRiders = state.maxRidersText.toIntOrNull()

        val hasPastCutoffStop = state.routePreview?.boardingPoints?.any { !it.isEligibleForBoarding } == true
        val validationError = when {
            state.title.trim().length < 3 -> "Give your ride a short title."
            start == null || dest == null -> "Select both Start and Destination locations."
            hasPastCutoffStop -> "Remove boarding points past 60% of the route."
            maxRiders == null || maxRiders < 2 -> "Max riders must be at least 2."
            else -> null
        }
        if (validationError != null) {
            updateState { it.copy(errorMessage = validationError) }
            return
        }

        val scheduledAtIso = "${state.scheduledDateText.trim()}T${state.scheduledTimeText.trim()}:00Z"
        val customDurationSec = if (state.hasUserEditedDuration) {
            state.customDurationMinutesText.toIntOrNull()?.times(60)
        } else {
            null
        }

        viewModelScope.launch {
            updateState { it.copy(isSubmitting = true, errorMessage = null) }
            val req = CreateRideRequestDto(
                title = state.title.trim(),
                start = start!!.toDto(),
                destination = dest!!.toDto(),
                boardingPoints = state.boardingPoints.map { it.toDto() },
                scheduledAt = scheduledAtIso,
                maxRiders = requireNotNull(maxRiders),
                genderPreference = state.genderPreference,
                joinMode = if (state.requireApproval) JoinMode.REQUEST_REQUIRED else JoinMode.INSTANT,
                customEstimatedDurationSec = customDurationSec,
            )
            when (val res = api.createRide(req)) {
                is AppResult.Success -> {
                    updateState { it.copy(isSubmitting = false) }
                    sendEffect(HostRideEffect.RideCreated(res.data.summary.id))
                }
                is AppResult.Error -> {
                    updateState { it.copy(isSubmitting = false, errorMessage = res.error.message) }
                    if (res.error is AppError.KycRequired) sendEffect(HostRideEffect.RequireKycVerification)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HostRideRoute(
    onBack: () -> Unit,
    onRideCreated: (String) -> Unit,
    onRequireKyc: () -> Unit,
    viewModel: HostRideViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HostRideEffect.RideCreated -> onRideCreated(effect.rideId)
                HostRideEffect.RequireKycVerification -> onRequireKyc()
            }
        }
    }

    // Non-collapsible full-screen single-point Map Picker dialog (zero gesture interference)
    val pickerTarget = state.mapPickerTarget
    if (pickerTarget != null) {
        Dialog(
            onDismissRequest = { viewModel.onIntent(HostRideIntent.DismissMapPicker) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Pick ${pickerTarget.label}") },
                        navigationIcon = {
                            IconButton(onClick = { viewModel.onIntent(HostRideIntent.DismissMapPicker) }) {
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
                    val previewStart = when (pickerTarget) {
                        PlaceFieldTarget.START -> state.pendingPinLocation?.let { GeoPoint(it.lat, it.lng) }
                        else -> state.startPlace?.let { GeoPoint(it.lat, it.lng) }
                    }
                    val previewDest = when (pickerTarget) {
                        PlaceFieldTarget.DESTINATION -> state.pendingPinLocation?.let { GeoPoint(it.lat, it.lng) }
                        PlaceFieldTarget.BOARDING -> state.destPlace?.let { GeoPoint(it.lat, it.lng) }
                        PlaceFieldTarget.START -> null
                    }
                    val previewStops = buildList {
                        state.boardingPoints.forEachIndexed { idx, bp ->
                            add(BoardingPoint(sequenceOrder = idx, placeId = bp.placeId, address = bp.address, lat = bp.lat, lng = bp.lng, routeProgressRatio = 0.0))
                        }
                        if (pickerTarget == PlaceFieldTarget.BOARDING) {
                            state.pendingPinLocation?.let { pin ->
                                add(BoardingPoint(sequenceOrder = size, placeId = pin.placeId, address = pin.address, lat = pin.lat, lng = pin.lng, routeProgressRatio = 0.0))
                            }
                        }
                    }

                    InteractiveRoutePickerMap(
                        cameraCenter = state.pendingPinLocation?.let { GeoPoint(it.lat, it.lng) }
                            ?: state.startPlace?.let { GeoPoint(it.lat, it.lng) }
                            ?: state.mapCenter,
                        start = previewStart,
                        destination = previewDest,
                        boardingPoints = previewStops,
                        encodedPolyline = "",
                        onMapTap = { pt -> viewModel.onIntent(HostRideIntent.MapTappedInPicker(pt)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )

                    Surface(
                        shadowElevation = 8.dp,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 680.dp)
                                    .navigationBarsPadding()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "Pan & zoom freely, then tap the exact spot on the map and confirm.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = state.pendingPinLocation?.address ?: "Tap anywhere on the map to drop a pin",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (state.isResolvingPin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.onIntent(HostRideIntent.DismissMapPicker) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f).height(50.dp),
                                    ) { Text("Cancel") }
                                    Button(
                                        onClick = { viewModel.onIntent(HostRideIntent.ConfirmMapPin) },
                                        enabled = state.pendingPinLocation != null && !state.isResolvingPin,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f).height(50.dp),
                                    ) {
                                        Text(
                                            when (pickerTarget) {
                                                PlaceFieldTarget.START -> "Confirm Start"
                                                PlaceFieldTarget.DESTINATION -> "Confirm Dest"
                                                PlaceFieldTarget.BOARDING -> "Add Stop"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = "Host a Bike Ride",
                subtitle = "Plan your route, stops & group rules",
                onBack = onBack,
            )
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            CenteredResponsiveColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding(),
                maxContentWidth = 760.dp,
                horizontalPadding = layout.horizontalPadding,
                verticalSpacing = 16.dp,
            ) {
                // Section 1: Route & Stops
                SectionCard(
                    title = "Route & Stops",
                    subtitle = "Set start, destination & optional boarding points (first 60%)",
                    icon = Icons.Default.EditRoad,
                ) {
                    OutlinedTextField(
                        value = state.title,
                        onValueChange = { viewModel.onIntent(HostRideIntent.TitleChanged(it)) },
                        label = { Text("Ride Title (e.g. Nandi Hills Sunrise Run)") },
                        shape = ModernInputShape,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text("1. Start Location *", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.startQuery,
                            onValueChange = { viewModel.onIntent(HostRideIntent.PlaceQueryChanged(PlaceFieldTarget.START, it)) },
                            placeholder = { Text("Search or pick Start on map") },
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalIconButton(
                            onClick = { viewModel.onIntent(HostRideIntent.OpenMapPicker(PlaceFieldTarget.START)) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(54.dp),
                        ) {
                            Icon(Icons.Default.Map, contentDescription = "Pick Start on Map")
                        }
                    }

                    val hasStart = state.startPlace != null
                    Text(
                        text = if (hasStart) "2. Destination *" else "2. Destination (Pick Start first)",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasStart) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.destQuery,
                            onValueChange = { viewModel.onIntent(HostRideIntent.PlaceQueryChanged(PlaceFieldTarget.DESTINATION, it)) },
                            placeholder = { Text(if (hasStart) "Search or pick Destination on map" else "Set Start Location first") },
                            enabled = hasStart,
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalIconButton(
                            onClick = { viewModel.onIntent(HostRideIntent.OpenMapPicker(PlaceFieldTarget.DESTINATION)) },
                            enabled = hasStart,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(54.dp),
                        ) {
                            Icon(Icons.Default.Map, contentDescription = "Pick Destination on Map")
                        }
                    }

                    val hasRoute = state.startPlace != null && state.destPlace != null
                    if (hasRoute) {
                        Text("3. Mid-Route Boarding Points (<= 60% route)", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.boardingQuery,
                                onValueChange = { viewModel.onIntent(HostRideIntent.PlaceQueryChanged(PlaceFieldTarget.BOARDING, it)) },
                                placeholder = { Text("Search or pick a mid-route stop") },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalIconButton(
                                onClick = { viewModel.onIntent(HostRideIntent.OpenMapPicker(PlaceFieldTarget.BOARDING)) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(54.dp),
                            ) {
                                Icon(Icons.Default.Map, contentDescription = "Pick Boarding Stop on Map")
                            }
                        }
                    }

                    if (state.predictions.isNotEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column {
                                state.predictions.forEachIndexed { idx, pred ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.onIntent(HostRideIntent.SelectPrediction(pred)) }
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
                                    if (idx < state.predictions.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }

                    if (state.boardingPoints.isNotEmpty()) {
                        state.boardingPoints.forEachIndexed { idx, bp ->
                            val progress = state.routePreview?.boardingPoints?.getOrNull(idx)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${idx + 1}. ${bp.address}", style = MaterialTheme.typography.bodyMedium)
                                        if (progress != null) {
                                            val pct = (progress.routeProgressRatio * 100).toInt()
                                            Text(
                                                text = if (progress.isEligibleForBoarding) {
                                                    "At $pct% of route (eligible <= 60%)"
                                                } else {
                                                    "At $pct% of route — exceeds 60% cutoff, remove to publish"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (progress.isEligibleForBoarding) {
                                                    MaterialTheme.colorScheme.secondary
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                },
                                            )
                                        }
                                    }
                                    IconButton(onClick = { viewModel.onIntent(HostRideIntent.RemoveBoardingPoint(idx)) }) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove stop")
                                    }
                                }
                            }
                        }
                    }

                    if (hasRoute) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().height(if (layout.isWide) 240.dp else 190.dp),
                        ) {
                            RideRouteMapView(
                                start = GeoPoint(state.startPlace!!.lat, state.startPlace!!.lng),
                                destination = GeoPoint(state.destPlace!!.lat, state.destPlace!!.lng),
                                boardingPoints = state.routePreview?.boardingPoints.orEmpty(),
                                encodedPolyline = state.routePreview?.encodedPolyline.orEmpty(),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                // Section 2: Schedule & Duration
                SectionCard(
                    title = "Schedule & Pacing",
                    subtitle = "Default journey time includes a +20% group pacing buffer",
                    icon = Icons.Default.Schedule,
                ) {
                    state.routePreview?.let { preview ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Travel Time: ${RideMath.formatDuration(preview.googleDurationSec)} · Default (+20%): ${RideMath.formatDuration(preview.defaultEstimatedDurationSec)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.customDurationMinutesText,
                        onValueChange = { viewModel.onIntent(HostRideIntent.CustomDurationChanged(it)) },
                        label = { Text("Estimated Journey Time (Minutes, defaults to +20%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = ModernInputShape,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = state.scheduledDateText,
                            onValueChange = { viewModel.onIntent(HostRideIntent.DateChanged(it)) },
                            label = { Text("Date (YYYY-MM-DD)") },
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.scheduledTimeText,
                            onValueChange = { viewModel.onIntent(HostRideIntent.TimeChanged(it)) },
                            label = { Text("Time (HH:MM UTC)") },
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Section 3: Group Rules
                SectionCard(
                    title = "Group & Join Rules",
                    icon = Icons.Default.Group,
                ) {
                    OutlinedTextField(
                        value = state.maxRidersText,
                        onValueChange = { viewModel.onIntent(HostRideIntent.MaxRidersChanged(it)) },
                        label = { Text("Max Riders (including host)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = ModernInputShape,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text("Gender Preference *", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GenderPreference.entries.forEach { pref ->
                            FilterChip(
                                selected = state.genderPreference == pref,
                                onClick = { viewModel.onIntent(HostRideIntent.GenderPreferenceSelected(pref)) },
                                label = { Text(pref.displayName) },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Require join requests", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (state.requireApproval) "Riders must request approval first" else "Anyone eligible can join immediately",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.requireApproval,
                            onCheckedChange = { viewModel.onIntent(HostRideIntent.RequireApprovalChanged(it)) },
                        )
                    }
                }

                state.errorMessage?.let { StatusBanner(message = it, isError = true) }

                PrimaryCtaButton(
                    text = "Publish Bike Ride",
                    onClick = { viewModel.onIntent(HostRideIntent.PublishRide) },
                    isLoading = state.isSubmitting,
                )

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

val hostRideModule = module {
    viewModel { HostRideViewModel(get(), get(), get()) }
}
