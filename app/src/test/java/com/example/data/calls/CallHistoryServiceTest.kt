package com.example.data.calls

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.database.CallLogEntity
import com.example.data.database.LeadEntity
import com.example.data.repository.LeadRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CallHistoryServiceTest {
    private lateinit var database: AppDatabase
    private var owner: String? = "owner-a"
    private var clock = 1_766_784_000_123L
    private var id = 0
    private val scheduled = mutableListOf<String>()
    private lateinit var history: CallHistoryService
    private lateinit var statistics: CallStatistics

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        history = CallHistoryService(database, LeadRepository(database.leadDao), { owner }, { scheduled.add(it) }, { clock }, { "log-${++id}" })
        statistics = CallStatistics(database) { owner }
    }

    @After fun tearDown() { database.close() }

    @Test fun freshStatsImmediatelyReflectACommittedCallWithoutPreviousOwnerData() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.leadDao.insertLead(lead("owner-b", "shared"))
        database.callLogDao.insert(CallLogEntity("owner-b", "foreign", "shared", CallTimestamp.format(clock), "callback"))
        assertNull(statistics.snapshot("owner-a", clock)!!.stats["shared"])
        assertTrue(history.log("owner-a", "shared", " ANSWERED ", "  synthetic note  "))
        val snapshot = statistics.snapshot("owner-a", clock)!!
        assertEquals(listOf("owner-a"), snapshot.leads.map { it.ownerUid })
        assertEquals(CallCounts(1, 1, 1, 0, 0), snapshot.stats["shared"])
        assertEquals(CallTimestamp.format(clock), database.leadDao.getLeadById("shared", "owner-a")!!.lastCall)
        val log = database.callLogDao.getLogsForLead("owner-a", "shared").single()
        assertEquals("synthetic note", log.note)
        assertEquals("answered", log.outcome)
        assertEquals(listOf("owner-a"), scheduled)
        owner = "owner-b"
        assertNull(statistics.snapshot("owner-a", clock))
        assertEquals(CallCounts(1, 1, 0, 0, 1), statistics.snapshot("owner-b", clock)!!.stats["shared"])
        owner = null
        assertNull(statistics.snapshot("owner-b", clock))
    }

    @Test fun snapshotDropsReadIfOwnerSwitchesDuringTheRoomTransaction() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.callLogDao.insert(CallLogEntity("owner-a", "history", "shared", CallTimestamp.format(clock), "answered"))
        var checks = 0
        val switching = CallStatistics(database) {
            if (++checks == 3) owner = "owner-b"
            owner
        }
        assertNull(switching.snapshot("owner-a", clock))
    }

    @Test fun skipUpdatesSummaryWithoutHistoryAndDraftsDoNotScheduleSync() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "draft").copy(isDraft = true))
        assertTrue(history.markInitiated("owner-a", "draft"))
        assertEquals(CallTimestamp.format(clock), database.leadDao.getLeadById("draft", "owner-a")!!.lastCall)
        assertTrue(database.callLogDao.getLogsForLead("owner-a", "draft").isEmpty())
        assertTrue(scheduled.isEmpty())
        assertFalse(history.log("owner-a", "draft", "skip", ""))
        assertTrue(database.callLogDao.getLogsForLead("owner-a", "draft").isEmpty())
    }

    @Test fun newerHistoryOrSummaryIsNotBackdatedAndConcurrentFieldsArePreserved() = runBlocking {
        val future = CallTimestamp.format(clock + 1_000)
        database.leadDao.insertLead(lead("owner-a", "shared").copy(notes = "latest field", lastCall = future))
        assertTrue(history.log("owner-a", "shared", "callback", ""))
        val updated = database.leadDao.getLeadById("shared", "owner-a")!!
        assertEquals("latest field", updated.notes)
        assertEquals(future, updated.lastCall)
        assertEquals(1, database.callLogDao.getLogsForLead("owner-a", "shared").size)
        assertTrue(scheduled.isEmpty())

        database.leadDao.insertLead(lead("owner-a", "missing-summary"))
        database.callLogDao.insert(CallLogEntity("owner-a", "history", "missing-summary", future, "answered"))
        assertTrue(history.markInitiated("owner-a", "missing-summary"))
        assertEquals(future, database.leadDao.getLeadById("missing-summary", "owner-a")!!.lastCall)
    }

    @Test fun missingLeadBlankOwnerAndOwnerSwitchCannotWriteOrSchedule() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        assertFalse(history.log("owner-a", "missing", "answered", ""))
        assertFalse(history.log("", "shared", "answered", ""))
        assertFalse(history.log("owner-b", "shared", "answered", ""))
        assertTrue(database.callLogDao.getAllForOwnerUnordered("owner-a").isEmpty())
        assertTrue(database.callLogDao.getAllForOwnerUnordered("owner-b").isEmpty())
        val switching = CallHistoryService(database, LeadRepository(database.leadDao), { owner }, { scheduled.add(it) }, { clock }, {
            owner = "owner-b"
            "switching"
        })
        assertFalse(switching.log("owner-a", "shared", "answered", ""))
        assertTrue(database.callLogDao.getAllForOwnerUnordered("owner-a").isEmpty())
        assertNull(database.leadDao.getLeadById("shared", "owner-a")!!.lastCall)
        assertTrue(scheduled.isEmpty())
    }

    @Test fun failedSummaryRollsBackHistoryAndSyncIsOutsideCommit() = runBlocking {
        database.leadDao.insertLead(lead("owner-a", "shared"))
        database.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_call_summary BEFORE INSERT ON leads
            WHEN NEW.ownerUid='owner-a' AND NEW.id='shared' AND NEW.lastCall IS NOT NULL
            BEGIN SELECT RAISE(ABORT, 'synthetic summary failure'); END""")
        try {
            history.log("owner-a", "shared", "answered", "")
            fail("Expected summary failure")
        } catch (e: Exception) {
            assertTrue(e.toString(), generateSequence<Throwable>(e) { it.cause }.any { it.message?.contains("synthetic summary failure") == true })
        }
        assertTrue(database.callLogDao.getAllForOwnerUnordered("owner-a").isEmpty())
        assertNull(database.leadDao.getLeadById("shared", "owner-a")!!.lastCall)
        assertTrue(scheduled.isEmpty())
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_call_summary")
        val failingSync = CallHistoryService(database, LeadRepository(database.leadDao), { owner }, { throw IllegalStateException("synthetic sync failure") }, { clock }, { "recoverable" })
        assertTrue(failingSync.log("owner-a", "shared", "answered", ""))
        assertEquals("recoverable", database.callLogDao.getLogsForLead("owner-a", "shared").single().id)
    }

    private fun lead(owner: String, id: String) = LeadEntity(
        id = id, name = "Synthetic", mobile = "9876543210", diseases = "[]", otherDisease = "",
        relation = "Self", otherRelation = "", status = "Pending", reminderDate = "", reminderTime = "",
        reminderNote = "", reminderStatus = "Pending", ownerUid = owner
    )
}
