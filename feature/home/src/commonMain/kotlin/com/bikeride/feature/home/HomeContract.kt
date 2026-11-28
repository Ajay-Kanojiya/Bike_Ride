package com.bikeride.feature.home

import androidx.compose.runtime.Immutable
import com.bikeride.core.common.IsoTime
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

enum class HomeFeedTab { NEARBY, LIVE, FAVORITES }

/** Home lists every upcoming ride in the radius within this rolling window (keeps the query bounded). */
internal const val UPCOMING_RIDES_WINDOW_DAYS = 60

@Immutable
data class HomeUiState(
    val activeTab: HomeFeedTab = HomeFeedTab.NEARBY,
    val searchQuery: String = "",
    val selectedAreaLabel: String = "Current Location",
    val searchCenter: GeoPoint? = null,
    val userState: String? = null,
    val userCountry: String? = null,
    val radiusKm: Int = RideMath.DEFAULT_SEARCH_RADIUS_KM,
    val isLocationSheetOpen: Boolean = false,
    val isInviteDialogOpen: Boolean = false,
    val inviteCodeInput: String = "",
    val pendingRadiusKm: Int = RideMath.DEFAULT_SEARCH_RADIUS_KM,
    val rideScopeFilter: RideScopeFilter = RideScopeFilter.ALL, // UI-ready for post-MVP in-state/out-of-state filter
    val predictions: List<PlacePrediction> = emptyList(),
    val nearbyRides: List<RideSummary> = emptyList(),
    /** Public rides already on the road nearby (anyone can see them). */
    val liveRides: List<RideSummary> = emptyList(),
    val favoriteRides: List<RideSummary> = emptyList(),
    /** The one live ride the user is in — shown as a "Resume" card since discovery hides it. */
    val activeRide: RideSummary? = null,
    /** Rider stepped out of [activeRide] (still a member): list it under "Live now" with Rejoin, no progress card. */
    val hasExitedActiveRide: Boolean = false,
    /** My progress along the live ride's route (0..1), from current GPS; last known value while off route. */
    val activeRideProgress: Float? = null,
    /** True when my GPS is too far from the live ride's route to measure progress. */
    val isOffActiveRoute: Boolean = false,
    /** Live ride the rider is about to exit (confirmation dialog). */
    val pendingExitRide: RideSummary? = null,
    /** Live ride the host is about to end (confirmation dialog). */
    val pendingEndRide: RideSummary? = null,
    /** Exit / end / delete of the live ride in flight. */
    val isUpdatingActiveRide: Boolean = false,
    /** Hosted ride awaiting delete confirmation. */
    val pendingDeleteRide: RideSummary? = null,
    /** Open invitations from hosts (accept to take the reserved spot). */
    val invitations: List<RideSummary> = emptyList(),
    val respondingInvitationId: String? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
)

sealed interface HomeIntent {
    data object Refresh : HomeIntent
    data object RefreshActiveRides : HomeIntent
    data class LocationPermissionResult(val granted: Boolean) : HomeIntent
    data class SwitchTab(val tab: HomeFeedTab) : HomeIntent
    data class SearchQueryChanged(val query: String) : HomeIntent
    data class SelectPrediction(val prediction: PlacePrediction) : HomeIntent
    data object UseCurrentLocation : HomeIntent
    data object OpenLocationSheet : HomeIntent
    data object DismissLocationSheet : HomeIntent
    data class RadiusChanged(val radiusKm: Int) : HomeIntent
    data object RadiusChangeFinished : HomeIntent
    data object OpenInviteDialog : HomeIntent
    data object DismissInviteDialog : HomeIntent
    data class InviteCodeChanged(val code: String) : HomeIntent
    data object SubmitInviteCode : HomeIntent
    /** Raw text from the camera QR scanner (e.g. `bikeride://join/BR8K4M2P`). */
    data class InviteQrScanned(val rawText: String) : HomeIntent
    data class ShowMessage(val message: String) : HomeIntent
    data class RespondToInvitation(val rideId: String, val accept: Boolean) : HomeIntent
    data class RequestDeleteRide(val ride: RideSummary) : HomeIntent
    data object ConfirmDeleteRide : HomeIntent
    data object DismissDeleteRide : HomeIntent
    data class RequestExitRide(val ride: RideSummary) : HomeIntent
    data object ConfirmExitRide : HomeIntent
    data object DismissExitRide : HomeIntent
    data class RejoinRide(val ride: RideSummary) : HomeIntent
    data class RequestEndRide(val ride: RideSummary) : HomeIntent
    data object ConfirmEndRide : HomeIntent
    data object DismissEndRide : HomeIntent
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
    data object DeleteRide : RideDetailIntent
    data class RespondToInvitation(val accept: Boolean) : RideDetailIntent
}

sealed interface RideDetailEffect {
    data object RequireKycVerification : RideDetailEffect
    data object RideDeleted : RideDetailEffect
}

internal fun LocalDate.toRangeIsoBounds(endDate: LocalDate): Pair<String, String> {
    val startIso = "${this}T00:00:00Z"
    val endIso = "${endDate.plus(1, DateTimeUnit.DAY)}T00:00:00Z"
    return startIso to endIso
}

@Immutable
internal data class RideDaySection(val label: String, val rides: List<RideSummary>)

/** Groups rides (already time-ordered by the API) into "Today" / "Tomorrow" / "Sat, 30 Nov" sections. */
internal fun groupRidesByDay(
    rides: List<RideSummary>,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    today: LocalDate = Clock.System.now().toLocalDateTime(timeZone).date,
): List<RideDaySection> {
    val byDay = rides
        .map { ride -> ride to IsoTime.parseInstantOrNull(ride.scheduledAtIso)?.toLocalDateTime(timeZone)?.date }
        .sortedBy { (ride, _) -> ride.scheduledAtIso }
        .groupBy({ it.second }, { it.first })
    return byDay.map { (date, dayRides) -> RideDaySection(label = dayLabel(date, today), rides = dayRides) }
}

private fun dayLabel(date: LocalDate?, today: LocalDate): String = when (date) {
    null -> "Upcoming"
    today -> "Today"
    today.plus(1, DateTimeUnit.DAY) -> "Tomorrow"
    else -> {
        val dow = date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
        val month = date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
        "$dow, ${date.dayOfMonth} $month"
    }
}

/** Extracts a ride invite code from a typed code or a scanned QR payload / link. */
internal object InviteCode {
    private val CODE = Regex("^[A-Za-z0-9]{4,16}$")
    private val LINK = Regex("""(?:^|/)join/([A-Za-z0-9]{4,16})/?(?:[?#].*)?$""")

    fun parse(raw: String): String? {
        val text = raw.trim()
        if (CODE.matches(text)) return text.uppercase()
        return LINK.find(text)?.groupValues?.get(1)?.uppercase()
    }
}
