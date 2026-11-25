package com.bikeride.core.datastore

import android.content.Context

object AndroidDataStoreContextHolder {
    lateinit var appContext: Context
}

actual fun createPlatformAppPreferences(): AppPreferencesRepository {
    val ds = createPreferencesDataStore {
        AndroidDataStoreContextHolder.appContext.filesDir.resolve("bikeride.preferences_pb").absolutePath
    }
    return DataStoreAppPreferences(ds)
}
