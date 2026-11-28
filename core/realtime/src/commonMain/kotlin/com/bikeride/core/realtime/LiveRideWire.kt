package com.bikeride.core.realtime

/**
 * Compact wire format shared by Android and iOS. Short keys keep each update ~150 bytes; keep in
 * sync with /database.rules.json validation.
 */
object LiveRideWire {
    const val TIMESTAMP_KEY = "ts"
    const val ONLINE_KEY = "online"

    fun encode(update: LiveRiderUpdate): Map<String, Any> = buildMap {
        put("lat", update.lat)
        put("lng", update.lng)
        update.headingDegrees?.let { put("hdg", ((it % 360.0) + 360.0) % 360.0) }
        update.speedMps?.let { put("spd", it.coerceIn(0.0, 120.0)) }
        update.batteryPct?.let { put("bat", it.coerceIn(0, 100)) }
        update.networkType?.let { put("net", it.take(16)) }
        update.signalLevel?.let { put("sig", it.coerceIn(0, 4)) }
        put(ONLINE_KEY, true)
    }

    fun decodeMembers(raw: Map<*, *>?): Map<String, LiveMember> =
        raw.orEmpty().mapNotNull { (key, value) ->
            val uid = key as? String ?: return@mapNotNull null
            val fields = value as? Map<*, *> ?: return@mapNotNull null
            uid to LiveMember(
                uid = uid,
                riderKey = fields["key"] as? String ?: uid,
                name = fields["name"] as? String ?: "Rider",
                role = fields["role"] as? String ?: "RIDER",
                markerIcon = fields["icon"] as? String ?: "MOTORBIKE",
                markerColorHex = fields["color"] as? String ?: "#1A73E8",
            )
        }.toMap()

    fun decodeRiders(raw: Map<*, *>?): Map<String, LiveRiderState> =
        raw.orEmpty().mapNotNull { (key, value) ->
            val riderKey = key as? String ?: return@mapNotNull null
            val fields = value as? Map<*, *> ?: return@mapNotNull null
            // Nodes that only carry the console "name" label (rider not sharing yet) are skipped.
            val lat = fields["lat"].asDouble() ?: return@mapNotNull null
            val lng = fields["lng"].asDouble() ?: return@mapNotNull null
            riderKey to LiveRiderState(
                riderKey = riderKey,
                lat = lat,
                lng = lng,
                headingDegrees = fields["hdg"].asDouble(),
                speedMps = fields["spd"].asDouble(),
                batteryPct = fields["bat"].asDouble()?.toInt(),
                networkType = fields["net"] as? String,
                signalLevel = fields["sig"].asDouble()?.toInt(),
                online = fields[ONLINE_KEY] as? Boolean ?: true,
                updatedAtMillis = fields[TIMESTAMP_KEY].asDouble()?.toLong(),
            )
        }.toMap()

    // Firebase returns whole numbers as Long and fractions as Double on Android (NSNumber on iOS).
    private fun Any?.asDouble(): Double? = when (this) {
        is Number -> toDouble()
        else -> null
    }
}
