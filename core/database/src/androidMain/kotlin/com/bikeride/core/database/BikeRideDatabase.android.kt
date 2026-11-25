package com.bikeride.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase

object AndroidDatabaseContextHolder {
    lateinit var appContext: Context
}

actual fun createPlatformDatabaseBuilder(): RoomDatabase.Builder<BikeRideDatabase> {
    val ctx = AndroidDatabaseContextHolder.appContext
    val dbFile = ctx.getDatabasePath("bikeride.db")
    return Room.databaseBuilder<BikeRideDatabase>(
        context = ctx,
        name = dbFile.absolutePath,
    )
}
