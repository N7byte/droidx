package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "paired_devices")
data class PairedDeviceEntity(
    @PrimaryKey val deviceKey: String, // e.g. "192.168.1.42:47471" or "usb:adb-local"
    val pcName: String,
    val hostIp: String,
    val port: Int,
    val pairingToken: String,
    val lastMode: String, // WIFI, USB, BLUETOOTH
    val fingerprint: String = "",
    val lastConnectedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "connection_history")
data class ConnectionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pcName: String,
    val hostAddress: String,
    val mode: String, // WIFI, USB, BLUETOOTH
    val resolutionLabel: String,
    val targetFps: Int,
    val avgBitrateKbps: Int,
    val durationSeconds: Long,
    val startedAtMs: Long,
    val statusNote: String // "Completed", "Reconnected", "Disconnected"
)

@Dao
interface WebcamDao {
    @Query("SELECT * FROM paired_devices ORDER BY lastConnectedAtMs DESC")
    fun observePairedDevices(): Flow<List<PairedDeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPairedDevice(device: PairedDeviceEntity)

    @Query("DELETE FROM paired_devices WHERE deviceKey = :key")
    suspend fun deletePairedDevice(key: String)

    @Query("SELECT * FROM connection_history ORDER BY startedAtMs DESC LIMIT 50")
    fun observeHistory(): Flow<List<ConnectionHistoryEntity>>

    @Insert
    suspend fun insertHistory(entry: ConnectionHistoryEntity): Long

    @Query("DELETE FROM connection_history WHERE id = :id")
    suspend fun deleteHistoryItem(id: Long)

    @Query("DELETE FROM connection_history")
    suspend fun clearHistory()
}

@Database(
    entities = [PairedDeviceEntity::class, ConnectionHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun webcamDao(): WebcamDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "droidcamx_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class ConnectionHistoryRepository(private val dao: WebcamDao) {
    val pairedDevices: Flow<List<PairedDeviceEntity>> = dao.observePairedDevices()
    val history: Flow<List<ConnectionHistoryEntity>> = dao.observeHistory()

    suspend fun savePairedDevice(device: PairedDeviceEntity) = dao.upsertPairedDevice(device)
    suspend fun removePairedDevice(key: String) = dao.deletePairedDevice(key)
    suspend fun recordSession(entry: ConnectionHistoryEntity) = dao.insertHistory(entry)
    suspend fun deleteHistoryEntry(id: Long) = dao.deleteHistoryItem(id)
    suspend fun clearHistory() = dao.clearHistory()
}
