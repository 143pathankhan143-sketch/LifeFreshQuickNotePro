package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.data.security.AIQuotaManager

object ActiveAccountStore {
    private const val PREFS_NAME = "lifefresh_active_account_prefs"
    private const val KEY_ACTIVE_UID = "active_owner_uid"
    internal val lock = Any()

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getActiveUid(context: Context): String = synchronized(lock) {
        getPrefs(context).getString(KEY_ACTIVE_UID, "") ?: ""
    }

    fun setActiveUid(context: Context, uid: String): Unit = synchronized(lock) {
        if (uid.isBlank()) {
            clearActiveUid(context)
        } else {
            val prefs = getPrefs(context)
            val changed = prefs.getString(KEY_ACTIVE_UID, "") != uid
            prefs.edit().putString(KEY_ACTIVE_UID, uid).commit()
            if (changed) AIQuotaManager.clearCredentialCache(context)
        }
        Unit
    }

    fun clearActiveUid(context: Context): Unit = synchronized(lock) {
        getPrefs(context).edit().remove(KEY_ACTIVE_UID).commit()
        AIQuotaManager.clearCredentialCache(context)
    }
}
