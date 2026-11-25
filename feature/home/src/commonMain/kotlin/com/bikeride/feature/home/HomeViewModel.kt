package com.bikeride.feature.home

import androidx.lifecycle.viewModelScope
import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.database.FavoriteRideDao
import com.bikeride.core.database.FavoriteRideEntity
import com.bikeride.core.database.RideCacheMapper
import com.bikeride.core.location.LocationProvider
import com.bikeride.core.maps.PlacesSearchClient
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.ParticipantStatus
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.model.RideSummary
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

class HomeViewModel(
    private val api: BikeRideApi,
    private val authService: AuthService,
    private val locationProvider: LocationProvider,
    private val placesClient: PlacesSearchClient,
    private val favoriteRideDao: FavoriteRideDao,
) : MviViewModel<HomeUiState, HomeIntent, HomeEffect>(HomeUiState()) {

    private var autocompleteJob: Job? = null
    private var placesSessionToken: String = "sess-${Clock.System.now().toEpochMilliseconds()}"

    init {
        loadInitialLocationAndRides()
    }

    override fun onIntent(intent: HomeIntent) {
        when (intent) {
            HomeIntent.Refresh -> {
                if (currentState.activeTab == HomeFeedTab.NEARBY) fetchNearbyRides() else fetchFavorites()
            }
            is HomeIntent.LocationPermissionResult -> {
                if (intent.granted) {
                    loadInitialLocationAndRides()
                } else {
                    updateState {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Location permission denied. Search or pick an area on the map.",
                        )
                    }
                }
            }
            is HomeIntent.SwitchTab -> {
                updateState { it.copy(activeTab = intent.tab) }
                if (intent.tab == HomeFeedTab.FAVORITES) fetchFavorites() else fetchNearbyRides()
            }
            is HomeIntent.SearchQueryChanged -> handleSearchQueryChanged(intent.query)
            is HomeIntent.SelectPrediction -> selectPrediction(intent.prediction)
            HomeIntent.UseCurrentLocation -> loadInitialLocationAndRides()
            HomeIntent.OpenMapPicker -> updateState {
                it.copy(
                    isMapPickerOpen = true,
                    pendingMapCenter = it.searchCenter ?: it.pendingMapCenter,
                    pendingRadiusKm = it.radiusKm,
                )
            }
            HomeIntent.DismissMapPicker -> updateState { it.copy(isMapPickerOpen = false) }
            is HomeIntent.UpdateMapPickerCenter -> updateState { it.copy(pendingMapCenter = intent.point) }
            is HomeIntent.UpdateMapPickerRadius -> updateState {
                it.copy(pendingRadiusKm = intent.radiusKm.coerceIn(10, 150))
            }
            HomeIntent.ApplyMapPicker -> applyMapPickerSelection()
            HomeIntent.OpenInviteDialog -> updateState { it.copy(isInviteDialogOpen = true, inviteCodeInput = "") }
            HomeIntent.DismissInviteDialog -> updateState { it.copy(isInviteDialogOpen = false) }
            is HomeIntent.InviteCodeChanged -> updateState { it.copy(inviteCodeInput = intent.code) }
            HomeIntent.SubmitInviteCode -> joinByInviteCode()
            is HomeIntent.SelectDatePreset -> {
                val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                val end = today.plus(intent.preset.spanDays, DateTimeUnit.DAY)
                updateState { it.copy(datePreset = intent.preset, startDate = today, endDate = end) }
                fetchNearbyRides()
            }
            is HomeIntent.SelectScopeFilter -> {
                // UI-ready for post-MVP in-state / out-of-state enforcement
                updateState { it.copy(rideScopeFilter = intent.scope) }
            }
            is HomeIntent.ToggleFavorite -> toggleFavorite(intent.ride)
            is HomeIntent.PrimaryRideAction -> handlePrimaryRideAction(intent.ride)
            HomeIntent.SignOut -> signOut()
            HomeIntent.DismissMessage -> updateState { it.copy(snackbarMessage = null, errorMessage = null) }
        }
    }

    private fun loadInitialLocationAndRides() {
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null, selectedAreaLabel = "Current Location") }
            when (val loc = locationProvider.getCurrentLocation()) {
                is AppResult.Success -> {
                    updateState { it.copy(searchCenter = loc.data, pendingMapCenter = loc.data) }
                    fetchNearbyRides()
                    // Resolve user's current state & country in background to prioritize local autocomplete
                    when (val rev = api.reverseGeocode(loc.data.lat, loc.data.lng)) {
                        is AppResult.Success -> updateState {
                            it.copy(
                                userState = rev.data.stateCode,
                                userCountry = rev.data.country,
                                selectedAreaLabel = rev.data.address.substringBefore(",").ifBlank { "Current Location" },
                            )
                        }
                        is AppResult.Error -> Unit
                    }
                }
                is AppResult.Error -> {
                    updateState {
                        it.copy(
                            isLoading = false,
                            errorMessage = loc.error.message,
                        )
                    }
                }
            }
            // Proactively prune expired local favorites on startup
            favoriteRideDao.pruneExpiredFavorites(Clock.System.now().toEpochMilliseconds())
        }
    }

    private fun applyMapPickerSelection() {
        val chosenPoint = currentState.pendingMapCenter
        val chosenRadius = currentState.pendingRadiusKm
        updateState {
            it.copy(
                isMapPickerOpen = false,
                searchCenter = chosenPoint,
                radiusKm = chosenRadius,
                selectedAreaLabel = "Pinned Area",
            )
        }
        fetchNearbyRides()
        viewModelScope.launch {
            when (val rev = api.reverseGeocode(chosenPoint.lat, chosenPoint.lng)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        selectedAreaLabel = rev.data.address.substringBefore(",").ifBlank { "Pinned Area" },
                        searchQuery = rev.data.address,
                        userState = rev.data.stateCode ?: it.userState,
                        userCountry = rev.data.country ?: it.userCountry,
                    )
                }
                is AppResult.Error -> Unit
            }
        }
    }

    private fun handleSearchQueryChanged(query: String) {
        updateState { it.copy(searchQuery = query) }
        autocompleteJob?.cancel()
        if (query.trim().length < 2) {
            updateState { it.copy(predictions = emptyList()) }
            return
        }
        autocompleteJob = viewModelScope.launch {
            delay(300)
            val state = currentState
            when (
                val res = placesClient.autocomplete(
                    query = query,
                    biasCenter = state.searchCenter,
                    userState = state.userState,
                    userCountry = state.userCountry,
                )
            ) {
                is AppResult.Success -> updateState { it.copy(predictions = res.data) }
                is AppResult.Error -> updateState { it.copy(snackbarMessage = res.error.message) }
            }
        }
    }

    private fun selectPrediction(prediction: PlacePrediction) {
        viewModelScope.launch {
            updateState {
                it.copy(
                    searchQuery = prediction.primaryText,
                    selectedAreaLabel = prediction.primaryText,
                    predictions = emptyList(),
                    isLoading = true,
                )
            }
            val predLat = prediction.lat
            val predLng = prediction.lng
            val resolved = if (predLat != null && predLng != null) {
                GeoPoint(predLat, predLng)
            } else {
                when (val det = placesClient.fetchPlaceDetails(prediction.placeId)) {
                    is AppResult.Success -> GeoPoint(det.data.lat, det.data.lng)
                    is AppResult.Error -> {
                        updateState { it.copy(isLoading = false, errorMessage = det.error.message) }
                        return@launch
                    }
                }
            }
            updateState { it.copy(searchCenter = resolved) }
            fetchNearbyRides()
        }
    }

    private fun fetchNearbyRides() {
        val center = currentState.searchCenter ?: return
        val (startIso, endIso) = currentState.startDate.toRangeIsoBounds(currentState.endDate)
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            when (
                val res = api.discoverNearbyRides(
                    lat = center.lat,
                    lng = center.lng,
                    radiusKm = currentState.radiusKm,
                    startDateIso = startIso,
                    endDateIso = endIso,
                )
            ) {
                is AppResult.Success -> {
                    favoriteRideDao.upsertRides(res.data.map(RideCacheMapper::toEntity))
                    updateState { it.copy(nearbyRides = res.data, isLoading = false) }
                }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun fetchFavorites() {
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            val nowMs = Clock.System.now().toEpochMilliseconds()
            favoriteRideDao.pruneExpiredFavorites(nowMs)
            when (val res = api.getFavoriteRides()) {
                is AppResult.Success -> {
                    val activeOnly = res.data.filter { it.expiresAtEpochMillis > nowMs }
                    favoriteRideDao.upsertRides(activeOnly.map(RideCacheMapper::toEntity))
                    updateState { it.copy(favoriteRides = activeOnly, isLoading = false) }
                }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun toggleFavorite(ride: RideSummary) {
        viewModelScope.launch {
            when (val res = api.toggleFavorite(ride.id)) {
                is AppResult.Success -> {
                    val isFav = res.data
                    val nowMs = Clock.System.now().toEpochMilliseconds()
                    if (isFav) {
                        favoriteRideDao.upsertRides(listOf(RideCacheMapper.toEntity(ride.copy(isFavorited = true))))
                        favoriteRideDao.markFavorite(FavoriteRideEntity(ride.id, nowMs))
                    } else {
                        favoriteRideDao.removeFavorite(ride.id)
                    }
                    updateState { state ->
                        state.copy(
                            nearbyRides = state.nearbyRides.map { if (it.id == ride.id) it.copy(isFavorited = isFav) else it },
                            favoriteRides = if (isFav) state.favoriteRides else state.favoriteRides.filterNot { it.id == ride.id },
                        )
                    }
                }
                is AppResult.Error -> updateState { it.copy(snackbarMessage = res.error.message) }
            }
        }
    }

    private fun handlePrimaryRideAction(ride: RideSummary) {
        val isActive = ride.viewerParticipationStatus == ParticipantStatus.APPROVED ||
            ride.viewerParticipationStatus == ParticipantStatus.PENDING
        viewModelScope.launch {
            val result = if (isActive) {
                api.cancelParticipation(ride.id)
            } else {
                api.joinOrRequestRide(ride.id)
            }
            when (result) {
                is AppResult.Success -> {
                    val updated = result.data.summary
                    updateState { state ->
                        state.copy(
                            nearbyRides = state.nearbyRides.map { if (it.id == updated.id) updated else it },
                            favoriteRides = state.favoriteRides.map { if (it.id == updated.id) updated else it },
                            snackbarMessage = if (isActive) "Cancelled spot — host has been alerted." else "Ride updated!",
                        )
                    }
                }
                is AppResult.Error -> {
                    if (result.error is AppError.KycRequired) {
                        sendEffect(HomeEffect.RequireKycVerification)
                    } else {
                        updateState { it.copy(snackbarMessage = result.error.message) }
                    }
                }
            }
        }
    }

    private fun signOut() {
        viewModelScope.launch {
            authService.signOut()
            sendEffect(HomeEffect.NavigateToAuth)
        }
    }

    private fun joinByInviteCode() {
        val code = currentState.inviteCodeInput.trim()
        if (code.length < 4) {
            updateState { it.copy(snackbarMessage = "Enter a valid invite code or QR link.") }
            return
        }
        viewModelScope.launch {
            updateState { it.copy(isInviteDialogOpen = false) }
            when (val res = api.joinRideByInvite(code)) {
                is AppResult.Success -> {
                    sendEffect(HomeEffect.OpenActiveRide(res.data.summary.id))
                }
                is AppResult.Error -> {
                    if (res.error is AppError.KycRequired) {
                        sendEffect(HomeEffect.RequireKycVerification)
                    } else {
                        updateState { it.copy(snackbarMessage = res.error.message) }
                    }
                }
            }
        }
    }
}

class RideDetailViewModel(
    private val api: BikeRideApi,
) : MviViewModel<RideDetailUiState, RideDetailIntent, RideDetailEffect>(RideDetailUiState()) {

    override fun onIntent(intent: RideDetailIntent) {
        when (intent) {
            is RideDetailIntent.Load -> loadDetail(intent.rideId)
            is RideDetailIntent.SelectBoardingPoint -> updateState { it.copy(selectedBoardingPointId = intent.boardingPointId) }
            RideDetailIntent.JoinOrRequest -> joinOrRequest()
            RideDetailIntent.CancelParticipation -> cancelParticipation()
            is RideDetailIntent.ApproveRequest -> reviewRequest(intent.riderUserId, approve = true)
            is RideDetailIntent.DeclineRequest -> reviewRequest(intent.riderUserId, approve = false)
            RideDetailIntent.ToggleFavorite -> toggleFavorite()
        }
    }

    private fun loadDetail(rideId: String) {
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            when (val res = api.getRideDetail(rideId)) {
                is AppResult.Success -> updateState { it.copy(detail = res.data, isLoading = false) }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun joinOrRequest() {
        val rideId = currentState.detail?.summary?.id ?: return
        viewModelScope.launch {
            updateState { it.copy(isMutating = true, errorMessage = null) }
            when (val res = api.joinOrRequestRide(rideId, currentState.selectedBoardingPointId)) {
                is AppResult.Success -> updateState {
                    it.copy(detail = res.data, isMutating = false, infoMessage = "Updated your ride status.")
                }
                is AppResult.Error -> {
                    updateState { it.copy(isMutating = false, errorMessage = res.error.message) }
                    if (res.error is AppError.KycRequired) sendEffect(RideDetailEffect.RequireKycVerification)
                }
            }
        }
    }

    private fun cancelParticipation() {
        val rideId = currentState.detail?.summary?.id ?: return
        viewModelScope.launch {
            updateState { it.copy(isMutating = true, errorMessage = null) }
            when (val res = api.cancelParticipation(rideId)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        detail = res.data,
                        isMutating = false,
                        infoMessage = "Spot cancelled. The host has been notified.",
                    )
                }
                is AppResult.Error -> updateState { it.copy(isMutating = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun reviewRequest(riderUserId: String, approve: Boolean) {
        val rideId = currentState.detail?.summary?.id ?: return
        viewModelScope.launch {
            updateState { it.copy(isMutating = true) }
            val res = if (approve) api.approveJoinRequest(rideId, riderUserId)
            else api.declineJoinRequest(rideId, riderUserId)
            when (res) {
                is AppResult.Success -> updateState { it.copy(detail = res.data, isMutating = false) }
                is AppResult.Error -> updateState { it.copy(isMutating = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun toggleFavorite() {
        val detail = currentState.detail ?: return
        viewModelScope.launch {
            when (val res = api.toggleFavorite(detail.summary.id)) {
                is AppResult.Success -> updateState {
                    it.copy(detail = detail.copy(summary = detail.summary.copy(isFavorited = res.data)))
                }
                is AppResult.Error -> updateState { it.copy(errorMessage = res.error.message) }
            }
        }
    }
}
