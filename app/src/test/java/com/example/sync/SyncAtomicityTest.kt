package com.example.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.database.LeadSyncMetadataEntity
import com.example.sync.local.SyncCheckpointEntity
import com.example.sync.local.SyncLocalStore
import com.example.sync.local.SyncOutboxEntity
import com.example.sync.model.*
import com.example.sync.remote.RemoteSyncDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncAtomicityTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: SyncPreferences
    private lateinit var store: SyncLocalStore
    private var active: SyncUser? = SyncUser("owner")

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = SyncPreferences(context)
        prefs.clearAccountState("owner")
        store = SyncLocalStore(db, db.syncDao, db.leadSyncMetadataDao)
    }

    @After fun teardown() { db.close() }

    @Test fun drainsMoreThanTwoHundredFiftyReadyMutations() = runBlocking {
        val leads = (1..260).map { lead("lead-$it", mobile(it)) }
        db.leadDao.insertLeads(leads)
        for (i in 1..260) db.syncDao.insertMutation(mutation("m-$i", "lead-$i", created = i.toLong()))
        val remote = FakeRemote()
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Success)
        assertEquals(260, (result as SyncRunResult.Success).summary.pushed)
        assertEquals(listOf(100, 100, 60), remote.batchSizes)
        assertEquals(0, db.syncDao.getPendingCount("owner"))
        assertEquals(260, db.syncDao.getMutationsByState("owner", "ACKNOWLEDGED").size)
    }

    @Test fun failedHeadBackoffBlocksNewerMutationForSameEntityWithoutSpinning() = runBlocking {
        db.leadDao.insertLead(lead("same", mobile(1)))
        db.syncDao.insertMutation(mutation("old", "same", created = 1).copy(state = "FAILED", lastErrorClass = "NETWORK", nextAttemptAtUtc = 2_000_000L))
        db.syncDao.insertMutation(mutation("new", "same", version = 2, created = 2))
        val remote = FakeRemote()
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        assertTrue(remote.pushed.isEmpty())
        assertEquals(2, db.syncDao.getPendingCount("owner"))
        assertEquals(1, (result as SyncRunResult.Partial).summary.scheduledBackoff)
    }

    @Test fun supersededMutationIsAcknowledgedBeforeLatestDelete() = runBlocking {
        db.leadSyncMetadataDao.insertOrUpdate(LeadSyncMetadataEntity(ownerUid = "owner", leadId = "same", localUpdatedAt = 100L,
            syncState = "PENDING", deleted = true, deletedAt = 100L, localVersion = 2L))
        db.syncDao.insertMutation(mutation("old", "same", created = 1))
        db.syncDao.insertMutation(mutation("new", "same", version = 2, operation = "DELETE", created = 2))
        val remote = FakeRemote()
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Success)
        assertEquals(listOf("DELETE"), remote.pushed.map { it.operation })
        assertEquals(2, db.syncDao.getMutationsByState("owner", "ACKNOWLEDGED").size)
    }

    @Test fun cancellationReleasesOnlyTheCurrentOwnersClaims() = runBlocking {
        db.leadDao.insertLead(lead("lead", mobile(1)))
        db.syncDao.insertMutation(mutation("m", "lead"))
        db.syncDao.insertMutation(mutation("foreign", "foreign", owner = "other"))
        val remote = FakeRemote().apply { pushHandler = { throw CancellationException("synthetic cancellation") } }
        try {
            repo(remote).sync(SyncTrigger.MANUAL)
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        assertEquals("PENDING", db.syncDao.getMutation("owner", "m")?.state)
        assertEquals("PENDING", db.syncDao.getMutation("other", "foreign")?.state)
        assertEquals(0, db.syncDao.getInFlightCount("owner"))
    }

    @Test fun pageRollbackIncludesLeadsMetadataConflictsAndCheckpointAndCanResume() = runBlocking {
        val scope = "leads:owner"
        db.syncDao.insertOrUpdateCheckpoint(SyncCheckpointEntity(scopeId = scope, remoteCursor = "old", lastSuccessfulSyncAtUtc = 10L))
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_sync_metadata BEFORE INSERT ON lead_sync_metadata WHEN NEW.leadId = 'fail' BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
        val reminders = mutableListOf<String>()
        val remote = FakeRemote().apply {
            pullHandler = { cursor, _ ->
                if (cursor == "old") PullPage(listOf(remoteLead("ok", mobile(1)), remoteLead("fail", mobile(2))), "new", true)
                else PullPage(emptyList(), null, false)
            }
        }
        val repository = repo(remote, reminders = { leads -> reminders.addAll(leads.map { it.id }) })
        assertTrue(repository.sync(SyncTrigger.MANUAL) is SyncRunResult.RetryableFailure)
        assertNull(db.leadDao.getLeadById("ok", "owner"))
        assertNull(db.leadDao.getLeadById("fail", "owner"))
        assertNull(db.leadSyncMetadataDao.getByLeadId("ok", "owner"))
        assertEquals("old", db.syncDao.getCheckpoint(scope)?.remoteCursor)
        assertTrue(reminders.isEmpty())

        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_sync_metadata")
        val result = repository.sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Success)
        assertEquals(listOf("old", "old", "new"), remote.cursors)
        assertNotNull(db.leadDao.getLeadById("ok", "owner"))
        assertNotNull(db.leadDao.getLeadById("fail", "owner"))
        assertNull(db.syncDao.getCheckpoint(scope)?.remoteCursor)
        assertEquals(listOf("ok", "fail"), reminders)
    }

    @Test fun repeatedDuplicateMobileConflictIsStableAndResolvedStateSurvives() = runBlocking {
        db.leadDao.insertLead(lead("local", mobile(1)))
        val remote = FakeRemote().apply { records.add(remoteLead("remote", mobile(1))) }
        val repository = repo(remote)
        assertTrue(repository.sync(SyncTrigger.MANUAL) is SyncRunResult.Partial)
        val first = db.syncDao.getUnresolvedConflicts("owner").single()
        assertTrue(repository.sync(SyncTrigger.MANUAL) is SyncRunResult.Partial)
        assertEquals(first.conflictId, db.syncDao.getUnresolvedConflicts("owner").single().conflictId)
        db.syncDao.markConflictResolved("owner", first.conflictId, 2000L)
        repository.sync(SyncTrigger.MANUAL)
        assertTrue(db.syncDao.getUnresolvedConflicts("owner").isEmpty())
        assertEquals(1, db.syncDao.getResolvedConflicts("owner").size)
        remote.records[0] = remote.records[0].copy(serverVersion = 2L)
        repository.sync(SyncTrigger.MANUAL)
        assertEquals(1, db.syncDao.getUnresolvedConflicts("owner").size)
        assertEquals(1, db.syncDao.getResolvedConflicts("owner").size)
    }

    @Test fun duplicateMobileAcrossPagesUsesCommittedIndex() = runBlocking {
        val remote = FakeRemote().apply {
            pullHandler = { cursor, _ -> if (cursor == null) PullPage(listOf(remoteLead("first", mobile(1))), "next", true)
                else PullPage(listOf(remoteLead("second", mobile(1))), null, false) }
        }
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        assertNotNull(db.leadDao.getLeadById("first", "owner"))
        assertNull(db.leadDao.getLeadById("second", "owner"))
        assertEquals(1, db.syncDao.getUnresolvedConflicts("owner").size)
    }

    @Test fun missingRemoteIdUsesStableIdentity() = runBlocking {
        val remote = FakeRemote().apply { records.add(RemoteLeadRecord(id = "", name = "", mobile = "")) }
        val repository = repo(remote)
        repository.sync(SyncTrigger.MANUAL)
        val first = db.syncDao.getUnresolvedConflicts("owner").single()
        repository.sync(SyncTrigger.MANUAL)
        val second = db.syncDao.getUnresolvedConflicts("owner").single()
        assertTrue(first.entityId.startsWith("missing_"))
        assertEquals(first.conflictId, second.conflictId)
    }

    @Test fun pushConflictStoresOnlyCapturedOwnerPayload() = runBlocking {
        db.leadDao.insertLead(lead("same", mobile(1), name = "Owner lead"))
        db.leadDao.insertLead(lead("same", mobile(2), name = "Foreign lead", owner = "other"))
        db.syncDao.insertMutation(mutation("m", "same"))
        val remote = FakeRemote().apply {
            pushHandler = { mutations -> PushBatchResult(mutations.map { PushItemResult(it.mutationId, it.entityId,
                PushItemStatus.CONFLICT, 8L, 8L, remoteLead("same", mobile(3))) }) }
        }
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        val conflict = db.syncDao.getUnresolvedConflicts("owner").single()
        assertEquals("owner", conflict.ownerUid)
        assertEquals("Owner lead", JSONObject(conflict.localPayload).getString("name"))
        assertFalse(conflict.localPayload.contains("Foreign lead"))
        assertFalse((result as SyncRunResult.Partial).summary.retryablePending)
    }

    @Test fun retryablePushFailureDoesNotHideSuccessfulPull() = runBlocking {
        db.leadDao.insertLead(lead("local", mobile(1)))
        db.syncDao.insertMutation(mutation("m", "local"))
        val remote = FakeRemote().apply {
            records.add(remoteLead("remote", mobile(2)))
            pushHandler = { mutations -> PushBatchResult(mutations.map { PushItemResult(it.mutationId, it.entityId, PushItemStatus.RETRYABLE_FAILURE) }) }
        }
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        val summary = (result as SyncRunResult.Partial).summary
        assertEquals(1, summary.pulled)
        assertEquals(1, summary.pendingRemaining)
        assertTrue(summary.retryablePending)
        assertEquals(1, summary.scheduledBackoff)
        assertNotNull(db.leadDao.getLeadById("remote", "owner"))
        assertNotNull(prefs.getLastSyncError("owner"))
        assertEquals(0L, prefs.getLastSuccessfulSyncAt("owner"))
    }

    @Test fun concurrentLocalMobileIsFoundOutsideInitialIndex() = runBlocking {
        val remote = FakeRemote().apply {
            records.add(remoteLead("remote", mobile(1)))
            pullHandler = { _, _ ->
                db.leadDao.insertLead(lead("concurrent", mobile(1)))
                PullPage(records)
            }
        }
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        assertNull(db.leadDao.getLeadById("remote", "owner"))
        assertEquals(1, db.syncDao.getUnresolvedConflicts("owner").size)
    }

    @Test fun ownerSwitchDuringPullDoesNotCommitPage() = runBlocking {
        val remote = FakeRemote().apply {
            pullHandler = { _, _ -> active = null; PullPage(listOf(remoteLead("remote", mobile(1)))) }
        }
        val result = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.AuthRequired)
        assertNull(db.leadDao.getLeadById("remote", "owner"))
        assertNull(db.syncDao.getCheckpoint("leads:owner"))
    }

    @Test fun reminderFailureDoesNotRollBackCommittedPage() = runBlocking {
        val remote = FakeRemote().apply { records.add(remoteLead("remote", mobile(1))) }
        val result = repo(remote, reminders = { throw IllegalStateException("synthetic reminder failure") }).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Success)
        assertNotNull(db.leadDao.getLeadById("remote", "owner"))
    }

    @Test fun boundedPushLeavesReadyWorkForNextRun() = runBlocking {
        db.leadDao.insertLeads((1..101).map { lead("lead-$it", mobile(it)) })
        for (i in 1..101) db.syncDao.insertMutation(mutation("m-$i", "lead-$i", created = i.toLong()))
        val remote = FakeRemote()
        val first = repo(remote, maxBatches = 1).sync(SyncTrigger.MANUAL)
        assertTrue(first is SyncRunResult.Partial)
        assertEquals(1, (first as SyncRunResult.Partial).summary.pendingRemaining)
        assertTrue((first as SyncRunResult.Partial).summary.retryablePending)
        val second = repo(remote).sync(SyncTrigger.MANUAL)
        assertTrue(second is SyncRunResult.Success)
        assertEquals(101, remote.pushed.size)
    }

    private fun repo(remote: FakeRemote, maxBatches: Int = 500, reminders: (List<LeadEntity>) -> Unit = {}) = SyncRepository(
        db, db.leadDao, db.leadSyncMetadataDao, db.syncDao, store, remote, prefs,
        currentUserProvider = { active }, clock = { 1_000_000L }, reminderRescheduler = reminders, maxPushBatches = maxBatches
    )

    private fun mobile(value: Int) = "9${value.toString().padStart(9, '0')}"

    private fun lead(id: String, mobile: String, name: String = "Synthetic", owner: String = "owner") = LeadEntity(
        id = id, name = name, mobile = mobile, diseases = "[]", otherDisease = "", relation = "Self", otherRelation = "",
        status = "Pending", reminderDate = "", reminderTime = "", reminderNote = "", reminderStatus = "Pending", ownerUid = owner
    )

    private fun remoteLead(id: String, mobile: String) = RemoteLeadRecord(id = id, name = "Remote", mobile = mobile,
        serverVersion = 1L, updatedAt = 100L)

    private fun mutation(id: String, entity: String, version: Long = 1, operation: String = "UPSERT", created: Long = 1,
                         owner: String = "owner") = SyncOutboxEntity(id, owner, "LEAD", entity, operation, version, "hash", "PENDING", 0, created, created)

    private class FakeRemote : RemoteSyncDataSource {
        val records = mutableListOf<RemoteLeadRecord>()
        val pushed = mutableListOf<RemoteMutation>()
        val batchSizes = mutableListOf<Int>()
        val cursors = mutableListOf<String?>()
        var pushHandler: (suspend (List<RemoteMutation>) -> PushBatchResult)? = null
        var pullHandler: (suspend (String?, Int) -> PullPage)? = null
        override suspend fun push(uid: String, mutations: List<RemoteMutation>): PushBatchResult {
            pushed.addAll(mutations)
            batchSizes.add(mutations.size)
            return pushHandler?.invoke(mutations) ?: PushBatchResult(mutations.map {
                PushItemResult(it.mutationId, it.entityId, PushItemStatus.ACKNOWLEDGED, (it.serverVersion ?: 0L) + 1L, 100L)
            })
        }
        override suspend fun pull(uid: String, cursor: String?, pageSize: Int): PullPage {
            cursors.add(cursor)
            return pullHandler?.invoke(cursor, pageSize) ?: PullPage(records)
        }
    }
}
