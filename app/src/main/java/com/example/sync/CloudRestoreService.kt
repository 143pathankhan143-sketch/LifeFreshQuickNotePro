package com.example.sync

import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.database.LeadSyncMetadataEntity
import com.example.data.repository.LeadRepository
import com.example.leads.domain.LeadValidator
import com.example.sync.local.SyncConflictEntity
import com.example.sync.model.RemoteLeadRecord
import com.example.sync.model.SyncErrorClass
import com.example.sync.remote.FirestoreSyncDataSource
import com.example.sync.remote.RemoteLeadMapper
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A Firestore document reduced to the fields needed for owner-scoped restore validation. */
data class CloudRestoreDocument(val id: String, val data: Map<String, Any?>?)

enum class CloudRestoreAvailability { AVAILABLE, EMPTY, TOMBSTONES_ONLY, DRAFTS_ONLY, INVALID_ONLY, EXCLUDED_ONLY }

data class CloudRestoreSnapshot(
    val records: List<RemoteLeadRecord>,
    val drafts: Int = 0,
    val tombstones: Int = 0,
    val invalid: Int = 0
) {
    val excluded: Int get() = drafts + tombstones + invalid
    val availability: CloudRestoreAvailability get() = when {
        records.isNotEmpty() -> CloudRestoreAvailability.AVAILABLE
        excluded == 0 -> CloudRestoreAvailability.EMPTY
        drafts > 0 && tombstones == 0 && invalid == 0 -> CloudRestoreAvailability.DRAFTS_ONLY
        tombstones > 0 && drafts == 0 && invalid == 0 -> CloudRestoreAvailability.TOMBSTONES_ONLY
        invalid > 0 && drafts == 0 && tombstones == 0 -> CloudRestoreAvailability.INVALID_ONLY
        else -> CloudRestoreAvailability.EXCLUDED_ONLY
    }
}

data class CloudRestoreResult(val restored: List<LeadEntity>, val skipped: Int, val conflicts: Int = 0) {
    val hasRestored: Boolean get() = restored.isNotEmpty()
}

enum class CloudRestoreFailure {
    NETWORK, PERMISSION, OTHER;

    companion object {
        fun from(error: Exception): CloudRestoreFailure {
            var cause: Throwable? = error
            val seen = mutableSetOf<Throwable>()
            while (cause != null && seen.add(cause)) {
                if (cause is Exception) {
                    when (FirestoreSyncDataSource.classifyFirestoreException(cause).errorClass) {
                        SyncErrorClass.NETWORK -> return NETWORK
                        SyncErrorClass.AUTH -> return PERMISSION
                        else -> Unit
                    }
                }
                if (cause.javaClass.name == "com.google.firebase.FirebaseNetworkException") return NETWORK
                cause = cause.cause
            }
            return OTHER
        }
    }
}

class CloudRestoreOwnerChangedException : RuntimeException("The active account changed during cloud restore")

