package com.bikeride.feature.home

import androidx.compose.runtime.Immutable
import com.bikeride.core.common.RideMath
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.PlacePrediction
import com.bikeride.core.model.RideDetail
import com.bikeride.core.model.RideScopeFilter
import com.bikeride.core.model.RideSummary
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

enum class HomeFeedTab { NEARBY, FAVORITES }

enum class DateRangePreset(val label: String, val spanDays: Int) {
    TODAY("Today", 0),
    NEXT_3_DAYS("Next 3 Days", 2),
    THIS_WEEK("Next 7 Days", 6),
}

@Immutable
data class HomeUiState(
    val activeTab: HomeFeedTab = HomeFeedTab.NEARBY,
    val searchQuery: String = "",
    val selectedAreaLabel: String = "Current Location",
    val searchCenter: GeoPoint? = null,
    val userState: String? = null,
    val userCountry: String? = null,
    val radiusKm: Int = RideMath.DEFAULT_SEARCH_RADIUS_KM,
    val isMapPickerOpen: Boolean = false,
    val isInviteDialogOpen: Boolean = false,
    val inviteCodeInput: String = "",
    val pendingMapCenter: GeoPoint = GeoPoint(lat = 12.9716, lng = 77.5946),
    val pendingRadiusKm: Int = RideMath.DEFAULT_SEARCH_RADIUS_KM,
    val datePreset: DateRangePreset = DateRangePreset.TODAY,
    val startDate: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
    val endDate: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
    val rideScopeFilter: RideScopeFilter = RideScopeFilter.ALL, // UI-ready for post-MVP in-state/out-of-state filter
    val predictions: List<PlacePrediction> = emptyList(),
    val nearbyRides: List<RideSummary> = emptyList(),
    val favoriteRides: List<RideSummary> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
)

sealed interface HomeIntent {
    data object Refresh : HomeIntent
    data class LocationPermissionResult(val granted: Boolean) : HomeIntent
    data class SwitchTab(val tab: HomeFeedTab) : HomeIntent
    data class SearchQueryChanged(val query: String) : HomeIntent
    data class SelectPrediction(val prediction: PlacePrediction) : HomeIntent
    data object UseCurrentLocation : HomeIntent
    data object OpenMapPicker : HomeIntent
    data object DismissMapPicker : HomeIntent
    data class UpdateMapPickerCenter(val point: GeoPoint) : HomeIntent
    data class UpdateMapPickerRadius(val radiusKm: Int) : HomeIntent
    data object ApplyMapPicker : HomeIntent
    data object OpenInviteDialog : HomeIntent
    data object DismissInviteDialog : HomeIntent
    data class InviteCodeChanged(val code: String) : HomeIntent
    data object SubmitInviteCode : HomeIntent
    data class SelectDatePreset(val preset: DateRangePreset) : HomeIntent
    data class SelectScopeFilter(val scope: RideScopeFilter) : HomeIntent
    data class ToggleFavorite(val ride: RideSummary) : HomeIntent
    data class PrimaryRideAction(val ride: RideSummary) : HomeIntent
    data object SignOut : HomeIntent
    data object DismissMessage : HomeIntent
}

sealed interface HomeEffect {
    data object NavigateToAuth : HomeEffect
    data object RequireKycVerification : HomeEffect
    data class OpenActiveRide(val rideId: String) : HomeEffect
}

@Immutable
data class RideDetailUiState(
    val detail: RideDetail? = null,
    val selectedBoardingPointId: String? = null,
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

sealed interface RideDetailIntent {
    data class Load(val rideId: String) : RideDetailIntent
    data class SelectBoardingPoint(val boardingPointId: String?) : RideDetailIntent
    data object JoinOrRequest : RideDetailIntent
    data object CancelParticipation : RideDetailIntent
    data class ApproveRequest(val riderUserId: String) : RideDetailIntent
    data class DeclineRequest(val riderUserId: String) : RideDetailIntent
    data object ToggleFavorite : RideDetailIntent
}

sealed interface RideDetailEffect {
    data object RequireKycVerification : RideDetailEffect
}

internal fun LocalDate.toRangeIsoBounds(endDate: LocalDate): Pair<String, String> {
    val startIso = "${this}T00:00:00Z"
    val endIso = "${endDate.plus(1, DateTimeUnit.DAY)}T00:00:00Z"
    return startIso to endIso
}
