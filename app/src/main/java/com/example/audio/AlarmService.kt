package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import com.example.util.SafeDiagnostics as Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.ActiveAccountStore
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.R

class AlarmService : Service() {
    private var mediaPlayer: MediaPlayer? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var autoStopJob: Job? = null

    companion object {
        private const val TAG = "AlarmService"
        private const val CHANNEL_ID = "alarm_reminders_channel"
        const val NOTIFICATION_ID = 9999

        fun startService(context: Context, ownerUid: String, leadId: String) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = AlarmActions.ACTION_SERVICE_START
                putExtra("owner_uid", ownerUid)
                putExtra("lead_id", leadId)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: SecurityException) {
                // Android refuses foreground-service starts from the background in some
                // states (API 31+); fail soft with a visible reminder notification.
                Log.e(TAG, "Foreground alarm service start denied; posting fallback notification", e)
                postForegroundStartFallback(context, ownerUid, leadId)
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (API 31+) is an IllegalStateException.
                Log.e(TAG, "Foreground alarm service start not allowed; posting fallback notification", e)
                postForegroundStartFallback(context, ownerUid, leadId)
            }
        }

        private fun postForegroundStartFallback(context: Context, ownerUid: String, leadId: String) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val name = context.getString(R.string.alarm_channel_name)
                    val desc = context.getString(R.string.alarm_channel_desc)
                    val channel = NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_HIGH).apply {
                        description = desc
                        enableVibration(true)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                        setSound(null, null)
                    }
                    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.createNotificationChannel(channel)
                }
                val contentIntent = PendingIntent.getActivity(
                    context,
                    ReminderPolicy.alarmRequestCode(ownerUid, leadId, "fallback_content"),
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra("ringing_lead_id", leadId)
                        putExtra("owner_uid", ownerUid)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle(context.getString(R.string.common_reminder))
                    .setContentText(context.getString(R.string.alarm_ringing))
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setAutoCancel(true)
                    .setContentIntent(contentIntent)
                    .build()
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, notification)
            } catch (fallbackError: Exception) {
                Log.e(TAG, "Fallback notification also failed; reminder stays pending for in-app recovery", fallbackError)
            }
        }

        fun stopService(context: Context, ownerUid: String? = null) {
            val intent = Intent(context, AlarmService::class.java)
            context.stopService(intent)
        }
    }

    private val serviceContext: Context get() = this

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val sdfAudit = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
        Log.d("TIMING_AUDIT", "AlarmService.onStartCommand: ${sdfAudit.format(java.util.Date())}")
        val action = intent?.action
        Log.d(TAG, "onStartCommand action: $action")

        val ownerUid = intent?.getStringExtra("owner_uid") ?: ""
        val leadId = intent?.getStringExtra("lead_id") ?: ""

        // Start minimal foreground immediately for system compliance
        createNotificationChannel()
        val genericNotif = NotificationCompat.Builder(serviceContext, CHANNEL_ID)
            .setContentTitle(serviceContext.getString(R.string.common_reminder))
            .setContentText(serviceContext.getString(R.string.alarm_checking))
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, genericNotif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, genericNotif)
        }

        if ((action == AlarmActions.ACTION_SERVICE_START || action == AlarmActions.LEGACY_ACTION_SERVICE_START) && ownerUid.isNotBlank() && leadId.isNotBlank()) {
            // Validate persisted active UID
            val persistedActiveUid = ActiveAccountStore.getActiveUid(this)
            if (ownerUid != persistedActiveUid) {
                Log.w(TAG, "AlarmService rejected: owner differs from active account")
                stopRingtoneAndCleanup()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            // Validate Firebase user if initialized
            val currentFirebaseUser = try {
                FirebaseAuth.getInstance().currentUser
            } catch (e: Exception) {
                null
            }
            if (currentFirebaseUser != null && currentFirebaseUser.uid != ownerUid) {
                Log.w(TAG, "AlarmService rejected: Firebase owner differs from alarm owner")
                stopRingtoneAndCleanup()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            // Query Room for verified Lead Entity
            scope.launch {
                try {
                    val db = AppDatabase.getDatabase(serviceContext)
                    val lead = db.leadDao.getLeadById(leadId, ownerUid)
                    if (lead == null || lead.ownerUid != ownerUid) {
                        Log.w(TAG, "AlarmService rejected: lead not found or owner mismatch")
                        stopRingtoneAndCleanup()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@launch
                    }

                    startRingingWithVerifiedLead(lead)
                } catch (e: Exception) {
                    Log.e(TAG, "Error validating lead in AlarmService", e)
                    stopRingtoneAndCleanup()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        } else {
            stopRingtoneAndCleanup()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startRingingWithVerifiedLead(lead: LeadEntity) {
        val sdfAudit = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
        Log.d("TIMING_AUDIT", "startRingingWithVerifiedLead: ${sdfAudit.format(java.util.Date())}")
        Log.d(TAG, "Starting ringing process for verified lead")

        playRingtone()

        ReminderScheduler.activeRingingLead.value = lead

        // Auto-stop timer setup
        val sharedPrefs = serviceContext.getSharedPreferences("lifefresh_prefs", Context.MODE_PRIVATE)
        val reminderRingMode = sharedPrefs.getString("reminder_ring_mode", "continuous") ?: "continuous"
        if (reminderRingMode == "auto_stop") {
            autoStopJob?.cancel()
            autoStopJob = scope.launch {
                delay(120_000)
                Log.d(TAG, "Auto-stop timer elapsed")
                try {
                    val db = AppDatabase.getDatabase(serviceContext)
                    val currentLead = db.leadDao.getLeadById(lead.id, lead.ownerUid)
                    if (currentLead != null && (currentLead.reminderStatus == "Pending" || currentLead.reminderStatus == "Triggered" || currentLead.reminderStatus == "PendingRenewal")) {
                        val updated = currentLead.copy(reminderStatus = "Overdue")
                        val repo = com.example.data.repository.LeadRepository(
                            db.leadDao,
                            com.example.sync.LeadSyncMutationCoordinator(
                                serviceContext, db, db.leadDao, db.leadSyncMetadataDao, db.syncDao
                            )
                        )
                        repo.insertLead(updated, com.example.sync.LeadWriteOrigin.SYSTEM_REMINDER)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error updating status to Overdue inside auto-stop", e)
                }
                stopRingtoneAndCleanup()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        // Notification Action PendingIntents carrying verified owner_uid & lead_id
        val dismissAction = AlarmActions.ACTION_NOTIFICATION_DISMISS
        val dismissIntent = Intent(serviceContext, AlarmReceiver::class.java).apply {
            action = dismissAction
            data = android.net.Uri.parse("lifefresh://alarm/${lead.ownerUid}/${lead.id}/$dismissAction")
            putExtra("owner_uid", lead.ownerUid)
            putExtra("lead_id", lead.id)
        }
        val dismissPending = PendingIntent.getBroadcast(
            serviceContext,
            ReminderPolicy.alarmRequestCode(lead.ownerUid, lead.id, dismissAction),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeAction = AlarmActions.ACTION_NOTIFICATION_SNOOZE
        val snoozeIntent = Intent(serviceContext, AlarmReceiver::class.java).apply {
            action = snoozeAction
            data = android.net.Uri.parse("lifefresh://alarm/${lead.ownerUid}/${lead.id}/$snoozeAction")
            putExtra("owner_uid", lead.ownerUid)
            putExtra("lead_id", lead.id)
        }
        val snoozePending = PendingIntent.getBroadcast(
            serviceContext,
            ReminderPolicy.alarmRequestCode(lead.ownerUid, lead.id, snoozeAction),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeAction = AlarmActions.ACTION_NOTIFICATION_COMPLETE
        val completeIntent = Intent(serviceContext, AlarmReceiver::class.java).apply {
            action = completeAction
            data = android.net.Uri.parse("lifefresh://alarm/${lead.ownerUid}/${lead.id}/$completeAction")
            putExtra("owner_uid", lead.ownerUid)
            putExtra("lead_id", lead.id)
        }
        val completePending = PendingIntent.getBroadcast(
            serviceContext,
            ReminderPolicy.alarmRequestCode(lead.ownerUid, lead.id, completeAction),
            completeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentIntent = Intent(serviceContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("ringing_lead_id", lead.id)
            putExtra("owner_uid", lead.ownerUid)
        }
        val contentPending = PendingIntent.getActivity(
            serviceContext,
            ReminderPolicy.alarmRequestCode(lead.ownerUid, lead.id, "content"),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(serviceContext, CHANNEL_ID)
            .setContentTitle(serviceContext.getString(R.string.alarm_for, lead.name))
            .setContentText(lead.reminderNote.ifEmpty { serviceContext.getString(R.string.alarm_ringing) })
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(contentPending, true)
            .setContentIntent(contentPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, serviceContext.getString(R.string.alarm_btn_dismiss), dismissPending)
            .addAction(android.R.drawable.ic_lock_idle_alarm, serviceContext.getString(R.string.alarm_action_snooze_5m), snoozePending)
            .addAction(android.R.drawable.ic_menu_save, serviceContext.getString(R.string.alarm_btn_complete), completePending)
            .build()

        val manager = serviceContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !manager.areNotificationsEnabled()) {
            Log.w(TAG, "Notifications are disabled; alarm sound will play but the reminder notification may not appear")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = manager.getNotificationChannel(CHANNEL_ID)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                Log.w(TAG, "Alarm channel is blocked; alarm notification will not appear until it is re-enabled")
            }
        }
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun playRingtone() {
        stopRingtoneAndCleanup()

        val sharedPrefs = serviceContext.getSharedPreferences("lifefresh_prefs", Context.MODE_PRIVATE)
        val alarmSound = sharedPrefs.getString("alarm_sound", "holiday") ?: "holiday"
        val alarmVolume = sharedPrefs.getString("alarm_volume", "medium") ?: "medium"
        val alarmUseCustom = sharedPrefs.getBoolean("alarm_use_custom", false)
        val alarmCustomPath = sharedPrefs.getString("alarm_custom_path", null)

        val volumeFactor = AlarmSoundResolver.getVolumeFactor(alarmVolume)

        if (alarmUseCustom && alarmCustomPath != null) {
            val customFile = java.io.File(alarmCustomPath)
            if (customFile.exists()) {
                // startAlarmPlayer releases the partially initialized player on
                // any failure and falls back exactly once.
                val player = AlarmPlayerSupport.startAlarmPlayer(
                    loop = true,
                    volumeFactor = volumeFactor,
                    configure = { p -> p.setDataSource(alarmCustomPath) },
                    onCompleted = { mediaPlayer = null }
                )
                if (player != null) {
                    mediaPlayer = player
                } else {
                    Log.e(TAG, "Failed to play custom audio file. Falling back to bundled asset.")
                }
            }
        }

        if (mediaPlayer == null) {
            val assetName = AlarmSoundResolver.getSoundAssetPath(alarmSound)

            try {
                val descriptor = serviceContext.assets.openFd(assetName)
                val player = try {
                    AlarmPlayerSupport.startAlarmPlayer(
                        loop = true,
                        volumeFactor = volumeFactor,
                        configure = { p -> p.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length) },
                        onCompleted = { mediaPlayer = null }
                    )
                } finally {
                    try {
                        descriptor.close()
                    } catch (e: Exception) {
                        // Best effort.
                    }
                }
                if (player != null) {
                    mediaPlayer = player
                } else {
                    Log.e(TAG, "Failed playing asset ringtone; falling back to synthesizer")
                    AlarmSynthesizer.playAlarmSound(alarmSound, alarmVolume, loop = true)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed playing asset ringtone; falling back to synthesizer", e)
                try {
                    AlarmSynthesizer.playAlarmSound(alarmSound, alarmVolume, loop = true)
                } catch (ex: Exception) {
                    Log.e(TAG, "Synthesizer fallback failed too", ex)
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = serviceContext.getString(R.string.alarm_channel_name)
            val desc = serviceContext.getString(R.string.alarm_channel_desc)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = desc
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
            }
            val manager = serviceContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun stopRingtoneAndCleanup() {
        try {
            AlarmSynthesizer.stopAlarmSound()
        } catch (e: Exception) {}
        try {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (e: Exception) {}
        mediaPlayer = null
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy service")
        autoStopJob?.cancel()
        scope.cancel()
        stopRingtoneAndCleanup()
        ReminderScheduler.activeRingingLead.value = null
    }
}
