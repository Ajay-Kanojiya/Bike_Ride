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
import com.bikeride.core.datastore.AppPreferencesRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import com.bikeride.core.maps.routeProgressFraction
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
    private val preferences: AppPreferencesRepository,
) : MviViewModel<HomeUiState, HomeIntent, HomeEffect>(HomeUiState()) {

    private var autocompleteJob: Job? = null
    private var progressJob: Job? = null
    private var placesSessionToken: String = "sess-${Clock.System.now().toEpochMilliseconds()}"

    private var exitedLiveRideIds: Set<String> = emptySet()

    init {
        loadInitialLocationAndRides()
        viewModelScope.launch {
            preferences.exitedLiveRideIds.collect { ids ->
                exitedLiveRideIds = ids
                applyExitedState()
            }
        }
    }

    private fun applyExitedState() {
        val exited = currentState.activeRide?.id in exitedLiveRideIds
        if (exited != currentState.hasExitedActiveRide) {
            updateState { it.copy(hasExitedActiveRide = exited) }
            trackActiveRideProgress()
        }
    }

    override fun onIntent(intent: HomeIntent) {
        when (intent) {
            HomeIntent.RefreshActiveRides -> {
                fetchActiveRides()
                // Silent re-sync on return (e.g. after deleting or starting a ride elsewhere).
                if (currentState.searchCenter != null) fetchNearbyRides(showLoading = false)
            }
            HomeIntent.Refresh -> {
                if (currentState.activeTab == HomeFeedTab.FAVORITES) fetchFavorites() else fetchNearbyRides()
            }
            is HomeIntent.LocationPermissionResult -> {
                if (intent.granted) {
                    loadInitialLocationAndRides()
                } else {
                    updateState {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Location permission denied. Tap the location bar to choose an area.",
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
            HomeIntent.OpenLocationSheet -> updateState {
                it.copy(isLocationSheetOpen = true, pendingRadiusKm = it.radiusKm, searchQuery = "", predictions = emptyList())
            }
            HomeIntent.DismissLocationSheet -> updateState { it.copy(isLocationSheetOpen = false, predictions = emptyList()) }
            is HomeIntent.RadiusChanged -> updateState {
                it.copy(pendingRadiusKm = intent.radiusKm.coerceIn(10, 150))
            }
            HomeIntent.RadiusChangeFinished -> {
                if (currentState.pendingRadiusKm != currentState.radiusKm) {
                    updateState { it.copy(radiusKm = it.pendingRadiusKm) }
                    fetchNearbyRides()
                }
            }
            HomeIntent.OpenInviteDialog -> updateState { it.copy(isInviteDialogOpen = true, inviteCodeInput = "") }
            HomeIntent.DismissInviteDialog -> updateState { it.copy(isInviteDialogOpen = false) }
            is HomeIntent.InviteCodeChanged -> updateState { it.copy(inviteCodeInput = intent.code) }
            HomeIntent.SubmitInviteCode -> joinByInviteCode()
            is HomeIntent.InviteQrScanned -> {
                val code = InviteCode.parse(intent.rawText)
                if (code == null) {
                    updateState { it.copy(snackbarMessage = "That QR code isn't a BikeRide invite.") }
                } else {
                    updateState { it.copy(inviteCodeInput = code) }
                    joinByInviteCode()
                }
            }
            is HomeIntent.ShowMessage -> updateState { it.copy(snackbarMessage = intent.message) }
            is HomeIntent.RespondToInvitation -> respondToInvitation(intent.rideId, intent.accept)
            is HomeIntent.RequestDeleteRide -> updateState { it.copy(pendingDeleteRide = intent.ride) }
            HomeIntent.DismissDeleteRide -> updateState { it.copy(pendingDeleteRide = null) }
            HomeIntent.ConfirmDeleteRide -> deleteHostedRide()
            is HomeIntent.RequestExitRide -> updateState { it.copy(pendingExitRide = intent.ride) }
            HomeIntent.DismissExitRide -> updateState { it.copy(pendingExitRide = null) }
            HomeIntent.ConfirmExitRide -> exitActiveRide()
            is HomeIntent.RejoinRide -> viewModelScope.launch {
                preferences.setLiveRideExited(intent.ride.id, exited = false)
                sendEffect(HomeEffect.OpenActiveRide(intent.ride.id))
            }
            is HomeIntent.RequestEndRide -> updateState { it.copy(pendingEndRide = intent.ride) }
            HomeIntent.DismissEndRide -> updateState { it.copy(pendingEndRide = null) }
            HomeIntent.ConfirmEndRide -> endActiveRide()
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
            updateState {
                it.copy(isLoading = true, errorMessage = null, selectedAreaLabel = "Current Location", isLocationSheetOpen = false)
            }
            when (val loc = locationProvider.getCurrentLocation()) {
                is AppResult.Success -> {
                    updateState { it.copy(searchCenter = loc.data) }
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
                    isLocationSheetOpen = false,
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

    private fun fetchNearbyRides(showLoading: Boolean = true) {
        val center = currentState.searchCenter ?: return
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val (startIso, endIso) = today.toRangeIsoBounds(today.plus(UPCOMING_RIDES_WINDOW_DAYS, DateTimeUnit.DAY))
        viewModelScope.launch {
            (api.discoverLiveRides(center.lat, center.lng, currentState.radiusKm) as? AppResult.Success)?.data?.let { live ->
                updateState { it.copy(liveRides = live) }
            }
        }
        viewModelScope.launch {
            if (showLoading) updateState { it.copy(isLoading = true, errorMessage = null) }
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

    private fun fetchActiveRides() {
        viewModelScope.launch {
            (api.getMyActiveRides() as? AppResult.Success)?.data?.let { rides ->
                val live = rides.firstOrNull()
                preferences.retainExitedLiveRides(rides.mapTo(mutableSetOf()) { it.id })
                updateState {
                    it.copy(
                        activeRide = live,
                        hasExitedActiveRide = live?.id in exitedLiveRideIds,
                        activeRideProgress = it.activeRideProgress.takeIf { _ -> live?.id == it.activeRide?.id },
                    )
                }
                trackActiveRideProgress()
            }
        }
        viewModelScope.launch {
            (api.getMyInvitations() as? AppResult.Success)?.data?.let { invites ->
                updateState { it.copy(invitations = invites) }
            }
        }
    }

    /** While a ride is in progress, refresh my position along its route every 15 s for the Home card. */
    private fun trackActiveRideProgress() {
        progressJob?.cancel()
        if (currentState.activeRide == null || currentState.hasExitedActiveRide) {
            updateState { it.copy(activeRideProgress = null) }
            return
        }
        progressJob = viewModelScope.launch {
            while (isActive) {
                val ride = currentState.activeRide ?: break
                (locationProvider.getCurrentLocation() as? AppResult.Success)?.data?.let { here ->
                    val progress = routeProgressFraction(ride.encodedPolyline, here)
                    updateState {
                        it.copy(activeRideProgress = progress ?: it.activeRideProgress, isOffActiveRoute = progress == null)
                    }
                }
                delay(ACTIVE_RIDE_PROGRESS_INTERVAL_MS)
            }
        }
    }

    /** Rider steps out of the live ride but stays a member; it moves to "Live now" with Rejoin. */
    private fun exitActiveRide() {
        val ride = currentState.pendingExitRide ?: return
        viewModelScope.launch {
            updateState { it.copy(pendingExitRide = null) }
            preferences.setLiveRideExited(ride.id, exited = true)
            updateState { it.copy(snackbarMessage = "You exited '${ride.title}'. Rejoin anytime from Live now.") }
        }
    }

    /** Host ends the live ride for everyone (marks it completed and clears the live map). */
    private fun endActiveRide() {
        val ride = currentState.pendingEndRide ?: return
        updateState { it.copy(pendingEndRide = null) }
        finishActiveRide(ride, "'${ride.title}' ended.") { api.completeRide(ride.id) }
    }

    private fun finishActiveRide(ride: RideSummary, doneMessage: String, call: suspend () -> AppResult<*>) {
        if (currentState.isUpdatingActiveRide) return
        viewModelScope.launch {
            updateState { it.copy(isUpdatingActiveRide = true) }
            when (val res = call()) {
                is AppResult.Success -> {
                    clearActiveRide(ride.id)
                    updateState { it.copy(isUpdatingActiveRide = false, snackbarMessage = doneMessage) }
                    fetchActiveRides()
                }
                is AppResult.Error -> updateState { it.copy(isUpdatingActiveRide = false, snackbarMessage = res.error.message) }
            }
        }
    }

    private fun clearActiveRide(rideId: String) {
        if (currentState.activeRide?.id != rideId) return
        progressJob?.cancel()
        updateState { it.copy(activeRide = null, activeRideProgress = null, isOffActiveRoute = false) }
    }

    private fun deleteHostedRide() {
        val ride = currentState.pendingDeleteRide ?: return
        viewModelScope.launch {
            updateState { it.copy(pendingDeleteRide = null) }
            when (val res = api.deleteRide(ride.id)) {
                is AppResult.Success -> {
                    clearActiveRide(ride.id)
                    updateState {
                        it.copy(
                            nearbyRides = it.nearbyRides.filterNot { r -> r.id == ride.id },
                            favoriteRides = it.favoriteRides.filterNot { r -> r.id == ride.id },
                            snackbarMessage = "Ride deleted. Riders who joined were notified.",
                        )
                    }
                }
                is AppResult.Error -> updateState { it.copy(snackbarMessage = res.error.message) }
            }
        }
    }

    private fun respondToInvitation(rideId: String, accept: Boolean) {
        viewModelScope.launch {
            updateState { it.copy(respondingInvitationId = rideId) }
            when (val res = api.respondToInvitation(rideId, accept)) {
                is AppResult.Success -> {
                    updateState {
                        it.copy(
                            respondingInvitationId = null,
                            invitations = it.invitations.filterNot { ride -> ride.id == rideId },
                            snackbarMessage = if (accept) "You're in! Your spot is confirmed." else "Invitation declined.",
                        )
                    }
                    if (accept) fetchNearbyRides(showLoading = false)
                }
                is AppResult.Error -> {
                    updateState { it.copy(respondingInvitationId = null) }
                    if (res.error is AppError.KycRequired) {
                        sendEffect(HomeEffect.RequireKycVerification)
                    } else {
                        updateState { it.copy(snackbarMessage = res.error.message) }
                        fetchActiveRides()
                    }
                }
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
        val code = InviteCode.parse(currentState.inviteCodeInput)
        if (code == null) {
            updateState { it.copy(snackbarMessage = "Enter a valid invite code (e.g. BR8K4M2P).") }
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
            RideDetailIntent.DeleteRide -> deleteRide()
            is RideDetailIntent.RespondToInvitation -> respondToInvitation(intent.accept)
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

    private fun respondToInvitation(accept: Boolean) {
        val rideId = currentState.detail?.summary?.id ?: return
        viewModelScope.launch {
            updateState { it.copy(isMutating = true, errorMessage = null) }
            when (val res = api.respondToInvitation(rideId, accept)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        detail = res.data,
                        isMutating = false,
                        infoMessage = if (accept) "You're in! Your spot is confirmed." else "Invitation declined.",
                    )
                }
                is AppResult.Error -> {
                    updateState { it.copy(isMutating = false, errorMessage = res.error.message) }
                    if (res.error is AppError.KycRequired) sendEffect(RideDetailEffect.RequireKycVerification)
                }
            }
        }
    }

    private fun deleteRide() {
        val rideId = currentState.detail?.summary?.id ?: return
        viewModelScope.launch {
            updateState { it.copy(isMutating = true, errorMessage = null) }
            when (val res = api.deleteRide(rideId)) {
                is AppResult.Success -> {
                    updateState { it.copy(isMutating = false) }
                    sendEffect(RideDetailEffect.RideDeleted)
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

private const val ACTIVE_RIDE_PROGRESS_INTERVAL_MS = 15_000L
