package com.metroalarm.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "city_packs")
data class CityPackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: Int,
    val rawJson: String,
    val importedAtMs: Long
)

@Entity(
    tableName = "station_fingerprints",
    indices = [
        Index(value = ["cityPackId", "signalType", "identifier"]),
        Index(value = ["cityPackId", "stationId"])
    ]
)
data class StationFingerprintEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cityPackId: String,
    val stationId: String,
    val signalType: String,
    val identifier: String,
    val rssiAvg: Float,
    val hitCount: Int,
    val lastSeenAtMs: Long
)

@Entity(
    tableName = "edge_timing_stats",
    primaryKeys = ["cityPackId", "fromStationId", "toStationId"]
)
data class EdgeTimingStatEntity(
    val cityPackId: String,
    val fromStationId: String,
    val toStationId: String,
    val smoothedTravelSec: Float,
    val sampleCount: Int,
    val updatedAtMs: Long
)

@Entity(
    tableName = "saved_routes",
    indices = [Index(value = ["cityPackId", "originStationId", "destinationStationId"], unique = true)]
)
data class SavedRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cityPackId: String,
    val title: String,
    val originStationId: String,
    val destinationStationId: String,
    val preAlertStationsBefore: Int,
    val createdAtMs: Long
)

@Entity(
    tableName = "closed_stations",
    primaryKeys = ["cityPackId", "stationId"]
)
data class ClosedStationEntity(
    val cityPackId: String,
    val stationId: String,
    val updatedAtMs: Long
)

@Dao
interface CityPackDao {
    @Query("SELECT * FROM city_packs ORDER BY importedAtMs ASC")
    fun observeAll(): Flow<List<CityPackEntity>>

    @Query("SELECT * FROM city_packs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CityPackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pack: CityPackEntity)
}

@Dao
interface FingerprintDao {
    @Query("SELECT * FROM station_fingerprints WHERE cityPackId = :cityPackId")
    suspend fun getAllForCity(cityPackId: String): List<StationFingerprintEntity>

    @Query(
        "SELECT * FROM station_fingerprints " +
            "WHERE cityPackId = :cityPackId AND stationId = :stationId " +
            "AND signalType = :signalType AND identifier = :identifier LIMIT 1"
    )
    suspend fun findExact(
        cityPackId: String,
        stationId: String,
        signalType: String,
        identifier: String
    ): StationFingerprintEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StationFingerprintEntity)

    @Query("SELECT COUNT(*) FROM station_fingerprints WHERE cityPackId = :cityPackId")
    fun observeCount(cityPackId: String): Flow<Int>

    @Query("DELETE FROM station_fingerprints WHERE cityPackId = :cityPackId")
    suspend fun clearForCity(cityPackId: String)

    @Transaction
    suspend fun mergeBatch(entities: List<StationFingerprintEntity>, now: Long): Int {
        var count = 0
        for (item in entities) {
            val existing = findExact(
                cityPackId = item.cityPackId,
                stationId = item.stationId,
                signalType = item.signalType,
                identifier = item.identifier
            )
            if (existing == null) {
                upsert(item.copy(lastSeenAtMs = now))
            } else {
                upsert(
                    existing.copy(
                        hitCount = existing.hitCount + item.hitCount.coerceAtLeast(1),
                        rssiAvg = (existing.rssiAvg + item.rssiAvg) / 2f,
                        lastSeenAtMs = now
                    )
                )
            }
            count++
        }
        return count
    }
}

@Dao
interface EdgeTimingDao {
    @Query("SELECT * FROM edge_timing_stats WHERE cityPackId = :cityPackId")
    suspend fun getAllForCity(cityPackId: String): List<EdgeTimingStatEntity>

    @Query(
        "SELECT * FROM edge_timing_stats " +
            "WHERE cityPackId = :cityPackId AND fromStationId = :fromId AND toStationId = :toId LIMIT 1"
    )
    suspend fun getOne(cityPackId: String, fromId: String, toId: String): EdgeTimingStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stat: EdgeTimingStatEntity)
}

@Dao
interface SavedRouteDao {
    @Query("SELECT * FROM saved_routes WHERE cityPackId = :cityPackId ORDER BY createdAtMs DESC")
    fun observeForCity(cityPackId: String): Flow<List<SavedRouteEntity>>

    @Query("SELECT * FROM saved_routes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedRouteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(route: SavedRouteEntity)

    @Query("DELETE FROM saved_routes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ClosedStationDao {
    @Query("SELECT stationId FROM closed_stations WHERE cityPackId = :cityPackId")
    fun observeClosedIds(cityPackId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ClosedStationEntity)

    @Query("DELETE FROM closed_stations WHERE cityPackId = :cityPackId AND stationId = :stationId")
    suspend fun delete(cityPackId: String, stationId: String)

    @Query("DELETE FROM closed_stations WHERE cityPackId = :cityPackId")
    suspend fun clearForCity(cityPackId: String)
}

@Database(
    entities = [
        CityPackEntity::class,
        StationFingerprintEntity::class,
        EdgeTimingStatEntity::class,
        SavedRouteEntity::class,
        ClosedStationEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MetroDatabase : RoomDatabase() {
    abstract fun cityPackDao(): CityPackDao
    abstract fun fingerprintDao(): FingerprintDao
    abstract fun edgeTimingDao(): EdgeTimingDao
    abstract fun savedRouteDao(): SavedRouteDao
    abstract fun closedStationDao(): ClosedStationDao

    companion object {
        @Volatile
        private var instance: MetroDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_routes` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`cityPackId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`originStationId` TEXT NOT NULL, " +
                        "`destinationStationId` TEXT NOT NULL, " +
                        "`preAlertStationsBefore` INTEGER NOT NULL, " +
                        "`createdAtMs` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_routes_cityPackId_originStationId_destinationStationId` " +
                        "ON `saved_routes` (`cityPackId`, `originStationId`, `destinationStationId`)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `closed_stations` (" +
                        "`cityPackId` TEXT NOT NULL, " +
                        "`stationId` TEXT NOT NULL, " +
                        "`updatedAtMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`cityPackId`, `stationId`))"
                )
            }
        }

        fun getInstance(context: Context): MetroDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MetroDatabase::class.java,
                    "metro_alarm.db"
                ).addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
