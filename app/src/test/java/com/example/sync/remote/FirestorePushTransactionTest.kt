package com.example.sync.remote

import com.example.sync.model.PushItemStatus
import com.example.sync.model.RemoteMutation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FirestorePushTransactionTest {
    @Test fun competingClientsWithSameBaseOnlyAllowOneWrite() {
        val first = decide(mutation("first", base = 4), remote(4))
        assertEquals(PushItemStatus.ACKNOWLEDGED, first.result.status)
        assertEquals(5L, first.result.newServerVersion)
        val second = decide(mutation("second", base = 4), first.write)
        assertEquals(PushItemStatus.CONFLICT, second.result.status)
        assertEquals(5L, second.result.newServerVersion)
        assertNull(second.write)
    }

    @Test fun sameMutationRetryDoesNotWriteOrIncrementAfterNewerMutation() {
        val first = decide(mutation("first", base = 0), null)
        assertEquals(1L, first.result.newServerVersion)
        val retry = decide(mutation("first", base = 0), first.write)
        assertEquals(PushItemStatus.ACKNOWLEDGED, retry.result.status)
        assertEquals(1L, retry.result.newServerVersion)
        assertEquals(100L, retry.result.remoteUpdatedAt)
        assertNull(retry.write)
        val newer = decide(mutation("second", base = 1), first.write)
        assertEquals(2L, newer.result.newServerVersion)
        val lateRetry = decide(mutation("first", base = 0), newer.write)
        assertEquals(PushItemStatus.ACKNOWLEDGED, lateRetry.result.status)
        assertEquals(1L, lateRetry.result.newServerVersion)
        assertNull(lateRetry.write)
    }

    @Test fun tombstoneCannotBeResurrectedAndDeleteRetryIsIdempotent() {
        val tombstone = decide(mutation("delete", base = 3, operation = "DELETE"), remote(3))
        assertEquals(PushItemStatus.ACKNOWLEDGED, tombstone.result.status)
        assertEquals(true, tombstone.write?.get("deleted"))
        val retry = decide(mutation("delete", base = 3, operation = "DELETE"), tombstone.write)
        assertEquals(PushItemStatus.ACKNOWLEDGED, retry.result.status)
        assertNull(retry.write)
        val resurrection = decide(mutation("upsert", base = 4), tombstone.write)
        assertEquals(PushItemStatus.CONFLICT, resurrection.result.status)
        assertNull(resurrection.write)
        val duplicateDelete = decide(mutation("another-delete", base = 0, operation = "DELETE"), tombstone.write)
        assertEquals(PushItemStatus.ACKNOWLEDGED, duplicateDelete.result.status)
        assertNull(duplicateDelete.write)
    }

    @Test fun foreignOwnerIdentifierDraftAndFutureSchemaNeverOverwrite() {
        assertEquals(PushItemStatus.PERMANENT_FAILURE, decide(mutation("m"), remote(0) + ("ownerUid" to "foreign")).result.status)
        assertEquals(PushItemStatus.PERMANENT_FAILURE, decide(mutation("m"), remote(0) + ("id" to "other")).result.status)
        assertEquals(PushItemStatus.BLOCKED_REMOTE_DRAFT, decide(mutation("m"), remote(0) + ("isDraft" to true)).result.status)
        assertEquals(PushItemStatus.PERMANENT_FAILURE, decide(mutation("m"), remote(0) + ("schemaVersion" to 2)).result.status)
        assertEquals(PushItemStatus.CONFLICT, decide(mutation("m", base = null), remote(0)).result.status)
    }

    @Test fun outgoingDraftOwnerAndOperationMismatchesAreRejected() {
        assertEquals(PushItemStatus.MALFORMED_LOCAL_MUTATION, decide(mutation("m", payload = mapOf("draft" to "true")), null).result.status)
        assertEquals(PushItemStatus.PERMANENT_FAILURE, decide(mutation("m", payload = mapOf("ownerUid" to "foreign")), null).result.status)
        assertEquals(PushItemStatus.MALFORMED_LOCAL_MUTATION, decide(mutation("m", payload = mapOf("id" to "other")), null).result.status)
        assertEquals(PushItemStatus.MALFORMED_LOCAL_MUTATION, decide(mutation("m", operation = "OTHER"), null).result.status)
        assertEquals(PushItemStatus.MALFORMED_LOCAL_MUTATION, decide(mutation("m", payload = mapOf("deleted" to true)), null).result.status)
    }

    @Test fun receiptHistoryIsBoundedAndPreservesNewestEntries() {
        val receipts = (1..FirestorePushTransaction.RECEIPT_LIMIT).associate { index ->
            "old-$index" to mapOf("serverVersion" to index.toLong(), "updatedAt" to index.toLong())
        }
        val state = remote(FirestorePushTransaction.RECEIPT_LIMIT.toLong()) + (FirestorePushTransaction.RECEIPTS_FIELD to receipts)
        val decision = decide(mutation("new", base = FirestorePushTransaction.RECEIPT_LIMIT.toLong()), state)
        val retained = decision.write?.get(FirestorePushTransaction.RECEIPTS_FIELD) as Map<*, *>
        assertEquals(FirestorePushTransaction.RECEIPT_LIMIT, retained.size)
        assertTrue(retained.containsKey("new"))
        assertFalse(retained.containsKey("old-1"))
        assertTrue(retained.containsKey("old-${FirestorePushTransaction.RECEIPT_LIMIT}"))
    }

    private fun decide(mutation: RemoteMutation, data: Map<String, Any?>?) =
        FirestorePushTransaction.decide("owner", mutation, data != null, data, 100L)

    private fun remote(version: Long): Map<String, Any?> = mapOf(
        "id" to "lead", "name" to "Synthetic", "mobile" to "9876543210", "schemaVersion" to 1,
        "serverVersion" to version, "updatedAt" to 50L
    )

    private fun mutation(id: String, base: Long? = 0L, operation: String = "UPSERT", payload: Map<String, Any?> = emptyMap()) = RemoteMutation(
        mutationId = id, entityId = "lead", operation = operation, localVersion = 1L, serverVersion = base,
        payload = (if (operation == "DELETE") mapOf("id" to "lead", "deleted" to true, "updatedAt" to 100L)
            else mapOf("id" to "lead", "name" to "Synthetic", "mobile" to "9876543210", "updatedAt" to 100L)) + payload
    )
}
