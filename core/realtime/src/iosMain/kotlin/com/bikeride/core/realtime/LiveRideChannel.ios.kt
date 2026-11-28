package com.bikeride.core.realtime

import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.LiveSession
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Implemented in Swift with the Firebase iOS SDK (`FirebaseDatabase`) and registered at app start:
 * `IosLiveRideRegistry.shared.bridge = SwiftLiveRideBridge()`.
 */
interface IosLiveRideBridge {
    /** Starts listening to [path]; returns a handle passed back to [stopObserving]. */
    fun observe(databaseUrl: String, path: String, onChange: (Map<Any?, *>?) -> Unit): Any
    fun stopObserving(handle: Any)

    /** Merges [values] into [path], adding a server timestamp under `ts` when [addServerTimestamp]. */
    fun update(databaseUrl: String, path: String, values: Map<String, Any>, addServerTimestamp: Boolean, onDone: (String?) -> Unit)

    /** Registers (or with [armed]=false cancels) an onDisconnect `online=false` marker on [path]. */
    fun setOfflineOnDisconnect(databaseUrl: String, path: String, armed: Boolean)

    /** Observes `.info/connected`; returns a handle passed back to [stopObserving]. */
    fun observeConnected(databaseUrl: String, onChange: (Boolean) -> Unit): Any
}

object IosLiveRideRegistry {
    var bridge: IosLiveRideBridge? = null
}

private class IosLiveRideChannel : LiveRideChannel {
    private val offlineArmed = mutableSetOf<String>()

    private fun observe(url: String, path: String): Flow<Map<*, *>?> {
        val bridge = IosLiveRideRegistry.bridge ?: return flowOf(null)
        return callbackFlow {
            val handle = bridge.observe(url, path) { trySend(it) }
            awaitClose { bridge.stopObserving(handle) }
        }
    }

    override fun observeMembers(session: LiveSession): Flow<Map<String, LiveMember>> =
        observe(session.databaseUrl, session.membersPath).map(LiveRideWire::decodeMembers)

    override fun observeRiders(session: LiveSession): Flow<Map<String, LiveRiderState>> =
        observe(session.databaseUrl, session.ridersPath).map(LiveRideWire::decodeRiders)

    override suspend fun publish(session: LiveSession, update: LiveRiderUpdate): AppResult<Unit> {
        val bridge = IosLiveRideRegistry.bridge
            ?: return AppResult.Error(AppError.Unknown("Live location needs the Firebase iOS SDK bridge."))
        val path = "${session.ridersPath}/${session.myRiderKey}"
        val result = withTimeoutOrNull(PUBLISH_ACK_TIMEOUT_MS) {
            suspendCancellableCoroutine<String> { cont ->
                bridge.update(session.databaseUrl, path, LiveRideWire.encode(update), addServerTimestamp = true) {
                    if (cont.isActive) cont.resume(it.orEmpty())
                }
            }
        } ?: return AppResult.Error(AppError.Network("No connection; your last position stays visible to the group."))
        if (result.isNotEmpty()) return AppResult.Error(AppError.Network(result))
        if (offlineArmed.add(path)) bridge.setOfflineOnDisconnect(session.databaseUrl, path, armed = true)
        return AppResult.Success(Unit)
    }

    override fun observeConnected(databaseUrl: String): Flow<Boolean> {
        val bridge = IosLiveRideRegistry.bridge ?: return flowOf(false)
        return callbackFlow {
            val handle = bridge.observeConnected(databaseUrl) { trySend(it) }
            awaitClose { bridge.stopObserving(handle) }
        }
    }

    override fun resetPresence(session: LiveSession) {
        offlineArmed.remove("${session.ridersPath}/${session.myRiderKey}")
    }

    override suspend fun goOffline(session: LiveSession) {
        val bridge = IosLiveRideRegistry.bridge ?: return
        val path = "${session.ridersPath}/${session.myRiderKey}"
        bridge.update(session.databaseUrl, path, mapOf(LiveRideWire.ONLINE_KEY to false), addServerTimestamp = false) {}
        bridge.setOfflineOnDisconnect(session.databaseUrl, path, armed = false)
        offlineArmed.remove(path)
    }
}

actual fun createPlatformLiveRideChannel(): LiveRideChannel = IosLiveRideChannel()
