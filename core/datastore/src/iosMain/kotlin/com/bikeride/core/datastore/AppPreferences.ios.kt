package com.bikeride.core.datastore

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
actual fun createPlatformAppPreferences(): AppPreferencesRepository {
    val ds = createPreferencesDataStore {
        val docDir = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = false,
            error = null,
        )
        requireNotNull(docDir?.path) + "/bikeride.preferences_pb"
    }
    return DataStoreAppPreferences(ds)
}
