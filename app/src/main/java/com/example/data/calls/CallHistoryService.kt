package com.example.data.calls

import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.database.CallLogEntity
import com.example.data.database.CallOutcomes
import com.example.data.repository.LeadRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.UUID

/** Manual call history and its synced summary are committed together against the current lead. */
class CallHistoryService(
    private val database: AppDatabase,
    private val repository: LeadRepository,
    private val activeOwner: () -> String?,
    private val scheduleSync: (String) -> Unit = {},
    private val now: () -> Long = { System.currentTimeMillis() },
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    suspend fun markInitiated(ownerUid: String, leadId: String): Boolean = write(ownerUid, leadId, null, "")

    suspend fun log(ownerUid: String, leadId: String, outcome: String, note: String): Boolean {
        val normalized = CallOutcomes.normalize(outcome) ?: return false
        return write(ownerUid, leadId, normalized, note)
    }

    private suspend fun write(ownerUid: String, leadId: String, outcome: String?, note: String): Boolean = withContext(Dispatchers.IO) {
        if (ownerUid.isBlank() || leadId.isBlank() || activeOwner() != ownerUid) return@withContext false
        currentCoroutineContext().ensureActive()
        var sync = false
        try {
            val committed = database.withTransaction {
                if (activeOwner() != ownerUid) throw OwnerChanged()
                val lead = database.leadDao.getLeadById(leadId, ownerUid) ?: return@withTransaction false
                val timestamp = CallTimestamp.format(now())
                if (outcome != null) {
                    database.callLogDao.insert(CallLogEntity(ownerUid, newId(), leadId, timestamp, outcome, note.trim().take(200)))
                }
                val history = database.callLogDao.getLogsForLead(ownerUid, leadId)
                val latest = history.firstOrNull { CallTimestamp.parse(it.callTime) != null }?.callTime
                val summary = CallTimestamp.newer(CallTimestamp.newer(lead.lastCall, latest), timestamp)
                if (summary != lead.lastCall) {
                    repository.insertLead(lead.copy(lastCall = summary), scheduleSync = false)
                    sync = !lead.isDraft
                }
                if (activeOwner() != ownerUid) throw OwnerChanged()
                currentCoroutineContext().ensureActive()
                true
            }
            if (committed && sync && activeOwner() == ownerUid) {
                // WorkManager is deliberately outside the Room transaction; failure does not undo a committed call.
                try { scheduleSync(ownerUid) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
            }
            committed
        } catch (_: OwnerChanged) {
            false
        }
    }

    private class OwnerChanged : Exception()
}
