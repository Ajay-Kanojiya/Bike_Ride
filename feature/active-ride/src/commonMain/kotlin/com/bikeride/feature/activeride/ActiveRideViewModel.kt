package com.bikeride.feature.activeride

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.IsoTime
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.datastore.AppPreferencesRepository
import com.bikeride.core.datastore.RideSettings
import com.bikeride.core.location.DeviceTelemetryProvider
import com.bikeride.core.location.LiveGpsFix
import com.bikeride.core.location.LocationProvider
import com.bikeride.core.location.VoiceGuide
import com.bikeride.core.maps.PolylineDecoder
import com.bikeride.core.maps.RouteGeometry
import com.bikeride.core.model.GeoPoint
import com.bikeride.core.model.MapLayer
import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.NetworkType
import com.bikeride.core.model.ParticipantRole
import com.bikeride.core.model.PlaceLocation
import com.bikeride.core.model.RideDetail
import com.bikeride.core.model.RideStatus
import com.bikeride.core.model.RiderLiveLocation
import com.bikeride.core.network.BikeRideApi
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import com.bikeride.core.realtime.LiveRiderUpdate
import com.bikeride.core.realtime.LiveRideChannel
import com.bikeride.core.model.LiveSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

/** Display-ready info for one rider in the group (computed off the UI thread). */
@Immutable
data class RiderRow(
    val userId: String,
    val name: String,
    val isHost: Boolean,
    val isMe: Boolean,
    val markerIcon: MarkerIcon,
    val markerColorHex: String,
    val speed: Int,
    val networkType: NetworkType?,
    val networkText: String?,
    val batteryPct: Int?,
    val lastSeenText: String?,
    val isStale: Boolean,
    val relativeText: String?,
    val location: GeoPoint,
)

/** Turn banner + arrival bar content, already formatted in the rider's units. */
@Immutable
data class NavigationDisplay(
    val maneuver: String,
    val distanceText: String,
    val instruction: String,
    val thenManeuver: String?,
    val thenInstruction: String?,
    val remainingDurationText: String,
    val remainingDistanceText: String,
    val arrivalTimeText: String,
    val isOffRoute: Boolean,
)

@Immutable
data class ActiveRideUiState(
    val detail: RideDetail? = null,
    val liveRiders: List<RiderLiveLocation> = emptyList(),
    val riderRows: List<RiderRow> = emptyList(),
    val myUserId: String? = null,
    val myName: String = "",
    val myMarkerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    val myMarkerColorHex: String = MarkerIcon.DEFAULT_COLOR_HEX,
    val myLocation: GeoPoint? = null,
    val myHeadingDegrees: Float = 0f,
    val mySpeed: Int = 0,
    val personalRoutePolyline: String = "",
    val navigation: NavigationDisplay? = null,
    /** Rider-controlled turn-by-turn (Google Maps "Start"); independent of the host starting the ride. */
    val isNavigationActive: Boolean = false,
    /** Auto camera zoom while navigating (speed & upcoming-turn aware); null = map default. */
    val navigationZoom: Double? = null,
    val isRerouting: Boolean = false,
    /** I'm away from the route of the ride I joined (the host's planned route), not just my personal one. */
    val isOffRideRoute: Boolean = false,
    val settings: RideSettings = RideSettings(),
    val focusOverride: GeoPoint? = null,
    val followMyLocation: Boolean = true,
    val showInviteDialog: Boolean = false,
    val showRidersSheet: Boolean = false,
    val showMySheet: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    /** Non-fatal live-map status (e.g. reconnecting); cleared as soon as group updates flow again. */
    val liveStatusMessage: String? = null,
    /** False after a few seconds without a realtime connection (tunnel, ghats, no signal). */
    val isLiveConnected: Boolean = true,
    /** Shown on the loading screen while the ride can't be fetched yet (e.g. no network). */
    val loadingMessage: String? = null,
)

