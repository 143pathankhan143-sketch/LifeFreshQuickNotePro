package com.example.sync

import com.example.data.database.LeadEntity
import com.example.sync.model.RemoteLeadRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

sealed class CloudRestoreOutcome {
    data class Query(val snapshot: CloudRestoreSnapshot) : CloudRestoreOutcome()
    data class Empty(val snapshot: CloudRestoreSnapshot) : CloudRestoreOutcome()
    data class Restored(val snapshot: CloudRestoreSnapshot, val result: CloudRestoreResult) : CloudRestoreOutcome()
    data class ReadFailed(val failure: CloudRestoreFailure, val error: Exception) : CloudRestoreOutcome()
    data class WriteFailed(val error: Exception) : CloudRestoreOutcome()
    object AccountChanged : CloudRestoreOutcome()
    object Busy : CloudRestoreOutcome()
}

/** Network, owner checks and post-commit side effects for both manual and prompted restore. */
class CloudRestoreFlow(
    private val fetch: suspend (String) -> CloudRestoreSnapshot,
    private val applyRestore: suspend (String, List<RemoteLeadRecord>, () -> Boolean) -> CloudRestoreResult,
    private val activeOwner: () -> String?,
    private val reminders: (String, List<LeadEntity>, () -> Boolean) -> Unit = { _, _, _ -> }
) {
    private val restoreMutex = Mutex()

    suspend fun query(ownerUid: String, ownerIsCurrent: () -> Boolean = { true }): CloudRestoreOutcome {
        val current = { ownerUid.isNotBlank() && activeOwner() == ownerUid && ownerIsCurrent() }
        if (!current()) return CloudRestoreOutcome.AccountChanged
        return try {
            val snapshot = fetch(ownerUid)
            if (!current()) CloudRestoreOutcome.AccountChanged else CloudRestoreOutcome.Query(snapshot)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (error is CloudRestoreOwnerChangedException || !current()) CloudRestoreOutcome.AccountChanged
            else CloudRestoreOutcome.ReadFailed(CloudRestoreFailure.from(error), error)
        }
    }

    suspend fun restore(ownerUid: String, ownerIsCurrent: () -> Boolean = { true }): CloudRestoreOutcome {
        val current = { ownerUid.isNotBlank() && activeOwner() == ownerUid && ownerIsCurrent() }
        if (!current()) return CloudRestoreOutcome.AccountChanged
        if (!restoreMutex.tryLock()) return CloudRestoreOutcome.Busy
        try {
            val snapshot = try {
                fetch(ownerUid) // Always refresh after the prompt; a cached/old active row could now be a tombstone.
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return if (error is CloudRestoreOwnerChangedException || !current()) CloudRestoreOutcome.AccountChanged
                else CloudRestoreOutcome.ReadFailed(CloudRestoreFailure.from(error), error)
            }
            if (!current()) return CloudRestoreOutcome.AccountChanged
            if (snapshot.records.isEmpty()) return CloudRestoreOutcome.Empty(snapshot)
            val result = try {
                applyRestore(ownerUid, snapshot.records, current)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return if (error is CloudRestoreOwnerChangedException || !current()) CloudRestoreOutcome.AccountChanged
                else CloudRestoreOutcome.WriteFailed(error)
            }
            if (!current()) return CloudRestoreOutcome.AccountChanged
            if (result.hasRestored) {
                try { reminders(ownerUid, result.restored, current) } catch (error: CancellationException) { throw error } catch (_: Exception) { /* Restore committed; reminder recovery remains available. */ }
            }
            if (!current()) return CloudRestoreOutcome.AccountChanged
            return CloudRestoreOutcome.Restored(snapshot, result)
        } finally {
            restoreMutex.unlock()
        }
    }
}
