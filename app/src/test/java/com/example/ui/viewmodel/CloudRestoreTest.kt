package com.example.ui.viewmodel

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.repository.LeadRepository
import com.example.sync.CloudRestoreAvailability
import com.example.sync.CloudRestoreDocument
import com.example.sync.CloudRestoreFailure
import com.example.sync.CloudRestoreFlow
import com.example.sync.CloudRestoreOutcome
import com.example.sync.CloudRestoreOwnerChangedException
import com.example.sync.CloudRestoreResult
import com.example.sync.CloudRestoreService
import com.example.sync.CloudRestoreSnapshot
import com.example.sync.LeadSyncMutationCoordinator
import com.example.sync.LeadWriteOrigin
import com.example.sync.SyncPreferences
import com.example.sync.SyncUser
import com.example.sync.model.RemoteLeadRecord
import com.example.sync.remote.RemoteLeadMapper
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class CloudRestoreTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: LeadRepository
    private lateinit var coordinator: LeadSyncMutationCoordinator
    private lateinit var service: CloudRestoreService
    private var active = "owner"

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val prefs = SyncPreferences(context).also { it.setAutomaticSyncEnabled(false) }
        coordinator = LeadSyncMutationCoordinator(context, database, database.leadDao, database.leadSyncMetadataDao, database.syncDao, prefs) { SyncUser("owner") }
        repository = LeadRepository(database.leadDao, coordinator)
        service = CloudRestoreService(database, repository, { active }, { 999L })
    }

    @After fun teardown() { database.close() }

    @Test fun snapshotSeparatesEmptyTombstonesDraftsInvalidAndValidRecords() {
        val valid = raw("valid")
        val snapshot = service.snapshot("owner", listOf(
            CloudRestoreDocument("valid", valid),
            CloudRestoreDocument("deleted", mapOf("id" to "deleted", "deleted" to true)),
            CloudRestoreDocument("draft", raw("draft") + ("draft" to "true")),
            CloudRestoreDocument("invalid", raw("invalid") + ("mobile" to "123")),
            CloudRestoreDocument("foreign", raw("foreign") + ("ownerUid" to "other")),
            CloudRestoreDocument("mismatch", raw("different")),
            CloudRestoreDocument("future", raw("future") + ("schemaVersion" to 2))
        ))
        assertEquals(listOf("valid"), snapshot.records.map { it.id })
        assertEquals(1, snapshot.tombstones)
        assertEquals(1, snapshot.drafts)
        assertEquals(4, snapshot.invalid)
        assertEquals(6, snapshot.excluded)
        assertEquals(CloudRestoreAvailability.AVAILABLE, snapshot.availability)
        assertEquals(CloudRestoreAvailability.EMPTY, service.snapshot("owner", emptyList()).availability)
        assertEquals(CloudRestoreAvailability.TOMBSTONES_ONLY, service.snapshot("owner", listOf(CloudRestoreDocument("dead", mapOf("deleted" to true)))).availability)
        assertEquals(CloudRestoreAvailability.DRAFTS_ONLY, service.snapshot("owner", listOf(CloudRestoreDocument("draft", raw("draft") + ("isDraft" to true)))).availability)
        assertEquals(CloudRestoreAvailability.INVALID_ONLY, service.snapshot("owner", listOf(CloudRestoreDocument("bad", raw("bad") + ("mobile" to "bad")))).availability)
        assertEquals(CloudRestoreAvailability.EXCLUDED_ONLY, service.snapshot("owner", listOf(CloudRestoreDocument("dead", mapOf("deleted" to true)), CloudRestoreDocument("draft", raw("draft") + ("isDraft" to true)))).availability)
        val duplicateId = service.snapshot("owner", listOf(CloudRestoreDocument("same", raw("same")), CloudRestoreDocument("same", mapOf("deleted" to true))))
        assertTrue(duplicateId.records.isEmpty())
        assertEquals(1, duplicateId.tombstones)
        assertEquals(1, duplicateId.invalid)
    }

    @Test fun mixedRestorePreservesAllowedFieldsMetadataAndOwnerWithoutSyncEcho() = runBlocking {
        val foreign = lead("valid", "other").copy(name = "Foreign row")
        database.leadDao.insertLead(foreign)
        val snapshot = service.snapshot("owner", listOf(
            CloudRestoreDocument("valid", raw("valid") + mapOf(
                "ownerUid" to "owner", "name" to "Synthetic Unicode ग्राहक", "mobile" to "+91 98765-43210",
                "diseases" to listOf("A", "B"), "otherDisease" to "Other disease", "relation" to "Other", "otherRelation" to "Relation detail",
                "status" to "Complete", "reminderDate" to "2026-12-20", "reminderTime" to "09:30", "reminderNote" to "Follow up",
                "reminderStatus" to "Pending", "reminderRepeat" to "WEEKLY", "notes" to "Notes", "archived" to true,
                "lastCall" to "2026-12-15T08:00:00Z", "timestamp" to 100L, "notesUpdatedAt" to 110L, "reminderUpdatedAt" to 120L,
                "updatedAt" to 200L, "serverVersion" to 7L, "deviceId" to "remote-device"
            )),
            CloudRestoreDocument("dead", mapOf("id" to "dead", "deleted" to true)),
            CloudRestoreDocument("draft", raw("draft") + ("isDraft" to true)),
            CloudRestoreDocument("invalid", raw("invalid") + ("mobile" to "bad"))
        ))
        val result = service.restore("owner", snapshot.records)
        assertEquals(listOf("valid"), result.restored.map { it.id })
        assertEquals(0, result.skipped)
        assertEquals(3, snapshot.excluded)
        val lead = database.leadDao.getLeadById("valid", "owner")!!
        assertEquals("owner", lead.ownerUid)
        assertEquals("Synthetic Unicode ग्राहक", lead.name)
        assertEquals("919876543210", lead.mobile)
        assertEquals("[\"A\",\"B\"]", lead.diseases)
        assertEquals("Other disease", lead.otherDisease)
        assertEquals("Other", lead.relation)
        assertEquals("Relation detail", lead.otherRelation)
        assertEquals("Complete", lead.status)
        assertEquals("2026-12-20", lead.reminderDate)
        assertEquals("09:30", lead.reminderTime)
        assertEquals("Follow up", lead.reminderNote)
        assertEquals("Pending", lead.reminderStatus)
        assertEquals("weekly", lead.reminderRepeat)
        assertEquals("Notes", lead.notes)
        assertTrue(lead.archived)
        assertEquals("2026-12-15T08:00:00Z", lead.lastCall)
        assertEquals(100L, lead.timestamp)
        assertEquals(110L, lead.notesUpdatedAt)
        assertEquals(120L, lead.reminderUpdatedAt)
        val meta = database.leadSyncMetadataDao.getByLeadId("valid", "owner")!!
        assertEquals("SYNCED", meta.syncState)
        assertEquals(200L, meta.localUpdatedAt)
        assertEquals(200L, meta.remoteUpdatedAt)
        assertEquals(7L, meta.serverVersion)
        assertEquals("remote-device", meta.originDeviceId)
        assertFalse(meta.deleted)
        assertEquals(0, database.syncDao.getPendingCount("owner"))
        assertTrue(database.leadSyncMetadataDao.getPendingSyncItems("owner").isEmpty())
        assertNull(database.leadDao.getLeadById("dead", "owner"))
        assertNull(database.leadDao.getLeadById("draft", "owner"))
        assertNull(database.leadDao.getLeadById("invalid", "owner"))
        assertEquals(foreign, database.leadDao.getLeadById("valid", "other"))
    }

    @Test fun localDraftDeletionAndPendingUpsertCannotBeResurrectedOrOverwritten() = runBlocking {
        database.leadDao.insertLead(lead("draft", "owner").copy(isDraft = true, mobile = ""))
        coordinator.upsertLead(lead("pending", "owner").copy(name = "Local pending"), LeadWriteOrigin.LOCAL_USER)
        coordinator.upsertLead(lead("deleted", "owner"), LeadWriteOrigin.LOCAL_USER)
        coordinator.deleteLead("deleted", "owner", LeadWriteOrigin.LOCAL_USER)
        val records = listOf(record("draft", "9876543211"), record("pending", "9876543212"), record("deleted", "9876543213"))
        val result = service.restore("owner", records)
        assertTrue(result.restored.isEmpty())
        assertEquals(3, result.skipped)
        assertTrue(database.leadDao.getLeadById("draft", "owner")!!.isDraft)
        assertEquals("Local pending", database.leadDao.getLeadById("pending", "owner")!!.name)
        assertNull(database.leadDao.getLeadById("deleted", "owner"))
        assertTrue(database.leadSyncMetadataDao.getByLeadId("deleted", "owner")!!.deleted)
        assertTrue(database.syncDao.getPendingMutationsForEntity("owner", "LEAD", "pending").any { it.operation == "UPSERT" })
    }

    @Test fun newerLocalFieldsAndAmbiguousEqualVersionsArePreservedAsConflicts() = runBlocking {
        val local = lead("same", "owner").copy(name = "Local", notes = "Local notes", notesUpdatedAt = 300L,
            reminderDate = "2026-12-20", reminderUpdatedAt = 400L, timestamp = 200L)
        database.leadDao.insertLead(local)
        val remote = record("same", "9876543210").copy(name = "Cloud", notes = "Cloud notes", notesUpdatedAt = 100L,
            reminderDate = "2026-12-21", reminderUpdatedAt = 100L, timestamp = 100L, updatedAt = 150L, serverVersion = 9L)
        val result = service.restore("owner", listOf(remote))
        assertTrue(result.restored.isEmpty())
        assertEquals(1, result.skipped)
        assertEquals(1, result.conflicts)
        assertEquals(local, database.leadDao.getLeadById("same", "owner"))
        val conflict = database.syncDao.getUnresolvedConflicts("owner").single()
        assertEquals("LOCAL", conflict.winner)
        assertEquals("same", conflict.entityId)
        assertTrue(conflict.localPayload.contains("Local notes"))
        assertTrue(conflict.remotePayload.contains("Cloud notes"))
        database.syncDao.markConflictResolved("owner", conflict.conflictId, 1000L)
        val repeated = service.restore("owner", listOf(remote))
        assertEquals(1, repeated.skipped)
        assertEquals(0, repeated.conflicts)

        val equal = lead("equal", "owner").copy(name = "Local equal", timestamp = 100L)
        database.leadDao.insertLead(equal)
        val equalResult = service.restore("owner", listOf(record("equal", "9876543211").copy(name = "Cloud equal", timestamp = 100L, updatedAt = 100L)))
        assertEquals(1, equalResult.conflicts)
        assertEquals(equal, database.leadDao.getLeadById("equal", "owner"))
    }

    @Test fun normalizedDuplicatesAreSkippedAndCloudOrderIsDeterministic() = runBlocking {
        database.leadDao.insertLead(lead("existing", "owner").copy(mobile = "98765-43210"))
        val records = listOf(record("c", "918888877777"), record("a", "9876543210"), record("b", "+91 88888-77777"))
        val result = service.restore("owner", records)
        assertEquals(listOf("b"), result.restored.map { it.id })
        assertEquals(2, result.skipped)
        assertEquals(2, result.conflicts)
        assertNull(database.leadDao.getLeadById("a", "owner"))
        assertNull(database.leadDao.getLeadById("c", "owner"))
        assertEquals("918888877777", database.leadDao.getLeadById("b", "owner")!!.mobile)
        assertEquals(2, database.syncDao.countUnresolvedConflicts("owner"))
    }

    @Test fun sameIdTombstoneAlwaysWinsAndDuplicateValidIdChoosesNewest() = runBlocking {
        val tombstone = record("same", "9876543210").copy(deleted = true)
        val valid = record("same", "9876543210")
        val first = service.restore("owner", listOf(valid, tombstone))
        assertEquals(2, first.skipped)
        assertNull(database.leadDao.getLeadById("same", "owner"))
        assertNull(database.leadSyncMetadataDao.getByLeadId("same", "owner"))
        val older = record("id", "9876543211").copy(name = "Old", updatedAt = 100L)
        val newer = older.copy(name = "New", updatedAt = 200L)
        val second = service.restore("owner", listOf(older, newer))
        assertEquals(listOf("id"), second.restored.map { it.id })
        assertEquals(1, second.skipped)
        assertEquals("New", database.leadDao.getLeadById("id", "owner")!!.name)
    }

    @Test fun ownerSwitchBeforeWriteAndAtCommitRollsBackEverything() = runBlocking {
        active = "other"
        try {
            service.restore("owner", listOf(record("before", "9876543210")))
            fail("Expected owner switch")
        } catch (_: CloudRestoreOwnerChangedException) { }
        assertTrue(database.leadDao.getAllLeadsList("owner").isEmpty())
        assertTrue(database.leadDao.getAllLeadsList("other").isEmpty())
        active = "owner"
        var checks = 0
        val changing = CloudRestoreService(database, repository, { if (++checks == 3) "other" else "owner" })
        try {
            changing.restore("owner", listOf(record("a", "9876543210"), record("b", "9876543211")))
            fail("Expected owner switch at commit")
        } catch (_: CloudRestoreOwnerChangedException) { }
        assertTrue(database.leadDao.getAllLeadsList("owner").isEmpty())
        assertNull(database.leadSyncMetadataDao.getByLeadId("a", "owner"))
        assertEquals(0, database.syncDao.getPendingCount("owner"))
    }

    @Test fun legacyMissingTimestampsAreNotFabricated() = runBlocking {
        val record = record("legacy", "9876543210")
        assertEquals(1, service.restore("owner", listOf(record)).restored.size)
        val lead = database.leadDao.getLeadById("legacy", "owner")!!
        val meta = database.leadSyncMetadataDao.getByLeadId("legacy", "owner")!!
        assertEquals(0L, lead.timestamp)
        assertEquals(0L, meta.localUpdatedAt)
        assertNull(meta.remoteUpdatedAt)
        assertEquals(0L, meta.serverVersion)
    }

    @Test fun repeatedRestoreIsIdempotentAndDoesNotDowngradeKnownMetadata() = runBlocking {
        val record = record("id", "9876543210").copy(timestamp = 100L, updatedAt = 200L, serverVersion = 2L)
        assertEquals(1, service.restore("owner", listOf(record)).restored.size)
        val first = database.leadSyncMetadataDao.getByLeadId("id", "owner")!!
        database.leadSyncMetadataDao.insertOrUpdate(first.copy(localUpdatedAt = 400L, remoteUpdatedAt = 350L, serverVersion = 8L))
        assertEquals(1, service.restore("owner", listOf(record)).restored.size)
        val meta = database.leadSyncMetadataDao.getByLeadId("id", "owner")!!
        assertEquals(400L, meta.localUpdatedAt)
        assertEquals(350L, meta.remoteUpdatedAt)
        assertEquals(8L, meta.serverVersion)
        assertEquals(1, database.leadDao.getAllLeadsList("owner").size)
        assertEquals(0, database.syncDao.getPendingCount("owner"))
    }

    @Test fun databaseFailureRollsBackEarlierRowsAndMetadata() = runBlocking {
        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_cloud_restore BEFORE INSERT ON leads WHEN NEW.id = 'fail' BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        try {
            service.restore("owner", listOf(record("a", "9876543210"), record("fail", "9876543211")))
            fail("Expected database failure")
        } catch (_: Exception) { }
        assertNull(database.leadDao.getLeadById("a", "owner"))
        assertNull(database.leadDao.getLeadById("fail", "owner"))
        assertNull(database.leadSyncMetadataDao.getByLeadId("a", "owner"))
        assertEquals(0, database.syncDao.getPendingCount("owner"))
    }

    @Test fun flowRefreshesAfterPromptAndTombstoneOnlyNeverAppliesOrSchedules() = runBlocking {
        var fetches = 0
        var applied = 0
        var reminders = 0
        val flow = CloudRestoreFlow(
            fetch = { if (++fetches == 1) CloudRestoreSnapshot(listOf(record("id", "9876543210"))) else CloudRestoreSnapshot(emptyList(), tombstones = 1) },
            applyRestore = { _, _, _ -> applied++; CloudRestoreResult(emptyList(), 0) },
            activeOwner = { "owner" },
            reminders = { _, _, _ -> reminders++ }
        )
        assertTrue(flow.query("owner") is CloudRestoreOutcome.Query)
        val outcome = flow.restore("owner")
        assertTrue(outcome is CloudRestoreOutcome.Empty)
        assertEquals(CloudRestoreAvailability.TOMBSTONES_ONLY, (outcome as CloudRestoreOutcome.Empty).snapshot.availability)
        assertEquals(2, fetches)
        assertEquals(0, applied)
        assertEquals(0, reminders)
    }

    @Test fun flowDistinguishesNetworkPermissionAndAccountSwitch() = runBlocking {
        var activeOwner = "owner"
        val network = CloudRestoreFlow(fetch = { throw IOException("synthetic offline") }, applyRestore = { _, _, _ -> CloudRestoreResult(emptyList(), 0) }, activeOwner = { activeOwner })
        assertEquals(CloudRestoreFailure.NETWORK, (network.query("owner") as CloudRestoreOutcome.ReadFailed).failure)
        val permission = CloudRestoreFlow(fetch = { throw FirebaseFirestoreException("synthetic", FirebaseFirestoreException.Code.PERMISSION_DENIED) }, applyRestore = { _, _, _ -> CloudRestoreResult(emptyList(), 0) }, activeOwner = { activeOwner })
        assertEquals(CloudRestoreFailure.PERMISSION, (permission.restore("owner") as CloudRestoreOutcome.ReadFailed).failure)
        assertEquals(CloudRestoreFailure.NETWORK, CloudRestoreFailure.from(Exception("wrapper", IOException("synthetic"))))
        var applied = 0
        val switching = CloudRestoreFlow(fetch = { activeOwner = "other"; CloudRestoreSnapshot(listOf(record("id", "9876543210"))) }, applyRestore = { _, _, _ -> applied++; CloudRestoreResult(emptyList(), 0) }, activeOwner = { activeOwner })
        assertTrue(switching.restore("owner") is CloudRestoreOutcome.AccountChanged)
        assertEquals(0, applied)
    }

    @Test fun flowSchedulesRemindersOnlyAfterCommitAndDoesNotReportFailureAsSuccess() = runBlocking {
        var committed = false
        var reminders = 0
        val lead = lead("id", "owner")
        val flow = CloudRestoreFlow(
            fetch = { CloudRestoreSnapshot(listOf(record("id", "9876543210"))) },
            applyRestore = { _, _, _ -> committed = true; CloudRestoreResult(listOf(lead), 0) },
            activeOwner = { "owner" },
            reminders = { owner, leads, current -> assertTrue(committed); assertTrue(current()); assertEquals("owner", owner); assertEquals(listOf(lead), leads); reminders++ }
        )
        assertTrue(flow.restore("owner") is CloudRestoreOutcome.Restored)
        assertEquals(1, reminders)
        val failed = CloudRestoreFlow(fetch = { CloudRestoreSnapshot(listOf(record("id", "9876543210"))) }, applyRestore = { _, _, _ -> throw IllegalStateException("synthetic failure") }, activeOwner = { "owner" }, reminders = { _, _, _ -> reminders++ })
        assertTrue(failed.restore("owner") is CloudRestoreOutcome.WriteFailed)
        assertEquals(1, reminders)
    }

    @Test fun staleGenerationIsRejectedEvenIfTheSameOwnerReturns() = runBlocking {
        var generation = 1L
        var applied = 0
        val flow = CloudRestoreFlow(
            fetch = { generation++; CloudRestoreSnapshot(listOf(record("id", "9876543210"))) },
            applyRestore = { _, _, _ -> applied++; CloudRestoreResult(emptyList(), 0) },
            activeOwner = { "owner" }
        )
        assertTrue(flow.restore("owner") { generation == 1L } is CloudRestoreOutcome.AccountChanged)
        assertEquals(0, applied)
    }

    @Test fun accountSwitchAfterApplyDoesNotScheduleRemindersForTheNewOwner() = runBlocking {
        var activeOwner = "owner"
        var reminders = 0
        val flow = CloudRestoreFlow(
            fetch = { CloudRestoreSnapshot(listOf(record("id", "9876543210"))) },
            applyRestore = { _, _, _ -> activeOwner = "other"; CloudRestoreResult(listOf(lead("id", "owner")), 0) },
            activeOwner = { activeOwner },
            reminders = { _, _, _ -> reminders++ }
        )
        assertTrue(flow.restore("owner") is CloudRestoreOutcome.AccountChanged)
        assertEquals(0, reminders)
    }

    @Test fun concurrentRestoreIsBusyAndDoesNotFetchTwice() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var fetches = 0
        val flow = CloudRestoreFlow(
            fetch = { fetches++; gate.await(); CloudRestoreSnapshot(emptyList()) },
            applyRestore = { _, _, _ -> CloudRestoreResult(emptyList(), 0) },
            activeOwner = { "owner" }
        )
        val first = async(start = CoroutineStart.UNDISPATCHED) { flow.restore("owner") }
        assertTrue(flow.restore("owner") is CloudRestoreOutcome.Busy)
        assertEquals(1, fetches)
        gate.complete(Unit)
        assertTrue(first.await() is CloudRestoreOutcome.Empty)
    }

    private fun raw(id: String): Map<String, Any?> = mapOf("id" to id, "name" to "Synthetic", "mobile" to "9876543210", "schemaVersion" to 1)

    private fun record(id: String, mobile: String): RemoteLeadRecord = RemoteLeadMapper.mapToRemoteLeadRecord(id, raw(id) + ("mobile" to mobile))

    private fun lead(id: String, owner: String): LeadEntity = LeadEntity(
        id = id, name = "Synthetic", mobile = "9876543210", diseases = "[]", otherDisease = "", relation = "Self", otherRelation = "",
        status = "Pending", reminderDate = "", reminderTime = "", reminderNote = "", reminderStatus = "Pending", notes = "", timestamp = 0L, ownerUid = owner
    )
}
