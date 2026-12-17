package com.example.data.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class CallLogHistoryTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { database.close() }

    @Test fun latestFiftyAreOrderedAndOwnerScopedWithCompositeIds() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.leadDao.insertLead(lead("owner-b", "shared"))
        for (minute in 0..59) database.callLogDao.insert(log("owner-a", "log-$minute", "shared", minute))
        database.callLogDao.insert(log("owner-b", "log-59", "shared", 59))
        database.callLogDao.insert(log("owner-a", "other-lead", "other", 59))

        val logs = database.callLogDao.getLogsForLead("owner-a", "shared")
        assertEquals((59 downTo 10).map { "log-$it" }, logs.map { it.id })
        assertTrue(logs.all { it.ownerUid == "owner-a" && it.leadId == "shared" })
        assertEquals(listOf("log-59"), database.callLogDao.getLogsForLead("owner-b", "shared").map { it.id })
        assertEquals(listOf("other-lead"), database.callLogDao.getLogsForLead("owner-a", "other").map { it.id })
    }

    @Test fun orphanAuditIsOwnerScopedAndDoesNotDeleteHistory() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.leadDao.insertLead(lead("owner-b", "other"))
        database.callLogDao.insert(log("owner-a", "valid", "shared", 1))
        database.callLogDao.insert(log("owner-a", "orphan", "missing", 2))
        database.callLogDao.insert(log("owner-b", "foreign", "shared", 3))
        database.callLogDao.insert(log("owner-b", "valid", "other", 4))

        assertEquals(listOf("orphan"), database.callLogDao.getOrphansForOwner("owner-a").map { it.id })
        assertEquals(listOf("foreign"), database.callLogDao.getOrphansForOwner("owner-b").map { it.id })
        assertTrue(database.callLogDao.getOrphansForOwner("unknown").isEmpty())
        database.openHelper.writableDatabase.query("PRAGMA foreign_key_list(call_logs)").use { assertFalse(it.moveToFirst()) }

        database.leadDao.deleteLeadById("shared", "owner-a")
        assertNull(database.leadDao.getLeadById("shared", "owner-a"))
        assertTrue(database.callLogDao.getLogsForLead("owner-a", "shared").isEmpty())
        assertEquals(listOf("orphan"), database.callLogDao.getOrphansForOwner("owner-a").map { it.id })
        assertEquals(listOf("foreign"), database.callLogDao.getLogsForLead("owner-b", "shared").map { it.id })
        assertNotNull(database.leadDao.getLeadById("other", "owner-b"))
    }

    @Test fun leadDeletionRollsBackHistoryIfLeadDeleteFails() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.callLogDao.insert(log("owner-a", "history", "shared", 1))
        database.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_lead_delete BEFORE DELETE ON leads
            WHEN OLD.ownerUid='owner-a' AND OLD.id='shared'
            BEGIN SELECT RAISE(ABORT, 'synthetic lead failure'); END""")

        expectFailure("synthetic lead failure") { database.leadDao.deleteLeadById("shared", "owner-a") }
        assertNotNull(database.leadDao.getLeadById("shared", "owner-a"))
        assertEquals(listOf("history"), database.callLogDao.getLogsForLead("owner-a", "shared").map { it.id })
    }

    @Test fun leadDeletionRollsBackLeadIfHistoryDeleteFails() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.callLogDao.insert(log("owner-a", "history", "shared", 1))
        database.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_history_delete BEFORE DELETE ON call_logs
            WHEN OLD.ownerUid='owner-a' AND OLD.leadId='shared'
            BEGIN SELECT RAISE(ABORT, 'synthetic history failure'); END""")

        expectFailure("synthetic history failure") { database.leadDao.deleteLeadById("shared", "owner-a") }
        assertNotNull(database.leadDao.getLeadById("shared", "owner-a"))
        assertEquals(listOf("history"), database.callLogDao.getLogsForLead("owner-a", "shared").map { it.id })
    }

    @Test fun explicitLeadDeletionKeepsOtherLeadsAndOwners() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.leadDao.insertLead(lead("owner-a", "other"))
        database.leadDao.insertLead(lead("owner-b", "shared"))
        database.callLogDao.insert(log("owner-a", "same", "shared", 1))
        database.callLogDao.insert(log("owner-a", "other", "other", 2))
        database.callLogDao.insert(log("owner-b", "same", "shared", 3))

        database.leadDao.deleteLeadById("shared", "owner-a")
        assertNull(database.leadDao.getLeadById("shared", "owner-a"))
        assertNotNull(database.leadDao.getLeadById("other", "owner-a"))
        assertNotNull(database.leadDao.getLeadById("shared", "owner-b"))
        assertTrue(database.callLogDao.getLogsForLead("owner-a", "shared").isEmpty())
        assertEquals(listOf("other"), database.callLogDao.getLogsForLead("owner-a", "other").map { it.id })
        assertEquals(listOf("same"), database.callLogDao.getLogsForLead("owner-b", "shared").map { it.id })
    }

    private suspend fun expectFailure(message: String, block: suspend () -> Unit) {
        try { block(); fail("Expected $message") } catch (error: Exception) {
            assertTrue(error.toString(), generateSequence<Throwable>(error) { it.cause }.any { it.message?.contains(message) == true })
        }
    }

    private fun lead(owner: String, id: String) = LeadEntity(
        id = id, name = "Synthetic", mobile = "9876543210", diseases = "[]", otherDisease = "",
        relation = "Self", otherRelation = "", status = "Pending", reminderDate = "", reminderTime = "",
        reminderNote = "", reminderStatus = "Pending", ownerUid = owner
    )

    private fun log(owner: String, id: String, lead: String, minute: Int) = CallLogEntity(
        ownerUid = owner, id = id, leadId = lead,
        callTime = String.format(Locale.US, "2026-01-01T00:%02d:00.000Z", minute), outcome = "answered", note = id
    )
}
