package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.ConcurrentHashMap

class QuietRelayRepository private constructor(context: Context) {

    private val database = QuietRelayDatabase.getInstance(context)
    private val logDao = database.interactionLogDao()
    private val vipDao = database.vipContactDao()
    val settingsStore = SettingsDataStore(context.applicationContext)

    // In-memory trackers for real-time background services
    private val recentCallTimestamps = ConcurrentHashMap<String, MutableList<Long>>()
    private val lastAutoReplyTimestamps = ConcurrentHashMap<String, Long>()

    val allLogs: Flow<List<InteractionLogEntity>> = logDao.observeAllLogs()
    val allVips: Flow<List<VipContactEntity>> = vipDao.observeAllVips()
    val settingsFlow: Flow<AssistantSettings> = settingsStore.settingsFlow

    suspend fun getCurrentSettings(): AssistantSettings = settingsStore.getCurrentSettings()

    suspend fun insertLog(log: InteractionLogEntity): Long = logDao.insertLog(log)

    suspend fun updateLogReply(id: Long, reply: String, action: InteractionAction) {
        logDao.updateReply(id, reply, action.name)
    }

    suspend fun deleteLog(id: Long) = logDao.deleteLogById(id)

    suspend fun clearAllLogs() = logDao.clearAllLogs()

    suspend fun upsertVip(vip: VipContactEntity): Long = vipDao.upsertVip(vip)

    suspend fun deleteVip(id: Long) = vipDao.deleteVipById(id)

    suspend fun findMatchingVip(senderName: String, identifier: String): VipContactEntity? {
        val vips = vipDao.getAllVipsSync()
        val cleanId = normalizePhone(identifier)
        val cleanName = senderName.trim().lowercase()
        return vips.firstOrNull { vip ->
            val vipId = normalizePhone(vip.phoneOrHandle)
            val vipName = vip.name.trim().lowercase()
            (cleanId.isNotEmpty() && vipId.isNotEmpty() && (cleanId.endsWith(vipId) || vipId.endsWith(cleanId))) ||
                (cleanName.isNotEmpty() && vipName.isNotEmpty() && (cleanName == vipName || cleanName.contains(vipName)))
        }
    }

    /**
     * Records an incoming call attempt and returns true if this caller has called
     * 2 or more times within the past 5 minutes (emergency breakthrough).
     */
    fun recordCallAndCheckRepeat(identifier: String, windowMs: Long = 5 * 60 * 1000L): Boolean {
        val key = normalizePhone(identifier).ifBlank { identifier.lowercase() }
        val now = System.currentTimeMillis()
        val list = recentCallTimestamps.computeIfAbsent(key) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > windowMs }
            list.add(now)
            return list.size >= 2
        }
    }

    /**
     * Checks whether a sender is still inside the auto-reply cooldown window to prevent reply loops.
     */
    fun isWithinReplyCooldown(senderKey: String, cooldownMinutes: Int): Boolean {
        val last = lastAutoReplyTimestamps[senderKey.lowercase()] ?: return false
        val elapsed = System.currentTimeMillis() - last
        return elapsed < cooldownMinutes * 60_000L
    }

    fun markAutoReplySent(senderKey: String) {
        lastAutoReplyTimestamps[senderKey.lowercase()] = System.currentTimeMillis()
    }

    private fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 7) digits.takeLast(10) else raw.trim().lowercase()
    }

    companion object {
        @Volatile
        private var INSTANCE: QuietRelayRepository? = null

        fun getInstance(context: Context): QuietRelayRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: QuietRelayRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
