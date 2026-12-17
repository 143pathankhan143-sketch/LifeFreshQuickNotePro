package com.example.sync

import com.example.data.database.AppDatabase
import com.example.data.database.LeadDao
import com.example.data.database.LeadEntity
import com.example.data.database.LeadSyncMetadataDao
import com.example.data.database.LeadSyncMetadataEntity
import com.example.leads.domain.LeadValidator
import com.example.sync.local.SyncConflictEntity
import com.example.sync.local.SyncDao
import com.example.sync.local.SyncLocalStore
import com.example.sync.local.SyncOutboxEntity
import com.example.sync.model.*
import com.example.sync.remote.FirestoreSyncDataSource
import com.example.sync.remote.RemoteLeadMapper
import com.example.sync.remote.RemoteSyncDataSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class SyncUser(val uid: String, val isAnonymous: Boolean = false)

class SyncRepository(
    private val database: AppDatabase,
    private val leadDao: LeadDao,
    private val metadataDao: LeadSyncMetadataDao,
    private val syncDao: SyncDao,
    private val localStore: SyncLocalStore,
    private val remoteDataSource: RemoteSyncDataSource,
    private val syncPreferences: SyncPreferences,
    private val currentUserProvider: () -> SyncUser? = { null },
    private val deviceIdProvider: () -> String = { syncPreferences.getOrCreateDeviceId() },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val reminderRescheduler: (List<LeadEntity>) -> Unit = {},
    private val maxPushBatches: Int = 500,
    private val maxPushDurationMillis: Long = 120_000L,
    private val monotonicClock: () -> Long = { System.nanoTime() }
) {
    private val syncMutex = Mutex()

    private fun isOwnerActive(expectedUid: String): Boolean {
        val current = currentUserProvider()
        if (current == null || current.isAnonymous || current.uid != expectedUid) return false
        val firebaseUid = try { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid } catch (_: Exception) { null }
        return firebaseUid == null || firebaseUid == expectedUid
    }

    private fun requireOwner(expectedUid: String) {
        if (!isOwnerActive(expectedUid)) throw OwnerChangedException()
    }

    suspend fun sync(trigger: SyncTrigger, targetUid: String? = null): SyncRunResult {
        if (!syncMutex.tryLock()) return SyncRunResult.Partial(SyncRunSummary(), "Sync execution already in progress")
        var errorOwner: String? = targetUid?.takeIf { it.isNotBlank() }
        var claimedIds = emptyList<String>()
        try {
            val user = currentUserProvider()
            val owner = targetUid?.takeIf { it.isNotBlank() } ?: user?.uid ?: ""
            errorOwner = owner.takeIf { it.isNotBlank() }
            if (owner.isBlank() || user == null || user.isAnonymous || user.uid != owner || !isOwnerActive(owner)) {
                return SyncRunResult.AuthRequired("Authenticated non-anonymous user required")
            }
            if (trigger != SyncTrigger.MANUAL && !syncPreferences.isAutomaticSyncEnabled()) {
                return SyncRunResult.AutomaticSyncDisabled("Automatic sync is currently disabled")
            }

            val now = clock()
            syncPreferences.setLastSyncAttemptAt(now, owner)
            val scope = "leads:$owner"
            val deviceId = deviceIdProvider()
            syncDao.quarantinePendingForLocalDrafts(owner, now)
            metadataDao.markLocalDrafts(owner)
            syncDao.resetStaleInFlightMutations(owner, now - STALE_CLAIM_MS, now)
            // Superseded versions are safe to acknowledge without sending an obsolete payload.
            syncDao.acknowledgeStaleMutations(owner, now)

            val push = PushStats()
            val start = monotonicClock()
            var batches = 0
            while (batches < maxPushBatches && elapsedMillis(start) < maxPushDurationMillis) {
                currentCoroutineContext().ensureActive()
                requireOwner(owner)
                val batchNow = clock()
                val batch = localStore.claimNextBatch(owner, limit = 100, nowUtc = batchNow)
                if (batch.isEmpty()) break
                claimedIds = batch.map { it.mutationId }
                try {
                    pushBatch(owner, deviceId, batch, batchNow, push)
                } finally {
                    releaseClaims(owner, claimedIds)
                    claimedIds = emptyList()
                }
                batches++
            }
            val readyRemaining = syncDao.getReadyPendingMutations(owner, clock(), 1).isNotEmpty()

            val pull = PullStats()
            val checkpoint = syncDao.getCheckpoint(scope)
            var cursor = checkpoint?.remoteCursor
            val seenCursors = mutableSetOf<String>()
            if (cursor != null) seenCursors.add(cursor)
            val mobileIndex = MobileIndex(leadDao.getAllLeadsList(owner))

            while (true) {
                currentCoroutineContext().ensureActive()
                requireOwner(owner)
                val page = remoteDataSource.pull(owner, cursor, pageSize = 100)
                requireOwner(owner)
                val pageNow = clock()
                val next = page.nextCursor?.takeIf { it.isNotBlank() }
                if (page.hasMore && (next == null || next == cursor || !seenCursors.add(next))) {
                    throw IllegalStateException("Remote sync cursor did not advance")
                }
                val pageCursor = if (page.hasMore) next else null
                val conflicts = mutableListOf<SyncConflictEntity>()
                val acknowledgements = mutableListOf<String>()
                val changes = linkedMapOf<String, LeadEntity?>()
                val reminders = linkedMapOf<String, LeadEntity>()

                // Network is outside Room; lead, metadata, conflict and cursor writes share one transaction.
                localStore.commitRemotePage(
                    ownerUid = owner,
                    scopeId = scope,
                    remoteCursor = pageCursor,
                    lastSuccessfulSyncAtUtc = if (page.hasMore) checkpoint?.lastSuccessfulSyncAtUtc ?: 0L else pageNow,
                    conflicts = conflicts,
                    ackMutationIds = acknowledgements,
                    localMergeAction = {
                        currentCoroutineContext().ensureActive()
                        requireOwner(owner)
                        for (record in page.records) {
                            requireOwner(owner)
                            if (record.isDraft) continue
                            val remotePayload = RemoteLeadMapper.toConflictJson(record)
                            if (record.id.isBlank()) {
                                val entityId = SyncConflictKeys.missingEntityId(remotePayload)
                                addConflict(conflicts, owner, entityId, "Malformed remote record", record.serverVersion, remotePayload)
                                pull.quarantined.add(entityId)
                                continue
                            }
                            val local = leadDao.getLeadById(record.id, owner)
                            if (local?.isDraft == true) continue
                            if (record.schemaVersion > 1) {
                                addConflict(conflicts, owner, record.id, "Unsupported schema version ${record.schemaVersion}", record.serverVersion, remotePayload)
                                pull.quarantined.add(record.id)
                                continue
                            }
                            val mobile = if (record.deleted) null else RemoteLeadMapper.normalizedMobile(record.mobile)
                            if (!record.deleted && (record.name.isBlank() || mobile == null)) {
                                addConflict(conflicts, owner, record.id, "Malformed remote record", record.serverVersion, remotePayload)
                                pull.quarantined.add(record.id)
                                continue
                            }
                            if (mobile != null) {
                                val duplicate = findDuplicate(owner, record.id, mobile, mobileIndex)
                                if (duplicate != null) {
                                    val reason = "Duplicate mobile number with existing local lead ${duplicate.id}"
                                    if (addConflict(conflicts, owner, record.id, reason, record.serverVersion, remotePayload,
                                        localPayload = RemoteLeadMapper.leadToJson(duplicate))) pull.conflicts++
                                    continue
                                }
                            }

                            val meta = metadataDao.getByLeadId(record.id, owner)
                            val pending = syncDao.getPendingMutationsForEntity(owner, "LEAD", record.id)
                            val hasPending = pending.isNotEmpty() || meta?.syncState == "PENDING"
                            if (record.deleted) {
                                if (!hasPending) {
                                    if (local != null) {
                                        leadDao.deleteLeadById(record.id, owner)
                                        changes[record.id] = null
                                        reminders[record.id] = local.copy(reminderStatus = "Cancelled")
                                        pull.deleted++
                                    }
                                    metadataDao.insertOrUpdate(tombstoneMetadata(owner, record, meta))
                                } else {
                                    val localPayload = if (local != null) RemoteLeadMapper.leadToJson(local, meta)
                                        else if (meta?.deleted == true || pending.any { it.operation == "DELETE" }) RemoteLeadMapper.deleteConflictJson(record.id, meta) else "{}"
                                    if (addConflict(conflicts, owner, record.id, "Remote tombstone ignored due to pending local mutation",
                                        record.serverVersion, remotePayload, localPayload)) pull.conflicts++
                                }
                                continue
                            }

                            if (meta?.deleted == true || pending.any { it.operation == "DELETE" }) continue
                            if (!hasPending && local == null) {
                                val lead = RemoteLeadMapper.remoteRecordToLeadEntity(record, owner)
                                leadDao.insertLead(lead)
                                metadataDao.insertOrUpdate(syncedMetadata(owner, record, meta))
                                changes[record.id] = lead
                                reminders[record.id] = lead
                                pull.pulled++
                            } else if (!hasPending) {
                                if (record.serverVersion > (meta?.serverVersion ?: 0L) || record.updatedAt > (meta?.localUpdatedAt ?: 0L)) {
                                    val lead = RemoteLeadMapper.remoteRecordToLeadEntity(record, owner)
                                    leadDao.insertLead(lead)
                                    metadataDao.insertOrUpdate(syncedMetadata(owner, record, meta))
                                    changes[record.id] = lead
                                    reminders[record.id] = lead
                                    pull.pulled++
                                }
                            } else if (record.serverVersion > (meta?.serverVersion ?: 0L)) {
                                val remoteWins = when {
                                    record.updatedAt > (meta?.localUpdatedAt ?: 0L) -> true
                                    (meta?.localUpdatedAt ?: 0L) > record.updatedAt -> false
                                    else -> record.serverVersion > (meta?.serverVersion ?: 0L) || record.deviceId >= (meta?.originDeviceId ?: "")
                                }
                                val reason = if (remoteWins) "Remote edit newer" else "Local edit newer"
                                val localPayload = if (local != null) RemoteLeadMapper.leadToJson(local, meta) else "{}"
                                if (addConflict(conflicts, owner, record.id, reason, record.serverVersion, remotePayload,
                                    localPayload, if (remoteWins) "REMOTE" else "LOCAL", meta?.localVersion?.toString() ?: "")) pull.conflicts++
                                if (remoteWins) {
                                    val lead = RemoteLeadMapper.remoteRecordToLeadEntity(record, owner)
                                    leadDao.insertLead(lead)
                                    metadataDao.insertOrUpdate(syncedMetadata(owner, record, meta, incrementLocal = true))
                                    acknowledgements.addAll(pending.map { it.mutationId })
                                    changes[record.id] = lead
                                    reminders[record.id] = lead
                                    pull.pulled++
                                }
                            }
                        }
                        requireOwner(owner)
                    },
                    nowUtc = pageNow
                )

                for ((id, lead) in changes) {
                    if (lead == null) mobileIndex.remove(id) else mobileIndex.put(lead)
                }
                if (reminders.isNotEmpty() && isOwnerActive(owner)) {
                    try { reminderRescheduler(reminders.values.toList()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
                }
                cursor = pageCursor
                if (!page.hasMore || cursor == null) break
            }

            requireOwner(owner)
            val pending = syncDao.getPendingCount(owner)
            val scheduled = syncDao.getScheduledBackoffCount(owner, clock())
            val retryableScheduled = syncDao.getRetryableFailureCount(owner) > 0
            val quarantined = pull.quarantined.size + maxOf(push.quarantined.size, syncDao.getAttentionQuarantineCount(owner))
            val conflicts = maxOf(push.conflicts + pull.conflicts, syncDao.countUnresolvedConflicts(owner))
            val retryable = readyRemaining || (push.retryableFailure && pending > 0) || retryableScheduled || syncDao.getInFlightCount(owner) > 0
            val summary = SyncRunSummary(push.pushed, pull.pulled, pull.deleted, conflicts, quarantined, pending, retryable, scheduled)
            if (pending > 0 || quarantined > 0 || conflicts > 0 || push.hadFailure || readyRemaining) {
                syncPreferences.setLastSyncError("Some changes still need attention or retry.", owner)
                return SyncRunResult.Partial(summary, "Some changes still need attention or retry.")
            }
            syncPreferences.setLastSuccessfulSyncAt(clock(), owner)
            syncPreferences.clearLastSyncError(owner)
            return SyncRunResult.Success(summary)
        } catch (_: OwnerChangedException) {
            return SyncRunResult.AuthRequired("User authentication state changed during sync execution")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = "Sync could not complete. Check your connection and try again."
            errorOwner?.let { syncPreferences.setLastSyncError(message, it) }
            val classification = FirestoreSyncDataSource.classifyFirestoreException(e)
            return if (classification.errorClass == SyncErrorClass.AUTH) SyncRunResult.AuthRequired(message)
                else SyncRunResult.RetryableFailure(SyncErrorClass.NETWORK, message)
        } finally {
            val cleanupOwner = errorOwner
            if (cleanupOwner != null && claimedIds.isNotEmpty()) releaseClaims(cleanupOwner, claimedIds)
            syncMutex.unlock()
        }
    }

    private suspend fun pushBatch(owner: String, deviceId: String, batch: List<SyncOutboxEntity>, now: Long, stats: PushStats) {
        val remoteMutations = mutableListOf<RemoteMutation>()
        val snapshots = mutableMapOf<String, String>()
        for (mutation in batch) {
            currentCoroutineContext().ensureActive()
            requireOwner(owner)
            val meta = metadataDao.getByLeadId(mutation.entityId, owner)
            val lead = leadDao.getLeadById(mutation.entityId, owner)
            if (lead?.isDraft == true) {
                syncDao.quarantinePendingForDraft(owner, mutation.entityId, now)
                metadataDao.markLocalDrafts(owner)
                continue
            }
            if (meta != null && mutation.localVersion < meta.localVersion) {
                localStore.acknowledgeMutation(owner, mutation.mutationId, null, null, null, now)
                continue
            }
            val operation = when {
                mutation.operation == "DELETE" -> "DELETE"
                mutation.operation == "UPSERT" && meta?.deleted == true -> "DELETE"
                mutation.operation == "UPSERT" && lead != null -> "UPSERT"
                mutation.operation == "UPSERT" -> {
                    localStore.quarantineMutation(owner, mutation.mutationId, "MALFORMED_DATA", "Lead missing for UPSERT mutation", now)
                    stats.quarantined.add(mutation.mutationId)
                    continue
                }
                else -> {
                    localStore.quarantineMutation(owner, mutation.mutationId, "MALFORMED_DATA", "Unsupported mutation operation", now)
                    stats.quarantined.add(mutation.mutationId)
                    continue
                }
            }
            val payload = if (operation == "DELETE") RemoteLeadMapper.deleteTombstoneMap(mutation.entityId,
                meta?.deletedAt ?: now, meta?.localUpdatedAt ?: now, deviceId, meta?.serverVersion)
                else RemoteLeadMapper.leadToRemoteMap(lead!!, meta, deviceId)
            snapshots[mutation.mutationId] = if (operation == "DELETE" && lead == null) RemoteLeadMapper.deleteConflictJson(mutation.entityId, meta)
                else if (lead != null) RemoteLeadMapper.leadToJson(lead, meta) else "{}"
            remoteMutations.add(RemoteMutation(mutation.mutationId, mutation.entityId, operation, mutation.localVersion, meta?.serverVersion, payload))
        }

        val eligible = mutableListOf<RemoteMutation>()
        for (mutation in remoteMutations) {
            val lead = leadDao.getLeadById(mutation.entityId, owner)
            if (lead?.isDraft == true) {
                syncDao.quarantinePendingForDraft(owner, mutation.entityId, now)
                metadataDao.markLocalDrafts(owner)
                continue
            }
            val meta = metadataDao.getByLeadId(mutation.entityId, owner)
            if (meta != null && mutation.localVersion < meta.localVersion) {
                localStore.acknowledgeMutation(owner, mutation.mutationId, null, null, null, now)
                continue
            }
            eligible.add(mutation)
        }
        if (eligible.isEmpty()) return
        requireOwner(owner)
        val result = try {
            remoteDataSource.push(owner, eligible)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val classification = FirestoreSyncDataSource.classifyFirestoreException(e)
            val status = when (classification.errorClass) {
                SyncErrorClass.AUTH -> PushItemStatus.AUTH_REQUIRED
                SyncErrorClass.MALFORMED_DATA -> PushItemStatus.PERMANENT_FAILURE
                else -> PushItemStatus.RETRYABLE_FAILURE
            }
            val errorClass = if (classification.errorClass == SyncErrorClass.UNKNOWN) SyncErrorClass.NETWORK else classification.errorClass
            PushBatchResult(eligible.map { PushItemResult(it.mutationId, it.entityId, status, errorMessage = classification.message, errorClass = errorClass) })
        }
        requireOwner(owner)
        val byId = eligible.associateBy { it.mutationId }
        val seen = mutableSetOf<String>()
        for (item in result.itemResults) {
            requireOwner(owner)
            val mutation = byId[item.mutationId] ?: continue
            if (item.entityId != mutation.entityId || !seen.add(item.mutationId)) continue
            when (item.status) {
                PushItemStatus.ACKNOWLEDGED -> {
                    localStore.acknowledgeMutation(owner, item.mutationId, item.entityId, item.newServerVersion, item.remoteUpdatedAt, now)
                    stats.pushed++
                }
                PushItemStatus.CONFLICT -> {
                    stats.hadFailure = true
                    stats.conflicts++
                    val localPayload = snapshots[item.mutationId] ?: "{}"
                    val remotePayload = item.conflictRecord?.let(RemoteLeadMapper::toConflictJson) ?: "{}"
                    val conflict = conflict(owner, item.entityId, "Push conflict", item.newServerVersion ?: item.conflictRecord?.serverVersion,
                        remotePayload, localPayload, "REMOTE", "${mutation.operation}:${mutation.localVersion}:$localPayload", item.errorMessage ?: "Push conflict", now)
                    localStore.saveConflict(conflict)
                    localStore.failMutation(owner, item.mutationId, "CONFLICT", item.errorMessage ?: "Conflict during push", now + 60_000L, now)
                }
                PushItemStatus.RETRYABLE_FAILURE -> {
                    stats.hadFailure = true
                    stats.retryableFailure = true
                    localStore.failMutation(owner, item.mutationId, item.errorClass?.name ?: "NETWORK", item.errorMessage ?: "Temporary push error", now + 30_000L, now)
                }
                PushItemStatus.AUTH_REQUIRED -> {
                    stats.hadFailure = true
                    stats.retryableFailure = true
                    localStore.failMutation(owner, item.mutationId, "AUTH", item.errorMessage ?: "Authentication or permission denied; retry after access is restored", now + 60_000L, now)
                }
                PushItemStatus.BLOCKED_REMOTE_DRAFT -> {
                    stats.hadFailure = true
                    stats.quarantined.add(item.mutationId)
                    localStore.quarantineMutation(owner, item.mutationId, "REMOTE_DRAFT", item.errorMessage ?: "Legacy cloud draft preserved; owner review required before replacing it.", now)
                }
                PushItemStatus.PERMANENT_FAILURE, PushItemStatus.MALFORMED_LOCAL_MUTATION -> {
                    stats.hadFailure = true
                    stats.quarantined.add(item.mutationId)
                    localStore.quarantineMutation(owner, item.mutationId, "MALFORMED_DATA", item.errorMessage ?: "Permanent push error", now)
                }
            }
        }
        for (mutation in eligible) {
            if (mutation.mutationId !in seen) {
                stats.hadFailure = true
                stats.retryableFailure = true
                localStore.failMutation(owner, mutation.mutationId, "NETWORK", "Push result missing; retry safely", now + 30_000L, now)
            }
        }
    }

    private suspend fun findDuplicate(owner: String, excludedId: String, mobile: String, index: MobileIndex): LeadEntity? {
        for (id in index.ids(mobile)) {
            if (id == excludedId) continue
            val lead = leadDao.getLeadById(id, owner)
            if (lead != null && !lead.isDraft && LeadValidator.normalizeMobile(lead.mobile) == mobile) return lead
        }
        // Recheck owner-scoped candidates for writes that happened after the initial index was built.
        val pattern = "%${mobile.toList().joinToString("%")}%"
        return leadDao.getMobileCandidates(owner, excludedId, pattern).firstOrNull {
            !it.isDraft && LeadValidator.normalizeMobile(it.mobile) == mobile
        }
    }

    private suspend fun addConflict(list: MutableList<SyncConflictEntity>, owner: String, entityId: String, reason: String,
                                    revision: Long?, remotePayload: String, localPayload: String = "{}", winner: String = "LOCAL",
                                    discriminator: String = ""): Boolean {
        val item = conflict(owner, entityId, reason, revision, remotePayload, localPayload, winner, discriminator, reason, clock())
        if (list.any { it.conflictId == item.conflictId }) return false
        val existing = syncDao.getConflict(owner, item.conflictId)
        if (existing?.resolved == true) return false
        list.add(item)
        return existing == null
    }

    private fun conflict(owner: String, entityId: String, keyReason: String, revision: Long?, remotePayload: String,
                         localPayload: String, winner: String, discriminator: String, reason: String, now: Long): SyncConflictEntity = SyncConflictEntity(
        conflictId = SyncConflictKeys.id(owner, "LEAD", entityId, keyReason, revision, remotePayload, discriminator),
        ownerUid = owner, entityType = "LEAD", entityId = entityId, localPayload = localPayload, remotePayload = remotePayload,
        winner = winner, reason = reason, detectedAtUtc = now
    )

    private fun syncedMetadata(owner: String, record: RemoteLeadRecord, meta: LeadSyncMetadataEntity?, incrementLocal: Boolean = false) = LeadSyncMetadataEntity(
        ownerUid = owner, leadId = record.id, localUpdatedAt = record.updatedAt, remoteUpdatedAt = record.updatedAt,
        syncState = "SYNCED", deleted = false, deletedAt = null, lastError = null, retryCount = 0,
        localVersion = (meta?.localVersion ?: 1L) + (if (incrementLocal) 1L else 0L),
        serverVersion = record.serverVersion, originDeviceId = record.deviceId.ifBlank { meta?.originDeviceId ?: "" }
    )

    private fun tombstoneMetadata(owner: String, record: RemoteLeadRecord, meta: LeadSyncMetadataEntity?) = LeadSyncMetadataEntity(
        ownerUid = owner, leadId = record.id, localUpdatedAt = record.updatedAt, remoteUpdatedAt = record.updatedAt,
        syncState = "SYNCED", deleted = true, deletedAt = record.deletedAt ?: record.updatedAt, lastError = null, retryCount = 0,
        localVersion = meta?.localVersion ?: 1L, serverVersion = record.serverVersion,
        originDeviceId = record.deviceId.ifBlank { meta?.originDeviceId ?: "" }
    )

    private suspend fun releaseClaims(owner: String, ids: List<String>) {
        if (ids.isEmpty()) return
        try { withContext(NonCancellable) { localStore.releaseClaims(owner, ids, clock()) } } catch (_: Exception) { }
    }

    private fun elapsedMillis(start: Long): Long = TimeUnit.NANOSECONDS.toMillis(monotonicClock() - start).coerceAtLeast(0L)

    private class OwnerChangedException : RuntimeException()
    private class PushStats {
        var pushed = 0
        var conflicts = 0
        var hadFailure = false
        var retryableFailure = false
        val quarantined = mutableSetOf<String>()
    }
    private class PullStats {
        var pulled = 0
        var deleted = 0
        var conflicts = 0
        val quarantined = mutableSetOf<String>()
    }
    private class MobileIndex(leads: List<LeadEntity>) {
        private val byId = mutableMapOf<String, String>()
        private val byMobile = mutableMapOf<String, MutableSet<String>>()
        init { leads.filterNot { it.isDraft }.forEach(::put) }
        fun ids(mobile: String): List<String> = byMobile[mobile]?.sorted() ?: emptyList()
        fun put(lead: LeadEntity) {
            remove(lead.id)
            if (lead.isDraft) return
            val mobile = LeadValidator.normalizeMobile(lead.mobile)
            if (mobile.isNotBlank()) {
                byId[lead.id] = mobile
                byMobile.getOrPut(mobile) { mutableSetOf() }.add(lead.id)
            }
        }
        fun remove(id: String) {
            val old = byId.remove(id) ?: return
            byMobile[old]?.let { ids -> ids.remove(id); if (ids.isEmpty()) byMobile.remove(old) }
        }
    }

    companion object { private const val STALE_CLAIM_MS = 5 * 60_000L }
}
