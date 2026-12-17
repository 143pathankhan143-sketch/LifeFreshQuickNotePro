package com.example.data.calls

import androidx.room.withTransaction
import com.example.data.database.AppDatabase
import com.example.data.database.CallLogEntity
import com.example.data.database.CallOutcomes
import com.example.data.database.LeadEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Rolling 7 x 24 hours, not a calendar week. Future/unknown timestamps are excluded from 7d. */
data class CallCounts(
    val total: Int,
    val last7: Int,
    val answered7: Int,
    val noAnswer7: Int,
    val callback7: Int
)

class CallStatistics(private val database: AppDatabase, private val activeOwner: () -> String?) {
    data class Snapshot(val ownerUid: String, val leads: List<LeadEntity>, val stats: Map<String, CallCounts>)

    /** Reads both inputs in one owner-bound Room snapshot; never exposes a cached previous owner. */
    suspend fun snapshot(ownerUid: String, now: Long): Snapshot? = withContext(Dispatchers.IO) {
        if (ownerUid.isBlank() || activeOwner() != ownerUid) return@withContext null
        currentCoroutineContext().ensureActive()
        val rows = database.withTransaction {
            if (activeOwner() != ownerUid) return@withTransaction null
            val leads = database.leadDao.getAllLeadsList(ownerUid)
            val logs = database.callLogDao.getAllForOwnerUnordered(ownerUid)
            if (activeOwner() != ownerUid) return@withTransaction null
            leads to logs
        }
        currentCoroutineContext().ensureActive()
        if (rows == null || activeOwner() != ownerUid) return@withContext null
        val result = Snapshot(ownerUid, rows.first, aggregate(rows.second, ownerUid, now))
        currentCoroutineContext().ensureActive()
        if (activeOwner() == ownerUid) result else null
    }

    companion object {
        const val WEEK_MILLIS = 7L * 86_400_000L

        fun aggregate(logs: List<CallLogEntity>, ownerUid: String, now: Long): Map<String, CallCounts> {
            if (ownerUid.isBlank()) return emptyMap()
            val cutoff = now - WEEK_MILLIS
            return logs.filter { it.ownerUid == ownerUid }.groupBy { it.leadId }.mapValues { (_, entries) ->
                var last7 = 0
                var answered = 0
                var noAnswer = 0
                var callback = 0
                for (entry in entries) {
                    val time = CallTimestamp.parse(entry.callTime) ?: continue
                    if (time !in cutoff..now) continue
                    last7++
                    when (CallOutcomes.normalize(entry.outcome)) {
                        CallOutcomes.ANSWERED -> answered++
                        CallOutcomes.NO_ANSWER -> noAnswer++
                        CallOutcomes.CALLBACK -> callback++
                    }
                }
                // Invalid stored history remains visible in the total, but cannot be assigned to a week.
                CallCounts(entries.size, last7, answered, noAnswer, callback)
            }
        }
    }
}
