package com.example.audio

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.util.SafeDiagnostics as Log
import com.example.MainActivity
import com.example.data.ActiveAccountStore
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ScheduleResult {
    EXACT_SCHEDULED,
    INEXACT_FALLBACK_SCHEDULED,
    PERMISSION_REQUIRED,
    FAILED
}

object ReminderScheduler {
    private const val TAG = "ReminderScheduler"

    // Singleton StateFlow to coordinate UI with background Service
    val activeRingingLead = MutableStateFlow<LeadEntity?>(null)

    private val schedulerScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    fun startChecking(context: Context) {
        val activeUid = ActiveAccountStore.getActiveUid(context)
        if (activeUid.isNotBlank()) {
            startCheckingForUser(context, activeUid)
        }
    }

    fun startCheckingForUser(context: Context, ownerUid: String) {
        if (ownerUid.isBlank()) return
        val appContext = context.applicationContext
        schedulerScope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getDatabase(appContext)
                val leads = db.leadDao.getAllLeadsList(ownerUid)
                Log.d(TAG, "Rescheduling pending alarms for active owner")
                val repo = com.example.data.repository.LeadRepository(
                    db.leadDao,
                    com.example.sync.LeadSyncMutationCoordinator(
                        appContext, db, db.leadDao, db.leadSyncMetadataDao, db.syncDao
                    )
                )
                val now = System.currentTimeMillis()
                for (lead in leads) {
                    if (lead.ownerUid == ownerUid && lead.reminderStatus == "Pending" && lead.reminderDate.isNotEmpty() && lead.reminderTime.isNotEmpty()) {
                        try {
                            val triggerTimeMs = ReminderPolicy.parseReminderDateTime(lead.reminderDate, lead.reminderTime)
                            if (triggerTimeMs == null) {
                                Log.e(TAG, "Skipping reminder with unparseable date/time for lead ${lead.id}")
                                continue
                            }
                            val isRepeating = ReminderPolicy.normalizeRepeat(lead.reminderRepeat) != "none"
                            if (triggerTimeMs <= now && isRepeating) {
                                // Repeating reminder whose time has passed (phone was off,
                                // app closed, etc.): roll forward to the next future cycle
                                // instead of marking it Missed.
                                val next = ReminderPolicy.nextRecurringOccurrence(
                                    lead.reminderDate, lead.reminderTime, lead.reminderRepeat, now
                                )
                                if (next != null) {
                                    val rolledLead = lead.copy(
                                        reminderDate = next.first,
                                        reminderTime = next.second,
                                        reminderStatus = "Pending",
                                        reminderUpdatedAt = now
                                    )
                                    repo.insertLead(rolledLead, com.example.sync.LeadWriteOrigin.SYSTEM_REMINDER)
                                    scheduleReminder(appContext, rolledLead)
                                    Log.d(TAG, "Rolled repeating reminder to ${next.first} ${next.second}")
                                } else {
                                    Log.e(TAG, "Repeating reminder for lead ${lead.id} could not be advanced; leaving unchanged")
                                }
                            } else if (triggerTimeMs <= now) {
                                val updatedLead = lead.copy(reminderStatus = "Missed")
                                repo.insertLead(updatedLead, com.example.sync.LeadWriteOrigin.SYSTEM_REMINDER)
                                Log.d(TAG, "Marked stale past reminder as Missed")
                            } else {
                                scheduleReminder(appContext, lead)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error checking reminder date/time", e)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Reminder recovery failed for active owner", e)
            }
        }
    }

    private var ringingPlayer: android.media.MediaPlayer? = null

    fun playRingingSound(context: Context) {
        Log.d(TAG, "Alarm sound callback: Start playback of alarm sound")
        stopRingingSound()
        
        val sharedPrefs = context.getSharedPreferences("lifefresh_prefs", Context.MODE_PRIVATE)
        val alarmSound = sharedPrefs.getString("alarm_sound", "holiday") ?: "holiday"
        val alarmVolume = sharedPrefs.getString("alarm_volume", "medium") ?: "medium"
        val alarmUseCustom = sharedPrefs.getBoolean("alarm_use_custom", false)
        val customPath = sharedPrefs.getString("alarm_custom_path", null)

        val volumeFactor = when (alarmVolume.lowercase()) {
            "low" -> 0.20f
            "high" -> 1.0f
            else -> 0.60f
        }

        try {
            val player = android.media.MediaPlayer()
            var isStarted = false
            
            if (alarmUseCustom && customPath != null && java.io.File(customPath).exists()) {
                try {
                    player.setDataSource(customPath)
                    player.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC)
                    player.isLooping = true
                    player.setVolume(volumeFactor, volumeFactor)
                    player.prepare()
                    player.start()
                    Log.d(TAG, "Alarm sound started")
                    isStarted = true
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to play custom sound; falling back to assets", e)
                }
            }

            if (!isStarted) {
                val assetName = AlarmSoundResolver.getSoundAssetPath(alarmSound)
                try {
                    val fd = context.assets.openFd(assetName)
                    player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    fd.close()
                    player.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC)
                    player.isLooping = true
                    player.setVolume(volumeFactor, volumeFactor)
                    player.prepare()
                    player.start()
                    Log.d(TAG, "Alarm sound started")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed playing asset; falling back to synthesizer", e)
                    try {
                        AlarmSynthesizer.playAlarmSound(alarmSound, alarmVolume, loop = true)
                    } catch (ex: Exception) {
                        Log.e(TAG, "Synthesizer fallback failed too", ex)
                    }
                }
            }
            
            ringingPlayer = player
        } catch (e: Exception) {
            Log.e(TAG, "Error starting alarm sound playback", e)
            try {
                AlarmSynthesizer.playAlarmSound(alarmSound, alarmVolume, loop = true)
            } catch (ex: Exception) {
                Log.e(TAG, "Synthesizer fallback failed too", ex)
            }
        }
    }

    fun stopRingingSound() {
        Log.d(TAG, "Alarm sound callback: Stop playback of alarm sound")
        try {
            AlarmSynthesizer.stopAlarmSound()
        } catch (e: Exception) {}
        ringingPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
                Log.d(TAG, "Alarm Sound Stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping active alarm sound", e)
            }
        }
        ringingPlayer = null
    }

    fun scheduleReminder(context: Context, lead: LeadEntity): ScheduleResult {
        val appContext = context.applicationContext
        Log.d(TAG, "Scheduling reminder")
        
        if (lead.ownerUid.isBlank()) {
            Log.e(TAG, "Reminder scheduling rejected: owner is blank")
            return ScheduleResult.FAILED
        }

        // Always cancel any existing alarm for safety first
        cancelReminder(appContext, lead.ownerUid, lead.id)

        if (lead.reminderStatus == "Pending" && lead.reminderDate.isNotEmpty() && lead.reminderTime.isNotEmpty()) {
            try {
                val now = System.currentTimeMillis()
                var effectiveLead = lead
                var triggerTimeMs = ReminderPolicy.parseReminderDateTime(effectiveLead.reminderDate, effectiveLead.reminderTime)
                    ?: run {
                        Log.e(TAG, "Failed to parse reminder date/time (strict): ${effectiveLead.reminderDate} ${effectiveLead.reminderTime}")
                        return ScheduleResult.FAILED
                    }
                val isRepeating = ReminderPolicy.normalizeRepeat(effectiveLead.reminderRepeat) != "none"

                if (triggerTimeMs <= now && isRepeating) {
                    // Stale repeating reminder (device was off, app killed, time changed):
                    // roll forward to the next valid future occurrence instead of dropping it.
                    val next = ReminderPolicy.nextRecurringOccurrence(
                        effectiveLead.reminderDate, effectiveLead.reminderTime, effectiveLead.reminderRepeat, now
                    )
                    if (next != null) {
                        effectiveLead = effectiveLead.copy(
                            reminderDate = next.first,
                            reminderTime = next.second,
                            reminderStatus = "Pending",
                            reminderUpdatedAt = now
                        )
                        triggerTimeMs = ReminderPolicy.parseReminderDateTime(next.first, next.second)
                            ?: run {
                                Log.e(TAG, "Rolled reminder did not re-parse: ${next.first} ${next.second}")
                                return ScheduleResult.FAILED
                            }
                        persistReminderStateBestEffort(appContext, effectiveLead)
                        Log.d(TAG, "Rolled stale repeating reminder to ${next.first} ${next.second}")
                    }
                }
                val schedulingLead = effectiveLead

                val sdfAudit = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
                Log.d("TIMING_AUDIT", "Alarm scheduled: ${sdfAudit.format(Date(triggerTimeMs))} (triggerEpoch: $triggerTimeMs)")

                if (triggerTimeMs > now) {
                    val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    val actionName = AlarmActions.ACTION_START_ALARM

                    val intent = Intent(appContext, AlarmReceiver::class.java).apply {
                        action = actionName
                        data = android.net.Uri.parse("lifefresh://alarm/${lead.ownerUid}/${lead.id}/$actionName")
                        putExtra("owner_uid", lead.ownerUid)
                        putExtra("lead_id", lead.id)
                    }

                    val requestCode = ReminderPolicy.alarmRequestCode(schedulingLead.ownerUid, schedulingLead.id, actionName)
                    val pendingIntent = PendingIntent.getBroadcast(
                        appContext,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val showIntent = Intent(appContext, MainActivity::class.java).apply {
                        putExtra("ringing_lead_id", lead.id)
                        putExtra("owner_uid", lead.ownerUid)
                    }
                    val showPending = PendingIntent.getActivity(
                        appContext,
                        requestCode,
                        showIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val canScheduleExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        alarmManager.canScheduleExactAlarms()
                    } else {
                        true
                    }

                    if (canScheduleExact) {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                alarmManager.setExactAndAllowWhileIdle(
                                    AlarmManager.RTC_WAKEUP,
                                    triggerTimeMs,
                                    pendingIntent
                                )
                            } else {
                                alarmManager.setExact(
                                    AlarmManager.RTC_WAKEUP,
                                    triggerTimeMs,
                                    pendingIntent
                                )
                            }
                            Log.d(TAG, "Exact alarm scheduled successfully")
                            return ScheduleResult.EXACT_SCHEDULED
                        } catch (se: SecurityException) {
                            Log.w(TAG, "SecurityException on exact alarm, falling back to inexact alarm", se)
                            try {
                                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTimeMs, pendingIntent)
                                return ScheduleResult.INEXACT_FALLBACK_SCHEDULED
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed inexact fallback after SecurityException", e)
                                return ScheduleResult.PERMISSION_REQUIRED
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error scheduling exact alarm", e)
                            return ScheduleResult.FAILED
                        }
                    } else {
                        Log.w(TAG, "canScheduleExactAlarms is false on API 31+. Scheduling inexact alarm as fallback.")
                        try {
                            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTimeMs, pendingIntent)
                            return ScheduleResult.INEXACT_FALLBACK_SCHEDULED
                        } catch (e: Exception) {
                            Log.e(TAG, "Error scheduling inexact fallback alarm", e)
                            return ScheduleResult.PERMISSION_REQUIRED
                        }
                    }
                } else {
                    Log.d(TAG, "Reminder trigger is in the past")
                    persistReminderStateBestEffort(appContext, schedulingLead.copy(reminderStatus = "Missed"))
                    return ScheduleResult.FAILED
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse or schedule reminder date/time", e)
                return ScheduleResult.FAILED
            }
        }
        return ScheduleResult.FAILED
    }

    /**
     * Best-effort, off-thread persistence of a reminder state transition
     * (roll-forward or Missed). Scheduling itself never depends on this write
     * succeeding; boot/start recovery re-derives state from the stored lead.
     */
    private fun persistReminderStateBestEffort(appContext: Context, lead: LeadEntity) {
        schedulerScope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getDatabase(appContext)
                val repo = com.example.data.repository.LeadRepository(
                    db.leadDao,
                    com.example.sync.LeadSyncMutationCoordinator(
                        appContext, db, db.leadDao, db.leadSyncMetadataDao, db.syncDao
                    )
                )
                repo.insertLead(lead, com.example.sync.LeadWriteOrigin.SYSTEM_REMINDER)
                Log.d(TAG, "Persisted reminder state: ${lead.reminderStatus} for lead ${lead.id}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist reminder state for lead ${lead.id}", e)
            }
        }
    }

    /**
     * Computes the next occurrence of a repeating reminder, strictly in the
     * future. The anchor is the stored date/time; occurrence k is anchor + k
     * intervals, so month-end and leap-day semantics never drift (Jan 31
     * advances to the last day of each month). Local time of day is preserved
     * across DST and timezone changes.
     *
     * daily = +1 day, weekly = +7 days, monthly = +1 calendar month.
     * Returns Pair(date "yyyy-MM-dd", time "HH:mm"), or null when the input
     * is invalid, the repeat value is not known, or no future occurrence can
     * be found within a safe bound.
     */
    fun nextRepeatOccurrence(date: String, time: String, repeat: String): Pair<String, String>? {
        if (date.isEmpty() || time.isEmpty()) return null
        return ReminderPolicy.nextRecurringOccurrence(date, time, repeat, System.currentTimeMillis())
    }

    fun cancelReminder(context: Context, ownerUid: String, leadId: String) {
        if (ownerUid.isBlank() || leadId.isBlank()) return
        val appContext = context.applicationContext
        Log.d(TAG, "Canceling reminder")
        try {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val actionsToCancel = listOf(AlarmActions.ACTION_START_ALARM, AlarmActions.LEGACY_ACTION_START_ALARM)
            for (actionName in actionsToCancel) {
                val intent = Intent(appContext, AlarmReceiver::class.java).apply {
                    action = actionName
                    data = android.net.Uri.parse("lifefresh://alarm/${ownerUid}/${leadId}/$actionName")
                    putExtra("owner_uid", ownerUid)
                    putExtra("lead_id", leadId)
                }
                // Cancel both the current (SHA-256) and the pre-A4-01 (hashCode)
                // request codes so alarms scheduled by older builds are also cleared.
                val requestCodes = listOf(
                    ReminderPolicy.alarmRequestCode(ownerUid, leadId, actionName),
                    ReminderPolicy.legacyAlarmRequestCode(ownerUid, leadId, actionName)
                )
                for (requestCode in requestCodes) {
                    val pendingIntent = PendingIntent.getBroadcast(
                        appContext,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (pendingIntent != null) {
                        alarmManager.cancel(pendingIntent)
                        pendingIntent.cancel()
                        Log.d(TAG, "Alarm canceled (requestCode=$requestCode)")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error canceling reminder", e)
        }
    }

    fun cancelReminder(context: Context, leadId: String) {
        val activeUid = ActiveAccountStore.getActiveUid(context)
        if (activeUid.isNotBlank()) {
            cancelReminder(context, activeUid, leadId)
        }
    }

    fun cancelAllRemindersForUser(context: Context, ownerUid: String) {
        if (ownerUid.isBlank()) return
        val appContext = context.applicationContext
        schedulerScope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getDatabase(appContext)
                val leads = db.leadDao.getAllLeadsList(ownerUid)
                for (lead in leads) {
                    cancelReminder(appContext, ownerUid, lead.id)
                }
                Log.d(TAG, "Canceled scheduled alarms for active owner")
            } catch (e: Exception) {
                Log.e(TAG, "Error canceling all reminders for active owner", e)
            }
        }
    }

    /**
     * Clears only the alarm reminder notification for this app, instead of
     * [NotificationManager.cancelAll], so unrelated notifications belonging to
     * the outgoing session are left untouched.
     */
    fun clearNotificationsForUser(context: Context, ownerUid: String) {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(AlarmService.NOTIFICATION_ID)
    }

    fun rescheduleAllReminders(context: Context, leads: List<LeadEntity>) {
        val appContext = context.applicationContext
        val activeUid = ActiveAccountStore.getActiveUid(appContext)
        Log.d(TAG, "Rescheduling reminders")
        for (lead in leads) {
            if (activeUid.isNotBlank() && lead.ownerUid != activeUid) {
                continue
            }
            if (lead.reminderStatus == "Pending") {
                scheduleReminder(appContext, lead)
            } else {
                cancelReminder(appContext, lead.ownerUid, lead.id)
            }
        }
    }
}
