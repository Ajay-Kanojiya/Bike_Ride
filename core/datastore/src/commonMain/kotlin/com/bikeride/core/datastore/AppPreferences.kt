package com.bikeride.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okio.Path.Companion.toPath

interface AppPreferencesRepository {
    val hasCompletedOnboarding: Flow<Boolean>
    val defaultSearchRadiusKm: Flow<Int>

    suspend fun markOnboardingCompleted()
    suspend fun setSearchRadiusKm(radiusKm: Int)
}

class DataStoreAppPreferences(
    private val dataStore: DataStore<Preferences>,
) : AppPreferencesRepository {

    private companion object {
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("has_completed_onboarding")
        val KEY_SEARCH_RADIUS_KM = intPreferencesKey("search_radius_km")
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
