package com.bikeride.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.bikeride.core.model.AppearanceMode
import com.bikeride.core.model.MapLayer
import com.bikeride.core.model.SpeedUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okio.Path.Companion.toPath

interface AppPreferencesRepository {
    val hasCompletedOnboarding: Flow<Boolean>
    val defaultSearchRadiusKm: Flow<Int>
    val rideSettings: Flow<RideSettings>
    /** Live rides the rider stepped out of (still a member): Home lists them with "Rejoin" instead of the progress card. */
    val exitedLiveRideIds: Flow<Set<String>>

    suspend fun markOnboardingCompleted()
    suspend fun setSearchRadiusKm(radiusKm: Int)
    suspend fun setVoiceGuidanceEnabled(enabled: Boolean)
    suspend fun setSpeedUnit(unit: SpeedUnit)
    suspend fun setAppearance(mode: AppearanceMode)
    suspend fun setMapLayer(layer: MapLayer)
    suspend fun setLiveRideExited(rideId: String, exited: Boolean)
    /** Drops exited markers for rides that are no longer live. */
    suspend fun retainExitedLiveRides(liveRideIds: Set<String>)
}

/** Device-local rider preferences (not synced to the server). */
data class RideSettings(
    val voiceGuidanceEnabled: Boolean = true,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val appearance: AppearanceMode = AppearanceMode.SYSTEM,
    val mapLayer: MapLayer = MapLayer.STANDARD,
)

class DataStoreAppPreferences(
    private val dataStore: DataStore<Preferences>,
) : AppPreferencesRepository {

    private companion object {
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("has_completed_onboarding")
        val KEY_SEARCH_RADIUS_KM = intPreferencesKey("search_radius_km")
        val KEY_VOICE_GUIDANCE = booleanPreferencesKey("voice_guidance_enabled")
        val KEY_SPEED_UNIT = stringPreferencesKey("speed_unit")
        val KEY_APPEARANCE = stringPreferencesKey("appearance_mode")
        val KEY_MAP_LAYER = stringPreferencesKey("map_layer")
        val KEY_EXITED_LIVE_RIDES = stringSetPreferencesKey("exited_live_ride_ids")
    }

    override val rideSettings: Flow<RideSettings> = dataStore.data.map { prefs ->
        RideSettings(
            voiceGuidanceEnabled = prefs[KEY_VOICE_GUIDANCE] ?: true,
            speedUnit = prefs[KEY_SPEED_UNIT]?.let { name -> SpeedUnit.entries.firstOrNull { it.name == name } } ?: SpeedUnit.KMH,
            appearance = prefs[KEY_APPEARANCE]?.let { name -> AppearanceMode.entries.firstOrNull { it.name == name } }
                ?: AppearanceMode.SYSTEM,
            mapLayer = prefs[KEY_MAP_LAYER]?.let { name -> MapLayer.entries.firstOrNull { it.name == name } }
                ?: MapLayer.STANDARD,
        )
    }

    override suspend fun setVoiceGuidanceEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_VOICE_GUIDANCE] = enabled }
    }

    override suspend fun setSpeedUnit(unit: SpeedUnit) {
        dataStore.edit { it[KEY_SPEED_UNIT] = unit.name }
    }


    override suspend fun setAppearance(mode: AppearanceMode) {
        dataStore.edit { it[KEY_APPEARANCE] = mode.name }
    }

    override suspend fun setMapLayer(layer: MapLayer) {
        dataStore.edit { it[KEY_MAP_LAYER] = layer.name }
    }

    override val exitedLiveRideIds: Flow<Set<String>> =
        dataStore.data.map { prefs -> prefs[KEY_EXITED_LIVE_RIDES].orEmpty() }

    override suspend fun setLiveRideExited(rideId: String, exited: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_EXITED_LIVE_RIDES].orEmpty()
            prefs[KEY_EXITED_LIVE_RIDES] = if (exited) current + rideId else current - rideId
        }
    }

    override suspend fun retainExitedLiveRides(liveRideIds: Set<String>) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_EXITED_LIVE_RIDES] ?: return@edit
            val kept = current intersect liveRideIds
            if (kept != current) prefs[KEY_EXITED_LIVE_RIDES] = kept
        }
    }

    override val hasCompletedOnboarding: Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[KEY_ONBOARDING_DONE] ?: false }

    override val defaultSearchRadiusKm: Flow<Int> =
        dataStore.data.map { prefs -> prefs[KEY_SEARCH_RADIUS_KM] ?: 30 }

    override suspend fun markOnboardingCompleted() {
        dataStore.edit { it[KEY_ONBOARDING_DONE] = true }
    }

    override suspend fun setSearchRadiusKm(radiusKm: Int) {
        dataStore.edit { it[KEY_SEARCH_RADIUS_KM] = radiusKm.coerceIn(5, 200) }
    }
}

fun createPreferencesDataStore(producePath: () -> String): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(produceFile = { producePath().toPath() })

expect fun createPlatformAppPreferences(): AppPreferencesRepository
