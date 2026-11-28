package com.bikeride.core.realtime

import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.bikeride.core.model.LiveSession
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private class AndroidLiveRideChannel : LiveRideChannel {
    // Paths whose onDisconnect "offline" marker is armed for this app process.
    private val offlineArmed = mutableSetOf<String>()

    private fun ref(url: String, path: String): DatabaseReference = FirebaseDatabase.getInstance(url).getReference(path)

    private fun observe(url: String, path: String): Flow<Map<*, *>?> = callbackFlow {
        val reference = ref(url, path)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.value as? Map<*, *>)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        reference.addValueEventListener(listener)
        awaitClose { reference.removeEventListener(listener) }
    }

    override fun observeMembers(session: LiveSession): Flow<Map<String, LiveMember>> =
        observe(session.databaseUrl, session.membersPath).map(LiveRideWire::decodeMembers)

    override fun observeRiders(session: LiveSession): Flow<Map<String, LiveRiderState>> =
        observe(session.databaseUrl, session.ridersPath).map(LiveRideWire::decodeRiders)

    override suspend fun publish(session: LiveSession, update: LiveRiderUpdate): AppResult<Unit> = try {
        val mine = ref(session.databaseUrl, "${session.ridersPath}/${session.myRiderKey}")
        val write = mine.updateChildren(LiveRideWire.encode(update) + (LiveRideWire.TIMESTAMP_KEY to ServerValue.TIMESTAMP))
        // Offline, the SDK queues the write and never completes the task; don't hold the GPS loop.
        val acked = withTimeoutOrNull(PUBLISH_ACK_TIMEOUT_MS) { write.await() } != null
        if (!acked) {
            AppResult.Error(AppError.Network("No connection; your last position stays visible to the group."))
        } else {
            // Armed after a write: the rules only accept "offline" updates on an existing node.
            if (offlineArmed.add(mine.path.toString())) {
                mine.onDisconnect().updateChildren(mapOf(LiveRideWire.ONLINE_KEY to false)).await()
            }
            AppResult.Success(Unit)
        }
    } catch (e: Exception) {
        AppResult.Error(AppError.Network(e.message ?: "Could not share your live location."))
    }

    override fun observeConnected(databaseUrl: String): Flow<Boolean> = callbackFlow {
        val reference = FirebaseDatabase.getInstance(databaseUrl).getReference(".info/connected")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.getValue(Boolean::class.java) == true)
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        reference.addValueEventListener(listener)
        awaitClose { reference.removeEventListener(listener) }
    }

    override fun resetPresence(session: LiveSession) {
        offlineArmed.remove(ref(session.databaseUrl, "${session.ridersPath}/${session.myRiderKey}").path.toString())
    }

    override suspend fun goOffline(session: LiveSession) {
        runCatching {
            val mine = ref(session.databaseUrl, "${session.ridersPath}/${session.myRiderKey}")
            mine.updateChildren(mapOf(LiveRideWire.ONLINE_KEY to false)).await()
            mine.onDisconnect().cancel().await()
            offlineArmed.remove(mine.path.toString())
        }
    }
}

actual fun createPlatformLiveRideChannel(): LiveRideChannel = AndroidLiveRideChannel()
