package com.bikeride.app

import android.app.Application
import com.bikeride.core.database.AndroidDatabaseContextHolder
import com.bikeride.core.datastore.AndroidDataStoreContextHolder
import com.bikeride.core.location.AndroidLocationContextHolder
import com.bikeride.core.maps.AndroidMapsContextHolder
import com.google.firebase.FirebaseApp

class BikeRideApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidDatabaseContextHolder.appContext = applicationContext
        AndroidDataStoreContextHolder.appContext = applicationContext
        AndroidLocationContextHolder.appContext = applicationContext
        AndroidMapsContextHolder.appContext = applicationContext
        runCatching { FirebaseApp.initializeApp(this) }
        initKoin(apiBaseUrl = BuildConfig.API_BASE_URL)
    }
}
