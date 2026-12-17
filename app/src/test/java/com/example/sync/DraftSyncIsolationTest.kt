package com.example.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.data.repository.LeadRepository
import com.example.sync.local.SyncLocalStore
import com.example.sync.local.SyncOutboxEntity
import com.example.sync.model.*
import com.example.sync.remote.RemoteLeadMapper
import com.example.sync.remote.RemoteSyncDataSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DraftSyncIsolationTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: SyncPreferences
    private lateinit var repository: LeadRepository
    private lateinit var coordinator: LeadSyncMutationCoordinator
    private var active: SyncUser? = SyncUser("synthetic-owner")

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = SyncPreferences(context).also { it.setAutomaticSyncEnabled(false) }
        coordinator = LeadSyncMutationCoordinator(context, db, db.leadDao, db.leadSyncMetadataDao, db.syncDao, prefs) { active }
        repository = LeadRepository(db.leadDao, coordinator)
    }

    @After fun teardown() { db.close() }

    @Test fun singleBulkAndMixedDraftInsertionNeverQueue() = runBlocking {
        repository.insertLead(lead("single", draft = true))
        repository.insertLeads(listOf(lead("bulk-a", draft = true), lead("bulk-b", draft = true)))
        repository.insertLeads(listOf(lead("mixed-draft", draft = true), lead("normal")))
        assertEquals(5, db.leadDao.getAllLeadsList("synthetic-owner").size)
        val pending = db.syncDao.getMutationsByState("synthetic-owner", "PENDING")
        assertEquals(listOf("normal"), pending.map { it.entityId })
        assertNull(db.leadSyncMetadataDao.getByLeadId("single", "synthetic-owner"))
    }

    @Test fun updatesAndImportsCannotTurnDraftIntoCloudMutation() = runBlocking {
        repository.insertLead(lead("draft", draft = true))
        repository.insertLead(lead("draft", draft = true).copy(notes = "synthetic note"), LeadWriteOrigin.SYSTEM_REMINDER)
        repository.insertLeads(listOf(lead("import", draft = true)), LeadWriteOrigin.LOCAL_IMPORT)
        assertTrue(db.syncDao.getMutationsByState("synthetic-owner", "PENDING").isEmpty())
        assertEquals("synthetic note", db.leadDao.getLeadById("draft", "synthetic-owner")?.notes)
    }

    @Test fun guestDraftMigrationRemainsLocalWhileNormalLeadQueuesOnce() = runBlocking {
        active = SyncUser("synthetic-guest", isAnonymous = true)
        repository.insertLeads(listOf(lead("guest-draft", "synthetic-guest", true), lead("guest-normal", "synthetic-guest")))
        assertTrue(db.syncDao.getMutationsByState("synthetic-guest", "PENDING").isEmpty())
        active = SyncUser("synthetic-owner")
        val guest = db.leadDao.getAllLeadsList("synthetic-guest")
        repository.insertLeads(guest.map { it.copy(ownerUid = "synthetic-owner") })
        assertTrue(db.leadDao.getLeadById("guest-draft", "synthetic-owner")!!.isDraft)
        assertEquals(listOf("guest-normal"), db.syncDao.getMutationsByState("synthetic-owner", "PENDING").map { it.entityId })
    }

    @Test fun stalePendingDraftMutationQuarantinedWithoutDeletingUnrelatedMutation() = runBlocking {
        db.leadDao.insertLead(lead("draft", draft = true))
        db.leadDao.insertLead(lead("normal").copy(mobile = "9876543211"))
        queue("draft-mutation", "draft")
        queue("normal-mutation", "normal")
        val remote = FakeRemote()
        val sync = sync(remote)
        sync.sync(SyncTrigger.MANUAL)
        assertEquals(listOf("normal"), remote.pushed.map { it.entityId })
        assertEquals("QUARANTINED", db.syncDao.getMutationsByState("synthetic-owner", "QUARANTINED").single().state)
        assertEquals("LOCAL_DRAFT", db.syncDao.getMutationsByState("synthetic-owner", "QUARANTINED").single().lastErrorClass)
        assertTrue(db.leadDao.getLeadById("draft", "synthetic-owner")!!.isDraft)
    }

    @Test fun conversionOfSyncedLeadPreservesRemoteAndPublicationQueuesOnlyOnce() = runBlocking {
        val normal = lead("id")
        repository.insertLead(normal, LeadWriteOrigin.REMOTE_SYNC)
        val synced = db.leadSyncMetadataDao.getByLeadId("id", "synthetic-owner")!!
        db.leadSyncMetadataDao.insertOrUpdate(synced.copy(serverVersion = 7L, remoteUpdatedAt = 123L))
        queue("old", "id", 1L)
        val draft = normal.copy(isDraft = true)
        repository.insertLead(draft)
        val metadata = db.leadSyncMetadataDao.getByLeadId("id", "synthetic-owner")!!
        assertEquals("LOCAL_ONLY", metadata.syncState)
        assertEquals(7L, metadata.serverVersion)
        assertEquals(123L, metadata.remoteUpdatedAt)
        assertEquals("QUARANTINED", db.syncDao.getMutationsByState("synthetic-owner", "QUARANTINED").single().state)
        val remote = FakeRemote()
        remote.records.add(RemoteLeadRecord(id = "id", name = "Remote", mobile = "9999999999", serverVersion = 8L))
        sync(remote).sync(SyncTrigger.MANUAL)
        assertTrue(remote.pushed.isEmpty())
        assertTrue(db.leadDao.getLeadById("id", "synthetic-owner")!!.isDraft)
        repository.insertLead(normal)
        repository.insertLead(normal)
        assertEquals(1, db.syncDao.getMutationsByState("synthetic-owner", "PENDING").size)
    }

    @Test fun accountSwitchRejectsWritesAndRemoteDraftNeverBecomesNormal() = runBlocking {
        active = SyncUser("synthetic-other")
        try {
            repository.insertLead(lead("wrong", draft = true))
            fail("wrong owner must be rejected")
        } catch (_: IllegalArgumentException) { }
        assertNull(db.leadDao.getLeadById("wrong", "synthetic-owner"))
        active = SyncUser("synthetic-owner")
        val remote = FakeRemote().apply { records.add(RemoteLeadRecord(id = "legacy", name = "Legacy", mobile = "", isDraft = true)) }
        sync(remote).sync(SyncTrigger.MANUAL)
        assertNull(db.leadDao.getLeadById("legacy", "synthetic-owner"))
        assertTrue(db.syncDao.getUnresolvedConflicts("synthetic-owner").isEmpty())
        assertEquals(true, RemoteLeadMapper.mapToRemoteLeadRecord("legacy", mapOf("isDraft" to true)).isDraft)
    }

    @Test fun localDraftWinsBeforeDuplicateMobileConflictAndNoDraftPayloadIsStored() = runBlocking {
        db.leadDao.insertLead(lead("local-draft", draft = true).copy(mobile = "9876543210"))
        db.leadDao.insertLead(lead("other").copy(mobile = "9876543211"))
        val remote = FakeRemote().apply {
            records.add(RemoteLeadRecord(id = "local-draft", name = "Remote", mobile = "9876543211", serverVersion = 2L))
        }
        sync(remote).sync(SyncTrigger.MANUAL)
        assertTrue(db.leadDao.getLeadById("local-draft", "synthetic-owner")!!.isDraft)
        assertTrue(db.syncDao.getUnresolvedConflicts("synthetic-owner").isEmpty())
    }

    @Test fun malformedRemoteMobileIsQuarantinedButCannotOverrideLocalDraft() = runBlocking {
        db.leadDao.insertLead(lead("protected", draft = true))
        val remote = FakeRemote().apply {
            records.add(RemoteLeadRecord(id = "protected", name = "", mobile = "invalid", schemaVersion = 99))
            records.add(RemoteLeadRecord(id = "invalid", name = "Remote", mobile = "abc9876543210"))
        }
        val result = sync(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        assertTrue(db.leadDao.getLeadById("protected", "synthetic-owner")!!.isDraft)
        assertNull(db.leadDao.getLeadById("invalid", "synthetic-owner"))
        assertEquals(listOf("invalid"), db.syncDao.getUnresolvedConflicts("synthetic-owner").map { it.entityId })
    }

    @Test fun failedPushRemainsPendingWhenPullSucceeds() = runBlocking {
        db.leadDao.insertLead(lead("normal"))
        queue("retry", "normal")
        val remote = FakeRemote().apply { pushStatus = PushItemStatus.RETRYABLE_FAILURE }
        val result = sync(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        assertEquals(1, db.syncDao.getPendingCount("synthetic-owner"))
        assertNotNull(prefs.getLastSyncError("synthetic-owner"))
    }

    @Test fun authPushFailureIsRetryableAndNotQuarantined() = runBlocking {
        db.leadDao.insertLead(lead("normal"))
        queue("auth", "normal")
        val remote = FakeRemote().apply { pushStatus = PushItemStatus.AUTH_REQUIRED }
        val result = sync(remote).sync(SyncTrigger.MANUAL)
        assertTrue(result is SyncRunResult.Partial)
        assertEquals(1, db.syncDao.getPendingCount("synthetic-owner"))
        assertTrue(db.syncDao.getMutationsByState("synthetic-owner", "QUARANTINED").isEmpty())
        assertEquals("AUTH", db.syncDao.getMutationsByState("synthetic-owner", "FAILED").single().lastErrorClass)
    }

    @Test fun accountSwitchDuringPushStopsPullAndDoesNotReportSuccess() = runBlocking {
        db.leadDao.insertLead(lead("normal"))
        queue("switch", "normal")
        val remote = FakeRemote().apply { onPush = { active = null } }
        assertTrue(sync(remote).sync(SyncTrigger.MANUAL) is SyncRunResult.AuthRequired)
        assertEquals(0, remote.pulls)
    }

    @Test fun hashIncludesAllSynchronizedFieldsAndAvoidsDelimiterCollision() {
        val base = lead("id")
        val variants = listOf(base.copy(otherDisease = "A"), base.copy(otherRelation = "B"), base.copy(reminderNote = "C"),
            base.copy(reminderRepeat = "weekly"), base.copy(notesUpdatedAt = 1), base.copy(reminderUpdatedAt = 2), base.copy(isDraft = true))
        variants.forEach { assertNotEquals(coordinator.computePayloadHash(base, 1), coordinator.computePayloadHash(it, 1)) }
        assertNotEquals(coordinator.computePayloadHash(base.copy(name = "a|b", mobile = "c"), 1),
            coordinator.computePayloadHash(base.copy(name = "a", mobile = "b|c"), 1))
    }

    private suspend fun queue(mutation: String, entity: String, version: Long = 1L) {
        db.syncDao.insertMutation(SyncOutboxEntity(mutation, "synthetic-owner", "LEAD", entity, "UPSERT", version, "synthetic-hash", "PENDING", 0, 1L, 1L))
    }

    private fun sync(remote: FakeRemote) = SyncRepository(db, db.leadDao, db.leadSyncMetadataDao, db.syncDao,
        SyncLocalStore(db, db.syncDao, db.leadSyncMetadataDao), remote, prefs, currentUserProvider = { active })

    private fun lead(id: String, owner: String = "synthetic-owner", draft: Boolean = false) = LeadEntity(
        id = id, name = "Synthetic", mobile = "9876543210", diseases = "[]", otherDisease = "", relation = "Self",
        otherRelation = "", status = "Pending", reminderDate = "", reminderTime = "", reminderNote = "", reminderStatus = "Pending",
        ownerUid = owner, isDraft = draft
    )

    private class FakeRemote : RemoteSyncDataSource {
        val pushed = mutableListOf<RemoteMutation>()
        val records = mutableListOf<RemoteLeadRecord>()
        var pushStatus = PushItemStatus.ACKNOWLEDGED
        var onPush: () -> Unit = {}
        var pulls = 0
        override suspend fun push(uid: String, mutations: List<RemoteMutation>): PushBatchResult {
            pushed.addAll(mutations)
            onPush()
            return PushBatchResult(mutations.map { PushItemResult(it.mutationId, it.entityId, pushStatus, 1L, 1L) })
        }
        override suspend fun pull(uid: String, cursor: String?, pageSize: Int): PullPage {
            pulls++
            return PullPage(records)
        }
    }
}