/** Validates cloud records and applies only owner-safe, non-draft restores in one Room transaction. */
class CloudRestoreService(
    private val database: AppDatabase,
    private val repository: LeadRepository,
    private val activeOwner: () -> String?,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    fun snapshot(ownerUid: String, documents: List<CloudRestoreDocument>): CloudRestoreSnapshot {
        require(ownerUid.isNotBlank()) { "Cloud restore requires an owner" }
        val records = mutableListOf<RemoteLeadRecord>()
        val tombstonedIds = mutableSetOf<String>()
        var drafts = 0
        var tombstones = 0
        var invalid = 0
        for (document in documents) {
            if (document.id.isBlank() || !RemoteLeadMapper.ownerMatches(document.data, ownerUid) ||
                !RemoteLeadMapper.documentIdMatches(document.id, document.data)) {
                invalid++
                continue
            }
            val valid = try { RemoteLeadMapper.restorableRecord(document.id, document.data, ownerUid) } catch (_: Exception) { null }
            if (valid != null) {
                records += valid
                continue
            }
            when {
                RemoteLeadMapper.isTombstonePayload(document.data) -> { tombstones++; tombstonedIds += document.id }
                RemoteLeadMapper.isDraftPayload(document.data) -> drafts++
                else -> invalid++
            }
        }
        val restorable = records.filterNot { it.id in tombstonedIds }
        invalid += records.size - restorable.size
        return CloudRestoreSnapshot(restorable, drafts, tombstones, invalid)
    }

    suspend fun restore(
        ownerUid: String,
        records: List<RemoteLeadRecord>,
        ownerIsCurrent: () -> Boolean = { true }
    ): CloudRestoreResult = database.withTransaction {
        requireOwner(ownerUid, ownerIsCurrent)
        currentCoroutineContext().ensureActive()
        val mobiles = mutableMapOf<String, MutableMap<String, LeadEntity>>()
        for (local in database.leadDao.getAllLeadsList(ownerUid).filterNot { it.isDraft }.sortedBy { it.id }) {
            val mobile = LeadValidator.normalizeMobile(local.mobile)
            if (mobile.isNotBlank()) mobiles.getOrPut(mobile) { linkedMapOf() }[local.id] = local
        }
        val restored = mutableListOf<LeadEntity>()
        val seen = mutableSetOf<String>()
        val tombstonedIds = records.filter { it.deleted && it.id.isNotBlank() }.mapTo(mutableSetOf()) { it.id }
        var skipped = 0
        var conflicts = 0
        val ordered = records.sortedWith(compareBy<RemoteLeadRecord> { it.id }.thenByDescending { it.updatedAt }.thenByDescending { it.serverVersion })
        for (record in ordered) {
            currentCoroutineContext().ensureActive()
            requireOwner(ownerUid, ownerIsCurrent)
            if (!RemoteLeadMapper.isRestorable(record) || !seen.add(record.id) || record.id in tombstonedIds) {
                skipped++
                continue
            }
            val lead = RemoteLeadMapper.remoteRecordToLeadEntity(record, ownerUid)
            val local = database.leadDao.getLeadById(lead.id, ownerUid)
            val existingMeta = database.leadSyncMetadataDao.getByLeadId(lead.id, ownerUid)
            val pending = database.syncDao.getPendingMutationsForEntity(ownerUid, "LEAD", lead.id)
            if (local?.isDraft == true || existingMeta?.deleted == true || existingMeta?.syncState == "PENDING" ||
                pending.any { it.operation == "DELETE" || it.operation == "UPSERT" }) {
                skipped++
                continue
            }
            if (local != null && local != lead && !canReplace(local, existingMeta, lead, record)) {
                if (recordConflict(ownerUid, record, local, existingMeta, "Cloud restore: newer or conflicting local data")) conflicts++
                skipped++
                continue
            }
            val mobile = LeadValidator.normalizeMobile(lead.mobile)
            val matching = mobiles[mobile]?.values?.firstOrNull { it.id != lead.id }
            if (matching != null) {
                if (recordConflict(ownerUid, record, matching, database.leadSyncMetadataDao.getByLeadId(matching.id, ownerUid), "Cloud restore: duplicate mobile number")) conflicts++
                skipped++
                continue
            }

            if (!repository.restoreLead(lead)) {
                skipped++
                continue
            }
            requireOwner(ownerUid, ownerIsCurrent)
            val currentMeta = database.leadSyncMetadataDao.getByLeadId(lead.id, ownerUid)
            if (database.leadDao.getLeadById(lead.id, ownerUid) != lead) {
                throw IllegalStateException("Cloud restore write did not persist")
            }
            database.leadSyncMetadataDao.insertOrUpdate(mergeMetadata(ownerUid, lead.id, record, existingMeta, currentMeta))
            if (local != null) {
                val oldMobile = LeadValidator.normalizeMobile(local.mobile)
                if (oldMobile != mobile) {
                    mobiles[oldMobile]?.remove(local.id)
                    if (mobiles[oldMobile]?.isEmpty() == true) mobiles.remove(oldMobile)
                }
            }
            mobiles.getOrPut(mobile) { linkedMapOf() }[lead.id] = lead
            restored += lead
        }
        requireOwner(ownerUid, ownerIsCurrent)
        currentCoroutineContext().ensureActive()
        CloudRestoreResult(restored, skipped, conflicts)
    }

    private fun canReplace(local: LeadEntity, meta: LeadSyncMetadataEntity?, remote: LeadEntity, record: RemoteLeadRecord): Boolean {
        if (local.notes != remote.notes && local.notesUpdatedAt > remote.notesUpdatedAt) return false
        if (reminderFieldsDiffer(local, remote) && local.reminderUpdatedAt > remote.reminderUpdatedAt) return false
        val remoteTime = maxOf(record.updatedAt, record.timestamp)
        if (local.timestamp > remoteTime) return false
        if (remoteTime > maxOf(local.timestamp, meta?.localUpdatedAt ?: 0L)) return true
        return meta != null && record.serverVersion > (meta.serverVersion ?: 0L)
    }

    private fun reminderFieldsDiffer(local: LeadEntity, remote: LeadEntity): Boolean =
        local.reminderDate != remote.reminderDate || local.reminderTime != remote.reminderTime ||
            local.reminderNote != remote.reminderNote || local.reminderStatus != remote.reminderStatus || local.reminderRepeat != remote.reminderRepeat

    private suspend fun recordConflict(ownerUid: String, record: RemoteLeadRecord, local: LeadEntity,
                                      meta: LeadSyncMetadataEntity?, reason: String): Boolean {
        val remotePayload = RemoteLeadMapper.toConflictJson(record)
        val localPayload = RemoteLeadMapper.leadToJson(local, meta)
        val conflictId = SyncConflictKeys.id(ownerUid, "LEAD", record.id, reason, record.serverVersion, remotePayload, local.id)
        if (database.syncDao.getConflict(ownerUid, conflictId)?.resolved == true) return false
        val conflict = SyncConflictEntity(conflictId, ownerUid, "LEAD", record.id, localPayload, remotePayload, "LOCAL", reason, now())
        if (database.syncDao.insertConflict(conflict) == -1L) {
            database.syncDao.refreshUnresolvedConflict(ownerUid, conflictId, localPayload, remotePayload, "LOCAL", reason)
        }
        return true
    }

    private fun mergeMetadata(
        ownerUid: String,
        leadId: String,
        record: RemoteLeadRecord,
        existing: LeadSyncMetadataEntity?,
        current: LeadSyncMetadataEntity?
    ): LeadSyncMetadataEntity {
        val remoteTime = record.updatedAt.takeIf { it > 0L } ?: record.timestamp.takeIf { it > 0L }
        val base = current ?: existing ?: LeadSyncMetadataEntity(ownerUid, leadId, remoteTime ?: 0L, syncState = "SYNCED", localVersion = 1L)
        val localTime = if (remoteTime == null) existing?.localUpdatedAt ?: 0L else maxOf(existing?.localUpdatedAt ?: 0L, remoteTime)
        val remoteUpdatedAt = if (remoteTime == null) existing?.remoteUpdatedAt else maxOf(existing?.remoteUpdatedAt ?: 0L, remoteTime)
        return base.copy(
            ownerUid = ownerUid,
            leadId = leadId,
            localUpdatedAt = localTime,
            remoteUpdatedAt = remoteUpdatedAt,
            syncState = "SYNCED",
            deleted = false,
            deletedAt = null,
            lastError = null,
            retryCount = 0,
            localVersion = maxOf(existing?.localVersion ?: 0L, current?.localVersion ?: 0L, 1L),
            serverVersion = maxOf(existing?.serverVersion ?: 0L, record.serverVersion),
            originDeviceId = record.deviceId.ifBlank { existing?.originDeviceId?.takeIf { it.isNotBlank() } ?: current?.originDeviceId ?: "" }
        )
    }

    private fun requireOwner(ownerUid: String, ownerIsCurrent: () -> Boolean) {
        if (ownerUid.isBlank() || activeOwner() != ownerUid || !ownerIsCurrent()) throw CloudRestoreOwnerChangedException()
    }
}
