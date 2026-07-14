package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FocusRepository(private val database: AppDatabase) {
    val blockedLogs: Flow<List<BlockedLog>> = database.blockedLogDao().getAllLogs()

    fun getAllowedPersonFlow(): Flow<String> {
        return database.appSettingDao().getSettingFlow("allowed_person")
            .map { it ?: "" }
    }

    fun getLockEnabledFlow(): Flow<Boolean> {
        return database.appSettingDao().getSettingFlow("lock_enabled")
            .map { it ?: "true" }
            .map { it == "true" }
    }

    suspend fun setAllowedPerson(name: String) {
        database.appSettingDao().insertSetting(AppSetting("allowed_person", name))
    }

    suspend fun setLockEnabled(enabled: Boolean) {
        database.appSettingDao().insertSetting(AppSetting("lock_enabled", enabled.toString()))
    }

    suspend fun getAllowedPerson(): String {
        return database.appSettingDao().getSetting("allowed_person") ?: ""
    }

    suspend fun getLockEnabled(): Boolean {
        return (database.appSettingDao().getSetting("lock_enabled") ?: "true") == "true"
    }

    fun getLastEmergencyUseFlow(): Flow<Long> {
        return database.appSettingDao().getSettingFlow("last_emergency_use")
            .map { it?.toLongOrNull() ?: 0L }
    }

    suspend fun getLastEmergencyUse(): Long {
        return database.appSettingDao().getSetting("last_emergency_use")?.toLongOrNull() ?: 0L
    }

    suspend fun setLastEmergencyUse(timestamp: Long) {
        database.appSettingDao().insertSetting(AppSetting("last_emergency_use", timestamp.toString()))
    }

    suspend fun logBlockedNotification(sender: String, message: String) {
        database.blockedLogDao().insertLog(BlockedLog(sender = sender, message = message))
    }

    suspend fun clearBlockedLogs() {
        database.blockedLogDao().clearLogs()
    }
}
