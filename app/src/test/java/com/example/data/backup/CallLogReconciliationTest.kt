package com.example.data.backup

import com.example.data.database.CallLogEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLogReconciliationTest {
    @Test fun rebindsMappedIdsAndPreservesDistinctIdCollisions() {
        val existing = log("target", "same", "target-id", "Existing")
        val incoming = listOf(
            log("source", "same", "source-id", "Incoming"),
            log("source", "other", "source-id", "Another"),
            log("source", "orphan", "missing", "Unmapped")
        )
        val result = CallLogReconciliation.forTarget(incoming, listOf(existing), "target", mapOf("source-id" to "target-id"))
        assertEquals(2, result.size)
        assertNotEquals("same", result[0].id)
        assertEquals("other", result[1].id)
        assertTrue(result.all { it.ownerUid == "target" && it.leadId == "target-id" })
    }

    @Test fun equivalentHistoryIsNotDuplicatedEvenWhenIdsOrOutcomeCaseDiffer() {
        val existing = log("target", "existing", "target-id", "Synthetic")
        val source = listOf(
            log("source", "new", "source-id", "Synthetic").copy(outcome = "ANSWERED"),
            log("source", "another", "source-id", "Different")
        )
        val result = CallLogReconciliation.forTarget(source, listOf(existing), "target", mapOf("source-id" to "target-id"))
        assertEquals(listOf("another"), result.map { it.id })
    }

    @Test fun equivalentOffsetAndFractionSpellingsDoNotDuplicateHistory() {
        val existing = log("target", "existing", "target-id", "Synthetic")
        val source = listOf(
            log("source", "same-instant", "source-id", "Synthetic").copy(callTime = "2026-12-16T13:30:00.000+05:30"),
            log("source", "later", "source-id", "Synthetic").copy(callTime = "2026-12-16T08:00:00.001Z")
        )
        assertEquals(listOf("later"), CallLogReconciliation.forTarget(source, listOf(existing), "target", mapOf("source-id" to "target-id")).map { it.id })
    }

    @Test fun foreignExistingRowsDoNotBlockAndBlankIdsAreGenerated() {
        val foreign = log("foreign", "same", "target-id", "Same")
        val source = listOf(log("source", "same", "source-id", "Same"), log("source", "", "source-id", "Blank"))
        val result = CallLogReconciliation.forTarget(source, listOf(foreign), "target", mapOf("source-id" to "target-id"))
        assertEquals(2, result.size)
        assertEquals("same", result[0].id)
        assertTrue(result[1].id.isNotBlank())
    }

    private fun log(owner: String, id: String, lead: String, note: String) =
        CallLogEntity(owner, id, lead, "2026-12-16T08:00:00Z", "answered", note)
}
