package com.example.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.database.CallLogEntity
import com.example.data.database.LeadEntity
import com.example.data.database.LeadSyncMetadataEntity
import com.example.data.repository.LeadRepository
import com.example.sync.LeadSyncMutationCoordinator
import com.example.sync.SyncPreferences
import com.example.sync.SyncUser
import com.example.sync.local.SyncOutboxEntity
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalBackupServiceTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: LeadRepository
    private lateinit var service: LocalBackupService
    private var active = "synthetic-owner"

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val prefs = SyncPreferences(context).also { it.setAutomaticSyncEnabled(false) }
        val coordinator = LeadSyncMutationCoordinator(context, db, db.leadDao, db.leadSyncMetadataDao, db.syncDao, prefs) { SyncUser(active) }
        repository = LeadRepository(db.leadDao, coordinator)
        service = LocalBackupService(db, repository, { active })
    }

    @After fun teardown() { db.close() }

    @Test fun importBindsOwnerPreservesDraftAndQueuesOnlyNormalLead() = runBlocking {
        val draft = lead("draft", "foreign-owner", true).copy(mobile = "")
        val normal = lead("normal", "foreign-owner")
        val log = CallLogEntity("foreign-owner", "log", "normal", "2026-12-16T08:00:00Z", "answered", "Synthetic")
        val result = service.import(active, LocalBackupCodec.encode(listOf(draft, normal), listOf(log)))
        assertTrue(result.success)
        assertEquals(2, result.imported)
        assertEquals(1, result.importedCallLogs)
        assertEquals("synthetic-owner", db.leadDao.getLeadById("draft", active)?.ownerUid)
        assertTrue(db.leadDao.getLeadById("draft", active)!!.isDraft)
        assertEquals("synthetic-owner", db.callLogDao.getAllForOwnerUnordered(active).single().ownerUid)
        assertEquals(listOf("normal"), db.syncDao.getMutationsByState(active, "PENDING").map { it.entityId })
        assertTrue(db.leadDao.getAllLeadsList("foreign-owner").isEmpty())
    }

    @Test fun normalizedDuplicatesWithinFileAndExistingIdConflictsNeverOverwrite() = runBlocking {
        db.leadDao.insertLead(lead("existing", active).copy(mobile = "9876543210"))
        val array = JSONArray()
            .put(record("existing", "9999999999"))
            .put(record("new", "+91 88888-77777"))
            .put(record("duplicate", "918888877777"))
        val result = service.import(active, array.toString())
        assertTrue(result.success)
        assertEquals(1, result.imported)
        assertEquals(1, result.conflicts)
        assertEquals(1, result.duplicates)
        assertEquals("9876543210", db.leadDao.getLeadById("existing", active)?.mobile)
        assertEquals("918888877777", db.leadDao.getLeadById("new", active)?.mobile)
        assertNull(db.leadDao.getLeadById("duplicate", active))
    }

    @Test fun accountSwitchBeforeWriteIsRejectedAndSwitchAtCommitRollsBack() = runBlocking {
        val encoded = LocalBackupCodec.encode(listOf(lead("id", active)), emptyList())
        active = "other-owner"
        assertEquals(BackupError.ACCOUNT_CHANGED, service.import("synthetic-owner", encoded).error)
        assertTrue(db.leadDao.getAllLeadsList("synthetic-owner").isEmpty())
        active = "synthetic-owner"
        var checks = 0
        val changing = LocalBackupService(db, repository, { if (++checks == 3) "other-owner" else "synthetic-owner" })
        val result = changing.import(active, encoded)
        assertEquals(BackupError.ACCOUNT_CHANGED, result.error)
        assertTrue(db.leadDao.getAllLeadsList(active).isEmpty())
        assertTrue(db.syncDao.getMutationsByState(active, "PENDING").isEmpty())
    }

    @Test fun blankOwnerAndEmptyInputAreRejectedWithoutWrites() = runBlocking {
        val encoded = LocalBackupCodec.encode(listOf(lead("id", active)), emptyList())
        assertEquals(BackupError.ACCOUNT_CHANGED, service.import("", encoded).error)
        try { service.export(""); fail("expected blank owner") } catch (e: BackupException) { assertEquals(BackupError.ACCOUNT_CHANGED, e.error) }
        assertEquals(BackupError.EMPTY, service.import(active, "[]").error)
        assertTrue(db.leadDao.getAllLeadsList(active).isEmpty())
    }

    @Test fun ownerChangeAfterCommitReportsAccountChangeWithoutClaimingRollback() = runBlocking {
        val encoded = LocalBackupCodec.encode(listOf(lead("id", active)), emptyList())
        var checks = 0
        val changing = LocalBackupService(db, repository, { if (++checks == 4) "other-owner" else active })
        val result = changing.import(active, encoded)
        assertEquals(BackupError.ACCOUNT_CHANGED, result.error)
        assertEquals(1, result.imported)
        assertEquals(0, result.failed)
        assertNotNull(db.leadDao.getLeadById("id", active))
    }

    @Test fun databaseFailureRollsBackLeadLogsAndOutbox() = runBlocking {
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_import BEFORE INSERT ON call_logs WHEN NEW.note = 'fail' BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        val lead = lead("id", active)
        val log = CallLogEntity(active, "log", "id", "2026-12-16T08:00:00Z", "answered", "fail")
        val result = service.import(active, LocalBackupCodec.encode(listOf(lead), listOf(log)))
        assertEquals(BackupError.DATABASE, result.error)
        assertEquals(1, result.failed)
        assertNull(db.leadDao.getLeadById("id", active))
        assertTrue(db.callLogDao.getAllForOwnerUnordered(active).isEmpty())
        assertTrue(db.syncDao.getMutationsByState(active, "PENDING").isEmpty())
    }

    @Test fun callLogIdCollisionDoesNotOverwriteExistingHistory() = runBlocking {
        val existing = CallLogEntity(active, "collision", "other-lead", "2026-12-16T08:00:00Z", "answered", "Existing")
        db.callLogDao.insert(existing)
        val incoming = existing.copy(leadId = "new-lead", note = "Incoming")
        val result = service.import(active, LocalBackupCodec.encode(listOf(lead("new-lead", active)), listOf(incoming)))
        assertTrue(result.success)
        val logs = db.callLogDao.getAllForOwnerUnordered(active)
        assertEquals(2, logs.size)
        assertTrue(logs.any { it.id == "collision" && it.note == "Existing" })
        assertTrue(logs.any { it.id != "collision" && it.note == "Incoming" })
    }

    @Test fun duplicateImportsMergeCallHistoryWithoutOverwritingExistingLead() = runBlocking {
        val existing = lead("existing", active).copy(name = "Keep local")
        db.leadDao.insertLead(existing)
        val incoming = lead("incoming", "foreign-owner").copy(name = "Do not overwrite", mobile = "98765-43210")
        val log = CallLogEntity("foreign-owner", "history", "incoming", "2026-12-16T08:00:00Z", "answered", "Synthetic")
        val result = service.import(active, LocalBackupCodec.encode(listOf(incoming), listOf(log)))
        assertTrue(result.success)
        assertEquals(0, result.imported)
        assertEquals(1, result.duplicates)
        assertEquals(1, result.importedCallLogs)
        assertEquals("Keep local", db.leadDao.getLeadById("existing", active)?.name)
        assertEquals("existing", db.callLogDao.getAllForOwnerUnordered(active).single().leadId)
        assertEquals(0, service.import(active, LocalBackupCodec.encode(listOf(incoming), listOf(log))).importedCallLogs)
    }

    @Test fun normalImportCanShareMobileWithExistingDraftWithoutPromotingIt() = runBlocking {
        db.leadDao.insertLead(lead("draft", active, true))
        val normal = lead("normal", "foreign-owner")
        val result = service.import(active, LocalBackupCodec.encode(listOf(normal), emptyList()))
        assertTrue(result.success)
        assertEquals(1, result.imported)
        assertTrue(db.leadDao.getLeadById("draft", active)!!.isDraft)
        assertFalse(db.leadDao.getLeadById("normal", active)!!.isDraft)
    }

    @Test fun exportUsesCurrentOwnerSnapshotAndEmptyBackupIsCompatible() = runBlocking {
        db.leadDao.insertLead(lead("a", active))
        db.leadDao.insertLead(lead("b", "other-owner"))
        db.callLogDao.insert(CallLogEntity(active, "a-log", "a", "2026-12-16T08:00:00Z", "answered", "A"))
        db.callLogDao.insert(CallLogEntity("other-owner", "b-log", "b", "2026-12-16T08:00:00Z", "answered", "B"))
        val parsed = LocalBackupCodec.parse(service.export(active), active)
        assertEquals(listOf("a"), parsed.records.map { it.lead.id })
        assertEquals(listOf("a-log"), parsed.records.single().logs.map { it.id })
        active = "empty-owner"
        assertEquals("[]", service.export(active))
    }

    @Test fun importDoesNotReviveKnownDeletedIdsOrAttachTheirHistory() = runBlocking {
        repository.insertLead(lead("deleted", active))
        repository.deleteLeadById("deleted", active)
        val log = CallLogEntity(active, "history", "deleted", "2026-12-16T08:00:00Z", "answered", "Synthetic")
        val result = service.import(active, LocalBackupCodec.encode(listOf(lead("deleted", active)), listOf(log)))
        assertTrue(result.success)
        assertEquals(0, result.imported)
        assertEquals(1, result.conflicts)
        assertEquals(0, result.importedCallLogs)
        assertNull(db.leadDao.getLeadById("deleted", active))
        assertTrue(db.leadSyncMetadataDao.getByLeadId("deleted", active)!!.deleted)
        assertTrue(db.callLogDao.getAllForOwnerUnordered(active).isEmpty())
        val operations = db.syncDao.getMutationsByState(active, "PENDING").map { it.operation }
        assertEquals(1, operations.count { it == "DELETE" })
        assertEquals(1, operations.count { it == "UPSERT" })
    }

    @Test fun pendingDeleteWithoutMetadataBlocksImportButForeignTombstoneDoesNot() = runBlocking {
        db.syncDao.insertMutation(SyncOutboxEntity("pending", active, "LEAD", "pending-id", "DELETE", 1L, "synthetic", createdAtUtc = 1L, updatedAtUtc = 1L))
        db.leadSyncMetadataDao.insertOrUpdate(LeadSyncMetadataEntity(ownerUid = "other-owner", leadId = "foreign-id", localUpdatedAt = 1L, deleted = true))
        val pending = lead("pending-id", active)
        val foreign = lead("foreign-id", active).copy(mobile = "8888888888")
        val result = service.import(active, LocalBackupCodec.encode(listOf(pending, foreign), emptyList()))
        assertTrue(result.success)
        assertEquals(1, result.imported)
        assertEquals(1, result.conflicts)
        assertNull(db.leadDao.getLeadById("pending-id", active))
        assertNotNull(db.leadDao.getLeadById("foreign-id", active))
    }

    @Test fun sameIdDraftIsNotPromotedByNormalImport() = runBlocking {
        db.leadDao.insertLead(lead("same", active, true))
        val result = service.import(active, LocalBackupCodec.encode(listOf(lead("same", active)), emptyList()))
        assertTrue(result.success)
        assertEquals(0, result.imported)
        assertEquals(1, result.duplicates)
        assertTrue(db.leadDao.getLeadById("same", active)!!.isDraft)
        assertTrue(db.syncDao.getMutationsByState(active, "PENDING").isEmpty())
    }

    @Test fun untrustedOwnerAndSyncFieldsAreIgnoredOnImport() = runBlocking {
        val item = record("id", "9876543210").apply {
            put("ownerUid", "foreign-owner"); put("syncState", "SYNCED"); put("authToken", "synthetic")
        }
        val result = service.import(active, JSONArray().put(item).toString())
        assertTrue(result.success)
        assertEquals(active, db.leadDao.getLeadById("id", active)?.ownerUid)
        assertNull(db.leadDao.getLeadById("id", "foreign-owner"))
    }

    @Test fun summaryIncludesTotalSkippedAndSeparateDuplicateConflictCounts() {
        val summary = LocalBackupService.Result(total = 4, imported = 1, duplicates = 2, conflicts = 1, invalid = 0, failed = 0, importedCallLogs = 2).summary()
        assertTrue(summary.contains("Skipped (duplicates/conflicts): 3"))
        assertTrue(summary.contains("Duplicates: 2"))
        assertTrue(summary.contains("Conflicts: 1"))
        assertTrue(summary.contains("Call history added: 2"))
    }

    @Test fun exportRechecksOwnerAfterEncodingAndRejectsUnimportableData() = runBlocking {
        db.leadDao.insertLead(lead("id", active))
        var checks = 0
        val changing = LocalBackupService(db, repository, { if (++checks == 5) "other-owner" else active })
        try { changing.export(active); fail("expected owner change") } catch (e: BackupException) { assertEquals(BackupError.ACCOUNT_CHANGED, e.error) }
        db.leadDao.insertLead(lead("id", active).copy(notes = "x".repeat(20_001)))
        try { service.export(active); fail("expected unimportable export") } catch (e: BackupException) { assertEquals(BackupError.EXPORT_INVALID, e.error) }
    }

    private fun record(id: String, mobile: String) = JSONObject().apply { put("id", id); put("name", "Synthetic"); put("mobile", mobile) }
    private fun lead(id: String, owner: String, draft: Boolean = false) = LeadEntity(id, "Synthetic", "9876543210", "[]", "", "Self", "", "Pending", "", "", "", "Pending", ownerUid = owner, isDraft = draft)
}
