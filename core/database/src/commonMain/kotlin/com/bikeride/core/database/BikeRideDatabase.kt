package com.bikeride.core.database

import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.bikeride.core.model.RideSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "cached_rides")
data class CachedRideEntity(
    @PrimaryKey val id: String,
    val status: String,
    val scheduledAtIso: String,
    val expiresAtEpochMillis: Long,
    val payloadJson: String,
)

@Entity(tableName = "favorite_rides")
data class FavoriteRideEntity(
    @PrimaryKey val rideId: String,
    val savedAtEpochMillis: Long,
)

@Dao
interface FavoriteRideDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRides(rides: List<CachedRideEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markFavorite(entity: FavoriteRideEntity)

    @Query("DELETE FROM favorite_rides WHERE rideId = :rideId")
    suspend fun removeFavorite(rideId: String)

    @Query("SELECT rideId FROM favorite_rides")
    suspend fun getAllFavoriteIds(): List<String>

    /**
     * Automatically hides expired or non-scheduled rides from Favorites.
     */
    @Query(
        """
        SELECT r.* FROM cached_rides r
        INNER JOIN favorite_rides f ON r.id = f.rideId
        WHERE r.expiresAtEpochMillis > :nowEpochMillis AND r.status = 'SCHEDULED'
        ORDER BY r.scheduledAtIso ASC
        """
    )
    fun observeActiveFavorites(nowEpochMillis: Long): Flow<List<CachedRideEntity>>

    /**
     * Permanently prunes expired or cancelled/completed rides from local Favorites storage.
     */
    @Query(
        """
        DELETE FROM favorite_rides
        WHERE rideId IN (
            SELECT id FROM cached_rides
            WHERE expiresAtEpochMillis <= :nowEpochMillis OR status != 'SCHEDULED'
        )
        """
    )
    suspend fun pruneExpiredFavorites(nowEpochMillis: Long)
}

@Database(
    entities = [CachedRideEntity::class, FavoriteRideEntity::class],
    version = 1,
    exportSchema = false,
)
@ConstructedBy(BikeRideDatabaseConstructor::class)
abstract class BikeRideDatabase : RoomDatabase() {
    abstract fun favoriteRideDao(): FavoriteRideDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object BikeRideDatabaseConstructor : RoomDatabaseConstructor<BikeRideDatabase> {
    override fun initialize(): BikeRideDatabase
}

expect fun createPlatformDatabaseBuilder(): RoomDatabase.Builder<BikeRideDatabase>

fun buildBikeRideDatabase(): BikeRideDatabase =
    createPlatformDatabaseBuilder()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

val databaseModule = org.koin.dsl.module {
    single { buildBikeRideDatabase() }
    single<FavoriteRideDao> { get<BikeRideDatabase>().favoriteRideDao() }
}

object RideCacheMapper {
    private val json = Json { ignoreUnknownKeys = true }

    fun toEntity(ride: RideSummary): CachedRideEntity = CachedRideEntity(
        id = ride.id,
        status = ride.status.name,
        scheduledAtIso = ride.scheduledAtIso,
        expiresAtEpochMillis = ride.expiresAtEpochMillis,
        payloadJson = json.encodeToString(ride),
    )

    fun toDomain(entity: CachedRideEntity): RideSummary? =
        runCatching { json.decodeFromString<RideSummary>(entity.payloadJson) }.getOrNull()
}
