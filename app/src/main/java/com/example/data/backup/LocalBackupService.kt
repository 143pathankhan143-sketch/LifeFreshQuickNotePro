package com.example.data.backup

import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.repository.LeadRepository
import com.example.leads.domain.LeadValidator
import com.example.sync.LeadWriteOrigin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Explicit local backup only. The caller supplies an authorized, captured owner and schedules side effects after commit. */
class LocalBackupService(
    private val database: AppDatabase,
    private val repository: LeadRepository,
    private val activeOwner: () -> String?,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    data class Result(
        val total: Int = 0,
        val imported: Int = 0,
        val skipped: Int = 0,
        val duplicates: Int = 0,
        val conflicts: Int = 0,
        val invalid: Int = 0,
        val failed: Int = 0,
        val importedCallLogs: Int = 0,
        val error: BackupError? = null,
        val importedLeads: List<LeadEntity> = emptyList()
    ) {
        val success: Boolean get() = error == null && failed == 0
        fun summary(context: android.content.Context? = null): String = if (error != null) backupErrorMessage(error, context) else if (context != null) {
            context.getString(com.example.R.string.backup_import_summary, imported, duplicates, conflicts, invalid, failed, importedCallLogs)
        } else "Import Complete!\nAdded: $imported records\nSkipped (Duplicates): $duplicates records\nConflicts: $conflicts\nInvalid: $invalid\nFailed: $failed\nCall history added: $importedCallLogs"
    }

    suspend fun export(ownerUid: String): String = withContext(Dispatchers.IO) {
        requireOwner(ownerUid)
        val snapshot = database.withTransaction {
            requireOwner(ownerUid)
            val leads = database.leadDao.getAllLeadsList(ownerUid)
            val logs = database.callLogDao.getAllForOwnerUnordered(ownerUid)
            requireOwner(ownerUid)
            leads to logs
        }
        requireOwner(ownerUid)
        if (snapshot.first.isEmpty()) "[]" else LocalBackupCodec.encode(snapshot.first, snapshot.second)
    }

    suspend fun import(ownerUid: String, text: String): Result = withContext(Dispatchers.IO) {
        var total = 0
        var invalid = 0
        var attempted = 0
        try {
            requireOwner(ownerUid)
            currentCoroutineContext().ensureActive()
            val parsed = LocalBackupCodec.parse(text, ownerUid, now())
            total = parsed.total
            invalid = parsed.invalid
            if (parsed.records.isEmpty() && parsed.invalid > 0) return@withContext Result(total = total, invalid = invalid, failed = invalid, error = BackupError.INVALID_RECORD)
            currentCoroutineContext().ensureActive()
            database.withTransaction {
                requireOwner(ownerUid)
                currentCoroutineContext().ensureActive()
                val existing = database.leadDao.getAllLeadsList(ownerUid)
                val byId = existing.associateByTo(mutableMapOf()) { it.id }
                val byMobile = mutableMapOf<String, LeadEntity>()
                existing.sortedBy { it.id }.filterNot { it.isDraft }.forEach { lead ->
                    val mobile = LeadValidator.normalizeMobile(lead.mobile)
                    if (mobile.isNotBlank()) byMobile.getOrPut(mobile) { lead }
                }
                val committable = mutableListOf<LocalBackupCodec.Record>()
                val mappedLogs = mutableListOf<com.example.data.database.CallLogEntity>()
                var duplicates = 0
                var conflicts = 0

                fun collectLogs(record: LocalBackupCodec.Record, targetId: String) {
                    mappedLogs.addAll(record.logs.map { it.copy(leadId = targetId) })
                }

                for (record in parsed.records) {
                    currentCoroutineContext().ensureActive()
                    val lead = record.lead
                    val mobile = LeadValidator.normalizeMobile(lead.mobile)
                    val sameId = byId[lead.id]
                    if (sameId != null) {
                        if (mobile.isNotBlank() && LeadValidator.normalizeMobile(sameId.mobile) != mobile) {
                            conflicts++
                        } else {
                            duplicates++
                            if (lead.isDraft == sameId.isDraft && mobile == LeadValidator.normalizeMobile(sameId.mobile)) collectLogs(record, sameId.id)
                        }
                        continue
                    }
                    val sameMobile = if (!lead.isDraft && mobile.isNotBlank()) byMobile[mobile] else null
                    if (sameMobile != null) {
                        duplicates++
                        collectLogs(record, sameMobile.id)
                        continue
                    }
                    byId[lead.id] = lead
                    if (!lead.isDraft && mobile.isNotBlank()) byMobile[mobile] = lead
                    committable.add(record)
                    collectLogs(record, lead.id)
                }
                attempted = committable.size
                if (committable.isNotEmpty()) {
                    repository.insertLeads(committable.map { it.lead }, LeadWriteOrigin.LOCAL_IMPORT, scheduleSync = false)
                }
                val logs = if (mappedLogs.isNotEmpty()) {
                    val existingLogs = database.callLogDao.getAllForOwnerUnordered(ownerUid)
                    val leadIds = mappedLogs.map { it.leadId }.distinct().associateWith { it }
                    val reconciled = CallLogReconciliation.forTarget(mappedLogs, existingLogs, ownerUid, leadIds)
                    if (reconciled.isNotEmpty()) database.callLogDao.insertAll(reconciled)
                    reconciled
                } else emptyList()
                requireOwner(ownerUid)
                currentCoroutineContext().ensureActive()
                Result(total = parsed.total, imported = committable.size, skipped = duplicates + conflicts, duplicates = duplicates,
                    conflicts = conflicts, invalid = parsed.invalid, importedCallLogs = logs.size, importedLeads = committable.map { it.lead })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            Result(total = total, invalid = invalid, failed = attempted, error = e.error)
        } catch (_: Exception) {
            Result(total = total, invalid = invalid, failed = attempted, error = BackupError.DATABASE)
        }
    }

    private fun requireOwner(ownerUid: String) {
        if (ownerUid.isBlank() || activeOwner()?.takeIf { it.isNotBlank() } != ownerUid) throw BackupException(BackupError.ACCOUNT_CHANGED)
    }
}
