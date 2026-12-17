package com.example.data.migration

import androidx.room.withTransaction
import com.example.data.backup.CallLogReconciliation
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.repository.LeadRepository
import com.example.leads.domain.LeadValidator
import com.example.sync.LeadWriteOrigin
import com.example.sync.SyncUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** The same transfer policy is used for explicit guest moves, guest restoration and legacy claims. */
enum class GuestMigrationMode { GUEST_TO_ACCOUNT, GUEST_TO_GUEST, LEGACY_TO_ACCOUNT }

class GuestMigrationOwnerChangedException : RuntimeException("The active workspace changed during guest migration")
class GuestMigrationInvalidException : RuntimeException("The guest migration source or owner is invalid")
class GuestMigrationStateException : RuntimeException("Could not record the guest migration status")

/** Counts describe committed data; blocked source records and their history remain untouched. */
data class GuestMigrationResult(
    val sourceOwnerUid: String,
    val targetOwnerUid: String,
    val processed: Int = 0,
    val added: Int = 0,
    val merged: Int = 0,
    val blockedLeads: Int = 0,
    val history: Int = 0,
    val retainedHistory: Int = 0,
    val changedLeads: List<LeadEntity> = emptyList(),
    val removedSourceIds: List<String> = emptyList(),
    val ownerChanged: Boolean = false
) {
    val complete: Boolean get() = blockedLeads == 0 && retainedHistory == 0
    val hasWork: Boolean get() = processed > 0 || history > 0
    val syncable: Boolean get() = changedLeads.any { !it.isDraft }
}

