package com.bikeride.feature.hostride

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import com.bikeride.core.designsystem.DenseTextField
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.common.RideMath
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.CenteredResponsiveColumn
import com.bikeride.core.designsystem.FullScreenMapPicker
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.RiderAvatar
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
import com.bikeride.core.model.RideVisibility
import com.bikeride.core.model.RiderContact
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
    val visibility: RideVisibility = RideVisibility.PUBLIC,
    // Invite riders while creating (recent co-riders + exact phone lookup)
    val recentRiders: List<RiderContact> = emptyList(),
    val invitePhoneQuery: String = "",
    val phoneSearchResults: List<RiderContact> = emptyList(),
    val phoneSearchMessage: String? = null,
    val isSearchingPhone: Boolean = false,
    val invitedRiders: List<RiderContact> = emptyList(),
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
    data class VisibilityChanged(val visibility: RideVisibility) : HostRideIntent
    data class InvitePhoneChanged(val value: String) : HostRideIntent
    data object SearchInvitePhone : HostRideIntent
    data class ToggleInvite(val rider: RiderContact) : HostRideIntent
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
            (api.getRecentRiders() as? AppResult.Success)?.data?.let { riders ->
                updateState { it.copy(recentRiders = riders) }
            }
        }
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
            is HostRideIntent.VisibilityChanged -> updateState { it.copy(visibility = intent.visibility) }
            is HostRideIntent.InvitePhoneChanged -> updateState {
                it.copy(invitePhoneQuery = intent.value, phoneSearchResults = emptyList(), phoneSearchMessage = null)
            }
            HostRideIntent.SearchInvitePhone -> searchInvitePhone()
            is HostRideIntent.ToggleInvite -> updateState { state ->
                val already = state.invitedRiders.any { it.id == intent.rider.id }
                state.copy(
                    invitedRiders = if (already) {
                        state.invitedRiders.filterNot { it.id == intent.rider.id }
                    } else {
                        state.invitedRiders + intent.rider
                    },
                )
            }
            HostRideIntent.PublishRide -> publishRide()
        }
    }

    private fun searchInvitePhone() {
        val phone = currentState.invitePhoneQuery.trim()
        if (phone.count(Char::isDigit) < 10) {
            updateState { it.copy(phoneSearchMessage = "Enter the rider's full mobile number.") }
            return
        }
        viewModelScope.launch {
            updateState { it.copy(isSearchingPhone = true, phoneSearchMessage = null) }
            when (val res = api.searchRidersByPhone(phone)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        isSearchingPhone = false,
                        phoneSearchResults = res.data,
                        phoneSearchMessage = if (res.data.isEmpty()) "No BikeRide rider with that number. Share the invite link instead." else null,
                    )
                }
                is AppResult.Error -> updateState { it.copy(isSearchingPhone = false, phoneSearchMessage = res.error.message) }
            }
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
                // Private rides are joined via the host's invite, which already implies approval.
                joinMode = if (state.requireApproval && state.visibility == RideVisibility.PUBLIC) {
                    JoinMode.REQUEST_REQUIRED
                } else {
                    JoinMode.INSTANT
                },
                visibility = state.visibility,
                inviteUserIds = state.invitedRiders.map { it.id },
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

    val pickerTarget = state.mapPickerTarget
    if (pickerTarget != null) {
        FullScreenMapPicker(
            title = "Pick ${pickerTarget.label}",
            onDismiss = { viewModel.onIntent(HostRideIntent.DismissMapPicker) },
            map = { mapModifier ->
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
                    modifier = mapModifier,
                )
            },
        ) {
            Text(
                text = "Pan & zoom freely, then tap the exact spot and confirm.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = state.pendingPinLocation?.address ?: "Tap anywhere on the map to drop a pin",
                style = MaterialTheme.typography.titleMedium,
                color = if (state.isResolvingPin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
            )
            PrimaryCtaButton(
                text = when (pickerTarget) {
                    PlaceFieldTarget.START -> "Confirm Start"
                    PlaceFieldTarget.DESTINATION -> "Confirm Destination"
                    PlaceFieldTarget.BOARDING -> "Add Stop"
                },
                onClick = { viewModel.onIntent(HostRideIntent.ConfirmMapPin) },
                enabled = state.pendingPinLocation != null,
                isLoading = state.isResolvingPin,
            )
            OutlinedButton(
                onClick = { viewModel.onIntent(HostRideIntent.DismissMapPicker) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            ) { Text("Cancel") }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = "Host a ride",
                subtitle = "Route, schedule & group",
                onBack = onBack,
            )
        },
        bottomBar = {
            HostBottomBar {
                state.errorMessage?.let { StatusBanner(message = it, isError = true) }
                PrimaryCtaButton(
                    text = if (state.invitedRiders.isEmpty()) "Publish ride" else "Publish & invite ${state.invitedRiders.size}",
                    onClick = { viewModel.onIntent(HostRideIntent.PublishRide) },
                    isLoading = state.isSubmitting,
                    icon = Icons.AutoMirrored.Filled.Send,
                )
            }
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) { layout ->
            CenteredResponsiveColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                maxContentWidth = 720.dp,
                horizontalPadding = layout.horizontalPadding,
                verticalSpacing = 10.dp,
            ) {
                RouteStep(state = state, isWide = layout.isWide, onIntent = viewModel::onIntent)
                ScheduleStep(state = state, isWide = layout.isWide, onIntent = viewModel::onIntent)
                GroupStep(state = state, onIntent = viewModel::onIntent)
                InviteRidersCard(state = state, onIntent = viewModel::onIntent)
            }
        }
    }
}

