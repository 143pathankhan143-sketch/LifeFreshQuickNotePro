package com.example.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.example.data.database.AppDatabase
import com.example.data.database.LeadEntity
import com.example.sync.local.SyncOutboxEntity
import com.example.sync.model.*
import com.example.sync.remote.RemoteSyncDataSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutoSyncWorkerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SyncRuntimeFactory.resetOverrides()
    }

    @After
    fun tearDown() {
        SyncRuntimeFactory.resetOverrides()
    }

    @Test
    fun worker_whenRepositoryReturnsAuthRequired_returnsFailure() = runBlocking {
        SyncRuntimeFactory.setTestOverrides(
            userProvider = { null }
        )

        val inputData = workDataOf("manualSync" to true)
        val worker = TestListenableWorkerBuilder<AutoSyncWorker>(context)
            .setInputData(inputData)
            .build()

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
    }

    @Test
    fun workerRetriesRetryablePartialButNotPermanentPartial() = runBlocking {
        val db = AppDatabase.getDatabase(context)
        val retryOwner = "worker-retry-owner"
        val permanentOwner = "worker-permanent-owner"
        enqueue(db, retryOwner)
        enqueue(db, permanentOwner)
        SyncRuntimeFactory.setTestOverrides(remoteDataSource = FakeRemote(PushItemStatus.RETRYABLE_FAILURE), userProvider = { SyncUser(retryOwner) })
        val retryWorker = TestListenableWorkerBuilder<AutoSyncWorker>(context)
            .setInputData(workDataOf("manualSync" to true, AutoSyncWorker.KEY_TARGET_UID to retryOwner)).build()
        assertTrue(retryWorker.doWork() is ListenableWorker.Result.Retry)

        SyncRuntimeFactory.setTestOverrides(remoteDataSource = FakeRemote(PushItemStatus.PERMANENT_FAILURE), userProvider = { SyncUser(permanentOwner) })
        val permanentWorker = TestListenableWorkerBuilder<AutoSyncWorker>(context)
            .setInputData(workDataOf("manualSync" to true, AutoSyncWorker.KEY_TARGET_UID to permanentOwner)).build()
        assertTrue(permanentWorker.doWork() is ListenableWorker.Result.Success)
        assertEquals("QUARANTINED", db.syncDao.getMutation(permanentOwner, "m-$permanentOwner")?.state)
    }

    private suspend fun enqueue(db: AppDatabase, owner: String) {
        db.leadDao.insertLead(LeadEntity(id = "lead-$owner", name = "Synthetic", mobile = "9876543210", diseases = "[]",
            otherDisease = "", relation = "Self", otherRelation = "", status = "Pending", reminderDate = "", reminderTime = "",
            reminderNote = "", reminderStatus = "Pending", ownerUid = owner))
        db.syncDao.insertMutation(SyncOutboxEntity("m-$owner", owner, "LEAD", "lead-$owner", "UPSERT", 1, "hash", "PENDING", 0, 1L, 1L))
    }

    private class FakeRemote(private val status: PushItemStatus) : RemoteSyncDataSource {
        override suspend fun push(uid: String, mutations: List<RemoteMutation>) = PushBatchResult(mutations.map {
            PushItemResult(it.mutationId, it.entityId, status)
        })
        override suspend fun pull(uid: String, cursor: String?, pageSize: Int) = PullPage(emptyList())
    }

    @Test
    fun worker_whenRepositoryReturnsDisabled_returnsSuccess() = runBlocking {
        SyncRuntimeFactory.setTestOverrides(
            userProvider = { SyncUser("user_1") }
        )
        SyncPreferences(context).setAutomaticSyncEnabled(false)

        val inputData = workDataOf("manualSync" to false)
        val worker = TestListenableWorkerBuilder<AutoSyncWorker>(context)
            .setInputData(inputData)
            .build()

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
    }
}
