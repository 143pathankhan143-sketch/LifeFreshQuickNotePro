package com.example.data.migration

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** Device-only transition markers. Room remains the source of truth if the process stops between commit and marker update. */
class GuestMigrationState(context: Context) {
    enum class Phase { STARTED, COMPLETE, PARTIAL, FAILED }
    data class Status(val phase: Phase, val processed: Int, val added: Int, val merged: Int, val blocked: Int, val history: Int)

    private val general: SharedPreferences = context.applicationContext.getSharedPreferences("lifefresh_prefs", Context.MODE_PRIVATE)
    private val transitions: SharedPreferences = context.applicationContext.getSharedPreferences("lifefresh_guest_transition_prefs", Context.MODE_PRIVATE)
    private val lock = Any()

    fun pendingGuest(): String? = synchronized(lock) { transitions.getString(PENDING, null)?.takeIf { it.isNotBlank() } }
    fun preservedGuest(): String? = synchronized(lock) { general.getString(PRESERVED, null)?.takeIf { it.isNotBlank() } }
    fun allowsGuestSource(source: String): Boolean = synchronized(lock) {
        source.isNotBlank() && (pendingGuest() == source || preservedGuest() == source)
    }

    fun preserve(source: String): Boolean = synchronized(lock) {
        if (source.isBlank() || !allowsGuestSource(source)) return@synchronized false
        general.edit().putString(PRESERVED, source).commit()
    }

    fun clearPreserved(source: String): Boolean = synchronized(lock) {
        if (source.isBlank() || preservedGuest() != source) return@synchronized true
        general.edit().remove(PRESERVED).commit()
    }

    fun start(source: String, target: String): Boolean = synchronized(lock) {
        val key = key(source, target)
        transitions.edit().putString("${key}_phase", Phase.STARTED.name)
            .remove("${key}_processed").remove("${key}_added").remove("${key}_merged")
            .remove("${key}_blocked").remove("${key}_history").commit()
    }

    fun finish(result: GuestMigrationResult, mode: GuestMigrationMode): Boolean = synchronized(lock) {
        val key = key(result.sourceOwnerUid, result.targetOwnerUid)
        val phase = if (result.complete) Phase.COMPLETE else Phase.PARTIAL
        val editor = transitions.edit().putString("${key}_phase", phase.name)
            .putInt("${key}_processed", result.processed).putInt("${key}_added", result.added)
            .putInt("${key}_merged", result.merged).putInt("${key}_blocked", result.blockedLeads)
            .putInt("${key}_history", result.history)
        if (mode != GuestMigrationMode.GUEST_TO_GUEST && result.syncable) editor.putBoolean(syncKey(result.targetOwnerUid), true)
        val saved = editor.commit()
        if (result.complete && result.sourceOwnerUid.isNotBlank() && preservedGuest() == result.sourceOwnerUid) {
            if (!clearPreserved(result.sourceOwnerUid)) return@synchronized false
        }
        if (mode == GuestMigrationMode.LEGACY_TO_ACCOUNT && result.complete) {
            if (!general.edit().putBoolean("legacy_unowned_leads_claimed_${result.targetOwnerUid}", true).commit()) return@synchronized false
        }
        saved
    }

    fun fail(source: String, target: String): Boolean = synchronized(lock) {
        transitions.edit().putString("${key(source, target)}_phase", Phase.FAILED.name).commit()
    }

    fun status(source: String, target: String): Status? = synchronized(lock) {
        val key = key(source, target)
        val phase = transitions.getString("${key}_phase", null)?.let { name -> Phase.values().firstOrNull { it.name == name } } ?: return@synchronized null
        Status(phase, transitions.getInt("${key}_processed", 0), transitions.getInt("${key}_added", 0), transitions.getInt("${key}_merged", 0), transitions.getInt("${key}_blocked", 0), transitions.getInt("${key}_history", 0))
    }

    fun needsSync(target: String): Boolean = synchronized(lock) { target.isNotBlank() && transitions.getBoolean(syncKey(target), false) }
    fun syncScheduled(target: String): Boolean = synchronized(lock) { transitions.edit().remove(syncKey(target)).commit() }
    fun legacyClaimed(target: String): Boolean = synchronized(lock) { target.isNotBlank() && general.getBoolean("legacy_unowned_leads_claimed_$target", false) }

    private fun key(source: String, target: String): String = "migration_${UUID.nameUUIDFromBytes("${source.length}:$source:${target.length}:$target".toByteArray(Charsets.UTF_8))}"
    private fun syncKey(target: String): String = "migration_sync_${UUID.nameUUIDFromBytes(target.toByteArray(Charsets.UTF_8))}"

    companion object {
        private const val PENDING = "pending_guest_owner_uid"
        private const val PRESERVED = "preserved_guest_owner_uid"
    }
}