val hostRideModule = module {
    viewModel { HostRideViewModel(get(), get(), get()) }
}

@Composable
private fun RouteStep(state: HostRideUiState, isWide: Boolean, onIntent: (HostRideIntent) -> Unit) {
    val hasStart = state.startPlace != null
    val hasRoute = state.startPlace != null && state.destPlace != null
    StepSection(
        number = 1,
        title = "Route & stops",
        subtitle = "Optional boarding stops must be in the first 60% of the route",
    ) {
        HostTextField(
            value = state.title,
            onValueChange = { onIntent(HostRideIntent.TitleChanged(it)) },
            label = "Ride title *",
            placeholder = "e.g. Nandi Hills sunrise run",
            icon = Icons.Default.Edit,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )

        PlaceField(
            target = PlaceFieldTarget.START,
            value = state.startQuery,
            label = "Start *",
            placeholder = "Search a place or pick on map",
            icon = Icons.Default.TripOrigin,
            iconTint = MaterialTheme.colorScheme.secondary,
            state = state,
            onIntent = onIntent,
        )
        PlaceField(
            target = PlaceFieldTarget.DESTINATION,
            value = state.destQuery,
            label = "Destination *",
            placeholder = if (hasStart) "Search a place or pick on map" else "Set the start first",
            icon = Icons.Default.Place,
            iconTint = MaterialTheme.colorScheme.error,
            enabled = hasStart,
            state = state,
            onIntent = onIntent,
        )
        if (hasRoute) {
            PlaceField(
                target = PlaceFieldTarget.BOARDING,
                value = state.boardingQuery,
                label = "Add a boarding stop",
                placeholder = "Search or pick a stop on map",
                icon = Icons.Default.AddLocationAlt,
                iconTint = MaterialTheme.colorScheme.primary,
                state = state,
                onIntent = onIntent,
            )
        }

        if (state.boardingPoints.isNotEmpty()) {
            Column {
                state.boardingPoints.forEachIndexed { idx, bp ->
                    BoardingStopRow(
                        index = idx,
                        address = bp.address,
                        progress = state.routePreview?.boardingPoints?.getOrNull(idx),
                        onRemove = { onIntent(HostRideIntent.RemoveBoardingPoint(idx)) },
                    )
                }
            }
        }

        val start = state.startPlace
        val dest = state.destPlace
        if (start != null && dest != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    RideRouteMapView(
                        start = GeoPoint(start.lat, start.lng),
                        destination = GeoPoint(dest.lat, dest.lng),
                        boardingPoints = state.routePreview?.boardingPoints.orEmpty(),
                        encodedPolyline = state.routePreview?.encodedPolyline.orEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isWide) 180.dp else 130.dp),
                    )
                    state.routePreview?.let { preview ->
                        Text(
                            text = "${RideMath.formatDistanceKm(preview.distanceMeters)} · ${RideMath.formatDuration(preview.googleDurationSec)} drive",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceField(
    target: PlaceFieldTarget,
    value: String,
    label: String,
    placeholder: String,
    icon: ImageVector,
    iconTint: Color,
    state: HostRideUiState,
    onIntent: (HostRideIntent) -> Unit,
    enabled: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DenseTextField(
            value = value,
            onValueChange = { onIntent(HostRideIntent.PlaceQueryChanged(target, it)) },
            label = label,
            placeholder = placeholder,
            leadingIcon = {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) iconTint else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                IconButton(
                    onClick = { onIntent(HostRideIntent.OpenMapPicker(target)) },
                    enabled = enabled,
                ) {
                    Icon(Icons.Default.Map, contentDescription = "Pick ${target.label} on map")
                }
            },
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.activePlaceField == target && state.predictions.isNotEmpty()) {
            PredictionsList(predictions = state.predictions, onSelect = { onIntent(HostRideIntent.SelectPrediction(it)) })
        }
    }
}

@Composable
private fun PredictionsList(predictions: List<PlacePrediction>, onSelect: (PlacePrediction) -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            predictions.forEachIndexed { idx, pred ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { onSelect(pred) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Default.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pred.primaryText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (pred.secondaryText.isNotBlank()) {
                            Text(
                                pred.secondaryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (idx < predictions.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 44.dp))
                }
            }
        }
    }
}