sealed interface ActiveRideIntent {
    data class StartSession(val rideId: String) : ActiveRideIntent
    /** User dragged the map: stop auto-follow so they can look around; "Re-center" brings it back. */
    data object UserPannedMap : ActiveRideIntent
    data object RecenterCamera : ActiveRideIntent
    data class FocusRider(val point: GeoPoint) : ActiveRideIntent
    data object OpenInviteDialog : ActiveRideIntent
    data object DismissInviteDialog : ActiveRideIntent
    data object OpenRidersSheet : ActiveRideIntent
    data object DismissRidersSheet : ActiveRideIntent
    data object OpenMySheet : ActiveRideIntent
    data object DismissMySheet : ActiveRideIntent
    data object StartNavigation : ActiveRideIntent
    data object StopNavigation : ActiveRideIntent
    data class SelectMapLayer(val layer: MapLayer) : ActiveRideIntent
}

sealed interface ActiveRideEffect

class ActiveRideViewModel(
    private val api: BikeRideApi,
    private val locationProvider: LocationProvider,
    private val preferences: AppPreferencesRepository,
    private val telemetryProvider: DeviceTelemetryProvider,
    private val voiceGuide: VoiceGuide,
    private val liveChannel: LiveRideChannel,
) : MviViewModel<ActiveRideUiState, ActiveRideIntent, ActiveRideEffect>(ActiveRideUiState()) {

    private var syncJob: Job? = null
    private var groupJob: Job? = null
    private var connectJob: Job? = null
    private var connectionJob: Job? = null
    private var publishJob: Job? = null
    private var routeJob: Job? = null
    /** Latest state to share; re-sent as soon as the connection comes back. */
    private var pendingUpdate: LiveRiderUpdate? = null
    private var liveSession: LiveSession? = null
    private var activeRideId: String? = null
    private var lastFix: LiveGpsFix? = null
    private var lastFixEpochMs: Long = 0L
    private var mySpeedMps: Double = 0.0
    private var lastRouteRefreshEpochMs: Long = 0L
    private var offRouteStrikes = 0
    private var navEngine: NavigationEngine? = null
    private var groupRoute: RouteGeometry? = null
    private val voicePlanner = VoicePromptPlanner()

    init {
        viewModelScope.launch {
            preferences.rideSettings.collect { settings ->
                updateState { it.copy(settings = settings, mySpeed = NavFormat.speed(mySpeedMps, settings.speedUnit)) }
                if (!settings.voiceGuidanceEnabled) voiceGuide.stop()
                refreshRiderRows()
            }
        }
    }

    override fun onIntent(intent: ActiveRideIntent) {
        when (intent) {
            is ActiveRideIntent.StartSession -> startSession(intent.rideId)
            ActiveRideIntent.UserPannedMap -> if (currentState.followMyLocation || currentState.focusOverride != null) {
                updateState { it.copy(followMyLocation = false, focusOverride = null) }
            }
            ActiveRideIntent.RecenterCamera -> updateState { it.copy(followMyLocation = true, focusOverride = null) }
            is ActiveRideIntent.FocusRider -> updateState {
                it.copy(followMyLocation = false, focusOverride = intent.point, showRidersSheet = false)
            }
            ActiveRideIntent.OpenInviteDialog -> updateState { it.copy(showInviteDialog = true) }
            ActiveRideIntent.DismissInviteDialog -> updateState { it.copy(showInviteDialog = false) }
            ActiveRideIntent.OpenRidersSheet -> updateState { it.copy(showRidersSheet = true) }
            ActiveRideIntent.DismissRidersSheet -> updateState { it.copy(showRidersSheet = false) }
            ActiveRideIntent.OpenMySheet -> updateState { it.copy(showMySheet = true) }
            ActiveRideIntent.DismissMySheet -> updateState { it.copy(showMySheet = false) }
            ActiveRideIntent.StartNavigation -> {
                val summary = currentState.detail?.summary
                // A host's first "Start navigation" on a planned ride also starts it for the group
                // (riders get "Ride is live!"); there's no separate "Start group ride" step.
                if (summary?.isViewerHost == true && summary.status == RideStatus.SCHEDULED) startGroupRide() else startNavigation()
            }
            ActiveRideIntent.StopNavigation -> {
                voiceGuide.stop()
                updateState { it.copy(isNavigationActive = false) }
            }
            is ActiveRideIntent.SelectMapLayer -> viewModelScope.launch { preferences.setMapLayer(intent.layer) }
        }
    }

    private fun startSession(rideId: String) {
        if (activeRideId == rideId && syncJob?.isActive == true) return
        activeRideId = rideId
        viewModelScope.launch { preferences.setLiveRideExited(rideId, exited = false) }
        syncJob?.cancel()

        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null, loadingMessage = null) }
            var attempt = 0
            while (true) {
                when (val res = api.getRideDetail(rideId)) {
                    is AppResult.Success -> {
                        groupRoute = RouteGeometry(PolylineDecoder.decode(res.data.summary.encodedPolyline))
                        updateState {
                            it.copy(
                                detail = res.data,
                                isLoading = false,
                                loadingMessage = null,
                                isNavigationActive = res.data.summary.status == RideStatus.IN_PROGRESS,
                            )
                        }
                        break
                    }
                    // No signal when (re)opening mid-ride: keep trying instead of giving up.
                    is AppResult.Error -> if (res.error is AppError.Network) {
                        attempt++
                        updateState { it.copy(loadingMessage = "Waiting for network… retrying") }
                        delay(reconnectDelayMs(attempt))
                    } else {
                        updateState { it.copy(isLoading = false, loadingMessage = null, errorMessage = res.error.message) }
                        return@launch
                    }
                }
            }
            (api.getMyProfile() as? AppResult.Success)?.data?.let { me ->
                updateState {
                    it.copy(
                        myName = me.fullName.orEmpty(),
                        myMarkerIcon = me.markerIcon,
                        myMarkerColorHex = me.markerColorHex,
                    )
                }
            }
            connectGroup(rideId)
            startLiveLocationLoop()
        }
    }

    /** Opens the live session, retrying until the network allows it (or the ride has ended). */
    private fun connectGroup(rideId: String) {
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            var attempt = 0
            while (isActive) {
                when (val session = api.openLiveSession(rideId)) {
                    is AppResult.Success -> {
                        liveSession = session.data
                        updateState { it.copy(myUserId = session.data.myRiderKey, liveStatusMessage = null) }
                        watchConnection(session.data.databaseUrl)
                        observeGroup(session.data)
                        return@launch
                    }
                    is AppResult.Error -> if (session.error is AppError.Conflict) {
                        updateState { it.copy(liveStatusMessage = "This ride has ended; live map stopped.") }
                        return@launch
                    } else {
                        attempt++
                        updateState { it.copy(liveStatusMessage = "Connecting to your group…") }
                        delay(reconnectDelayMs(attempt))
                    }
                }
            }
        }
    }

    /**
     * Tracks the realtime connection. Short blips are ignored; after a real drop the server has
     * fired (and consumed) my "offline" marker, so on reconnect it is re-armed and my latest
     * position is sent at once instead of a backlog of stale ones.
     */
    private fun watchConnection(databaseUrl: String) {
        if (connectionJob?.isActive == true) return
        connectionJob = viewModelScope.launch {
            var wasConnected = false
            liveChannel.observeConnected(databaseUrl).collectLatest { connected ->
                val reconnected = connected && !wasConnected
                wasConnected = connected
                if (connected) {
                    updateState { it.copy(isLiveConnected = true) }
                    if (reconnected) {
                        liveSession?.let(liveChannel::resetPresence)
                        pendingUpdate?.let(::publishLatest)
                    }
                } else {
                    delay(OFFLINE_GRACE_MS)
                    updateState { it.copy(isLiveConnected = false) }
                }
            }
        }
    }

    /** Shares my latest state without ever blocking the GPS/navigation loop; skipped while offline. */
    private fun publishLatest(update: LiveRiderUpdate) {
        pendingUpdate = update
        val session = liveSession ?: return
        if (!currentState.isLiveConnected || publishJob?.isActive == true) return
        publishJob = viewModelScope.launch { liveChannel.publish(session, update) }
    }

    /**
     * Pushes every group member's latest state as soon as Firebase delivers it (no polling).
     * Firebase cancels a listener for good when it is denied (expired sign-in after a network drop,
     * or the member list was rewritten), so re-open the session — the backend re-syncs the member
     * list — and subscribe again with backoff.
     */
    private fun observeGroup(initial: LiveSession) {
        groupJob?.cancel()
        groupJob = viewModelScope.launch {
            var session = initial
            var attempt = 0
            while (isActive) {
                combine(liveChannel.observeMembers(session), liveChannel.observeRiders(session), ::mergeLiveGroup)
                    .catch { /* handled below by reconnecting */ }
                    .collect { riders ->
                        attempt = 0
                        updateState { it.copy(liveRiders = riders, liveStatusMessage = null) }
                        refreshRiderRows()
                    }
                attempt++
                updateState { it.copy(liveStatusMessage = "Reconnecting to group live map…") }
                delay(reconnectDelayMs(attempt))
                val rideId = activeRideId ?: return@launch
                when (val reopened = api.openLiveSession(rideId)) {
                    is AppResult.Success -> {
                        session = reopened.data
                        liveSession = reopened.data
                    }
                    // 409: the ride ended or was deleted, so there is nothing to reconnect to.
                    is AppResult.Error -> if (reopened.error is AppError.Conflict) {
                        updateState { it.copy(liveStatusMessage = "This ride has ended; live map stopped.") }
                        liveSession = null
                        return@launch
                    }
                }
            }
        }
    }

    private fun startLiveLocationLoop() {
        syncJob = viewModelScope.launch {
            while (isActive) {
                val nowMs = Clock.System.now().toEpochMilliseconds()
                // Every rider in the group always shares live location, battery & network.
                (locationProvider.getLiveGpsFix() as? AppResult.Success)?.data?.let { fix -> handleFix(fix, nowMs) }
                refreshRiderRows() // ages "last seen" labels between pushes
                delay(LOOP_INTERVAL_MS)
            }
        }
    }

    private suspend fun handleFix(fix: LiveGpsFix, nowMs: Long) {
        val prev = lastFix
        val dtSec = ((nowMs - lastFixEpochMs) / 1000.0).coerceAtLeast(1.0)
        val speedMps = fix.speedMps ?: if (prev != null) {
            val distM = RouteGeometry.distanceMeters(prev.toGeoPoint(), fix.toGeoPoint())
            if (distM > 2.0) distM / dtSec else 0.0
        } else {
            0.0
        }
        val summary = currentState.detail?.summary
        val heading = fix.headingDegrees ?: when {
            prev != null && RouteGeometry.distanceMeters(prev.toGeoPoint(), fix.toGeoPoint()) > 3.0 ->
                bearingDeg(prev.lat, prev.lng, fix.lat, fix.lng)
            summary != null -> bearingDeg(fix.lat, fix.lng, summary.destLat, summary.destLng)
            else -> 0.0
        }
        lastFix = fix
        lastFixEpochMs = nowMs
        mySpeedMps = speedMps
        val here = fix.toGeoPoint()
        val rideRouteOffset = groupRoute?.project(here)?.offsetMeters
        updateState {
            it.copy(
                myLocation = here,
                myHeadingDegrees = heading.toFloat(),
                mySpeed = NavFormat.speed(speedMps, it.settings.speedUnit),
                isOffRideRoute = isOffRideRoute(rideRouteOffset, wasOff = it.isOffRideRoute),
            )
        }

        val device = telemetryProvider.snapshot()
        publishLatest(
            LiveRiderUpdate(
                lat = fix.lat,
                lng = fix.lng,
                headingDegrees = heading,
                speedMps = speedMps,
                batteryPct = device.batteryPct,
                networkType = device.networkType?.name,
                signalLevel = device.signalLevel,
            ),
        )

        if (summary == null) return
        val progress = navEngine?.progress(here)
        offRouteStrikes = if (progress?.isOffRoute == true) offRouteStrikes + 1 else 0
        val needsReroute = offRouteStrikes >= OFF_ROUTE_STRIKES && nowMs - lastRouteRefreshEpochMs > MIN_REROUTE_INTERVAL_MS
        val needsRefresh = navEngine == null || nowMs - lastRouteRefreshEpochMs > ROUTE_REFRESH_INTERVAL_MS
        // Off-network the current route keeps guiding; reroute once the connection is back.
        val canReachServer = currentState.isLiveConnected || navEngine == null
        if ((needsReroute || needsRefresh) && canReachServer && routeJob?.isActive != true) {
            val dest = GeoPoint(summary.destLat, summary.destLng)
            routeJob = viewModelScope.launch { refreshPersonalRoute(here, summary.destAddress, dest, nowMs, needsReroute) }
        }
        navEngine?.progress(here)?.let { updated -> publishNavigation(updated, nowMs) }
    }

    private suspend fun refreshPersonalRoute(
        here: GeoPoint,
        destAddress: String,
        dest: GeoPoint,
        nowMs: Long,
        isReroute: Boolean,
    ) {
        lastRouteRefreshEpochMs = nowMs
        if (isReroute) {
            updateState { it.copy(isRerouting = true) }
            speakIfNavigating("Rerouting")
        }
        val preview = api.previewRoute(
            start = PlaceLocation("me", "My Location", here.lat, here.lng),
            destination = PlaceLocation("dest", destAddress, dest.lat, dest.lng),
            boardingPoints = emptyList(),
        )
        if (preview is AppResult.Success) {
            val route = RouteGeometry(PolylineDecoder.decode(preview.data.encodedPolyline))
            navEngine = NavigationEngine(route, preview.data.steps, preview.data.googleDurationSec)
            offRouteStrikes = 0
            updateState { it.copy(personalRoutePolyline = preview.data.encodedPolyline, isRerouting = false) }
        } else {
            updateState { it.copy(isRerouting = false) }
        }
    }

    private fun publishNavigation(progress: NavigationProgress, nowMs: Long) {
        val state = currentState
        val unit = state.settings.speedUnit
        val destName = state.detail?.summary?.destAddress?.substringBefore(",").orEmpty().ifBlank { "your destination" }
        val display = NavigationDisplay(
            maneuver = progress.upcomingStep?.maneuver ?: "ARRIVE",
            distanceText = NavFormat.distance(progress.distanceToManeuverMeters, unit),
            instruction = progress.upcomingStep?.instruction?.takeIf { it.isNotBlank() } ?: "Arrive at $destName",
            thenManeuver = progress.thenStep?.maneuver,
            thenInstruction = progress.thenStep?.instruction,
            remainingDurationText = NavFormat.duration(progress.remainingSec),
            remainingDistanceText = NavFormat.distance(progress.remainingMeters, unit),
            arrivalTimeText = IsoTime.formatLocalClockTimeAt(nowMs + progress.remainingSec * 1000L),
            isOffRoute = progress.isOffRoute,
        )
        val zoom = NavigationCamera.zoomFor(mySpeedMps, progress.distanceToManeuverMeters, progress.remainingMeters)
        updateState { it.copy(navigation = display, navigationZoom = zoom) }
        voicePlanner.nextPrompt(progress, unit, destName)?.let(::speakIfNavigating)
    }

    private fun startNavigation() {
        val summary = currentState.detail?.summary ?: return
        if (summary.status == RideStatus.COMPLETED || summary.status == RideStatus.CANCELLED) return
        voicePlanner.reset()
        updateState { it.copy(isNavigationActive = true, followMyLocation = true, focusOverride = null) }
        speakIfNavigating("Starting navigation to ${summary.destAddress.substringBefore(",")}")
    }

    private fun speakIfNavigating(text: String) {
        val state = currentState
        if (state.settings.voiceGuidanceEnabled && state.isNavigationActive) {
            voiceGuide.speak(text)
        }
    }

    private fun refreshRiderRows() {
        val state = currentState
        val unit = state.settings.speedUnit
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val route = groupRoute
        val me = state.myLocation
        val myProjection = me?.let { route?.project(it) }?.takeIf { it.offsetMeters < ON_ROUTE_MAX_OFFSET_M }
        val rows = state.liveRiders.map { rider ->
            val isMe = rider.userId == state.myUserId
            val location = if (isMe && me != null) me else GeoPoint(rider.lat, rider.lng)
            val ageSec = if (isMe && me != null) {
                0L
            } else {
                IsoTime.parseInstantOrNull(rider.updatedAtIso)?.let { (nowMs - it.toEpochMilliseconds()) / 1000 }
            }
            val relative = if (isMe || me == null) {
                null
            } else {
                val theirs = route?.project(location)?.takeIf { it.offsetMeters < ON_ROUTE_MAX_OFFSET_M }
                NavFormat.relativePosition(
                    alongDeltaMeters = if (myProjection != null && theirs != null) theirs.alongMeters - myProjection.alongMeters else null,
                    straightLineMeters = RouteGeometry.distanceMeters(me, location),
                    unit = unit,
                )
            }
            RiderRow(
                userId = rider.userId,
                name = if (isMe) "You" else rider.fullName,
                isHost = rider.role == ParticipantRole.HOST,
                isMe = isMe,
                markerIcon = rider.markerIcon,
                markerColorHex = rider.markerColorHex,
                speed = if (isMe) state.mySpeed else NavFormat.speed(rider.speedMps, unit),
                networkType = rider.networkType,
                networkText = NavFormat.network(rider.networkType, rider.signalLevel),
                batteryPct = rider.batteryPct,
                lastSeenText = NavFormat.lastSeen(ageSec),
                isStale = !isMe && (NavFormat.isStale(ageSec) || !rider.isOnline),
                relativeText = relative,
                location = location,
            )
        }.sortedWith(compareByDescending<RiderRow> { it.isMe }.thenByDescending { it.isHost }.thenBy { it.name })
        updateState { it.copy(riderRows = rows) }
    }

    private fun startGroupRide() {
        val rideId = activeRideId ?: return
        viewModelScope.launch {
            when (val res = api.startRide(rideId)) {
                is AppResult.Success -> {
                    updateState { it.copy(detail = res.data, followMyLocation = true) }
                    if (!currentState.isNavigationActive) startNavigation()
                }
                is AppResult.Error -> updateState { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    override fun onCleared() {
        syncJob?.cancel()
        groupJob?.cancel()
        connectJob?.cancel()
        connectionJob?.cancel()
        // viewModelScope is already cancelled here; mark offline on an independent scope.
        liveSession?.let { session -> CoroutineScope(Dispatchers.Default).launch { liveChannel.goOffline(session) } }
        voiceGuide.shutdown()
        super.onCleared()
    }

    internal companion object {
        const val LOOP_INTERVAL_MS = 3_000L
        const val MAX_RECONNECT_DELAY_MS = 30_000L
        /** Blips shorter than this (cell handover) don't flash the offline banner. */
        const val OFFLINE_GRACE_MS = 4_000L

        fun reconnectDelayMs(attempt: Int): Long =
            (2_000L shl (attempt - 1).coerceIn(0, 4)).coerceAtMost(MAX_RECONNECT_DELAY_MS)
        const val OFF_ROUTE_STRIKES = 2
        const val MIN_REROUTE_INTERVAL_MS = 8_000L
        const val ROUTE_REFRESH_INTERVAL_MS = 120_000L
        const val ON_ROUTE_MAX_OFFSET_M = 300.0
        /** Back "on route" only once well inside the threshold, so the warning doesn't flicker at the edge. */
        const val BACK_ON_ROUTE_OFFSET_M = 200.0

        /** Off the joined ride's route when farther than [ON_ROUTE_MAX_OFFSET_M] (same rule as the Home card). */
        internal fun isOffRideRoute(offsetMeters: Double?, wasOff: Boolean): Boolean = when {
            offsetMeters == null -> false
            wasOff -> offsetMeters > BACK_ON_ROUTE_OFFSET_M
            else -> offsetMeters > ON_ROUTE_MAX_OFFSET_M
        }
    }
}

private fun bearingDeg(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val p1 = lat1 * PI / 180.0
    val p2 = lat2 * PI / 180.0
    val dl = (lng2 - lng1) * PI / 180.0
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    return (atan2(y, x) * 180.0 / PI + 360.0) % 360.0
}
