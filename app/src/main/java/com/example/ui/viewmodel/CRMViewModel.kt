package com.example.ui.viewmodel

import com.example.BuildConfig
import com.example.config.ReleaseFeatureFlags
import com.example.R
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.SavedStateHandle
import androidx.room.withTransaction
import com.example.audio.AlarmSynthesizer
import com.example.audio.ReminderScheduler
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.database.AIChatSessionEntity
import com.example.data.database.AIChatMessageEntity
import com.example.data.repository.LeadRepository
import com.example.data.repository.AIChatRepository
import com.example.ui.screens.Sender
import com.example.ui.screens.MockMessage
import com.example.ui.screens.ChatSession
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.example.sync.CloudRestoreAvailability
import com.example.sync.CloudRestoreDocument
import com.example.sync.CloudRestoreFailure
import com.example.sync.CloudRestoreFlow
import com.example.sync.CloudRestoreOutcome
import com.example.sync.CloudRestoreResult
import com.example.sync.CloudRestoreService
import com.example.sync.CloudRestoreSnapshot
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*

class CRMViewModel(application: Application, private val savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {

    private val coroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        com.example.util.SafeDiagnostics.e("CRMViewModel", "Unhandled coroutine exception", throwable)
    }

    private val sharedPrefs: SharedPreferences =
        application.getSharedPreferences("lifefresh_prefs", Context.MODE_PRIVATE)
    private val preservedGuestOwnerKey = "preserved_guest_owner_uid"
    private val cloudRestoreGeneration = java.util.concurrent.atomic.AtomicLong(0)
    @Volatile private var cloudBackupCheckInFlight: Long? = null
    @Volatile private var cloudBackupCheckErrorShown: Pair<String, CloudRestoreFailure>? = null
    @Volatile private var pendingCloudRestore: PendingCloudRestore? = null
    @Volatile private var hasCheckedCloudBackupForUser: String? = null
    @Volatile private var lastUserId: String? = null
    private fun text(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private val database = AppDatabase.getDatabase(application)
    private val leadSyncMutationCoordinator = com.example.sync.LeadSyncMutationCoordinator(
        context = application,
        database = database,
        leadDao = database.leadDao,
        metadataDao = database.leadSyncMetadataDao,
        syncDao = database.syncDao
    )
    private val repository = LeadRepository(database.leadDao, leadSyncMutationCoordinator)
    val aiChatRepository by lazy { AIChatRepository(database.aiChatDao) }

    private val _currentUidFlow = MutableStateFlow<String?>(FirebaseAuth.getInstance().currentUser?.uid)
    val currentUidFlow: StateFlow<String?> = _currentUidFlow.asStateFlow()

    init {
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            val newUid = auth.currentUser?.uid
            if (newUid != _currentUidFlow.value) {
                _currentUidFlow.value = newUid
                clearInMemoryStateOnSignOut()
                if (!newUid.isNullOrBlank()) loadCloudStateForOwner(newUid)
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val accountScopedLeadsFlow: Flow<List<LeadEntity>> = _currentUidFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else repository.getAllLeads(uid)
    }

    fun getLegacyLeadCount(onComplete: (Int) -> Unit) {
        val active = FirebaseAuth.getInstance().currentUser
        if (active == null || active.isAnonymous || active.uid.isBlank()) { onComplete(0); return }
        val uid = active.uid
        viewModelScope.launch(Dispatchers.IO) {
            val count = runCatching { database.leadDao.getAllLeadsList("").size }.getOrDefault(0)
            withContext(Dispatchers.Main) { if (FirebaseAuth.getInstance().currentUser?.uid == uid) onComplete(count) }
        }
    }

    /** Legacy data has no owner; it is only assigned after explicit confirmation in Settings. */
    fun claimLegacyLeads(onComplete: (Boolean, Int) -> Unit) {
        val active = FirebaseAuth.getInstance().currentUser
        if (active == null || active.isAnonymous || active.uid.isBlank()) { onComplete(false, 0); return }
        val uid = active.uid
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (moved, processed) = database.withTransaction {
                    val current = FirebaseAuth.getInstance().currentUser
                    require(current != null && !current.isAnonymous && current.uid == uid) { "Account changed" }
                    val unowned = database.leadDao.getAllLeadsList("").sortedBy { it.id }
                    val target = database.leadDao.getAllLeadsList(uid)
                    val ids = target.mapTo(mutableSetOf()) { it.id }
                    val mobiles = target.filterNot { it.isDraft }.sortedByDescending { it.id }.associateBy { com.example.leads.domain.LeadValidator.normalizeMobile(it.mobile) }.toMutableMap()
                    val idMap = mutableMapOf<String, String>()
                    val leads = mutableListOf<LeadEntity>()
                    for (lead in unowned) {
                        val mobile = com.example.leads.domain.LeadValidator.normalizeMobile(lead.mobile)
                        val duplicate = if (!lead.isDraft && mobile.isNotBlank()) mobiles[mobile] else null
                        if (duplicate != null) { idMap[lead.id] = duplicate.id; continue }
                        val id = if (ids.add(lead.id)) lead.id else UUID.randomUUID().toString().also { ids.add(it) }
                        idMap[lead.id] = id
                        val targetLead = lead.copy(ownerUid = uid, id = id)
                        leads.add(targetLead)
                        if (!lead.isDraft && mobile.isNotBlank()) mobiles[mobile] = targetLead
                    }
                    if (leads.isNotEmpty()) repository.insertLeads(leads, com.example.sync.LeadWriteOrigin.LOCAL_IMPORT, scheduleSync = false)
                    val oldLogs = database.callLogDao.getAllForOwnerUnordered("")
                    val existingLogs = database.callLogDao.getAllForOwnerUnordered(uid)
                    val logs = com.example.data.backup.CallLogReconciliation.forTarget(oldLogs, existingLogs, uid, idMap)
                    if (logs.isNotEmpty()) database.callLogDao.insertAll(logs)
                    if (unowned.isNotEmpty()) database.syncDao.quarantinePendingForLocalDrafts("", System.currentTimeMillis())
                    unowned.forEach { lead -> database.leadDao.deleteLeadById(lead.id, "") }
                    val after = FirebaseAuth.getInstance().currentUser
                    require(after != null && !after.isAnonymous && after.uid == uid) { "Account changed" }
                    leads to unowned.size
                }
                if (processed > 0) {
                    sharedPrefs.edit().putBoolean("legacy_unowned_leads_claimed_$uid", true).apply()
                    if (FirebaseAuth.getInstance().currentUser?.uid == uid) {
                        runCatching { ReminderScheduler.rescheduleAllReminders(getApplication(), moved) }
                        if (moved.any { !it.isDraft } && com.example.sync.SyncPreferences(getApplication()).isAutomaticSyncEnabled()) {
                            runCatching { com.example.sync.SyncScheduler.enqueueMutationSync(getApplication(), uid) }
                        }
                    }
                }
                withContext(Dispatchers.Main) { if (FirebaseAuth.getInstance().currentUser?.uid == uid) onComplete(true, processed) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Legacy claim failed", e)
                withContext(Dispatchers.Main) { if (FirebaseAuth.getInstance().currentUser?.uid == uid) onComplete(false, 0) }
            }
        }
    }

    fun getGuestLeadCount(guestOwnerUid: String, onComplete: (Int) -> Unit) {
        if (guestOwnerUid.isBlank()) {
            onComplete(0)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val count = runCatching { database.leadDao.getAllLeadsList(guestOwnerUid).size }.getOrDefault(0)
            withContext(Dispatchers.Main) { onComplete(count) }
        }
    }

    fun keepGuestDataSeparate(guestOwnerUid: String) {
        if (guestOwnerUid.isBlank()) return
        sharedPrefs.edit().putString(preservedGuestOwnerKey, guestOwnerUid).apply()
    }

    fun moveGuestDataToAccount(
        guestOwnerUid: String,
        targetOwnerUid: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        if (guestOwnerUid.isBlank() || targetOwnerUid.isBlank() || guestOwnerUid == targetOwnerUid) {
            onComplete(false, text(R.string.crm_guest_invalid))
            return
        }
        val expectedGuest = getApplication<Application>().getSharedPreferences("lifefresh_guest_transition_prefs", Context.MODE_PRIVATE)
            .getString("pending_guest_owner_uid", null) ?: sharedPrefs.getString(preservedGuestOwnerKey, null)
        val target = FirebaseAuth.getInstance().currentUser
        if (target == null || target.isAnonymous || target.uid != targetOwnerUid || expectedGuest != guestOwnerUid) {
            onComplete(false, text(R.string.crm_guest_invalid))
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (movedLeads, sourceLeads) = database.withTransaction {
                    val targetUser = FirebaseAuth.getInstance().currentUser
                    require(targetUser != null && !targetUser.isAnonymous && targetUser.uid == targetOwnerUid) { "The active account changed" }
                    val sourceLeads = database.leadDao.getAllLeadsList(guestOwnerUid).sortedBy { it.id }
                    val targetLeads = database.leadDao.getAllLeadsList(targetOwnerUid)
                    val targetById = targetLeads.associateBy { it.id }.toMutableMap()
                    val targetMobiles = targetLeads.filterNot { it.isDraft }.sortedByDescending { it.id }.associateBy { com.example.leads.domain.LeadValidator.normalizeMobile(it.mobile) }.toMutableMap()
                    val moved = mutableListOf<LeadEntity>()
                    val idMap = mutableMapOf<String, String>()
                    for (lead in sourceLeads) {
                        val mobile = com.example.leads.domain.LeadValidator.normalizeMobile(lead.mobile)
                        val duplicate = if (!lead.isDraft && mobile.isNotBlank()) targetMobiles[mobile] else null
                        if (duplicate != null) {
                            idMap[lead.id] = duplicate.id
                            continue
                        }
                        val id = if (targetById.containsKey(lead.id)) UUID.randomUUID().toString() else lead.id
                        val targetLead = lead.copy(ownerUid = targetOwnerUid, id = id)
                        targetById[id] = targetLead
                        if (!lead.isDraft && mobile.isNotBlank()) targetMobiles[mobile] = targetLead
                        idMap[lead.id] = id
                        moved.add(targetLead)
                    }
                    if (moved.isNotEmpty()) repository.insertLeads(moved, scheduleSync = false)
                    val guestLogs = database.callLogDao.getAllForOwnerUnordered(guestOwnerUid)
                    if (guestLogs.isNotEmpty()) {
                        val existingLogs = database.callLogDao.getAllForOwnerUnordered(targetOwnerUid)
                        val logs = com.example.data.backup.CallLogReconciliation.forTarget(guestLogs, existingLogs, targetOwnerUid, idMap)
                        if (logs.isNotEmpty()) database.callLogDao.insertAll(logs)
                        sourceLeads.forEach { database.callLogDao.deleteForLead(guestOwnerUid, it.id) }
                    }
                    if (sourceLeads.isNotEmpty()) database.leadDao.clearLeadsForUser(guestOwnerUid)
                    val after = FirebaseAuth.getInstance().currentUser
                    require(after != null && !after.isAnonymous && after.uid == targetOwnerUid) { "The active account changed" }
                    moved to sourceLeads
                }
                sourceLeads.forEach { runCatching { ReminderScheduler.cancelReminder(getApplication(), guestOwnerUid, it.id) } }
                if (FirebaseAuth.getInstance().currentUser?.uid == targetOwnerUid) {
                    if (movedLeads.isNotEmpty()) runCatching { ReminderScheduler.rescheduleAllReminders(getApplication(), movedLeads) }
                    if (movedLeads.any { !it.isDraft } && com.example.sync.SyncPreferences(getApplication()).isAutomaticSyncEnabled()) {
                        runCatching { com.example.sync.SyncScheduler.enqueueMutationSync(getApplication(), targetOwnerUid) }
                    }
                }
                if (FirebaseAuth.getInstance().currentUser?.uid == targetOwnerUid && sharedPrefs.getString(preservedGuestOwnerKey, null) == guestOwnerUid) {
                    sharedPrefs.edit().remove(preservedGuestOwnerKey).apply()
                }

                withContext(Dispatchers.Main) {
                    if (FirebaseAuth.getInstance().currentUser?.uid != targetOwnerUid) {
                        onComplete(false, text(R.string.crm_guest_changed))
                    } else if (sourceLeads.isEmpty()) {
                        onComplete(true, text(R.string.crm_guest_empty))
                    } else {
                        onComplete(true, text(R.string.crm_guest_move_done, sourceLeads.size, movedLeads.size, sourceLeads.size - movedLeads.size))
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("GuestDataTransfer", "Failed to move guest data", e)
                withContext(Dispatchers.Main) {
                    onComplete(false, text(R.string.crm_guest_move_failed))
                }
            }
        }
    }

    fun restorePreservedGuestDataIfNeeded(
        newGuestOwnerUid: String,
        transitionGuestOwnerUid: String? = null,
        onComplete: ((Boolean, String) -> Unit)? = null
    ) {
        val activeGuest = FirebaseAuth.getInstance().currentUser
        if (newGuestOwnerUid.isBlank() || activeGuest == null || !activeGuest.isAnonymous || activeGuest.uid != newGuestOwnerUid) {
            onComplete?.invoke(false, text(R.string.crm_guest_invalid))
            return
        }

        val preserved = sharedPrefs.getString(preservedGuestOwnerKey, null)
        val pending = getApplication<Application>().getSharedPreferences("lifefresh_guest_transition_prefs", Context.MODE_PRIVATE)
            .getString("pending_guest_owner_uid", null)
        val sourceOwnerUid = transitionGuestOwnerUid?.takeIf { it.isNotBlank() } ?: preserved ?: pending
        if (sourceOwnerUid != null && transitionGuestOwnerUid != null && sourceOwnerUid != preserved && sourceOwnerUid != pending) {
            onComplete?.invoke(false, text(R.string.crm_guest_invalid))
            return
        }

        if (sourceOwnerUid.isNullOrBlank() || sourceOwnerUid == newGuestOwnerUid) {
            onComplete?.invoke(true, text(R.string.crm_guest_ready))
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (restoredLeads, sourceLeads) = database.withTransaction {
                    val active = FirebaseAuth.getInstance().currentUser
                    require(active != null && active.isAnonymous && active.uid == newGuestOwnerUid) { "Guest account changed" }
                    val sourceLeads = database.leadDao.getAllLeadsList(sourceOwnerUid).sortedBy { it.id }
                    val targetLeads = database.leadDao.getAllLeadsList(newGuestOwnerUid)
                    val targetById = targetLeads.associateBy { it.id }.toMutableMap()
                    val targetMobiles = targetLeads.filterNot { it.isDraft }.sortedByDescending { it.id }.associateBy { com.example.leads.domain.LeadValidator.normalizeMobile(it.mobile) }.toMutableMap()
                    val restored = mutableListOf<LeadEntity>()
                    val idMap = mutableMapOf<String, String>()
                    for (lead in sourceLeads) {
                        val mobile = com.example.leads.domain.LeadValidator.normalizeMobile(lead.mobile)
                        val byId = targetById[lead.id]
                        val duplicate = if (!lead.isDraft && mobile.isNotBlank()) targetMobiles[mobile] else null
                        if (duplicate != null && (byId == null || byId.id == duplicate.id)) {
                            idMap[lead.id] = duplicate.id
                            continue
                        }
                        val id = if (byId != null) UUID.randomUUID().toString() else lead.id
                        val targetLead = lead.copy(ownerUid = newGuestOwnerUid, id = id)
                        targetById[id] = targetLead
                        if (!lead.isDraft && mobile.isNotBlank()) targetMobiles[mobile] = targetLead
                        idMap[lead.id] = id
                        restored.add(targetLead)
                    }
                    if (restored.isNotEmpty()) database.leadDao.insertLeads(restored)
                    val oldLogs = database.callLogDao.getAllForOwnerUnordered(sourceOwnerUid)
                    if (oldLogs.isNotEmpty()) {
                        val existingLogs = database.callLogDao.getAllForOwnerUnordered(newGuestOwnerUid)
                        val logs = com.example.data.backup.CallLogReconciliation.forTarget(oldLogs, existingLogs, newGuestOwnerUid, idMap)
                        if (logs.isNotEmpty()) database.callLogDao.insertAll(logs)
                        sourceLeads.forEach { database.callLogDao.deleteForLead(sourceOwnerUid, it.id) }
                    }
                    if (sourceLeads.isNotEmpty()) database.leadDao.clearLeadsForUser(sourceOwnerUid)
                    val after = FirebaseAuth.getInstance().currentUser
                    require(after != null && after.isAnonymous && after.uid == newGuestOwnerUid) { "Guest account changed" }
                    restored to sourceLeads
                }
                sourceLeads.forEach { runCatching { ReminderScheduler.cancelReminder(getApplication(), sourceOwnerUid, it.id) } }
                if (FirebaseAuth.getInstance().currentUser?.uid == newGuestOwnerUid) {
                    if (restoredLeads.isNotEmpty()) runCatching { ReminderScheduler.rescheduleAllReminders(getApplication(), restoredLeads) }
                    if (sharedPrefs.getString(preservedGuestOwnerKey, null) == sourceOwnerUid) sharedPrefs.edit().remove(preservedGuestOwnerKey).apply()
                }

                withContext(Dispatchers.Main) {
                    if (FirebaseAuth.getInstance().currentUser?.uid != newGuestOwnerUid) onComplete?.invoke(false, text(R.string.crm_guest_changed))
                    else if (sourceLeads.isEmpty()) onComplete?.invoke(true, text(R.string.crm_guest_ready))
                    else onComplete?.invoke(true, text(R.string.crm_guest_restore_done, sourceLeads.size, restoredLeads.size, sourceLeads.size - restoredLeads.size))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("GuestDataTransfer", "Failed to restore preserved guest data", e)
                withContext(Dispatchers.Main) {
                    onComplete?.invoke(false, text(R.string.crm_guest_restore_failed))
                }
            }
        }
    }

    fun clearInMemoryStateOnSignOut() {
        cloudRestoreGeneration.incrementAndGet()
        _showCloudRestoreDialog.value = false
        pendingCloudRestore = null
        hasCheckedCloudBackupForUser = null
        lastUserId = null
        cloudBackupCheckInFlight = null
        cloudBackupCheckErrorShown = null
        _lastSyncTime.value = null
        _totalCloudCustomers.value = null
        ringingLead.value = null
        searchQuery.value = ""
        currentFilter.value = "all"
        setActiveSession(null)
        dismissActiveAlarm()
    }

    private val leadOperationService by lazy {
        com.example.leads.operation.LeadOperationService(
            context = application,
            repository = repository
        )
    }

    val activeSessionId = savedStateHandle.getStateFlow<String?>("active_session_id", null)

    fun setActiveSession(sessionId: String?) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED && sessionId != null) return
        savedStateHandle["active_session_id"] = sessionId
    }

    /**
     * One-shot, deterministic read of the active session's messages from Room.
     *
     * Goes straight to the database (no shared flow, no WhileSubscribed caching),
     * so it always returns the current rows even right after process death.
     * Used by the AI chat view model to restore the last conversation.
     */
    suspend fun loadActiveSessionMessagesOnce(): List<MockMessage> {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return emptyList()
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid
        val sessionId = activeSessionId.value
        if (uid.isNullOrBlank() || sessionId.isNullOrBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            aiChatRepository.getMessagesForSessionList(uid, sessionId)
        }.map { msg ->
            MockMessage(
                id = msg.id,
                text = msg.text,
                sender = if (msg.sender == "USER") Sender.USER else Sender.AI,
                timestamp = msg.timestamp,
                isError = msg.isError,
                isOfflineWarning = msg.isOfflineWarning,
                isConfirmation = msg.isConfirmation,
                actionCardType = msg.actionCardType
            )
        }.sortedBy { it.timestamp }
    }

    /**
     * Returns the active chat session id, creating a new Room session first if
     * none is active. Safe to call on every message; returns null when the user
     * is not signed in or AI features are disabled (nothing is persisted then).
     *
     * The session insert happens synchronously (on IO) before the id is
     * returned, so callers can immediately write messages without a foreign-key
     * race against the sessions table.
     */
    suspend fun ensureActiveSession(titleHint: String? = null): String? {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return null
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid
        if (uid.isNullOrBlank()) return null
        val existing = activeSessionId.value
        if (!existing.isNullOrBlank()) return existing
        val newId = "session_${System.currentTimeMillis()}"
        val hint = titleHint?.trim()?.takeIf { it.isNotEmpty() }
        val title = if (hint != null) {
            if (hint.length > 25) hint.substring(0, 22) + "..." else hint
        } else {
            "New Chat"
        }
        withContext(Dispatchers.IO) {
            aiChatRepository.insertSession(
                AIChatSessionEntity(
                    ownerUid = uid,
                    id = newId,
                    title = title,
                    createdTimestamp = System.currentTimeMillis(),
                    updatedTimestamp = System.currentTimeMillis(),
                    isPinned = false
                )
            )
        }
        setActiveSession(newId)
        return newId
    }

    init {
        if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) {
            viewModelScope.launch {
                val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid
                val sessionId = activeSessionId.value
                if (uid != null && sessionId != null) {
                    val exists = aiChatRepository.getSessionById(uid, sessionId)
                    if (exists == null) {
                        setActiveSession(null)
                    }
                } else if (uid == null) {
                    setActiveSession(null)
                }
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val dbChatSessions: StateFlow<List<ChatSession>> = _currentUidFlow
        .flatMapLatest { uid ->
            if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED || uid.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                aiChatRepository.getAllSessionsWithMessages(uid).map { list ->
                    list.map { swm ->
                        ChatSession(
                            id = swm.session.id,
                            title = swm.session.title,
                            messages = swm.messages.map { msg ->
                                MockMessage(
                                    id = msg.id,
                                    text = msg.text,
                                    sender = if (msg.sender == "USER") Sender.USER else Sender.AI,
                                    timestamp = msg.timestamp,
                                    isError = msg.isError,
                                    isOfflineWarning = msg.isOfflineWarning,
                                    isConfirmation = msg.isConfirmation,
                                    actionCardType = msg.actionCardType,
                                    responseDurationMs = msg.responseDurationMs
                                )
                            }.sortedBy { it.timestamp },
                            timestamp = swm.session.updatedTimestamp,
                            isPinned = swm.session.isPinned,
                            isArchived = swm.session.isArchived
                        )
                    }
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun createSession(sessionId: String, title: String) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (uid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val session = AIChatSessionEntity(
                ownerUid = uid,
                id = sessionId,
                title = title,
                createdTimestamp = System.currentTimeMillis(),
                updatedTimestamp = System.currentTimeMillis(),
                isPinned = false
            )
            aiChatRepository.insertSession(session)
        }
    }

    fun saveMessage(sessionId: String, message: MockMessage) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (uid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val msgEntity = AIChatMessageEntity(
                ownerUid = uid,
                id = message.id,
                sessionId = sessionId,
                text = message.text,
                sender = message.sender.name,
                timestamp = message.timestamp,
                isError = message.isError,
                isOfflineWarning = message.isOfflineWarning,
                isConfirmation = message.isConfirmation,
                actionCardType = message.actionCardType,
                responseDurationMs = message.responseDurationMs
            )
            aiChatRepository.insertMessage(msgEntity)
            aiChatRepository.updateSessionTimestamp(uid, sessionId)
        }
    }

    fun updateSessionPin(sessionId: String, isPinned: Boolean) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (uid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            aiChatRepository.updateSessionPinStatus(uid, sessionId, isPinned)
        }
    }

    fun archiveSession(sessionId: String, isArchived: Boolean) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (uid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            aiChatRepository.updateSessionArchived(uid, sessionId, isArchived)
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (uid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            aiChatRepository.updateSessionTitle(uid, sessionId, newTitle)
        }
    }

    fun deleteSession(sessionId: String) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (uid.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            aiChatRepository.deleteSessionById(uid, sessionId)
        }
    }

    // Application state
    val searchQuery = MutableStateFlow("")
    val currentFilter = MutableStateFlow("all") // "all", "drafts", "pending", "complete", "archived", "rem-today", "rem-upcoming", "rem-overdue", "rem-all"

    // Theme state
    val isDarkMode = MutableStateFlow(sharedPrefs.getBoolean("lifefresh_theme", false))

    // App Language state
    val appLanguage = MutableStateFlow(com.example.data.AppLanguageManager.getLanguage(application))
    val activeLanguageMetadata = MutableStateFlow(com.example.data.AppLanguageManager.getActiveLanguageMetadata(application))
    val languagePacks: StateFlow<List<com.example.data.LanguagePackMetadata>> = com.example.data.LanguagePackManager.languagePacksFlow

    val playLanguageDeliveryManager = com.example.data.PlayLanguageDeliveryManager.getInstance(application)
    val playLanguageInstallState: StateFlow<com.example.data.PlayLanguageInstallState> = playLanguageDeliveryManager.installState

    fun setAppLanguage(language: com.example.data.AppLanguage) {
        com.example.data.AppLanguageManager.setLanguage(getApplication(), language)
        appLanguage.value = language
        activeLanguageMetadata.value = language.toMetadata()
    }

    fun selectOrInstallLanguage(
        language: com.example.data.AppLanguage,
        onInstallInitiated: ((Int) -> Unit)? = null,
        onError: ((Exception) -> Unit)? = null
    ) {
        if (playLanguageDeliveryManager.isLanguageAvailable(language)) {
            setAppLanguage(language)
        } else {
            playLanguageDeliveryManager.requestInstallLanguage(
                language = language,
                onSuccess = { sessionId -> onInstallInitiated?.invoke(sessionId) },
                onError = { ex -> onError?.invoke(ex) }
            )
        }
    }

    fun cancelLanguageInstall(sessionId: Int) {
        playLanguageDeliveryManager.cancelInstall(sessionId)
    }

    fun resetPlayLanguageInstallState() {
        playLanguageDeliveryManager.resetState()
    }

    fun setAppLanguage(metadata: com.example.data.LanguagePackMetadata) {
        com.example.data.AppLanguageManager.setLanguage(getApplication(), metadata)
        appLanguage.value = com.example.data.AppLanguage.fromCode(metadata.code)
        activeLanguageMetadata.value = metadata
    }

    fun downloadLanguagePack(
        metadata: com.example.data.LanguagePackMetadata,
        onResult: (Boolean, String?) -> Unit
    ) {
        com.example.data.LanguagePackManager.downloadPack(
            context = getApplication(),
            packMetadata = metadata,
            onResult = onResult
        )
    }

    fun removeLanguagePack(metadata: com.example.data.LanguagePackMetadata): Boolean {
        val success = com.example.data.LanguagePackManager.removePack(getApplication(), metadata.code)
        if (success) {
            val currentActiveCode = com.example.data.AppLanguageManager.getLanguageCode(getApplication())
            appLanguage.value = com.example.data.AppLanguage.fromCode(currentActiveCode)
            activeLanguageMetadata.value = com.example.data.AppLanguageManager.getActiveLanguageMetadata(getApplication())
        }
        return success
    }

    // Alarm settings states
    val alarmUseCustom = MutableStateFlow(sharedPrefs.getBoolean("alarm_use_custom", false))
    val alarmSound = MutableStateFlow(
        sharedPrefs.getString("alarm_sound", null)?.let { saved ->
            if (saved in listOf("classic", "bell", "notification", "digital", "gentle")) "holiday" else saved
        } ?: "holiday"
    )
    val alarmVolume = MutableStateFlow(sharedPrefs.getString("alarm_volume", "medium") ?: "medium")
    val customAudioFilename = MutableStateFlow(sharedPrefs.getString("alarm_custom_filename", "No file selected") ?: "No file selected")
    val reminderRingMode = MutableStateFlow(sharedPrefs.getString("reminder_ring_mode", "continuous") ?: "continuous")

    // Alarm ringing state
    val ringingLead = MutableStateFlow<LeadEntity?>(null)
    val isExactAlarmGrantedState = MutableStateFlow(false)
    val showExactAlarmPrompt = MutableStateFlow(false)
    val alarmModalTitle = MutableStateFlow("")
    private val triggeredOverdueIds = mutableSetOf<String>()

    // Authoritative reactive account-scoped leads list
    val allLeadsList: StateFlow<List<LeadEntity>> = accountScopedLeadsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Testing alarm state in settings
    val isTestingAlarm = MutableStateFlow(false)

    // Changelog state
    val showChangelogDialog = MutableStateFlow(false)

    fun checkAndShowChangelog() {
        val lastViewedVersion = sharedPrefs.getString("last_viewed_version", null)
        val currentVersion = com.example.BuildConfig.VERSION_NAME
        if (lastViewedVersion != currentVersion) {
            showChangelogDialog.value = true
        }
    }

    fun forceShowChangelog() {
        showChangelogDialog.value = true
    }

    fun dismissChangelog() {
        showChangelogDialog.value = false
        sharedPrefs.edit().putString("last_viewed_version", com.example.BuildConfig.VERSION_NAME).apply()
    }

    // Cloud Restore Dialog State
    private val _showCloudRestoreDialog = MutableStateFlow(false)
    val showCloudRestoreDialog = _showCloudRestoreDialog.asStateFlow()

    private val initialCloudOwner = FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }?.uid
    private val _lastSyncTime = MutableStateFlow<String?>(initialCloudOwner?.let { sharedPrefs.getString("cloud_last_sync_time_$it", null) })
    val lastSyncTime = _lastSyncTime.asStateFlow()

    private val _totalCloudCustomers = MutableStateFlow<Int?>(initialCloudOwner?.let { uid ->
        val key = "cloud_total_customers_$uid"
        if (sharedPrefs.contains(key)) sharedPrefs.getInt(key, 0) else null
    })
    val totalCloudCustomers = _totalCloudCustomers.asStateFlow()

    private fun loadCloudStateForOwner(uid: String) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null || user.isAnonymous || user.uid != uid) return
        _lastSyncTime.value = sharedPrefs.getString("cloud_last_sync_time_$uid", null)
        val key = "cloud_total_customers_$uid"
        _totalCloudCustomers.value = if (sharedPrefs.contains(key)) sharedPrefs.getInt(key, 0) else null
    }

    fun setLastSyncTime(time: String?) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null || user.isAnonymous || user.uid.isBlank()) return
        val key = "cloud_last_sync_time_${user.uid}"
        if (time != null) sharedPrefs.edit().putString(key, time).apply() else sharedPrefs.edit().remove(key).apply()
        _lastSyncTime.value = time
    }

    fun setTotalCloudCustomers(count: Int?) {
        val ownerUid = cloudRestoreOwner() ?: return
        setCloudCustomerCountForOwner(ownerUid, count)
    }

    private fun setCloudCustomerCountForOwner(ownerUid: String, count: Int?) {
        if (ownerUid.isBlank() || cloudRestoreOwner() != ownerUid) return
        val key = "cloud_total_customers_$ownerUid"
        if (count != null) sharedPrefs.edit().putInt(key, count).apply() else sharedPrefs.edit().remove(key).apply()
        if (cloudRestoreOwner() == ownerUid) _totalCloudCustomers.value = count
    }

    fun backupAllToCloud(onComplete: (Boolean, String) -> Unit) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null || currentUser.isAnonymous || currentUser.uid.isBlank()) {
            onComplete(false, text(R.string.crm_cloud_auth))
            return
        }
        val uid = currentUser.uid
        val syncRepo = com.example.sync.SyncRuntimeFactory.getSyncRepository(getApplication())

        viewModelScope.launch(Dispatchers.IO) {
            try {
                require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                val leads = database.leadDao.getAllLeadsList(uid).filter(com.example.sync.DraftSyncPolicy::canSync)
                val pending = database.syncDao.getPendingCount(uid)
                if (leads.isEmpty() && pending == 0) {
                    withContext(Dispatchers.Main) { onComplete(true, text(R.string.crm_cloud_empty)) }
                    return@launch
                }

                for (lead in leads) {
                    require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                    val meta = database.leadSyncMetadataDao.getByLeadId(lead.id, uid)
                    val pending = database.syncDao.getPendingMutationsForEntity(uid, "LEAD", lead.id)
                    if (meta == null || pending.isEmpty()) {
                        leadSyncMutationCoordinator.upsertLead(lead, com.example.sync.LeadWriteOrigin.LOCAL_USER)
                    }
                }

                require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                val result = syncRepo.sync(com.example.sync.model.SyncTrigger.MANUAL, uid)
                withContext(Dispatchers.Main) {
                    if (FirebaseAuth.getInstance().currentUser?.uid != uid) { onComplete(false, text(R.string.crm_cloud_failed)); return@withContext }
                    when (result) {
                        is com.example.sync.model.SyncRunResult.Success -> {
                            if (result.summary.conflicts > 0 || result.summary.pendingRemaining > 0) {
                                onComplete(false, text(R.string.crm_cloud_partial))
                                return@withContext
                            }
                            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            setLastSyncTime(sdf.format(java.util.Date()))
                            queryCloudBackupStatus { success, _, count ->
                                if (FirebaseAuth.getInstance().currentUser?.uid == uid) setTotalCloudCustomers(if (success) count else null)
                            }
                            onComplete(true, text(R.string.crm_cloud_uploaded, result.summary.pushed))
                        }
                        is com.example.sync.model.SyncRunResult.Partial -> onComplete(false, text(R.string.crm_cloud_partial))
                        is com.example.sync.model.SyncRunResult.AuthRequired,
                        is com.example.sync.model.SyncRunResult.AutomaticSyncDisabled,
                        is com.example.sync.model.SyncRunResult.RetryableFailure,
                        is com.example.sync.model.SyncRunResult.PermanentFailure -> onComplete(false, text(R.string.crm_cloud_failed))
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Cloud backup failed", e)
                withContext(Dispatchers.Main) { onComplete(false, text(R.string.crm_cloud_failed)) }
            }
        }
    }

    fun deleteCloudBackup(onComplete: (Boolean, String) -> Unit) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null || currentUser.isAnonymous || currentUser.uid.isBlank()) {
            onComplete(false, text(R.string.crm_cloud_auth))
            return
        }
        val uid = currentUser.uid
        val db = FirebaseFirestore.getInstance()
        val syncPrefs = com.example.sync.SyncPreferences(getApplication())

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val userDocument = db.collection("users").document(uid)
                val leadsCollection = userDocument.collection("leads")

                // Explicit cloud backup deletion never removes legacy cloud drafts; preserve them for owner review.
                var lastId: String? = null
                var preservedDrafts = 0
                while (true) {
                    require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                    val base = leadsCollection.orderBy(com.google.firebase.firestore.FieldPath.documentId()).limit(400)
                    val query = if (lastId == null) base else base.startAfter(lastId)
                    val snapshot = com.google.android.gms.tasks.Tasks.await(query.get(com.google.firebase.firestore.Source.SERVER))
                    if (snapshot.isEmpty) break
                    if (snapshot.documents.any { !com.example.sync.remote.RemoteLeadMapper.ownerMatches(it.data, uid) }) {
                        withContext(Dispatchers.Main) { onComplete(false, text(R.string.crm_cloud_delete_failed)) }
                        return@launch
                    }
                    val batch = db.batch()
                    var hasDeletes = false
                    snapshot.documents.forEach { doc ->
                        val isDraft = com.example.sync.remote.RemoteLeadMapper.mapToRemoteLeadRecord(doc.id, doc.data).isDraft
                        if (isDraft) preservedDrafts++ else { batch.delete(doc.reference); hasDeletes = true }
                    }
                    if (hasDeletes) {
                        require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                        com.google.android.gms.tasks.Tasks.await(batch.commit())
                        com.google.android.gms.tasks.Tasks.await(db.waitForPendingWrites())
                    }
                    lastId = snapshot.documents.last().id
                    if (snapshot.size() < 400) break
                }

                require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                // The user document is not a CRM backup; preserve account metadata and legacy markers.

                // Clear normal sync state, but keep quarantined local drafts and their metadata.
                database.withTransaction {
                    require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                    database.syncDao.clearOutboxExceptLocalDrafts(uid)
                    database.syncDao.clearConflictsForUser(uid)
                    database.syncDao.clearCheckpointByScope("leads:$uid")
                    val localLeads = database.leadDao.getAllLeadsList(uid)
                    val now = System.currentTimeMillis()
                    for (lead in localLeads.filterNot { it.isDraft }) {
                        database.leadSyncMetadataDao.markSynced(lead.id, uid, now)
                    }
                    database.leadSyncMetadataDao.markLocalDrafts(uid)
                    require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                }

                // Step 5: Reset sync preferences timestamps and error status
                syncPrefs.setLastSuccessfulSyncAt(0L, uid)
                syncPrefs.setLastSyncAttemptAt(0L, uid)
                syncPrefs.setLastSyncError(null, uid)

                withContext(Dispatchers.Main) {
                    if (FirebaseAuth.getInstance().currentUser?.uid != uid) { onComplete(false, text(R.string.crm_cloud_delete_failed)); return@withContext }
                    setLastSyncTime(null)
                    setTotalCloudCustomers(0)
                    queryCloudBackupStatus { _, _, _ -> }
                    onComplete(true, if (preservedDrafts == 0) text(R.string.crm_cloud_deleted) else text(R.string.crm_cloud_deleted_drafts, preservedDrafts))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { onComplete(false, text(R.string.crm_cloud_delete_failed)) }
            }
        }
    }

    private data class PendingCloudRestore(val ownerUid: String, val generation: Long)

    private val cloudRestoreService by lazy {
        CloudRestoreService(database, repository) { cloudRestoreOwner() }
    }

    private val cloudRestoreFlow by lazy {
        CloudRestoreFlow(
            fetch = { ownerUid -> fetchCloudSnapshot(ownerUid) },
            applyRestore = { ownerUid, records, current -> cloudRestoreService.restore(ownerUid, records, current) },
            activeOwner = { cloudRestoreOwner() },
            reminders = { ownerUid, leads, current ->
                for (lead in leads) {
                    if (!current() || cloudRestoreOwner() != ownerUid) break
                    try { ReminderScheduler.rescheduleAllReminders(getApplication(), listOf(lead)) } catch (error: Exception) {
                        com.example.util.SafeDiagnostics.e("FirestoreSync", "Cloud restore reminder recovery failed", error)
                    }
                }
            }
        )
    }

    private fun cloudRestoreOwner(): String? = try {
        FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }?.uid?.takeIf { it.isNotBlank() }
    } catch (_: Exception) { null }

    private fun cloudRestoreIsCurrent(ownerUid: String, generation: Long): Boolean =
        cloudRestoreGeneration.get() == generation && cloudRestoreOwner() == ownerUid

    private suspend fun fetchCloudSnapshot(ownerUid: String): CloudRestoreSnapshot {
        val task = FirebaseFirestore.getInstance().collection("users").document(ownerUid).collection("leads")
            .get(com.google.firebase.firestore.Source.SERVER)
        val snapshot = suspendCancellableCoroutine<QuerySnapshot?> { continuation ->
            task.addOnSuccessListener { result -> if (continuation.isActive) continuation.resume(result) }
            task.addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
            task.addOnCanceledListener { if (continuation.isActive) continuation.cancel(kotlinx.coroutines.CancellationException("Cloud restore query cancelled")) }
        }
        return cloudRestoreService.snapshot(ownerUid, snapshot?.documents.orEmpty().map { CloudRestoreDocument(it.id, it.data) })
    }

    private fun cloudAvailabilityMessage(snapshot: CloudRestoreSnapshot): String = when (snapshot.availability) {
        CloudRestoreAvailability.AVAILABLE -> when {
            snapshot.drafts > 0 && snapshot.tombstones + snapshot.invalid > 0 -> text(R.string.crm_cloud_found_mixed, snapshot.records.size, snapshot.drafts, snapshot.tombstones + snapshot.invalid)
            snapshot.drafts > 0 -> text(R.string.crm_cloud_found_drafts, snapshot.records.size, snapshot.drafts)
            snapshot.excluded > 0 -> text(R.string.crm_cloud_found_excluded, snapshot.records.size, snapshot.excluded)
            else -> text(R.string.crm_cloud_found, snapshot.records.size)
        }
        CloudRestoreAvailability.EMPTY -> text(R.string.crm_cloud_not_found)
        CloudRestoreAvailability.TOMBSTONES_ONLY -> text(R.string.crm_cloud_tombstones_only)
        CloudRestoreAvailability.DRAFTS_ONLY -> text(R.string.crm_cloud_drafts_only)
        CloudRestoreAvailability.INVALID_ONLY -> text(R.string.crm_cloud_invalid_only)
        CloudRestoreAvailability.EXCLUDED_ONLY -> text(R.string.crm_cloud_excluded_only)
    }

    private fun cloudReadError(failure: CloudRestoreFailure, query: Boolean): String = when (failure) {
        CloudRestoreFailure.NETWORK -> text(R.string.crm_cloud_network)
        CloudRestoreFailure.PERMISSION -> text(R.string.crm_cloud_permission)
        CloudRestoreFailure.OTHER -> text(if (query) R.string.crm_cloud_query_failed else R.string.crm_cloud_read_failed)
    }

    private fun cloudRestoreMessage(snapshot: CloudRestoreSnapshot, result: CloudRestoreResult): String {
        val skipped = snapshot.excluded + result.skipped
        return when {
            result.conflicts > 0 -> text(R.string.crm_cloud_restore_conflicts, result.restored.size, skipped, result.conflicts)
            !result.hasRestored -> text(R.string.crm_cloud_restore_skipped, skipped)
            skipped > 0 -> text(R.string.crm_cloud_restore_partial, result.restored.size, skipped)
            else -> text(R.string.crm_cloud_restore_done, result.restored.size)
        }
    }

    private fun clearPendingCloudRestore(ownerUid: String, generation: Long) {
        if (pendingCloudRestore == PendingCloudRestore(ownerUid, generation)) {
            pendingCloudRestore = null
            _showCloudRestoreDialog.value = false
        }
    }

    private fun markCloudRestoreCompleted(ownerUid: String, generation: Long) {
        if (!cloudRestoreIsCurrent(ownerUid, generation)) return
        hasCheckedCloudBackupForUser = ownerUid
        sharedPrefs.edit().putBoolean("cloud_restore_completed_$ownerUid", true).apply()
        clearPendingCloudRestore(ownerUid, generation)
    }

    fun queryCloudBackupStatus(onComplete: (Boolean, String, Int?) -> Unit) {
        val uid = cloudRestoreOwner()
        if (uid == null) { onComplete(false, text(R.string.crm_cloud_auth), null); return }
        val generation = cloudRestoreGeneration.get()
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = cloudRestoreFlow.query(uid) { cloudRestoreIsCurrent(uid, generation) }
            withContext(Dispatchers.Main) {
                when (outcome) {
                    is CloudRestoreOutcome.Query -> {
                        if (!cloudRestoreIsCurrent(uid, generation)) { onComplete(false, text(R.string.crm_cloud_restore_aborted), null); return@withContext }
                        val count = outcome.snapshot.records.size
                        setCloudCustomerCountForOwner(uid, count)
                        onComplete(true, cloudAvailabilityMessage(outcome.snapshot), count)
                    }
                    is CloudRestoreOutcome.ReadFailed -> {
                        if (!cloudRestoreIsCurrent(uid, generation)) { onComplete(false, text(R.string.crm_cloud_restore_aborted), null); return@withContext }
                        setCloudCustomerCountForOwner(uid, null)
                        onComplete(false, cloudReadError(outcome.failure, query = true), null)
                    }
                    CloudRestoreOutcome.AccountChanged -> onComplete(false, text(R.string.crm_cloud_restore_aborted), null)
                    else -> onComplete(false, text(R.string.crm_cloud_query_failed), null)
                }
            }
        }
    }

    fun manualRestoreFromCloud(onComplete: (Boolean, String) -> Unit) = manualRestoreFromCloud(cloudRestoreOwner(), onComplete)

    fun manualRestoreFromCloud(expectedOwnerUid: String?, onComplete: (Boolean, String) -> Unit) {
        val uid = cloudRestoreOwner()
        if (uid == null || expectedOwnerUid.isNullOrBlank()) { onComplete(false, text(R.string.crm_cloud_auth)); return }
        if (expectedOwnerUid != uid) { onComplete(false, text(R.string.crm_cloud_restore_aborted)); return }
        val generation = cloudRestoreGeneration.get()
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = cloudRestoreFlow.restore(uid) { cloudRestoreIsCurrent(uid, generation) }
            withContext(Dispatchers.Main) {
                when (outcome) {
                    is CloudRestoreOutcome.Restored -> {
                        if (!cloudRestoreIsCurrent(uid, generation)) { onComplete(false, text(R.string.crm_cloud_restore_aborted)); return@withContext }
                        if (outcome.result.hasRestored) markCloudRestoreCompleted(uid, generation)
                        else clearPendingCloudRestore(uid, generation)
                        onComplete(outcome.result.hasRestored, cloudRestoreMessage(outcome.snapshot, outcome.result))
                    }
                    is CloudRestoreOutcome.Empty -> {
                        if (cloudRestoreIsCurrent(uid, generation)) clearPendingCloudRestore(uid, generation)
                        onComplete(false, cloudAvailabilityMessage(outcome.snapshot))
                    }
                    is CloudRestoreOutcome.ReadFailed -> {
                        com.example.util.SafeDiagnostics.e("FirestoreSync", "Cloud restore read failed", outcome.error)
                        onComplete(false, if (cloudRestoreIsCurrent(uid, generation)) cloudReadError(outcome.failure, query = false) else text(R.string.crm_cloud_restore_aborted))
                    }
                    is CloudRestoreOutcome.WriteFailed -> {
                        com.example.util.SafeDiagnostics.e("FirestoreSync", "Cloud restore write failed", outcome.error)
                        onComplete(false, if (cloudRestoreIsCurrent(uid, generation)) text(R.string.crm_cloud_restore_failed) else text(R.string.crm_cloud_restore_aborted))
                    }
                    CloudRestoreOutcome.AccountChanged -> onComplete(false, text(R.string.crm_cloud_restore_aborted))
                    CloudRestoreOutcome.Busy -> onComplete(false, text(R.string.crm_cloud_restore_busy))
                    else -> onComplete(false, text(R.string.crm_cloud_restore_failed))
                }
            }
        }
    }

    fun checkForCloudBackup(userId: String) {
        if (userId.isBlank() || cloudRestoreOwner() != userId) return
        val generation = cloudRestoreGeneration.get()
        lastUserId = userId
        if (sharedPrefs.getBoolean("cloud_restore_completed_$userId", false) || hasCheckedCloudBackupForUser == userId || cloudBackupCheckInFlight == generation) return
        cloudBackupCheckInFlight = generation
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val outcome = cloudRestoreFlow.query(userId) { cloudRestoreIsCurrent(userId, generation) }
                withContext(Dispatchers.Main) {
                    if (!cloudRestoreIsCurrent(userId, generation)) return@withContext
                    when (outcome) {
                        is CloudRestoreOutcome.Query -> {
                            hasCheckedCloudBackupForUser = userId
                            cloudBackupCheckErrorShown = null
                            setCloudCustomerCountForOwner(userId, outcome.snapshot.records.size)
                            if (outcome.snapshot.records.isNotEmpty()) {
                                pendingCloudRestore = PendingCloudRestore(userId, generation)
                                _showCloudRestoreDialog.value = true
                            } else {
                                clearPendingCloudRestore(userId, generation)
                            }
                        }
                        is CloudRestoreOutcome.ReadFailed -> {
                            setCloudCustomerCountForOwner(userId, null)
                            com.example.util.SafeDiagnostics.e("FirestoreSync", "Automatic cloud backup check failed", outcome.error)
                            if (cloudBackupCheckErrorShown != (userId to outcome.failure)) {
                                cloudBackupCheckErrorShown = userId to outcome.failure
                                android.widget.Toast.makeText(getApplication(), cloudReadError(outcome.failure, query = true), android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                        else -> Unit
                    }
                }
            } finally {
                if (cloudBackupCheckInFlight == generation) cloudBackupCheckInFlight = null
            }
        }
    }

    fun performCloudRestore() = performCloudRestore(pendingCloudRestore?.ownerUid ?: cloudRestoreOwner())

    fun performCloudRestore(expectedOwnerUid: String?) {
        val pending = pendingCloudRestore
        val uid = cloudRestoreOwner()
        if (pending == null || uid == null || expectedOwnerUid != uid || pending.ownerUid != uid || !cloudRestoreIsCurrent(pending.ownerUid, pending.generation)) {
            if (pending != null && pending.ownerUid == expectedOwnerUid) clearPendingCloudRestore(pending.ownerUid, pending.generation)
            else if (pending == null) _showCloudRestoreDialog.value = false
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = cloudRestoreFlow.restore(uid) { cloudRestoreIsCurrent(uid, pending.generation) }
            withContext(Dispatchers.Main) {
                when (outcome) {
                    is CloudRestoreOutcome.Restored -> {
                        if (!cloudRestoreIsCurrent(uid, pending.generation)) return@withContext
                        if (outcome.result.hasRestored) markCloudRestoreCompleted(uid, pending.generation)
                        else clearPendingCloudRestore(uid, pending.generation)
                        android.widget.Toast.makeText(getApplication(), cloudRestoreMessage(outcome.snapshot, outcome.result), android.widget.Toast.LENGTH_LONG).show()
                    }
                    is CloudRestoreOutcome.Empty -> {
                        if (cloudRestoreIsCurrent(uid, pending.generation)) {
                            clearPendingCloudRestore(uid, pending.generation)
                            android.widget.Toast.makeText(getApplication(), cloudAvailabilityMessage(outcome.snapshot), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    is CloudRestoreOutcome.ReadFailed -> {
                        com.example.util.SafeDiagnostics.e("FirestoreSync", "Prompted cloud restore read failed", outcome.error)
                        if (cloudRestoreIsCurrent(uid, pending.generation)) {
                            android.widget.Toast.makeText(getApplication(), cloudReadError(outcome.failure, query = false), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    is CloudRestoreOutcome.WriteFailed -> {
                        com.example.util.SafeDiagnostics.e("FirestoreSync", "Prompted cloud restore write failed", outcome.error)
                        if (cloudRestoreIsCurrent(uid, pending.generation)) {
                            android.widget.Toast.makeText(getApplication(), text(R.string.crm_cloud_restore_failed), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                    CloudRestoreOutcome.AccountChanged -> {
                        clearPendingCloudRestore(uid, pending.generation)
                        android.widget.Toast.makeText(getApplication(), text(R.string.crm_cloud_restore_aborted), android.widget.Toast.LENGTH_LONG).show()
                    }
                    CloudRestoreOutcome.Busy -> if (cloudRestoreIsCurrent(uid, pending.generation)) {
                        android.widget.Toast.makeText(getApplication(), text(R.string.crm_cloud_restore_busy), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    else -> Unit
                }
            }
        }
    }

    fun skipCloudRestore() = skipCloudRestore(pendingCloudRestore?.ownerUid ?: lastUserId)

    fun skipCloudRestore(expectedOwnerUid: String?) {
        val pending = pendingCloudRestore
        val userId = cloudRestoreOwner()
        if (expectedOwnerUid != null && expectedOwnerUid != userId) return
        if (pending != null && pending.ownerUid != expectedOwnerUid) return
        _showCloudRestoreDialog.value = false
        pendingCloudRestore = null
        if (userId != null && expectedOwnerUid == userId && ((pending != null && cloudRestoreIsCurrent(userId, pending.generation)) ||
                (pending == null && lastUserId == userId))) {
            hasCheckedCloudBackupForUser = userId
            sharedPrefs.edit().putBoolean("cloud_restore_completed_$userId", true).apply()
        }
    }

    fun resetCloudRestoreCheck(ownerUid: String? = cloudRestoreOwner()) {
        if (!ownerUid.isNullOrBlank()) {
            sharedPrefs.edit().remove("cloud_restore_completed_$ownerUid").remove("cloud_restore_handled_$ownerUid").apply()
            val active = cloudRestoreOwner()
            if (active != null && active != ownerUid) return
        }
        cloudRestoreGeneration.incrementAndGet()
        hasCheckedCloudBackupForUser = null
        pendingCloudRestore = null
        lastUserId = null
        cloudBackupCheckInFlight = null
        cloudBackupCheckErrorShown = null
        _showCloudRestoreDialog.value = false
    }

    // Combined filtered leads list
    val filteredLeads: StateFlow<List<LeadEntity>> = combine(
        allLeadsList,
        searchQuery,
        currentFilter
    ) { leads, query, filter ->
        val todayStr = getSystemTodayDateStr()

        leads.filter { lead ->
            // Drafts (incomplete leads from the AI chat) only appear under
            // the Drafts filter - they are hidden from every other view.
            if (filter == "drafts") {
                if (!lead.isDraft) return@filter false
            } else {
                if (lead.isDraft) return@filter false
            }

            // Filter out archived unless explicitly viewing archive
            if (filter == "archived") {
                if (!lead.archived) return@filter false
            } else {
                if (lead.archived) return@filter false
            }

            // General status filtering
            when (filter) {
                "pending" -> if (lead.status != "Pending") return@filter false
                "complete" -> if (lead.status != "Complete") return@filter false
            }

            // Reminders filtering
            val reminderStatus = lead.reminderStatus
            val cat = getReminderCategory(lead, todayStr)

            when (filter) {
                "rem-today" -> if (cat != "today" || reminderStatus != "Pending") return@filter false
                "rem-upcoming" -> if (cat != "upcoming" || reminderStatus != "Pending") return@filter false
                "rem-overdue" -> {
                    if (reminderStatus != "Overdue" && (cat != "overdue" || reminderStatus != "Pending")) return@filter false
                }
                "rem-all" -> if (lead.reminderDate.isEmpty()) return@filter false
            }

            // Search query filter
            if (query.isNotEmpty()) {
                val q = query.lowercase(Locale.getDefault())
                val diseasesStr = lead.diseases.lowercase(Locale.getDefault())
                val match = lead.name.lowercase(Locale.getDefault()).contains(q) ||
                        lead.mobile.contains(q) ||
                        lead.relation.lowercase(Locale.getDefault()).contains(q) ||
                        lead.otherRelation.lowercase(Locale.getDefault()).contains(q) ||
                        diseasesStr.contains(q) ||
                        lead.otherDisease.lowercase(Locale.getDefault()).contains(q) ||
                        lead.notes.lowercase(Locale.getDefault()).contains(q) ||
                        lead.reminderNote.lowercase(Locale.getDefault()).contains(q)
                if (!match) return@filter false
            }

            true
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active polling thread job for checking reminders
    private var reminderCheckJob: Job? = null

    init {
        com.example.data.LanguagePackManager.init(getApplication())
        viewModelScope.launch {
            playLanguageDeliveryManager.installState.collect { state ->
                if (state is com.example.data.PlayLanguageInstallState.Installed) {
                    setAppLanguage(state.language)
                }
            }
        }
        ReminderScheduler.startChecking(getApplication())
        checkAndShowChangelog()
        viewModelScope.launch {
            ReminderScheduler.activeRingingLead.collect { lead ->
                if (lead != null) {
                    ringingLead.value = lead
                    alarmModalTitle.value = "Reminder Due Today"
                } else {
                    ringingLead.value = null
                }
            }
        }
    }

    /* --- BASIC ACTIONS & CRUD --- */

    enum class SaveLeadResult {
        SUCCESS,
        DUPLICATE_MOBILE,
        DUPLICATE_REMINDER,
        VALIDATION_FAILED,
        LEAD_NOT_FOUND,
        SAVE_FAILED
    }

    fun hasDuplicateReminder(
        excludeId: String?,
        date: String,
        time: String
    ): Boolean {
        return leadOperationService.hasDuplicateReminder(
            excludeId = excludeId,
            date = date,
            time = time,
            currentLeads = allLeadsList.value
        )
    }

    suspend fun saveLead(
        id: String?,
        name: String,
        mobile: String,
        diseases: List<String>,
        otherDisease: String,
        relation: String,
        otherRelation: String,
        status: String,
        reminderDate: String,
        reminderTime: String,
        reminderNote: String,
        reminderRepeat: String = "none",
        notes: String
    ): SaveLeadResult {
        val draft = com.example.leads.domain.LeadDraft(
            id = id,
            name = name,
            mobile = mobile,
            diseases = diseases,
            otherDisease = otherDisease,
            relation = relation,
            otherRelation = otherRelation,
            status = status,
            reminderDate = reminderDate,
            reminderTime = reminderTime,
            reminderNote = reminderNote,
            reminderRepeat = reminderRepeat,
            notes = notes
        )

        val result = leadOperationService.saveLead(
            draft = draft,
            currentLeads = allLeadsList.value
        )

        if (result.isSuccess) {
            result.entity?.let { entity ->
                triggeredOverdueIds.remove(entity.id)
            }
        }

        return when (result.status) {
            com.example.leads.operation.LeadSaveStatus.SUCCESS ->
                SaveLeadResult.SUCCESS

            com.example.leads.operation.LeadSaveStatus.DUPLICATE_MOBILE ->
                SaveLeadResult.DUPLICATE_MOBILE

            com.example.leads.operation.LeadSaveStatus.DUPLICATE_REMINDER ->
                SaveLeadResult.DUPLICATE_REMINDER

            com.example.leads.operation.LeadSaveStatus.VALIDATION_FAILED ->
                SaveLeadResult.VALIDATION_FAILED

            com.example.leads.operation.LeadSaveStatus.LEAD_NOT_FOUND ->
                SaveLeadResult.LEAD_NOT_FOUND

            com.example.leads.operation.LeadSaveStatus.DATABASE_ERROR ->
                SaveLeadResult.SAVE_FAILED
        }
    }

    /** Per-lead call-log counts used by the AI snapshot (refreshed async). */
    data class LeadCallStats(
        val total: Int,
        val last7: Int,
        val answered7: Int,
        val noAnswer7: Int,
        val callback7: Int
    )

    private val _callStatsFlow =
        MutableStateFlow<Map<String, LeadCallStats>>(emptyMap())

    /** Recomputes call stats from the call_logs table; snapshot uses the
     *  latest completed load (chat answers may lag by one message). */
    fun refreshCallStats() {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = _currentUidFlow.value
                    ?: FirebaseAuth.getInstance().currentUser?.uid
                    ?: ""
                if (uid.isBlank()) {
                    _callStatsFlow.value = emptyMap()
                    return@launch
                }
                val cutoff = System.currentTimeMillis() - 7L * 86_400_000L
                val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                val logs = database.callLogDao.getAllForOwnerUnordered(uid)
                val map = HashMap<String, LeadCallStats>()
                logs.groupBy { it.leadId }.forEach { (leadId, entries) ->
                    var l7 = 0
                    var a7 = 0
                    var n7 = 0
                    var c7 = 0
                    entries.forEach { e ->
                        val t = try {
                            isoFmt.parse(e.callTime)?.time ?: 0L
                        } catch (pe: Exception) {
                            0L
                        }
                        if (t >= cutoff) {
                            l7++
                            when (e.outcome) {
                                "answered" -> a7++
                                "no_answer" -> n7++
                                "callback" -> c7++
                            }
                        }
                    }
                    map[leadId] = LeadCallStats(entries.size, l7, a7, n7, c7)
                }
                _callStatsFlow.value = map
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "refreshCallStats failed", e)
            }
        }
    }

    /**
     * Builds the compact read-only CRM snapshot that is appended to the AI
     * system instruction before every request. In-memory only (StateFlow
     * snapshot) - no database access, so it is safe to call per message.
     */
    fun buildCrmSnapshot(): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ""
        val leads = allLeadsList.value
        val full = leads.filter { !it.isDraft }
        val active = full.filter { !it.archived }
        val drafts = leads.filter { it.isDraft }
        val pending = active.count { it.status.equals("Pending", ignoreCase = true) }
        val complete = active.count { it.status.equals("Complete", ignoreCase = true) }
        val todayStr = getSystemTodayDateStr()
        val remToday = active.count { it.reminderDate == todayStr && it.reminderStatus == "Pending" }
        val remOverdue = active.count {
            it.reminderDate.isNotEmpty() && it.reminderDate < todayStr && it.reminderStatus == "Pending"
        }
        refreshCallStats()
        val stats = _callStatsFlow.value
        val nowMillis = System.currentTimeMillis()
        val isoCallFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fun lastCallMillis(lead: LeadEntity): Long = try {
            lead.lastCall?.let { isoCallFmt.parse(it)?.time } ?: 0L
        } catch (pe: Exception) {
            0L
        }
        fun idleDaysOf(lead: LeadEntity): Long {
            val act = maxOf(
                lead.timestamp,
                lead.notesUpdatedAt,
                lead.reminderUpdatedAt,
                lastCallMillis(lead)
            )
            return ((nowMillis - act) / 86_400_000L).coerceAtLeast(0L)
        }

        val sb = StringBuilder()
        sb.append("CRM DATA SNAPSHOT (read-only context about the user's current leads, refreshed for every message. Answer questions from it; it never changes data):\n")
        sb.append("Counts: total clients=").append(active.size)
            .append(", pending=").append(pending)
            .append(", complete=").append(complete)
            .append(", archived=").append(full.size - active.size)
            .append(", drafts=").append(drafts.size)
            .append(", reminders due today=").append(remToday)
            .append(", overdue reminders=").append(remOverdue)
            .append('\n')

        var wCalls = 0
        var wAns = 0
        var wNo = 0
        var wCb = 0
        stats.values.forEach { st ->
            wCalls += st.last7
            wAns += st.answered7
            wNo += st.noAnswer7
            wCb += st.callback7
        }
        val remDoneWeek = active.count {
            (it.reminderStatus == "Completed" || it.reminderStatus == "Dismissed") &&
                it.reminderUpdatedAt >= nowMillis - 7L * 86_400_000L
        }
        sb.append("This week: calls=").append(wCalls)
            .append(" (answered=").append(wAns)
            .append(", no-answer=").append(wNo)
            .append(", callback=").append(wCb)
            .append("), reminders completed=").append(remDoneWeek)
            .append('\n')

        val listed = active.sortedWith(
            compareBy<LeadEntity> { if (it.reminderDate.isNotEmpty()) it.reminderDate else "9999-99-99" }
                .thenByDescending { it.timestamp }
        ).take(25)
        if (listed.isNotEmpty()) {
            sb.append("Active clients (name | phone | status | reminderDate-time | wellness | relation | lastCall | calls | idle):\n")
            listed.forEach { lead ->
                sb.append(lead.name)
                    .append(" | ").append(lead.mobile.ifEmpty { "-" })
                    .append(" | ").append(lead.status)
                    .append(" | ").append(
                        when {
                            lead.reminderDate.isEmpty() -> "-"
                            lead.reminderDate < todayStr && lead.reminderStatus == "Pending" ->
                                (if (lead.reminderTime.isNotEmpty()) {
                                    lead.reminderDate + " " + lead.reminderTime
                                } else lead.reminderDate) + " OVERDUE"
                            lead.reminderTime.isNotEmpty() -> lead.reminderDate + " " + lead.reminderTime
                            else -> lead.reminderDate
                        }
                    )
                if (lead.reminderDate.isNotEmpty() && lead.reminderRepeat != "none") {
                    sb.append(" (repeats ").append(lead.reminderRepeat).append(")")
                }
                val wellness = diseasesCompact(lead.diseases)
                if (wellness.isNotEmpty()) sb.append(" | ").append(wellness)
                if (lead.relation.isNotEmpty()) {
                    sb.append(" | relation=").append(lead.relation)
                    if (lead.otherRelation.isNotEmpty()) {
                        sb.append("(").append(lead.otherRelation).append(")")
                    }
                }
                sb.append(" | lastCall=").append((lead.lastCall ?: "").take(10).ifEmpty { "-" })
                stats[lead.id]?.let { st ->
                    sb.append(" | calls=").append(st.total)
                        .append("(7d:").append(st.last7)
                        .append(" a=").append(st.answered7)
                        .append(" n=").append(st.noAnswer7)
                        .append(" c=").append(st.callback7).append(")")
                }
                val idle = idleDaysOf(lead)
                if (idle >= 10) sb.append(" | idle=").append(idle).append("d")
                sb.append('\n')
            }
            val unlisted = active.size - listed.size
            if (unlisted > 0) {
                sb.append("(+").append(unlisted)
                    .append(" older active clients not listed - ask the user for the name or number to look them up)\n")
            }
        }

        val cold = active
            .filter {
                it.status.equals("Pending", ignoreCase = true) && idleDaysOf(it) >= 15
            }
            .sortedByDescending { idleDaysOf(it) }
            .take(12)
        if (cold.isNotEmpty()) {
            sb.append("COLD clients (pending, no activity for 15+ days, most idle first):\n")
            cold.forEach { lead ->
                sb.append("- ").append(lead.name)
                    .append(" | idle=").append(idleDaysOf(lead)).append("d")
                    .append(" | lastCall=").append((lead.lastCall ?: "").take(10).ifEmpty { "-" })
                    .append(" | phone=").append(lead.mobile.ifEmpty { "-" })
                    .append('\n')
            }
        }

        if (drafts.isNotEmpty()) {
            sb.append("Incomplete drafts (from AI chat, not yet saved as real clients):\n")
            drafts.sortedByDescending { it.timestamp }.take(10).forEach { lead ->
                sb.append("- ").append(lead.name)
                    .append(" | ").append(lead.mobile.ifEmpty { "no phone yet" })
                val wellness = diseasesCompact(lead.diseases)
                if (wellness.isNotEmpty()) sb.append(" | ").append(wellness)
                sb.append('\n')
            }
        }
        return sb.toString()
    }

    private fun diseasesCompact(diseasesJson: String): String {
        if (diseasesJson.isBlank()) return ""
        return try {
            val arr = JSONArray(diseasesJson)
            val items = (0 until arr.length()).map { arr.optString(it, "") }
                .filter { it.isNotBlank() }
                .distinct()
                .take(4)
            items.joinToString(", ").take(60)
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Saves a lead collected through the AI chat (LEAD-COLLECT protocol).
     *
     * The AI never saves on its own: this is only called after the user taps a
     * button on the chat confirmation card. Drafts are device-local and never
     * sync to cloud (see LeadRepository); drafts never schedule alarms either.
     * Full leads reuse the normal insert path with the LOCAL_AI origin.
     *
     * Returns the chat message to show after the save attempt
     * (success, success-with-warning, or error).
     */
    suspend fun saveLeadFromAIChat(action: com.example.ai.chat.lead.LeadAction): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ReleaseFeatureFlags.AI_DISABLED_MESSAGE
        val uid = _currentUidFlow.value
            ?: FirebaseAuth.getInstance().currentUser?.uid
            ?: ""
        if (uid.isBlank()) return "Lead save ke liye pehle login karo."

        val isDraft = action.kind == com.example.ai.chat.lead.LeadAction.Kind.DRAFT
        val name = action.name.trim().ifBlank { "Unknown" }
        val mobile = action.mobile.filter(Char::isDigit)

        if (!isDraft && mobile.length !in 10..15) {
            return "Number sahi nahi lag raha (10-15 digits chahiye). Lead save nahi hua."
        }

        // Drafts do not block a real lead with the same number - the user
        // may be completing one of them right now.
        if (!isDraft && mobile.isNotEmpty() &&
            allLeadsList.value.any { !it.isDraft && it.mobile.filter(Char::isDigit) == mobile }
        ) {
            return "Yeh number pehle se maujood hai, isliye naya lead save nahi hua."
        }

        val diseases = action.diseases
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.getDefault()) }
            .take(5)

        val note = action.note.trim()

        // Reminder: validate strictly before saving. Invalid/past/duplicate
        // reminders are skipped (the lead still saves) with a warning message.
        var reminderDate = ""
        var reminderTime = ""
        var reminderWarning = ""
        var reminderRepeat = "none"
        if (!isDraft && action.reminderDate.isNotBlank()) {
            val canonicalDate = parseStrictYMD(action.reminderDate)
            when {
                canonicalDate == null ->
                    reminderWarning = " Reminder date samajh nahi aayi, isliye alarm set nahi hua."
                else -> {
                    val time = normalizeReminderTime(action.reminderTime)
                    val triggerMillis = reminderTriggerMillis(canonicalDate, time)
                    if (triggerMillis != null && triggerMillis <= System.currentTimeMillis()) {
                        reminderWarning = " Reminder time past me hai, isliye alarm set nahi hua."
                    } else if (leadOperationService.hasDuplicateReminder(
                            null, canonicalDate, time, allLeadsList.value
                        )
                    ) {
                        reminderWarning = " Isi date-time pe doosra reminder pehle se hai, isliye yeh alarm set nahi hua."
                    } else {
                        reminderDate = canonicalDate
                        reminderTime = time
                        reminderRepeat = action.reminderRepeat.ifBlank { "none" }
                    }
                }
            }
        }

        // Draft completion: when this save matches an existing draft (same
        // mobile, or same name when saving a draft without a mobile), reuse
        // that draft's row instead of creating a new one.
        val matchingDraft = when {
            mobile.isNotEmpty() ->
                allLeadsList.value.firstOrNull { it.isDraft && it.mobile.filter(Char::isDigit) == mobile }
            isDraft && name.isNotBlank() ->
                allLeadsList.value.firstOrNull { it.isDraft && it.name.equals(name, ignoreCase = true) }
            else -> null
        }

        val now = System.currentTimeMillis()
        val entity = LeadEntity(
            id = matchingDraft?.id ?: UUID.randomUUID().toString(),
            name = name,
            mobile = mobile,
            diseases = JSONArray(diseases).toString(),
            otherDisease = "",
            relation = "",
            otherRelation = "",
            status = "Pending",
            reminderDate = reminderDate,
            reminderTime = reminderTime,
            reminderNote = if (reminderDate.isNotEmpty()) note else "",
            reminderStatus = "Pending",
            reminderRepeat = reminderRepeat,
            notes = note,
            archived = false,
            lastCall = null,
            timestamp = matchingDraft?.timestamp ?: now,
            notesUpdatedAt = if (note.isNotEmpty()) now else 0L,
            reminderUpdatedAt = if (reminderDate.isNotEmpty()) now else 0L,
            isDraft = isDraft,
            ownerUid = uid
        )

        return try {
            repository.insertLead(entity, com.example.sync.LeadWriteOrigin.LOCAL_AI)

            var message = when {
                isDraft && matchingDraft != null ->
                    "📝 Draft '$name' update ho gaya. Leads tab me 'Drafts' chip se kholo aur complete karo."
                isDraft ->
                    "📝 '$name' Drafts me save ho gaya. Leads tab me 'Drafts' chip se kholo aur complete karo."
                matchingDraft != null ->
                    "✅ Draft '$name' complete ho gaya - ab proper lead ban gaya."
                else ->
                    "✅ Lead '$name' save ho gaya. Leads tab me dikhega."
            }

            if (reminderDate.isNotEmpty()) {
                try {
                    com.example.audio.ReminderScheduler.scheduleReminder(getApplication(), entity)
                    message += " Reminder set hua: ${formatReminderForDisplay(reminderDate, reminderTime)}."
                    if (reminderRepeat != "none") {
                        message += " Ye reminder $reminderRepeat repeat hoga (dismiss karne ke baad agle cycle pe wapas aayega)."
                    }
                } catch (error: Exception) {
                    message += " Reminder alarm set nahi ho saka."
                }
            }

            message + reminderWarning
        } catch (error: Exception) {
            "Lead save nahi ho saka: Please try again."
        }
    }

    /**
     * Applies a status change (Pending/Complete) proposed by the AI chat.
     * Only callable from the chat confirmation card. The lead is matched by
     * mobile first (exact), then by name - ambiguous names are rejected so
     * the AI can ask the user for the phone number.
     *
     * Returns the chat message to show after the update attempt.
     */
    suspend fun updateLeadStatusFromAIChat(action: com.example.ai.chat.lead.LeadAction): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ReleaseFeatureFlags.AI_DISABLED_MESSAGE
        val uid = _currentUidFlow.value
            ?: FirebaseAuth.getInstance().currentUser?.uid
            ?: ""
        if (uid.isBlank()) return "Lead update ke liye pehle login karo."

        val newStatus = if (action.status.equals("Complete", ignoreCase = true)) "Complete" else "Pending"
        val mobile = action.mobile.filter(Char::isDigit)
        val leads = allLeadsList.value.filter { !it.isDraft }

        val nameMatches = if (action.name.isNotBlank()) {
            leads.filter { it.name.equals(action.name, ignoreCase = true) }
        } else {
            emptyList()
        }

        val lead = when {
            mobile.isNotEmpty() -> leads.firstOrNull { it.mobile.filter(Char::isDigit) == mobile }
            nameMatches.size == 1 -> nameMatches.first()
            nameMatches.size > 1 ->
                return "'${action.name}' ke naam se multiple leads hain. Phone number batayein taaki sahi lead update ho."
            else -> null
        }

        if (lead == null) {
            return "Lead nahi mila. Naam ya number dobara check karke try karo."
        }

        val updated = lead.copy(
            status = newStatus,
            reminderStatus = when {
                newStatus == "Complete" -> "Completed"
                lead.reminderDate.isNotEmpty() -> "Pending"
                else -> lead.reminderStatus
            }
        )

        return try {
            repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
            if (newStatus == "Complete") {
                com.example.audio.ReminderScheduler.cancelReminder(getApplication(), updated.ownerUid, updated.id)
            } else if (lead.reminderDate.isNotEmpty()) {
                com.example.audio.ReminderScheduler.scheduleReminder(getApplication(), updated)
            }
            "✅ '${lead.name}' ka status ab $newStatus hai."
        } catch (error: Exception) {
            "Status update nahi ho saka: Please try again."
        }
    }

    /**
     * Matches an AI chat action (UPDATE/ARCHIVE/DELETE/WHATSAPP) to an
     * existing lead: mobile first (exact digits), then a unique exact name.
     * Returns Pair(lead, message) - the message is set when the user must be
     * asked to clarify; Pair(null, "") means no match found.
     */
    private suspend fun findLeadForAI(
        action: com.example.ai.chat.lead.LeadAction,
        includeArchived: Boolean
    ): Pair<LeadEntity?, String> {
        val mobile = action.mobile.filter(Char::isDigit)
        val leads = allLeadsList.value.filter { !it.isDraft && (includeArchived || !it.archived) }

        val nameMatches = if (action.name.isNotBlank()) {
            leads.filter { it.name.equals(action.name, ignoreCase = true) }
        } else {
            emptyList()
        }

        val lead = when {
            mobile.isNotEmpty() -> leads.firstOrNull { it.mobile.filter(Char::isDigit) == mobile }
            nameMatches.size == 1 -> nameMatches.first()
            nameMatches.size > 1 ->
                return Pair(
                    null,
                    "'${action.name}' ke naam se multiple leads hain. Phone number batayein taaki sahi lead par action ho."
                )
            else -> null
        }
        return Pair(lead, "")
    }

    /** Parses the stored diseases JSON array into a clean, de-duplicated list. */
    private fun parseDiseaseList(diseasesJson: String): List<String> {
        if (diseasesJson.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(diseasesJson)
            (0 until arr.length()).map { arr.optString(it, "") }
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.getDefault()) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Applies a change set proposed by the AI chat (LEAD_UPDATE). Called only
     * from the chat confirmation card after the user taps "Update karo".
     * Invalid values (bad number, duplicate number, past/duplicate reminder)
     * are skipped with a warning; the valid ones are still applied.
     * Returns the chat message to show after the update attempt.
     */
    suspend fun updateLeadFromAIChat(action: com.example.ai.chat.lead.LeadAction): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ReleaseFeatureFlags.AI_DISABLED_MESSAGE
        val uid = _currentUidFlow.value
            ?: FirebaseAuth.getInstance().currentUser?.uid
            ?: ""
        if (uid.isBlank()) return "Lead update ke liye pehle login karo."

        val (lead, clarification) = findLeadForAI(action, includeArchived = false)
        if (clarification.isNotEmpty()) return clarification
        if (lead == null) return "Lead nahi mila. Naam ya number dobara check karke try karo."

        var updated = lead
        var reminderChanged = false
        val warnings = mutableListOf<String>()

        // 1) Mobile number change (strict validation + duplicate check).
        val newMobile = action.setMobile.filter(Char::isDigit)
        if (newMobile.isNotEmpty()) {
            when {
                newMobile.length !in 10..15 ->
                    warnings += " Number sahi nahi lag raha (10-15 digits), number waisa hi rakha."
                allLeadsList.value.any {
                    !it.isDraft && it.id != lead.id && it.mobile.filter(Char::isDigit) == newMobile
                } -> warnings += " Yeh number doosre client ka hai, number waisa hi rakha."
                else -> updated = updated.copy(mobile = newMobile)
            }
        }

        // 2) Name change.
        val newName = action.setName.trim()
        if (newName.isNotEmpty()) {
            updated = updated.copy(name = newName)
        }

        // 2b. Relation change: replaces the stored relation and its detail.
        // An empty setOtherRelation clears the old detail, for example when
        // "grand mother" is replaced by "Self".
        val newRelation = action.setRelation.trim()
        if (newRelation.isNotEmpty()) {
            updated = updated.copy(
                relation = newRelation,
                otherRelation = action.setOtherRelation.trim()
            )
        }

        // 3) Append new diseases (skipping ones already present).
        val toAdd = action.addDiseases
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.getDefault()) }
            .filter { candidate ->
                parseDiseaseList(updated.diseases).none { it.equals(candidate, ignoreCase = true) }
            }
        if (toAdd.isNotEmpty()) {
            val merged = (parseDiseaseList(updated.diseases) + toAdd).take(10)
            updated = updated.copy(diseases = JSONArray(merged).toString())
        }

        // 4) Append a note (capped so the stored field never overflows).
        val newNote = action.note.trim()
        if (newNote.isNotEmpty()) {
            val base = updated.notes.trimEnd()
            val appended = if (base.isEmpty()) newNote else "$base\n$newNote"
            updated = updated.copy(notes = appended.take(1000))
        }

        // 5) Reminder: remove it, set/change it (strict validation), or change
        // its repeat pattern. Repeating reminders re-arm on the next cycle.
        val repeatVal = when (action.setReminderRepeat.trim().lowercase(java.util.Locale.ROOT)) {
            "none", "daily", "weekly", "monthly" -> action.setReminderRepeat.trim().lowercase(java.util.Locale.ROOT)
            else -> ""
        }
        if (action.removeReminder) {
            if (lead.reminderDate.isNotEmpty()) {
                updated = updated.copy(
                    reminderDate = "",
                    reminderTime = "",
                    reminderStatus = "Completed",
                    reminderRepeat = "none",
                    reminderUpdatedAt = System.currentTimeMillis()
                )
            }
        } else if (repeatVal.isNotEmpty() && action.setReminderDate.isBlank()) {
            // Only the repeat pattern changed - the next alarm time stays as is.
            if (updated.reminderDate.isNotEmpty() && updated.reminderTime.isNotEmpty()) {
                updated = updated.copy(
                    reminderRepeat = repeatVal,
                    reminderUpdatedAt = System.currentTimeMillis()
                )
            } else {
                warnings += " Is lead ka reminder set nahi hai, pehle date-time do."
            }
        } else if (action.setReminderDate.isNotBlank()) {
            val canonicalDate = parseStrictYMD(action.setReminderDate)
            when {
                canonicalDate == null ->
                    warnings += " Reminder date samajh nahi aayi, reminder waisa hi rakha."
                else -> {
                    val time = normalizeReminderTime(action.setReminderTime.ifBlank { lead.reminderTime })
                    val triggerMillis = reminderTriggerMillis(canonicalDate, time)
                    if (triggerMillis != null && triggerMillis <= System.currentTimeMillis()) {
                        warnings += " Reminder time past me hai, reminder waisa hi rakha."
                    } else if (leadOperationService.hasDuplicateReminder(
                            lead.id, canonicalDate, time, allLeadsList.value
                        )
                    ) {
                        warnings += " Isi date-time pe doosra reminder pehle se hai, reminder waisa hi rakha."
                    } else {
                        updated = updated.copy(
                            reminderDate = canonicalDate,
                            reminderTime = time,
                            reminderStatus = "Pending",
                            reminderRepeat = repeatVal.ifBlank { updated.reminderRepeat },
                            reminderUpdatedAt = System.currentTimeMillis()
                        )
                        reminderChanged = true
                    }
                }
            }
        }

        // 6) Call log from chat ("Rahul ko call kar diya, baat ho gayi"):
        // a history entry plus a fresh lastCall summary. The note the model
        // carries is stored in the log as well as in the lead notes.
        val callOutcome = when (action.logCallOutcome.trim().lowercase(java.util.Locale.ROOT).replace(' ', '_')) {
            "answered", "no_answer", "callback" ->
                action.logCallOutcome.trim().lowercase(java.util.Locale.ROOT).replace(' ', '_')
            else -> ""
        }
        if (callOutcome.isNotEmpty()) {
            updated = updated.copy(lastCall = currentIsoUtcCallStamp())
        }

        if (updated == lead) {
            // Nothing valid was applied - report the warnings (or say so).
            return if (warnings.isNotEmpty()) warnings.joinToString(" ")
            else "Koi change nahi mila apply karne ke liye."
        }

        return try {
            repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
            if (updated.reminderDate.isEmpty() && lead.reminderDate.isNotEmpty()) {
                com.example.audio.ReminderScheduler.cancelReminder(
                    getApplication(), updated.ownerUid, updated.id
                )
            } else if (reminderChanged) {
                com.example.audio.ReminderScheduler.scheduleReminder(getApplication(), updated)
            }
            var callLogged = false
            if (callOutcome.isNotEmpty()) {
                try {
                    val logUid = updated.ownerUid.ifBlank { uid }
                    if (logUid.isNotBlank()) {
                        AppDatabase.getDatabase(getApplication()).callLogDao.insert(
                            com.example.data.database.CallLogEntity(
                                ownerUid = logUid,
                                id = java.util.UUID.randomUUID().toString(),
                                leadId = updated.id,
                                callTime = updated.lastCall ?: currentIsoUtcCallStamp(),
                                outcome = callOutcome,
                                note = action.note.trim().take(200)
                            )
                        )
                        callLogged = true
                    }
                } catch (e: Exception) {
                    com.example.util.SafeDiagnostics.e("CRMViewModel", "AI call log insert failed", e)
                }
            }
            "✅ '${updated.name}' update ho gaya." +
                (if (callOutcome.isNotEmpty()) if (callLogged) " Call history me bhi log ho gayi." else "" else "") +
                warnings.joinToString(" ")
        } catch (error: Exception) {
            "Update nahi ho saka: Please try again."
        }
    }

    /** Days since the lead's last real activity (call, note, reminder or creation). */
    private fun leadIdleDays(lead: LeadEntity): Long {
        val callMillis = try {
            lead.lastCall?.let {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).parse(it)?.time
            } ?: 0L
        } catch (pe: Exception) {
            0L
        }
        val act = maxOf(lead.timestamp, lead.notesUpdatedAt, lead.reminderUpdatedAt, callMillis)
        return ((System.currentTimeMillis() - act) / 86_400_000L).coerceAtLeast(0L)
    }

    /**
     * Applies one change (reminder / archive / complete) to every ACTIVE lead
     * matching the LEAD_BULK filters. Runs only after the user taps the bulk
     * card; at most 25 leads per action so a misread request can't sweep the
     * whole database. Per-lead failures are counted and reported, never thrown.
     */
    suspend fun applyBulkFromAIChat(
        action: com.example.ai.chat.lead.LeadAction
    ): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ReleaseFeatureFlags.AI_DISABLED_MESSAGE
        val uid = _currentUidFlow.value
            ?: FirebaseAuth.getInstance().currentUser?.uid
            ?: ""
        if (uid.isBlank()) return "Bulk change ke liye pehle login karo."

        val todayStr = getSystemTodayDateStr()

        // Validate the reminder target once for the whole batch.
        val bulkDate: String
        val bulkTime: String
        val bulkRepeat: String
        if (action.bulkOp == "setReminder") {
            val parsed = parseStrictYMD(action.setReminderDate)
            if (parsed == null) return "Bulk reminder: date samajh nahi aayi (yyyy-MM-dd chahiye tha)."
            val time = normalizeReminderTime(action.setReminderTime)
            val trigger = reminderTriggerMillis(parsed, time)
            if (trigger == null || trigger <= System.currentTimeMillis()) {
                return "Bulk reminder: time past me hai, kuch nahi kiya."
            }
            bulkDate = parsed
            bulkTime = time
            bulkRepeat = action.setReminderRepeat.ifBlank { "" }
        } else {
            bulkDate = ""
            bulkTime = ""
            bulkRepeat = ""
        }

        var targets = allLeadsList.value.filter { !it.isDraft && !it.archived }
        if (action.bulkNames.isNotEmpty()) {
            val wanted = action.bulkNames.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (wanted.isEmpty()) return "Bulk: naam samajh nahi aaye."
            targets = targets.filter { lead -> wanted.any { it == lead.name.trim().lowercase() } }
        }
        if (action.bulkPendingOnly && action.bulkNames.isEmpty()) {
            targets = targets.filter { it.status.equals("Pending", ignoreCase = true) }
        }
        if (action.bulkOverdueOnly) {
            targets = targets.filter {
                it.reminderDate.isNotEmpty() && it.reminderDate < todayStr && it.reminderStatus == "Pending"
            }
        }
        if (action.bulkIdleDays > 0) {
            targets = targets.filter { leadIdleDays(it) >= action.bulkIdleDays }
        }
        if (targets.isEmpty()) return "Koi lead in conditions se match nahi hua; kuch nahi kiya."

        val batch = targets.sortedByDescending { leadIdleDays(it) }.take(25)
        val notApplied = targets.size - batch.size
        var done = 0
        var failed = 0

        for (lead in batch) {
            try {
                when (action.bulkOp) {
                    "setReminder" -> {
                        val updated = lead.copy(
                            reminderDate = bulkDate,
                            reminderTime = bulkTime,
                            reminderStatus = "Pending",
                            reminderRepeat = if (lead.reminderDate.isNotEmpty() && bulkRepeat.isEmpty()) {
                                lead.reminderRepeat
                            } else {
                                bulkRepeat.ifEmpty { "none" }
                            },
                            reminderUpdatedAt = System.currentTimeMillis()
                        )
                        repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
                        com.example.audio.ReminderScheduler.scheduleReminder(getApplication(), updated)
                    }
                    "archive" -> {
                        val updated = lead.copy(archived = true)
                        repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
                        com.example.audio.ReminderScheduler.cancelReminder(getApplication(), lead.ownerUid, lead.id)
                    }
                    "complete" -> {
                        if (lead.status.equals("Complete", ignoreCase = true)) {
                            failed++
                            continue
                        }
                        val updated = lead.copy(status = "Complete", reminderStatus = "Completed")
                        repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
                        com.example.audio.ReminderScheduler.cancelReminder(getApplication(), lead.ownerUid, lead.id)
                    }
                    else -> return "Bulk: unknown op '${action.bulkOp}'."
                }
                done++
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Bulk apply failed for a lead", e)
                failed++
            }
        }

        if (action.bulkOp == "setReminder" && done > 0) {
            triggerExactAlarmPrompt()
        }

        val opText = when (action.bulkOp) {
            "setReminder" -> "reminder $bulkDate ${if (bulkTime.isNotEmpty()) bulkTime else ""}".trim() +
                (if (bulkRepeat.isNotEmpty()) " (har $bulkRepeat)" else "")
            "archive" -> "archive"
            else -> "complete"
        }
        val names = batch.take(6).joinToString(", ") { it.name } +
            (if (batch.size > 6) " +${batch.size - 6} aur" else "")
        val sb = StringBuilder("✅ Bulk '$opText' - $done lead(s) pe apply hua: $names.")
        if (notApplied > 0) sb.append(" Limit ki wajah se $notApplied match skip hue (dobara bolo to agli batch pe laga dunga).")
        if (failed > 0) sb.append(" $failed lead(s) pe apply nahi ho saka.")
        if (action.bulkOp == "archive") sb.append(" Leads tab ke Archived chip se wapas bhi la sakte ho.")
        return sb.toString()
    }

    /**
     * Moves a lead to Archived (soft delete) - the direct LEAD_ARCHIVE action,
     * which runs without a confirmation card by design. The alarm is
     * cancelled; the lead keeps all its fields and can be restored from the
     * Archived chip in the Leads tab.
     */
    suspend fun archiveLeadFromAIChat(action: com.example.ai.chat.lead.LeadAction): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ReleaseFeatureFlags.AI_DISABLED_MESSAGE
        val uid = _currentUidFlow.value
            ?: FirebaseAuth.getInstance().currentUser?.uid
            ?: ""
        if (uid.isBlank()) return "Lead archive karne ke liye pehle login karo."

        val (lead, clarification) = findLeadForAI(action, includeArchived = false)
        if (clarification.isNotEmpty()) return clarification
        if (lead == null) {
            // Not found among active leads - it may already be archived.
            val mobile = action.mobile.filter(Char::isDigit)
            val alreadyArchived = allLeadsList.value.firstOrNull {
                it.archived && !it.isDraft &&
                    (
                        (mobile.isNotEmpty() && it.mobile.filter(Char::isDigit) == mobile) ||
                            (action.name.isNotBlank() && it.name.equals(action.name, ignoreCase = true))
                        )
            }
            return if (alreadyArchived != null) {
                "'${alreadyArchived.name}' pehle se archived me hai. Wapas chahiye ho to Leads tab me Archived chip se restore karo."
            } else {
                "Lead nahi mila. Naam ya number dobara check karke try karo."
            }
        }

        return try {
            val updated = lead.copy(archived = true)
            repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
            com.example.audio.ReminderScheduler.cancelReminder(
                getApplication(), updated.ownerUid, updated.id
            )
            "📦 '${lead.name}' archived me chala gaya. Permanent delete sirf 'archived se bhi delete karo' se hoga; wapas chahiye ho to Leads tab me Archived chip se restore karo."
        } catch (error: Exception) {
            "Archive nahi ho saka: Please try again."
        }
    }

    /**
     * Permanently deletes a lead proposed by the AI chat (LEAD_DELETE), shown
     * in the chat only as a light confirmation. Safety guard: if the matched
     * lead is NOT archived, it is archived instead (soft delete), so a
     * permanent deletion through chat can never touch a live lead.
     */
    suspend fun deleteLeadFromAIChat(action: com.example.ai.chat.lead.LeadAction): String {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return ReleaseFeatureFlags.AI_DISABLED_MESSAGE
        val uid = _currentUidFlow.value
            ?: FirebaseAuth.getInstance().currentUser?.uid
            ?: ""
        if (uid.isBlank()) return "Lead delete karne ke liye pehle login karo."

        val (lead, clarification) = findLeadForAI(action, includeArchived = true)
        if (clarification.isNotEmpty()) return clarification
        if (lead == null) {
            return "Lead nahi mila (active aur archived dono me). Naam ya number dobara check karke try karo."
        }

        if (!lead.archived) {
            // Guard: chat never permanently deletes a live lead - archive it.
            return try {
                val updated = lead.copy(archived = true)
                repository.insertLead(updated, com.example.sync.LeadWriteOrigin.LOCAL_AI)
                com.example.audio.ReminderScheduler.cancelReminder(
                    getApplication(), updated.ownerUid, updated.id
                )
                "📦 '$(lead.name)' abhi archived nahi tha, isliye permanent delete ki jagah archived kar diya. Wapas chahiye ho to Leads tab me Archived chip se restore karo."
            } catch (error: Exception) {
                "Archive nahi ho saka: Please try again."
            }
        }

        return try {
            repository.deleteLeadById(lead.id, lead.ownerUid.ifBlank { uid })
            com.example.audio.ReminderScheduler.cancelReminder(
                getApplication(), lead.ownerUid, lead.id
            )
            if (ringingLead.value?.id == lead.id) {
                dismissActiveAlarm()
            }
            "🗑️ '${lead.name}' hamesha ke liye delete ho gaya."
        } catch (error: Exception) {
            "Delete nahi ho saka: Please try again."
        }
    }

    /**
     * Opens WhatsApp for the lead's number - the direct LEAD_WHATSAPP action,
     * which runs without a confirmation card by design. 10-digit numbers get
     * the Indian country code; other lengths (11-15 digits) are used as-is.
     */
    fun openWhatsAppForLeadFromAIChat(action: com.example.ai.chat.lead.LeadAction) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val mobile = action.mobile.filter(Char::isDigit).take(15)
        if (mobile.length < 10) {
            android.widget.Toast.makeText(
                getApplication(),
                "WhatsApp ke liye number nahi mila",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        val withCountryCode = if (mobile.length == 10) "91$mobile" else mobile
        try {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://wa.me/$withCountryCode")
            )
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        } catch (error: Exception) {
            // WhatsApp not installed - at least show the number.
            android.widget.Toast.makeText(
                getApplication(),
                "WhatsApp khol nahi saka. Number: $withCountryCode",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    /** Strict yyyy-MM-dd parse; returns the canonical date string or null. */
    private fun parseStrictYMD(value: String): String? {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        val position = java.text.ParsePosition(0)
        val parsed = formatter.parse(value, position) ?: return null
        if (position.index != value.length) return null
        return formatter.format(parsed)
    }

    /** Accepts HH:mm (24h); falls back to 09:00 when missing or invalid. */
    private fun normalizeReminderTime(value: String): String {
        val clean = value.trim()
        if (
            clean.length == 5 &&
            clean[2] == ':' &&
            clean.substring(0, 2).all(Char::isDigit) &&
            clean.substring(3).all(Char::isDigit)
        ) {
            val hour = clean.substring(0, 2).toInt()
            val minute = clean.substring(3).toInt()
            if (hour in 0..23 && minute in 0..59) return clean
        }
        return "09:00"
    }

    private fun reminderTriggerMillis(date: String, time: String): Long? {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
        return try {
            formatter.parse("$date $time")?.time
        } catch (e: Exception) {
            null
        }
    }

    private fun formatReminderForDisplay(date: String, time: String): String {
        val pretty = try {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
            if (parsed != null) SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(parsed) else date
        } catch (e: Exception) {
            date
        }
        return if (time.isNotEmpty()) "$pretty, $time" else pretty
    }

    fun deleteLead(lead: LeadEntity) {
        val uid = _currentUidFlow.value ?: FirebaseAuth.getInstance().currentUser?.uid ?: lead.ownerUid
        if (uid.isBlank() || (lead.ownerUid.isNotBlank() && lead.ownerUid != uid)) return
        viewModelScope.launch {
            try {
                repository.deleteLeadById(lead.id, uid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Lead deletion failed; history preserved", e)
                return@launch
            }
            ReminderScheduler.cancelReminder(getApplication(), uid, lead.id)
            if (ringingLead.value?.id == lead.id) {
                dismissActiveAlarm()
            }
        }
    }

    fun toggleArchive(lead: LeadEntity) {
        viewModelScope.launch {
            val updated = lead.copy(archived = !lead.archived)
            repository.insertLead(updated)
            if (updated.archived) {
                ReminderScheduler.cancelReminder(getApplication(), updated.ownerUid, updated.id)
            } else {
                ReminderScheduler.scheduleReminder(getApplication(), updated)
            }
        }
    }

    fun markCallInitiated(lead: LeadEntity) {
        viewModelScope.launch {
            val updated = lead.copy(lastCall = currentIsoUtcCallStamp())
            repository.insertLead(updated)
        }
    }

    /** Shared ISO format for call timestamps (kept identical to lastCall). */
    private fun currentIsoUtcCallStamp(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(Date())

    /**
     * Stores a manual call-log entry for the lead (device-local history) and
     * refreshes the synced `lastCall` summary. Silently ignores a "skip"
     * (empty outcome) so the caller can always call this after dialing.
     */
    fun logCall(lead: LeadEntity, outcome: String, note: String, onLogged: (() -> Unit)? = null) {
        val normalized = com.example.data.database.CallOutcomes.normalize(outcome) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getDatabase(getApplication())
                val uid = lead.ownerUid.ifBlank {
                    com.example.data.ActiveAccountStore.getActiveUid(getApplication())
                }
                if (uid.isBlank()) return@launch
                val iso = currentIsoUtcCallStamp()
                db.callLogDao.insert(
                    com.example.data.database.CallLogEntity(
                        ownerUid = uid,
                        id = java.util.UUID.randomUUID().toString(),
                        leadId = lead.id,
                        callTime = iso,
                        outcome = normalized,
                        note = note.trim().take(200)
                    )
                )
                if (lead.lastCall == null || lead.lastCall!! < iso) {
                    repository.insertLead(lead.copy(lastCall = iso))
                }
                onLogged?.invoke()
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Call log operation failed", e)
            }
        }
    }

    /** Newest-first call history of one lead (max 50) for the profile screen. */
    suspend fun loadCallLogs(leadId: String): List<com.example.data.database.CallLogEntity> {
        return try {
            val uid = _currentUidFlow.value
                ?: FirebaseAuth.getInstance().currentUser?.uid
                ?: ""
            if (uid.isBlank()) return emptyList()
            AppDatabase.getDatabase(getApplication()).callLogDao.getLogsForLead(uid, leadId)
        } catch (e: Exception) {
            com.example.util.SafeDiagnostics.e("CRMViewModel", "loadCallLogs failed", e)
            emptyList()
        }
    }

    fun reactivateReminder(leadId: String, newDate: String, newTime: String): Boolean {
        com.example.util.SafeDiagnostics.d("DUPLICATE_REMINDER_CHECK", "Checking duplicate reminder")
        if (hasDuplicateReminder(leadId, newDate, newTime)) {
            com.example.util.SafeDiagnostics.d("DUPLICATE_REMINDER_BLOCKED", "Reactivation blocked due to duplicate reminder")
            return false
        }
        com.example.util.SafeDiagnostics.d("DUPLICATE_REMINDER_ALLOWED", "Reactivation allowed; no blocking duplicate reminder")

        viewModelScope.launch {
            val list = allLeadsList.value
            val item = list.find { it.id == leadId }
            if (item != null) {
                val updated = item.copy(
                    reminderDate = newDate,
                    reminderTime = newTime,
                    reminderStatus = "Pending",
                    status = "Pending"
                )
                triggeredOverdueIds.remove(leadId)
                repository.insertLead(updated)
                ReminderScheduler.scheduleReminder(getApplication(), updated)
            }
        }
        return true
    }

    fun resetAllData(onResult: ((Boolean, String) -> Unit)? = null) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid.isNullOrBlank()) {
            onResult?.invoke(false, getApplication<Application>().getString(R.string.backup_error_account))
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (blocked, userLeads) = database.withTransaction {
                    require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                    val pendingOutboxCount = database.syncDao.getUnsyncedOutboxCount(uid)
                    val unresolvedConflictCount = database.syncDao.countUnresolvedConflicts(uid)
                    val pendingMetadataItems = database.leadSyncMetadataDao.getPendingSyncItems(uid)
                    if (pendingOutboxCount > 0 || unresolvedConflictCount > 0 || pendingMetadataItems.isNotEmpty()) return@withTransaction true to emptyList<LeadEntity>()
                    val leads = repository.getAllLeadsList(uid)
                    database.callLogDao.deleteForOwner(uid)
                    database.aiChatDao.clearMessagesForUser(uid)
                    database.aiChatDao.clearSessionsForUser(uid)
                    database.leadDao.clearLeadsForUser(uid)
                    require(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Account changed" }
                    false to leads
                }
                if (blocked) {
                    withContext(Dispatchers.Main) {
                        onResult?.invoke(false, getApplication<Application>().getString(if (FirebaseAuth.getInstance().currentUser?.uid == uid) R.string.settings_local_pending else R.string.backup_error_account))
                    }
                    return@launch
                }
                userLeads.forEach { ReminderScheduler.cancelReminder(getApplication(), uid, it.id) }
                withContext(Dispatchers.Main) {
                    if (FirebaseAuth.getInstance().currentUser?.uid == uid) {
                        dismissActiveAlarm()
                        triggeredOverdueIds.clear()
                        setActiveSession(null)
                        onResult?.invoke(true, getApplication<Application>().getString(R.string.settings_local_reset_success))
                    } else onResult?.invoke(false, getApplication<Application>().getString(R.string.backup_error_account))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Local cleanup failed", e)
                withContext(Dispatchers.Main) { onResult?.invoke(false, getApplication<Application>().getString(R.string.settings_local_reset_failed)) }
            }
        }
    }

    /* --- THEME CONTROLLER --- */

    fun toggleTheme(enabled: Boolean) {
        isDarkMode.value = enabled
        sharedPrefs.edit().putBoolean("lifefresh_theme", enabled).apply()
    }

    /* --- ALARM ENGINE CONTROLLER --- */

    fun setAlarmUseCustom(useCustom: Boolean) {
        alarmUseCustom.value = useCustom
        sharedPrefs.edit().putBoolean("alarm_use_custom", useCustom).apply()
        stopAlarmAndTesting()
    }

    fun setAlarmSound(sound: String) {
        alarmSound.value = sound
        sharedPrefs.edit().putString("alarm_sound", sound).apply()
    }

    fun setAlarmVolume(volume: String) {
        alarmVolume.value = volume
        sharedPrefs.edit().putString("alarm_volume", volume).apply()
    }

    fun setReminderRingMode(mode: String) {
        reminderRingMode.value = mode
        sharedPrefs.edit().putString("reminder_ring_mode", mode).apply()
    }

    fun updateExactAlarmStatus() {
        com.example.util.SafeDiagnostics.d("EXACT_ALARM_CHECK", "Checking exact alarm permission status")
        val isGranted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val alarmManager = getApplication<Application>().getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager
            alarmManager?.canScheduleExactAlarms() == true
        } else {
            true
        }
        isExactAlarmGrantedState.value = isGranted
        if (isGranted) {
            com.example.util.SafeDiagnostics.d("EXACT_ALARM_GRANTED", "Exact alarm permission is granted")
        } else {
            com.example.util.SafeDiagnostics.d("EXACT_ALARM_DENIED", "Exact alarm permission is denied")
        }
        com.example.util.SafeDiagnostics.d("EXACT_ALARM_STATUS_UPDATED", "Exact alarm permission status updated")
    }

    fun triggerExactAlarmPrompt() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            updateExactAlarmStatus()
            if (!isExactAlarmGrantedState.value) {
                showExactAlarmPrompt.value = true
            }
        }
    }

    fun dismissExactAlarmPrompt() {
        showExactAlarmPrompt.value = false
    }

    fun registerCustomAudioFile(context: Context, uri: Uri): Boolean {
        // Copy audio file safely to Sandbox to guarantee proper offline plays!
        return try {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            var name = "custom_alarm.wav"
            cursor?.use {
                if (it.moveToFirst()) {
                    val nameIndex = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        name = it.getString(nameIndex)
                    }
                }
            }

            val sandboxFile = File(context.filesDir, "custom_alarm.audio")
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val outputStream: OutputStream = sandboxFile.outputStream()
            
            inputStream?.use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                }
            }

            customAudioFilename.value = name
            sharedPrefs.edit()
                .putString("alarm_custom_filename", name)
                .putString("alarm_custom_path", sandboxFile.absolutePath)
                .apply()
            true
        } catch (e: Exception) {
            com.example.util.SafeDiagnostics.e("CRMViewModel", "Operation failed", e)
            false
        }
    }

    fun removeCustomAudio(context: Context) {
        val sandboxFile = File(context.filesDir, "custom_alarm.audio")
        if (sandboxFile.exists()) {
            sandboxFile.delete()
        }
        customAudioFilename.value = "No file selected"
        sharedPrefs.edit()
            .remove("alarm_custom_filename")
            .remove("alarm_custom_path")
            .apply()
        stopAlarmAndTesting()
    }

    fun playAlarmSound(soundName: String, volumeLevel: String, loop: Boolean) {
        com.example.util.SafeDiagnostics.d("CRMViewModel", "playAlarmSound called: soundName=$soundName, volumeLevel=$volumeLevel, loop=$loop")
        stopAlarmSound()

        val assetName = com.example.audio.AlarmSoundResolver.getSoundAssetPath(soundName)

        try {
            val fd = getApplication<Application>().assets.openFd(assetName)
            customMediaPlayer = android.media.MediaPlayer().apply {
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                fd.close()

                setAudioStreamType(AudioManager.STREAM_MUSIC)
                isLooping = loop
                val volumeFactor = com.example.audio.AlarmSoundResolver.getVolumeFactor(volumeLevel)
                setVolume(volumeFactor, volumeFactor)
                prepare()
                start()
            }
            com.example.util.SafeDiagnostics.d("CRMViewModel", "MediaPlayer playing asset ringtone: $assetName")
        } catch (e: Exception) {
            com.example.util.SafeDiagnostics.e("CRMViewModel", "Failed to play asset ringtone: $assetName, falling back to legacy synthesizers.", e)
            try {
                AlarmSynthesizer.playAlarmSound(soundName, volumeLevel, loop)
            } catch (ex: Exception) {
                com.example.util.SafeDiagnostics.e("CRMViewModel", "Legacy synthesizer fallback failed too", ex)
            }
        }
    }

    fun stopAlarmSound() {
        com.example.util.SafeDiagnostics.d("CRMViewModel", "stopAlarmSound called")
        try {
            AlarmSynthesizer.stopAlarmSound()
        } catch (e: Exception) {
            com.example.util.SafeDiagnostics.e("CRMViewModel", "Error stopping alarm sound", e)
        }

        try {
            customMediaPlayer?.stop()
            customMediaPlayer?.release()
        } catch (e: Exception) {}
        customMediaPlayer = null

        try {
            com.example.audio.ReminderScheduler.stopRingingSound()
        } catch (e: Exception) {}
    }

    fun toggleTestAlarm(context: Context) {
        if (isTestingAlarm.value) {
            stopAlarmAndTesting()
        } else {
            isTestingAlarm.value = true
            triggerSoundOutput(context, isLoop = true)
        }
    }

    private fun stopAlarmAndTesting() {
        isTestingAlarm.value = false
        stopAlarmSound()
        try {
            com.example.audio.AlarmService.stopService(getApplication())
        } catch (e: Exception) {
            com.example.util.SafeDiagnostics.e("CRMViewModel", "Failed to stop AlarmService in stopAlarmAndTesting", e)
        }
    }

    private var customMediaPlayer: android.media.MediaPlayer? = null

    private fun triggerSoundOutput(context: Context, isLoop: Boolean) {
        com.example.util.SafeDiagnostics.d("CRMViewModel", "triggerSoundOutput: useCustom=${alarmUseCustom.value}, isLoop=$isLoop")
        if (alarmUseCustom.value) {
            val customPath = sharedPrefs.getString("alarm_custom_path", null)
            if (customPath != null && File(customPath).exists()) {
                try {
                    customMediaPlayer?.stop()
                    customMediaPlayer?.release()
                } catch (e: Exception) {}

                try {
                    customMediaPlayer = android.media.MediaPlayer().apply {
                        setDataSource(customPath)
                        setAudioStreamType(AudioManager.STREAM_MUSIC)
                        isLooping = isLoop
                        val volumeFactor = AlarmSynthesizer.getVolumeFactor(alarmVolume.value)
                        setVolume(volumeFactor, volumeFactor)
                        prepare()
                        start()
                    }
                    com.example.util.SafeDiagnostics.d("CRMViewModel", "MediaPlayer playing custom sound")
                } catch (e: Exception) {
                    com.example.util.SafeDiagnostics.e("CRMViewModel", "MediaPlayer failed playing custom audio, falling back.", e)
                    // Fall back to synthesizers if media player fails to load file structures
                    playAlarmSound(alarmSound.value, alarmVolume.value, isLoop)
                }
            } else {
                com.example.util.SafeDiagnostics.w("CRMViewModel", "Custom file path missing, falling back to synthesizers.")
                // Fall back if file missing
                playAlarmSound(alarmSound.value, alarmVolume.value, isLoop)
            }
        } else {
            playAlarmSound(alarmSound.value, alarmVolume.value, isLoop)
        }
    }

    /* --- IN-APP ACTIVE ALARM SCHEDULING ENGINE --- */

    fun snoozeActiveAlarm(minutes: Int) {
        val lead = ringingLead.value ?: return
        stopAlarmAndTesting()

        viewModelScope.launch {
            val calendar = Calendar.getInstance()
            calendar.add(Calendar.MINUTE, minutes)

            val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val sdfTime = SimpleDateFormat("HH:mm", Locale.US)

            val snoozeDate = sdfDate.format(calendar.time)
            val snoozeTime = sdfTime.format(calendar.time)

            val updated = lead.copy(
                reminderDate = snoozeDate,
                reminderTime = snoozeTime,
                reminderStatus = "Pending"
            )
            triggeredOverdueIds.remove(lead.id)
            repository.insertLead(updated)
            ReminderScheduler.scheduleReminder(getApplication(), updated)
            ringingLead.value = null
        }
    }

    fun dismissActiveAlarm() {
        val lead = ringingLead.value ?: return
        stopAlarmAndTesting()

        viewModelScope.launch {
            // Repeating reminders move to the next cycle and stay Pending;
            // one-shot reminders simply become Dismissed (kept in sync with
            // the notification Dismiss path in AlarmReceiver).
            val next = ReminderScheduler.nextRepeatOccurrence(
                lead.reminderDate, lead.reminderTime, lead.reminderRepeat
            )
            val updated = if (next != null) {
                lead.copy(
                    reminderDate = next.first,
                    reminderTime = next.second,
                    reminderStatus = "Pending",
                    reminderUpdatedAt = System.currentTimeMillis()
                )
            } else {
                lead.copy(reminderStatus = "Dismissed")
            }
            repository.insertLead(updated)
            ReminderScheduler.scheduleReminder(getApplication(), updated)
            ringingLead.value = null
        }
    }

    fun markActiveAlarmComplete() {
        val lead = ringingLead.value ?: return
        stopAlarmAndTesting()

        viewModelScope.launch {
            val updated = lead.copy(
                status = "Complete",
                reminderStatus = "Completed"
            )
            repository.insertLead(updated)
            ReminderScheduler.scheduleReminder(getApplication(), updated)
            ringingLead.value = null
        }
    }

    fun closeActiveAlarmPopupOnly() {
        stopAlarmAndTesting()
        ringingLead.value = null
    }

    /* --- HELPERS & COMPILATION --- */

    fun getSystemTodayDateStr(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    fun getReminderCategory(lead: LeadEntity, todayStr: String): String? {
        if (lead.reminderDate.isEmpty()) return null
        return if (lead.reminderDate == todayStr) {
            if (lead.reminderTime.isNotEmpty()) {
                val currentTimeStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                if (lead.reminderTime < currentTimeStr) {
                    "overdue"
                } else {
                    "today"
                }
            } else {
                "today"
            }
        } else if (lead.reminderDate < todayStr) {
            "overdue"
        } else {
            "upcoming"
        }
    }

    override fun onCleared() {
        super.onCleared()
        reminderCheckJob?.cancel()
        stopAlarmAndTesting()
    }

    /* --- BACKUP STRATEGY: PARSING JSON NATIVELY --- */

    private val localBackupService = com.example.data.backup.LocalBackupService(database, repository, {
        FirebaseAuth.getInstance().currentUser?.uid
    })

    suspend fun exportBackupJson(expectedOwnerUid: String? = null): String {
        val owner = FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw com.example.data.backup.BackupException(com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        if (expectedOwnerUid != null && expectedOwnerUid != owner) throw com.example.data.backup.BackupException(com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        val data = localBackupService.export(owner)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (FirebaseAuth.getInstance().currentUser?.uid != owner) throw com.example.data.backup.BackupException(com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        return data
    }

    suspend fun importLeadsFromJson(jsonString: String, expectedOwnerUid: String? = null): com.example.data.backup.LocalBackupService.Result {
        val owner = FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return com.example.data.backup.LocalBackupService.Result(error = com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        if (expectedOwnerUid != null && expectedOwnerUid != owner) return com.example.data.backup.LocalBackupService.Result(error = com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        val result = localBackupService.import(owner, jsonString)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (result.success && FirebaseAuth.getInstance().currentUser?.uid != owner) return result.copy(error = com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        if (result.success && result.importedLeads.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                if (FirebaseAuth.getInstance().currentUser?.uid != owner) return@withContext
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                try { ReminderScheduler.rescheduleAllReminders(getApplication(), result.importedLeads) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { /* Import committed; reminder recovery remains available. */ }
                if (result.importedLeads.any { !it.isDraft } && FirebaseAuth.getInstance().currentUser?.uid == owner) {
                    try {
                        if (com.example.sync.SyncPreferences(getApplication()).isAutomaticSyncEnabled()) {
                            com.example.sync.SyncScheduler.enqueueMutationSync(getApplication(), owner)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { /* The outbox remains available for a later sync. */ }
                }
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (FirebaseAuth.getInstance().currentUser?.uid != owner) return result.copy(error = com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        }
        return result
    }

    suspend fun importBackupJson(jsonString: String, expectedOwnerUid: String? = null): com.example.data.backup.LocalBackupService.Result = importLeadsFromJson(jsonString, expectedOwnerUid)

}