@Composable
private fun BoardingStopRow(index: Int, address: String, progress: BoardingPoint?, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(address, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (progress != null) {
                val pct = (progress.routeProgressRatio * 100).toInt()
                Text(
                    text = if (progress.isEligibleForBoarding) {
                        "At $pct% of route"
                    } else {
                        "At $pct% of route · past the 60% cutoff, remove to publish"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (progress.isEligibleForBoarding) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, contentDescription = "Remove stop ${index + 1}")
        }
    }
}

@Composable
private fun ScheduleStep(state: HostRideUiState, isWide: Boolean, onIntent: (HostRideIntent) -> Unit) {
    StepSection(
        number = 2,
        title = "Schedule",
        subtitle = "Journey time defaults to drive time +20% for group pacing",
    ) {
        val dateField = @Composable { modifier: Modifier ->
            HostTextField(
                value = state.scheduledDateText,
                onValueChange = { onIntent(HostRideIntent.DateChanged(it)) },
                label = "Date",
                icon = Icons.Default.CalendarToday,
                placeholder = "YYYY-MM-DD",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = modifier,
            )
        }
        val timeField = @Composable { modifier: Modifier ->
            HostTextField(
                value = state.scheduledTimeText,
                onValueChange = { onIntent(HostRideIntent.TimeChanged(it)) },
                label = "Time (UTC)",
                icon = Icons.Default.Schedule,
                placeholder = "HH:MM",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = modifier,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            dateField(Modifier.weight(1f))
            timeField(Modifier.weight(1f))
        }

        HostTextField(
            value = state.customDurationMinutesText,
            onValueChange = { onIntent(HostRideIntent.CustomDurationChanged(it)) },
            label = "Journey time (minutes)",
            icon = Icons.Default.Timer,
            helper = state.routePreview?.let { preview ->
                "Drive ${RideMath.formatDuration(preview.googleDurationSec)} · default ${RideMath.formatDuration(preview.defaultEstimatedDurationSec)} (+20%)"
            } ?: "Set after choosing a route, or enter your own",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupStep(state: HostRideUiState, onIntent: (HostRideIntent) -> Unit) {
    StepSection(number = 3, title = "Group & visibility") {
        HostTextField(
            value = state.maxRidersText,
            onValueChange = { onIntent(HostRideIntent.MaxRidersChanged(it)) },
            label = "Max riders incl. you *",
            icon = Icons.Default.Group,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Who can join", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GenderPreference.entries.forEach { pref ->
                    val selected = state.genderPreference == pref
                    FilterChip(
                        selected = selected,
                        onClick = { onIntent(HostRideIntent.GenderPreferenceSelected(pref)) },
                        label = { Text(pref.displayName) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                        } else {
                            null
                        },
                        shape = PillShape,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Visibility", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                RideVisibility.entries.forEach { option ->
                    VisibilityOption(
                        visibility = option,
                        selected = state.visibility == option,
                        onSelect = { onIntent(HostRideIntent.VisibilityChanged(option)) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }

        if (state.visibility == RideVisibility.PUBLIC) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .toggleable(
                        value = state.requireApproval,
                        role = Role.Switch,
                        onValueChange = { onIntent(HostRideIntent.RequireApprovalChanged(it)) },
                    )
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Default.HowToReg, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Require join requests", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (state.requireApproval) "You approve each rider first" else "Eligible riders join instantly",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Row-level toggleable handles input; the switch is purely visual to avoid double events.
                Switch(checked = state.requireApproval, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun StepSection(
    number: Int,
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$number",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun HostTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null,
    helper: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    DenseTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = placeholder,
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
        supportingText = helper,
        keyboardOptions = keyboardOptions,
        modifier = modifier,
    )
}

/** Pinned action area that rides above the navigation bar (bottom or side) and the keyboard. */
@Composable
private fun HostBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun VisibilityOption(
    visibility: RideVisibility,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (visibility == RideVisibility.PRIVATE) Icons.Default.Lock else Icons.Default.Public,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    visibility.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    visibility.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InviteRidersCard(state: HostRideUiState, onIntent: (HostRideIntent) -> Unit) {
    StepSection(
        number = 4,
        title = "Invite riders",
        subtitle = "Optional · invited riders are notified and get a reserved spot",
    ) {
        val invitedIds = state.invitedRiders.map { it.id }.toSet()
        if (state.recentRiders.isNotEmpty()) {
            Text("Recent riders", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.recentRiders.forEach { rider ->
                    FilterChip(
                        selected = rider.id in invitedIds,
                        onClick = { onIntent(HostRideIntent.ToggleInvite(rider)) },
                        label = { Text(rider.fullName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = {
                            RiderAvatar(rider.fullName, rider.markerIcon, rider.markerColorHex, size = 22.dp)
                        },
                        shape = PillShape,
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DenseTextField(
                value = state.invitePhoneQuery,
                onValueChange = { onIntent(HostRideIntent.InvitePhoneChanged(it)) },
                label = "Mobile number",
                placeholder = "98765 43210",
                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null, modifier = Modifier.size(20.dp)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onIntent(HostRideIntent.SearchInvitePhone) }),
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { onIntent(HostRideIntent.SearchInvitePhone) },
                enabled = !state.isSearchingPhone,
                shape = PillShape,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (state.isSearchingPhone) "…" else "Find") }
        }
        state.phoneSearchMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.phoneSearchResults.forEach { rider ->
            val added = rider.id in invitedIds
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RiderAvatar(rider.fullName, rider.markerIcon, rider.markerColorHex, size = 32.dp)
                Text(
                    rider.fullName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (added) {
                    OutlinedButton(
                        onClick = { onIntent(HostRideIntent.ToggleInvite(rider)) },
                        shape = PillShape,
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) { Text("Added") }
                } else {
                    Button(
                        onClick = { onIntent(HostRideIntent.ToggleInvite(rider)) },
                        shape = PillShape,
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) { Text("Invite") }
                }
            }
        }

        if (state.invitedRiders.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Invited (${state.invitedRiders.size})", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.invitedRiders.forEach { rider ->
                    InputChip(
                        selected = true,
                        onClick = { onIntent(HostRideIntent.ToggleInvite(rider)) },
                        label = { Text(rider.fullName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        avatar = { RiderAvatar(rider.fullName, rider.markerIcon, rider.markerColorHex, size = 22.dp) },
                        trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Remove ${rider.fullName}", modifier = Modifier.size(16.dp)) },
                        shape = PillShape,
                    )
                }
            }
        }
        Text(
            "After publishing you can also share the invite link or QR from the ride page.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
