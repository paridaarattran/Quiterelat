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

@Entity(tableName = "interaction_logs")
data class InteractionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderName: String,
    val contactIdentifier: String,
    val channel: String, // CALL or MESSAGE
    val sourceApp: String,
    val incomingContent: String,
    val intentCategory: String,
    val urgencyScore: Int,
    val intentSummary: String,
    val replySent: String,
    val alternateRepliesJoined: String,
    val actionTaken: String,
    val busyModeUsed: String,
    val isEscalated: Boolean,
    val isSimulated: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "vip_contacts")
data class VipContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phoneOrHandle: String,
    val relationship: String,
    val allowCallBypass: Boolean = true,
    val customInstruction: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface InteractionLogDao {
    @Query("SELECT * FROM interaction_logs ORDER BY timestamp DESC")
    fun observeAllLogs(): Flow<List<InteractionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: InteractionLogEntity): Long

    @Query("UPDATE interaction_logs SET replySent = :reply, actionTaken = :action WHERE id = :id")
    suspend fun updateReply(id: Long, reply: String, action: String)

    @Query("DELETE FROM interaction_logs WHERE id = :id")
    suspend fun deleteLogById(id: Long)

    @Query("DELETE FROM interaction_logs")
    suspend fun clearAllLogs()
}

@Dao
interface VipContactDao {
    @Query("SELECT * FROM vip_contacts ORDER BY createdAt DESC")
    fun observeAllVips(): Flow<List<VipContactEntity>>

    @Query("SELECT * FROM vip_contacts")
    suspend fun getAllVipsSync(): List<VipContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVip(vip: VipContactEntity): Long

    @Query("DELETE FROM vip_contacts WHERE id = :id")
    suspend fun deleteVipById(id: Long)
}

@Database(
    entities = [InteractionLogEntity::class, VipContactEntity::class],
    version = 1,
    exportSchema = false
)
abstract class QuietRelayDatabase : RoomDatabase() {
    abstract fun interactionLogDao(): InteractionLogDao
    abstract fun vipContactDao(): VipContactDao

    companion object {
        @Volatile
        private var INSTANCE: QuietRelayDatabase? = null

        fun getInstance(context: Context): QuietRelayDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    QuietRelayDatabase::class.java,
                    "quietrelay_db"
                ).fallbackToDestructiveMigration(false).build().also { INSTANCE = it }
            }
        }
    }
}