class GuestMigrationService(
    private val database: AppDatabase,
    private val repository: LeadRepository,
    private val activeOwner: () -> SyncUser?,
    private val sourceAllowed: (String) -> Boolean = { true },
    private val state: GuestMigrationState? = null,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val mutex = Mutex()

    suspend fun guestDataCount(source: String): Int = withContext(Dispatchers.IO) {
        val active = activeOwner()
        if (source.isBlank() || active?.uid.isNullOrBlank() || !sourceAllowed(source)) return@withContext 0
        val count = countSource(source)
        if (count == 0 && active != null && active.uid != source) {
            recoverEmpty(source, active.uid, if (active.isAnonymous) GuestMigrationMode.GUEST_TO_GUEST else GuestMigrationMode.GUEST_TO_ACCOUNT)
        }
        count
    }

    suspend fun legacyDataCount(target: String): Int = withContext(Dispatchers.IO) {
        requireOwner(GuestMigrationMode.LEGACY_TO_ACCOUNT, target)
        val count = countSource("")
        if (count == 0) recoverEmpty("", target, GuestMigrationMode.LEGACY_TO_ACCOUNT)
        count
    }

    private fun recoverEmpty(source: String, target: String, mode: GuestMigrationMode) {
        val journal = state ?: return
        if (journal.status(source, target)?.phase == GuestMigrationState.Phase.STARTED) {
            journal.finish(GuestMigrationResult(source, target), mode)
        }
    }

    private suspend fun countSource(source: String): Int {
        val leads = database.leadDao.getAllLeadsList(source)
        val leadIds = leads.mapTo(mutableSetOf()) { it.id }
        val orphanIds = database.callLogDao.getAllForOwnerUnordered(source).map { it.leadId }.filterNot { it in leadIds }.toSet()
        return leads.size + orphanIds.size
    }

    suspend fun transfer(mode: GuestMigrationMode, source: String, target: String): GuestMigrationResult = withContext(Dispatchers.IO) {
        requireOwner(mode, target)
        requireSource(mode, source, target)
        mutex.withLock {
            requireOwner(mode, target)
            requireSource(mode, source, target)
            currentCoroutineContext().ensureActive()
            if (state?.start(source, target) == false) throw GuestMigrationStateException()
            var committed: GuestMigrationResult? = null
            try {
                val result = database.withTransaction {
                    requireOwner(mode, target)
                    requireSource(mode, source, target)
                    currentCoroutineContext().ensureActive()
                    val sourceLeads = database.leadDao.getAllLeadsList(source).sortedBy { it.id }
                    val targetLeads = database.leadDao.getAllLeadsList(target)
                    val targetById = targetLeads.associateByTo(linkedMapOf()) { it.id }
                    val targetDeleted = database.leadSyncMetadataDao.getDeletedOrPendingLeadIds(target).toSet()
                    val sourceDeleted = database.leadSyncMetadataDao.getDeletedOrPendingLeadIds(source).toSet()
                    val targetMobiles = linkedMapOf<String, LeadEntity>()
                    targetLeads.sortedBy { it.id }.filterNot { it.isDraft || it.id.isBlank() || it.id in targetDeleted }.forEach { lead ->
                        val mobile = LeadValidator.normalizeMobile(lead.mobile)
                        if (mobile.isNotBlank()) targetMobiles.getOrPut(mobile) { lead }
                    }
                    val sourceIds = sourceLeads.mapTo(mutableSetOf()) { it.id }
                    val reserved = targetById.keys.toMutableSet().also { it.addAll(targetDeleted); it.addAll(sourceIds) }
                    val idMap = linkedMapOf<String, String>()
                    val additions = linkedMapOf<String, LeadEntity>()
                    val duplicates = linkedMapOf<String, LeadEntity>()
                    val removed = mutableListOf<String>()
                    var merged = 0
                    var blocked = 0

                    for (lead in sourceLeads) {
                        currentCoroutineContext().ensureActive()
                        requireOwner(mode, target)
                        val mobile = LeadValidator.normalizeMobile(lead.mobile)
                        if (lead.id.isNotBlank() && (lead.id in targetDeleted || lead.id in sourceDeleted)) { blocked++; continue }
                        val byId = if (lead.id.isNotBlank()) targetById[lead.id] else null
                        if (byId != null && sameRecord(lead, byId)) {
                            idMap[lead.id] = byId.id
                            duplicates[byId.id] = byId
                            merged++
                            removed.add(lead.id)
                            continue
                        }
                        // An ID conflict takes precedence over a third record with the same phone:
                        // never overwrite either existing row or silently discard a distinct record.
                        val byMobile = if (byId == null && !lead.isDraft && mobile.isNotBlank()) targetMobiles[mobile] else null
                        if (byMobile != null) {
                            idMap[lead.id] = byMobile.id
                            duplicates[byMobile.id] = byMobile
                            merged++
                            removed.add(lead.id)
                            continue
                        }
                        val id = if (byId == null && lead.id.isNotBlank()) lead.id else remappedId(source, lead.id, reserved)
                        val mapped = lead.copy(ownerUid = target, id = id)
                        targetById[id] = mapped
                        idMap[lead.id] = id
                        additions[id] = mapped
                        if (!lead.isDraft && mobile.isNotBlank()) targetMobiles.getOrPut(mobile) { mapped }
                        removed.add(lead.id)
                    }

                    val sourceLogs = database.callLogDao.getAllForOwnerUnordered(source)
                    val existingLogs = database.callLogDao.getAllForOwnerUnordered(target)
                    val orphanIds = sourceLogs.map { it.leadId }.filterNot { it in sourceIds }.toSet()
                    val movedOrphans = mutableSetOf<String>()
                    for (orphan in orphanIds) {
                        if (orphan.isNotBlank() && orphan !in targetById && orphan !in targetDeleted && orphan !in sourceDeleted) {
                            idMap[orphan] = orphan
                            movedOrphans.add(orphan)
                        }
                    }
                    val mappedLogs = sourceLogs.filter { it.leadId in idMap }
                    val retainedHistory = sourceLogs.size - mappedLogs.size
                    val reconciled = CallLogReconciliation.forTarget(mappedLogs, existingLogs, target, idMap)
                    if (reconciled.isNotEmpty()) database.callLogDao.insertAll(reconciled)

                    val latest = linkedMapOf<String, String?>()
                    val mappedTargetIds = idMap.values.toSet()
                    val sourceByTarget = sourceLeads.filter { it.id in idMap }.groupBy { idMap.getValue(it.id) }
                    fun consider(id: String, value: String?) { if (!value.isNullOrBlank()) latest[id] = newerCall(latest[id], value) }
                    for (lead in sourceLeads) {
                        val id = idMap[lead.id] ?: continue
                        consider(id, lead.lastCall)
                    }
                    duplicates.values.forEach { consider(it.id, it.lastCall) }
                    mappedLogs.forEach { consider(idMap.getValue(it.leadId), it.callTime) }
                    existingLogs.filter { it.leadId in mappedTargetIds }.forEach { consider(it.leadId, it.callTime) }

                    val changed = linkedMapOf<String, LeadEntity>()
                    for (lead in additions.values) {
                        changed[lead.id] = lead.copy(lastCall = newerCall(lead.lastCall, latest[lead.id]))
                    }
                    for (lead in duplicates.values) {
                        val sourceMatches = sourceByTarget[lead.id].orEmpty()
                        var mergedLead = changed[lead.id] ?: lead
                        for (sourceLead in sourceMatches) mergedLead = fillMissing(mergedLead, sourceLead)
                        mergedLead = mergedLead.copy(lastCall = newerCall(mergedLead.lastCall, latest[lead.id]))
                        if (mergedLead != lead || lead.id in additions) changed[lead.id] = mergedLead
                    }
                    if (changed.isNotEmpty()) {
                        requireOwner(mode, target)
                        requireSource(mode, source, target)
                        if (mode == GuestMigrationMode.GUEST_TO_GUEST) database.leadDao.insertLeads(changed.values.toList())
                        else repository.insertLeads(changed.values.toList(), LeadWriteOrigin.LOCAL_IMPORT, scheduleSync = false)
                    }

                    val timestamp = now()
                    val removedIds = removed.toSet()
                    for (lead in sourceLeads.filter { it.id in removedIds }) {
                        if (lead.isDraft) database.syncDao.quarantinePendingForDraft(source, lead.id, timestamp)
                        else database.syncDao.quarantinePendingForMigration(source, lead.id, timestamp)
                        database.leadSyncMetadataDao.deleteMetadata(lead.id, source)
                        database.leadDao.deleteLeadById(lead.id, source)
                    }
                    for (orphan in movedOrphans) {
                        database.syncDao.quarantinePendingForMigration(source, orphan, timestamp)
                        database.leadSyncMetadataDao.deleteMetadata(orphan, source)
                        database.callLogDao.deleteForLead(source, orphan)
                    }
                    requireOwner(mode, target)
                    requireSource(mode, source, target)
                    currentCoroutineContext().ensureActive()
                    GuestMigrationResult(source, target, removed.size, additions.size, merged, blocked, reconciled.size, retainedHistory, changed.values.toList(), removed)
                }
                committed = result
                try { withContext(NonCancellable) { if (state?.finish(result, mode) == false) throw GuestMigrationStateException() } } catch (error: Exception) {
                    com.example.util.SafeDiagnostics.e("GuestMigration", "Could not persist committed transfer status", error)
                }
                if (!ownerCurrent(mode, target)) return@withLock result.copy(ownerChanged = true)
                currentCoroutineContext().ensureActive()
                result
            } catch (error: CancellationException) {
                if (committed == null) withContext(NonCancellable) { runCatching { state?.fail(source, target) } }
                throw error
            } catch (error: Exception) {
                if (committed != null) return@withLock committed.copy(ownerChanged = !ownerCurrent(mode, target))
                withContext(NonCancellable) { runCatching { state?.fail(source, target) } }
                throw error
            }
        }
    }

    private fun ownerCurrent(mode: GuestMigrationMode, target: String): Boolean {
        val user = activeOwner() ?: return false
        return target.isNotBlank() && user.uid == target && user.isAnonymous == (mode == GuestMigrationMode.GUEST_TO_GUEST)
    }

    private fun requireOwner(mode: GuestMigrationMode, target: String) {
        if (!ownerCurrent(mode, target)) throw GuestMigrationOwnerChangedException()
    }

    private fun requireSource(mode: GuestMigrationMode, source: String, target: String) {
        if (mode == GuestMigrationMode.LEGACY_TO_ACCOUNT) {
            if (source.isNotEmpty()) throw GuestMigrationInvalidException()
        } else if (source.isBlank() || source == target || !sourceAllowed(source)) {
            throw GuestMigrationInvalidException()
        }
    }

    private fun sameRecord(source: LeadEntity, target: LeadEntity): Boolean {
        if (source.isDraft || target.isDraft) return source.isDraft && target.isDraft && source.copy(ownerUid = target.ownerUid) == target
        val sourceMobile = LeadValidator.normalizeMobile(source.mobile)
        val targetMobile = LeadValidator.normalizeMobile(target.mobile)
        return sourceMobile == targetMobile || sourceMobile.isBlank() || targetMobile.isBlank()
    }

    /** Fill only empty optional values. Existing target fields win conflicts; call history is always reconciled. */
    private fun fillMissing(target: LeadEntity, source: LeadEntity): LeadEntity {
        if (target.isDraft || source.isDraft) return target
        val takeNotes = target.notes.isBlank() && source.notes.isNotBlank()
        val takeReminder = target.reminderDate.isBlank() && target.reminderTime.isBlank() &&
            source.reminderDate.isNotBlank() && source.reminderTime.isNotBlank()
        return target.copy(
            name = target.name.ifBlank { source.name },
            mobile = target.mobile.ifBlank { source.mobile },
            diseases = if (target.diseases.isBlank() || target.diseases.trim() == "[]") source.diseases else target.diseases,
            otherDisease = target.otherDisease.ifBlank { source.otherDisease },
            relation = target.relation.ifBlank { source.relation },
            otherRelation = target.otherRelation.ifBlank { source.otherRelation },
            notes = if (takeNotes) source.notes else target.notes,
            notesUpdatedAt = if (takeNotes) maxOf(target.notesUpdatedAt, source.notesUpdatedAt) else target.notesUpdatedAt,
            reminderDate = if (takeReminder) source.reminderDate else target.reminderDate,
            reminderTime = if (takeReminder) source.reminderTime else target.reminderTime,
            reminderNote = if (takeReminder || target.reminderNote.isBlank()) source.reminderNote.ifBlank { target.reminderNote } else target.reminderNote,
            reminderStatus = if (takeReminder) source.reminderStatus.ifBlank { target.reminderStatus } else target.reminderStatus,
            reminderRepeat = if (takeReminder) source.reminderRepeat else target.reminderRepeat,
            reminderUpdatedAt = if (takeReminder || (target.reminderNote.isBlank() && source.reminderNote.isNotBlank())) maxOf(target.reminderUpdatedAt, source.reminderUpdatedAt) else target.reminderUpdatedAt
        )
    }

    private fun remappedId(source: String, leadId: String, reserved: MutableSet<String>): String {
        var attempt = 0
        while (true) {
            val id = UUID.nameUUIDFromBytes("lifefresh:migration:v1:${source.length}:$source:${leadId.length}:$leadId:$attempt".toByteArray(Charsets.UTF_8)).toString()
            if (reserved.add(id)) return id
            attempt++
        }
    }

    companion object {
        private val callPattern = Regex("^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})(?:\\.(\\d{1,3}))?(Z|[+-]\\d{2}:?\\d{2})$")

        private fun callMillis(value: String?): Long? {
            if (value.isNullOrBlank()) return null
            val match = callPattern.matchEntire(value) ?: return null
            val zone = match.groupValues[8]
            val offset = if (zone == "Z") 0 else {
                val digits = zone.substring(1).replace(":", "")
                val hours = digits.take(2).toInt()
                val minutes = digits.takeLast(2).toInt()
                if (hours > 23 || minutes > 59) return null
                (if (zone[0] == '-') -1 else 1) * (hours * 60 + minutes) * 60_000
            }
            val base = value.substring(0, 19)
            val fraction = match.groupValues[7].padEnd(3, '0').ifEmpty { "000" }
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US).apply { isLenient = false; timeZone = TimeZone.getTimeZone("UTC") }
            val position = ParsePosition(0)
            val parsed = format.parse("$base.$fraction", position) ?: return null
            return if (position.index == 23) parsed.time - offset else null
        }

        private fun newerCall(current: String?, candidate: String?): String? {
            if (candidate.isNullOrBlank()) return current
            if (current.isNullOrBlank()) return candidate
            val currentMillis = callMillis(current)
            val candidateMillis = callMillis(candidate)
            return when {
                currentMillis == null && candidateMillis != null -> candidate
                currentMillis != null && candidateMillis == null -> current
                currentMillis != null && candidateMillis != null && candidateMillis > currentMillis -> candidate
                else -> current
            }
        }
    }
}
