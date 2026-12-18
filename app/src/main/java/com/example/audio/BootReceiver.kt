package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import com.example.util.SafeDiagnostics as Log
import com.example.data.ActiveAccountStore
import com.example.data.database.AppDatabase
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class BootReceiver : BroadcastReceiver() {
    private val TAG = "BootReceiver"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        private const val ACTION_LOCKED_BOOT_COMPLETED = "android.intent.action.LOCKED_BOOT_COMPLETED"
        private const val ACTION_USER_UNLOCKED = "android.intent.action.USER_UNLOCKED"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d(TAG, "Boot broadcast action: $action")

        val isBootAction = action == Intent.ACTION_BOOT_COMPLETED ||
            action == ACTION_LOCKED_BOOT_COMPLETED ||
            action == ACTION_USER_UNLOCKED
        if (!isBootAction) {
            // Handles only real boot/unlock actions; anything else is ignored.
            return
        }

        val isUnlocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
            userManager?.isUserUnlocked ?: true
        } else {
            true
        }

        if (!isUnlocked) {
            // Credential-encrypted storage (and the DB) is unavailable while the
            // device is locked. Defer restoration to USER_UNLOCKED instead of
            // reading the database now.
            Log.w(TAG, "Device is locked ($action); deferring reminder recovery until USER_UNLOCKED.")
            return
        }

        val persistedUid = ActiveAccountStore.getActiveUid(context)
        if (persistedUid.isBlank()) {
            Log.d(TAG, "No active persisted UID found on boot. Skipping boot recovery.")
            return
        }

        val currentFirebaseUser = try {
            FirebaseAuth.getInstance().currentUser
        } catch (e: Exception) {
            null
        }

        if (currentFirebaseUser != null && currentFirebaseUser.uid != persistedUid) {
            Log.w(TAG, "Firebase owner differs from persisted owner; skipping recovery.")
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        scope.launch {
            // goAsync() must report completion within the platform deadline.
            try {
            val completed = withTimeoutOrNull(9_000L) {
                try {
                    Log.d(TAG, "Accessing database to retrieve leads for active owner.")
                    val db = AppDatabase.getDatabase(appContext)
                    val leads = db.leadDao.getAllLeadsList(persistedUid)

                    val pendingLeads = leads.filter { lead ->
                        lead.ownerUid == persistedUid &&
                        lead.reminderStatus == "Pending" &&
                        lead.status != "Complete" &&
                        !lead.archived &&
                        lead.reminderDate.isNotEmpty() &&
                        lead.reminderTime.isNotEmpty()
                    }

                    Log.d(TAG, "Found ${pendingLeads.size} pending reminders to reschedule.")

                    for (lead in pendingLeads) {
                        try {
                            // scheduleReminder is idempotent: it cancels and re-creates
                            // the exact-matching alarm, so recovery can never duplicate it.
                            ReminderScheduler.scheduleReminder(appContext, lead)
                            Log.d(TAG, "Rescheduled reminder for lead ${lead.id}")
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to reschedule reminder for lead ${lead.id}", e)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error in boot receiver recovery", e)
                }
            }
            if (completed == null) {
                Log.w(TAG, "Boot recovery did not complete within 9s")
            }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
