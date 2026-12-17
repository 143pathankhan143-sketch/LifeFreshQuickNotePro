package com.example.sync

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

class SyncPreferences(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun isAutomaticSyncEnabled(): Boolean {
        return prefs.getBoolean(KEY_AUTOMATIC_SYNC_ENABLED, false)
    }

    fun setAutomaticSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOMATIC_SYNC_ENABLED, enabled).apply()
    }

    private fun statusKey(base: String, ownerUid: String?): String {
        if (ownerUid != null && ownerUid.isBlank()) return "${base}:unavailable"
        val owner = ownerUid ?: com.example.data.ActiveAccountStore.getActiveUid(appContext)
        return if (owner.isBlank()) base else "${base}_$owner"
    }

    fun getLastSuccessfulSyncAt(ownerUid: String? = null): Long = prefs.getLong(statusKey(KEY_LAST_SUCCESSFUL_SYNC_AT, ownerUid), 0L)

    fun setLastSuccessfulSyncAt(timestamp: Long, ownerUid: String? = null) {
        prefs.edit().putLong(statusKey(KEY_LAST_SUCCESSFUL_SYNC_AT, ownerUid), timestamp).apply()
    }

    fun getLastSyncAttemptAt(ownerUid: String? = null): Long = prefs.getLong(statusKey(KEY_LAST_SYNC_ATTEMPT_AT, ownerUid), 0L)

    fun setLastSyncAttemptAt(timestamp: Long, ownerUid: String? = null) {
        prefs.edit().putLong(statusKey(KEY_LAST_SYNC_ATTEMPT_AT, ownerUid), timestamp).apply()
    }

    @Synchronized
    fun getOrCreateDeviceId(): String {
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId.isNullOrBlank()) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }
        return deviceId
    }

    fun isInitialRestoreCompleted(uid: String): Boolean {
        if (uid.isBlank()) return false
        return prefs.getBoolean(KEY_PREFIX_INITIAL_RESTORE + uid, false)
    }

    fun setInitialRestoreCompleted(uid: String, completed: Boolean) {
        if (uid.isBlank()) return
        prefs.edit().putBoolean(KEY_PREFIX_INITIAL_RESTORE + uid, completed).apply()
    }

    fun getLastSyncError(ownerUid: String? = null): String? = prefs.getString(statusKey(KEY_LAST_SYNC_ERROR, ownerUid), null)

    fun setLastSyncError(message: String?, ownerUid: String? = null) {
        if (message == null) clearLastSyncError(ownerUid)
        else prefs.edit().putString(statusKey(KEY_LAST_SYNC_ERROR, ownerUid), message).apply()
    }

    fun clearLastSyncError(ownerUid: String? = null) {
        prefs.edit().remove(statusKey(KEY_LAST_SYNC_ERROR, ownerUid)).apply()
    }

    /** Clears sync state that belongs to the account being permanently deleted. */
    fun clearAccountState(ownerUid: String) {
        if (ownerUid.isBlank()) return
        val editor = prefs.edit()
            .remove(KEY_PREFIX_INITIAL_RESTORE + ownerUid)
            .remove(statusKey(KEY_LAST_SUCCESSFUL_SYNC_AT, ownerUid))
            .remove(statusKey(KEY_LAST_SYNC_ATTEMPT_AT, ownerUid))
            .remove(statusKey(KEY_LAST_SYNC_ERROR, ownerUid))
        if (com.example.data.ActiveAccountStore.getActiveUid(appContext).let { it.isBlank() || it == ownerUid }) {
            editor.remove(KEY_AUTOMATIC_SYNC_ENABLED)
                .remove(KEY_LAST_SUCCESSFUL_SYNC_AT)
                .remove(KEY_LAST_SYNC_ATTEMPT_AT)
                .remove(KEY_LAST_SYNC_ERROR)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "lifefresh_sync_preferences"
        private const val KEY_AUTOMATIC_SYNC_ENABLED = "automatic_sync_enabled"
        private const val KEY_LAST_SUCCESSFUL_SYNC_AT = "last_successful_sync_at"
        private const val KEY_LAST_SYNC_ATTEMPT_AT = "last_sync_attempt_at"
        private const val KEY_DEVICE_ID = "sync_device_id"
        private const val KEY_PREFIX_INITIAL_RESTORE = "initial_restore_completed_"
        private const val KEY_LAST_SYNC_ERROR = "last_sync_error"
    }
}
