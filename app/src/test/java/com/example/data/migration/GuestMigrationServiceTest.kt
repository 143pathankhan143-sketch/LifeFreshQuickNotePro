package com.example.data.migration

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
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class GuestMigrationServiceTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: LeadRepository
    private lateinit var state: GuestMigrationState
    private lateinit var service: GuestMigrationService
    private var active: SyncUser? = SyncUser(target)
    private var allowed = true

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("lifefresh_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("lifefresh_guest_transition_prefs", Context.MODE_PRIVATE).edit().clear().putString("pending_guest_owner_uid", guest).commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val prefs = SyncPreferences(context).also { it.setAutomaticSyncEnabled(false) }
        val coordinator = LeadSyncMutationCoordinator(context, db, db.leadDao, db.leadSyncMetadataDao, db.syncDao, prefs) { SyncUser(target) }
        repository = LeadRepository(db.leadDao, coordinator)
        state = GuestMigrationState(context)
        service = GuestMigrationService(db, repository, { active }, { allowed }, state)
    }

    @After fun teardown() { db.close() }

    @Test fun guestMoveMergesNormalizedPhonePreservesHistoryAndQueuesOnlyNormal() = runBlocking {
        db.leadDao.insertLead(lead("existing", target, "919876543210").copy(name = "Target", notes = "", lastCall = "2026-12-16T08:30:00Z"))
        db.callLogDao.insert(log(target, "existing-log", "existing", "2026-12-16T08:30:00Z", "Target history"))
        db.leadDao.insertLead(lead("guest-dup", guest, "+91 98765-43210").copy(name = "Guest", notes = "Guest note", lastCall = "2026-12-16T10:00:00+01:00"))
        db.leadDao.insertLead(lead("draft", guest, "", true))
        db.callLogDao.insert(log(guest, "guest-log", "guest-dup", "2026-12-16T10:00:00Z", "Guest history"))
        db.callLogDao.insert(log(guest, "draft-log", "draft", "2026-12-16T09:00:00Z", "Draft history"))

        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)

        assertTrue(result.complete)
        assertEquals(2, result.processed)
        assertEquals(1, result.added)
        assertEquals(1, result.merged)
        assertEquals(2, result.history)
        assertTrue(db.leadDao.getAllLeadsList(guest).isEmpty())
        assertTrue(db.callLogDao.getAllForOwnerUnordered(guest).isEmpty())
        val existing = db.leadDao.getLeadById("existing", target)!!
        assertEquals("Target", existing.name)
        assertEquals("Guest note", existing.notes)
        assertEquals("2026-12-16T10:00:00Z", existing.lastCall)
        assertTrue(db.leadDao.getLeadById("draft", target)!!.isDraft)
        assertEquals(setOf("existing", "draft"), db.callLogDao.getAllForOwnerUnordered(target).map { it.leadId }.toSet())
        assertEquals(listOf("existing"), db.syncDao.getMutationsByState(target, "PENDING").map { it.entityId })
        assertEquals(GuestMigrationState.Phase.COMPLETE, state.status(guest, target)?.phase)
        assertTrue(state.needsSync(target))
    }

    @Test fun sameIdDifferentPhoneGetsStableNewIdWithoutOverwritingTarget() = runBlocking {
        db.leadDao.insertLead(lead("collision", target, "9876543210").copy(notes = "Target"))
        db.leadDao.insertLead(lead("collision", guest, "9123456789").copy(notes = "Guest"))
        db.callLogDao.insert(log(guest, "same-log", "collision", "2026-12-16T08:00:00Z", "Guest history"))
        db.callLogDao.insert(log(target, "same-log", "collision", "2026-12-16T08:00:00Z", "Target history"))
        val expected = UUID.nameUUIDFromBytes("lifefresh:migration:v1:${guest.length}:$guest:${"collision".length}:collision:0".toByteArray(Charsets.UTF_8)).toString()

        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)

        assertEquals(1, result.added)
        assertEquals("Target", db.leadDao.getLeadById("collision", target)?.notes)
        assertEquals("Guest", db.leadDao.getLeadById(expected, target)?.notes)
        val logs = db.callLogDao.getAllForOwnerUnordered(target)
        assertEquals(setOf("collision", expected), logs.map { it.leadId }.toSet())
        assertEquals(2, logs.size)
        assertTrue(logs.any { it.id == "same-log" && it.leadId == "collision" })
    }

    @Test fun duplicateSourceRowsAreMergedOnceAndDraftsNeverPromote() = runBlocking {
        db.leadDao.insertLead(lead("a", guest, "9123456789"))
        db.leadDao.insertLead(lead("b", guest, "91234-56789").copy(notes = "Second"))
        db.leadDao.insertLead(lead("draft", guest, "9123456789", true))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertEquals(3, result.processed)
        assertEquals(2, result.added)
        assertEquals(1, result.merged)
        assertEquals(setOf("a", "draft"), db.leadDao.getAllLeadsList(target).map { it.id }.toSet())
        assertTrue(db.leadDao.getLeadById("draft", target)!!.isDraft)
        assertEquals(listOf("a"), db.syncDao.getMutationsByState(target, "PENDING").map { it.entityId })
    }

    @Test fun blankLegacyIdIsRemappedAndItsHistoryFollows() = runBlocking {
        db.leadDao.insertLead(lead("", guest, "9123456789"))
        db.callLogDao.insert(log(guest, "log", "", "2026-12-16T08:00:00Z", "Synthetic"))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        val migrated = db.leadDao.getAllLeadsList(target).single()
        assertTrue(migrated.id.isNotBlank())
        assertEquals(migrated.id, db.callLogDao.getAllForOwnerUnordered(target).single().leadId)
        assertEquals(1, result.added)
    }

    @Test fun sameIdDraftAndNormalAreKeptSeparateWithoutPromotion() = runBlocking {
        db.leadDao.insertLead(lead("draft-id", target, "9123456789", true))
        db.leadDao.insertLead(lead("draft-id", guest, "9123456789"))
        db.leadDao.insertLead(lead("normal-id", target, "9876543210"))
        db.leadDao.insertLead(lead("normal-id", guest, "9876543210", true))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertEquals(2, result.added)
        assertTrue(db.leadDao.getLeadById("draft-id", target)!!.isDraft)
        assertFalse(db.leadDao.getLeadById("normal-id", target)!!.isDraft)
        val targetLeads = db.leadDao.getAllLeadsList(target)
        assertEquals(4, targetLeads.size)
        assertEquals(2, targetLeads.count { it.isDraft })
        assertEquals(1, db.syncDao.getMutationsByState(target, "PENDING").size)
    }

    @Test fun sourceOutboxIsQuarantinedOnlyForProcessedLead() = runBlocking {
        db.leadDao.insertLead(lead("move", guest, "9123456789"))
        db.leadDao.insertLead(lead("draft", guest, "", true))
        db.syncDao.insertMutation(SyncOutboxEntity("move-outbox", guest, "LEAD", "move", "UPSERT", 1, "hash", createdAtUtc = 1, updatedAtUtc = 1))
        db.syncDao.insertMutation(SyncOutboxEntity("draft-outbox", guest, "LEAD", "draft", "UPSERT", 1, "hash", createdAtUtc = 1, updatedAtUtc = 1))
        db.syncDao.insertMutation(SyncOutboxEntity("foreign-outbox", "foreign", "LEAD", "move", "UPSERT", 1, "hash", createdAtUtc = 1, updatedAtUtc = 1))
        service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertEquals("MIGRATED_LOCAL_DATA", db.syncDao.getMutation(guest, "move-outbox")?.lastErrorClass)
        assertEquals("LOCAL_DRAFT", db.syncDao.getMutation(guest, "draft-outbox")?.lastErrorClass)
        assertEquals("PENDING", db.syncDao.getMutation("foreign", "foreign-outbox")?.state)
    }

    @Test fun rollbackRestoresSourceLogsAndOutboxOnMidwayFailure() = runBlocking {
        db.leadDao.insertLead(lead("a", guest, "9123456789"))
        db.leadDao.insertLead(lead("z-fail", guest, "9876543210"))
        db.callLogDao.insert(log(guest, "log", "a", "2026-12-16T08:00:00Z", "Synthetic"))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_migration BEFORE INSERT ON leads WHEN NEW.ownerUid = 'synthetic-target' AND NEW.id = 'z-fail' BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        try { service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target); fail("expected rollback") } catch (_: Exception) { }
        assertEquals(2, db.leadDao.getAllLeadsList(guest).size)
        assertEquals(1, db.callLogDao.getAllForOwnerUnordered(guest).size)
        assertTrue(db.leadDao.getAllLeadsList(target).isEmpty())
        assertTrue(db.callLogDao.getAllForOwnerUnordered(target).isEmpty())
        assertTrue(db.syncDao.getMutationsByState(target, "PENDING").isEmpty())
        assertEquals(GuestMigrationState.Phase.FAILED, state.status(guest, target)?.phase)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_migration")
        val retry = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertEquals(2, retry.added)
        assertEquals(1, retry.history)
        assertTrue(db.leadDao.getAllLeadsList(guest).isEmpty())
    }

    @Test fun ownerChangeAtWriteBoundaryRollsBackAndDoesNotClaimLegacy() = runBlocking {
        db.leadDao.insertLead(lead("legacy", "", "9123456789"))
        db.callLogDao.insert(log("", "legacy-log", "legacy", "2026-12-16T08:00:00Z", "Synthetic"))
        val changing = GuestMigrationService(db, repository, { active }, { allowed }, state, {
            active = SyncUser("synthetic-other")
            System.currentTimeMillis()
        })
        try { changing.transfer(GuestMigrationMode.LEGACY_TO_ACCOUNT, "", target); fail("expected owner change") } catch (e: GuestMigrationOwnerChangedException) { assertNotNull(e) }
        assertNotNull(db.leadDao.getLeadById("legacy", ""))
        assertEquals(1, db.callLogDao.getAllForOwnerUnordered("").size)
        assertTrue(db.leadDao.getAllLeadsList(target).isEmpty())
        assertFalse(state.legacyClaimed(target))
    }

    @Test fun postCommitOwnerChangeReportsCommittedDataWithoutRollback() = runBlocking {
        db.leadDao.insertLead(lead("guest", guest, "9123456789"))
        var checks = 0
        val changing = GuestMigrationService(db, repository, { if (++checks >= 7) SyncUser("synthetic-other") else SyncUser(target) }, { true }, state)
        val result = changing.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertTrue(result.ownerChanged)
        assertEquals(1, result.added)
        assertNotNull(db.leadDao.getLeadById("guest", target))
        assertTrue(db.leadDao.getAllLeadsList(guest).isEmpty())
        assertEquals(GuestMigrationState.Phase.COMPLETE, state.status(guest, target)?.phase)
    }

    @Test fun guestRestoreUsesNoOutboxAndPreservesGuestDrafts() = runBlocking {
        val newGuest = "synthetic-new-guest"
        active = SyncUser(newGuest, isAnonymous = true)
        db.leadDao.insertLead(lead("normal", guest, "9123456789"))
        db.leadDao.insertLead(lead("draft", guest, "", true))
        db.callLogDao.insert(log(guest, "log", "normal", "2026-12-16T08:00:00Z", "Synthetic"))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_GUEST, guest, newGuest)
        assertTrue(result.complete)
        assertEquals(2, result.added)
        assertTrue(db.leadDao.getLeadById("draft", newGuest)!!.isDraft)
        assertTrue(db.syncDao.getMutationsByState(newGuest, "PENDING").isEmpty())
        assertTrue(db.callLogDao.getAllForOwnerUnordered(guest).isEmpty())
        assertFalse(state.needsSync(newGuest))
    }

    @Test fun anonymousAndUnapprovedLegacyOrGuestSourcesAreRejected() = runBlocking {
        db.leadDao.insertLead(lead("legacy", "", "9123456789"))
        active = SyncUser("synthetic-anonymous", isAnonymous = true)
        try { service.transfer(GuestMigrationMode.LEGACY_TO_ACCOUNT, "", "synthetic-anonymous"); fail("expected anonymous rejection") } catch (_: GuestMigrationOwnerChangedException) { }
        assertFalse(state.legacyClaimed("synthetic-anonymous"))
        active = SyncUser(target)
        allowed = false
        assertEquals(0, service.guestDataCount(guest))
        try { service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target); fail("expected source rejection") } catch (_: GuestMigrationInvalidException) { }
        assertNotNull(db.leadDao.getLeadById("legacy", ""))
        assertNull(state.status(guest, target))
    }

    @Test fun tombstonesAndPendingDeletesKeepSourceAndHistoryWithoutReviving() = runBlocking {
        db.leadDao.insertLead(lead("deleted", guest, "9123456789"))
        db.callLogDao.insert(log(guest, "blocked-log", "deleted", "2026-12-16T08:00:00Z", "Blocked"))
        db.leadSyncMetadataDao.insertOrUpdate(LeadSyncMetadataEntity(ownerUid = target, leadId = "deleted", localUpdatedAt = 1, deleted = true, syncState = "PENDING"))
        db.leadDao.insertLead(lead("pending", guest, "9876543210"))
        db.syncDao.insertMutation(SyncOutboxEntity("delete", target, "LEAD", "pending", "DELETE", 1, "hash", createdAtUtc = 1, updatedAtUtc = 1))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertFalse(result.complete)
        assertEquals(2, result.blockedLeads)
        assertEquals(1, result.retainedHistory)
        assertNotNull(db.leadDao.getLeadById("deleted", guest))
        assertNotNull(db.leadDao.getLeadById("pending", guest))
        assertNull(db.leadDao.getLeadById("deleted", target))
        assertNull(db.leadDao.getLeadById("pending", target))
        assertEquals(1, db.callLogDao.getAllForOwnerUnordered(guest).size)
        assertEquals(GuestMigrationState.Phase.PARTIAL, state.status(guest, target)?.phase)
    }

    @Test fun partialLegacyClaimDoesNotSetFlagOrDeleteBlockedSource() = runBlocking {
        db.leadDao.insertLead(lead("deleted", "", "9123456789"))
        db.leadSyncMetadataDao.insertOrUpdate(LeadSyncMetadataEntity(ownerUid = target, leadId = "deleted", localUpdatedAt = 1, deleted = true, syncState = "PENDING"))
        val result = service.transfer(GuestMigrationMode.LEGACY_TO_ACCOUNT, "", target)
        assertFalse(result.complete)
        assertEquals(1, result.blockedLeads)
        assertFalse(state.legacyClaimed(target))
        assertNotNull(db.leadDao.getLeadById("deleted", ""))
    }

    @Test fun orphanHistoryMovesWithoutParentButIsRetainedIfTargetParentWouldBeUnrelated() = runBlocking {
        db.callLogDao.insert(log(guest, "orphan", "missing", "2026-12-16T08:00:00Z", "Preserve"))
        db.callLogDao.insert(log(guest, "conflict", "target-parent", "2026-12-16T08:00:00Z", "Keep source"))
        db.leadDao.insertLead(lead("target-parent", target, "9123456789"))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertFalse(result.complete)
        assertEquals(1, result.history)
        assertEquals(1, result.retainedHistory)
        assertEquals(listOf("missing"), db.callLogDao.getAllForOwnerUnordered(target).map { it.leadId })
        assertEquals(listOf("conflict"), db.callLogDao.getAllForOwnerUnordered(guest).map { it.id })
        assertEquals(1, service.guestDataCount(guest))
    }

    @Test fun orphanOnlyTransferIsReportedAsHistoryWithoutInventingLeads() = runBlocking {
        db.callLogDao.insert(log(guest, "orphan", "missing", "2026-12-16T08:00:00Z", "Preserve"))
        val result = service.transfer(GuestMigrationMode.GUEST_TO_ACCOUNT, guest, target)
        assertTrue(result.complete)
        assertTrue(result.hasWork)
        assertEquals(0, result.processed)
        assertEquals(1, result.history)
        assertTrue(db.leadDao.getAllLeadsList(target).isEmpty())
        assertEquals("missing", db.callLogDao.getAllForOwnerUnordered(target).single().leadId)
    }

    @Test fun transitionStatePreservesOnlyKnownGuestAndTracksRecovery() {
        assertTrue(state.allowsGuestSource(guest))
        assertFalse(state.allowsGuestSource("foreign"))
        assertFalse(state.preserve("foreign"))
        assertTrue(state.preserve(guest))
        assertEquals(guest, state.preservedGuest())
        assertTrue(state.start(guest, target))
        assertEquals(GuestMigrationState.Phase.STARTED, state.status(guest, target)?.phase)
        assertTrue(state.finish(GuestMigrationResult(guest, target, processed = 1, added = 1), GuestMigrationMode.GUEST_TO_ACCOUNT))
        assertNull(state.preservedGuest())
        assertEquals(GuestMigrationState.Phase.COMPLETE, state.status(guest, target)?.phase)
        assertFalse(state.legacyClaimed(target))
    }

    @Test fun emptyLegacyRetryRecoversJournalAfterCommitGap() = runBlocking {
        assertTrue(state.start("", target))
        assertEquals(0, service.legacyDataCount(target))
        assertEquals(GuestMigrationState.Phase.COMPLETE, state.status("", target)?.phase)
        assertTrue(state.legacyClaimed(target))
    }

    @Test fun signedLegacyClaimFlagsOnlyAfterCommitAndRepeatedClaimIsIdempotent() = runBlocking {
        db.leadDao.insertLead(lead("legacy", "", "9123456789"))
        db.callLogDao.insert(log("", "legacy-log", "legacy", "2026-12-16T08:00:00Z", "Synthetic"))
        val first = service.transfer(GuestMigrationMode.LEGACY_TO_ACCOUNT, "", target)
        assertTrue(first.complete)
        assertEquals(1, first.added)
        assertTrue(state.legacyClaimed(target))
        val second = service.transfer(GuestMigrationMode.LEGACY_TO_ACCOUNT, "", target)
        assertEquals(0, second.processed)
        assertEquals(1, db.leadDao.getAllLeadsList(target).size)
        assertEquals(1, db.callLogDao.getAllForOwnerUnordered(target).size)
        assertEquals(1, db.syncDao.getMutationsByState(target, "PENDING").size)
    }

    private fun lead(id: String, owner: String, mobile: String, draft: Boolean = false) = LeadEntity(
        id = id, name = "Synthetic", mobile = mobile, diseases = "[]", otherDisease = "", relation = "Other", otherRelation = "",
        status = "Pending", reminderDate = "", reminderTime = "", reminderNote = "", reminderStatus = "Pending", ownerUid = owner, isDraft = draft
    )

    private fun log(owner: String, id: String, lead: String, time: String, note: String) = CallLogEntity(owner, id, lead, time, "answered", note)

    companion object {
        private const val guest = "synthetic-guest"
        private const val target = "synthetic-target"
    }
}
