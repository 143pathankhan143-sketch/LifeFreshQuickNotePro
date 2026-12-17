package com.example.sync.remote

import com.example.sync.model.PushItemResult
import com.example.sync.model.PushItemStatus
import com.example.sync.model.RemoteMutation

/** Pure transaction decision; Firebase retries may call it more than once for the same input. */
internal object FirestorePushTransaction {
    internal const val RECEIPTS_FIELD = "syncMutationReceipts"
    internal const val RECEIPT_LIMIT = 512

    data class Decision(val result: PushItemResult, val write: Map<String, Any?>? = null)
    private data class Receipt(val version: Long, val updatedAt: Long)

    fun decide(
        ownerUid: String,
        mutation: RemoteMutation,
        exists: Boolean,
        data: Map<String, Any?>?,
        nowUtc: Long
    ): Decision {
        fun result(status: PushItemStatus, message: String? = null, version: Long? = null, updatedAt: Long? = null,
                   conflict: com.example.sync.model.RemoteLeadRecord? = null) = Decision(
            PushItemResult(mutation.mutationId, mutation.entityId, status, version, updatedAt, conflict, message)
        )

        if (ownerUid.isBlank()) return result(PushItemStatus.AUTH_REQUIRED, "Authenticated owner required")
        if (mutation.mutationId.isBlank() || mutation.mutationId.length > 150 || mutation.entityId.isBlank() || mutation.entityId == "." || mutation.entityId == ".." || '/' in mutation.entityId) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Invalid mutation or document identifier")
        }
        if (mutation.operation != "UPSERT" && mutation.operation != "DELETE") {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Unsupported mutation operation")
        }
        if (mutation.operation == "UPSERT" && RemoteLeadMapper.isDraftPayload(mutation.payload)) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Local-only draft cannot be uploaded")
        }
        if (mutation.operation == "DELETE" && RemoteLeadMapper.isDraftPayload(mutation.payload)) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Local-only draft cannot be uploaded")
        }
        if (!RemoteLeadMapper.documentIdMatches(mutation.entityId, mutation.payload)) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Mutation document identifier mismatch")
        }
        val outgoingOwner = mutation.payload["ownerUid"]
        if (outgoingOwner != null && (outgoingOwner !is String || (outgoingOwner.isNotBlank() && outgoingOwner.trim() != ownerUid))) {
            return result(PushItemStatus.PERMANENT_FAILURE, "Mutation owner mismatch")
        }
        val outgoingDeleted = mutation.payload["deleted"]
        if (outgoingDeleted != null && outgoingDeleted != (mutation.operation == "DELETE")) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Mutation operation and tombstone disagree")
        }
        if ((mutation.serverVersion ?: 0L) < 0L) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Invalid local base version")
        }
        val outgoingSchema = mutation.payload["schemaVersion"]?.let(::parseVersion)
        if (mutation.payload.containsKey("schemaVersion") && (outgoingSchema == null || outgoingSchema !in 0L..1L)) {
            return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Unsupported mutation schema version")
        }
        if (exists && !RemoteLeadMapper.ownerMatches(data, ownerUid)) {
            return result(PushItemStatus.PERMANENT_FAILURE, "Remote document owner mismatch")
        }
        if (exists && !RemoteLeadMapper.documentIdMatches(mutation.entityId, data)) {
            return result(PushItemStatus.PERMANENT_FAILURE, "Remote document identifier mismatch")
        }

        val remote = if (exists) RemoteLeadMapper.mapToRemoteLeadRecord(mutation.entityId, data) else null
        val remoteVersion = if (exists) parseVersion(data?.get("serverVersion")) else 0L
        if (remoteVersion == null || remoteVersion < 0L) return result(PushItemStatus.PERMANENT_FAILURE, "Invalid remote server version")
        val receipts = if (exists) readReceipts(data?.get(RECEIPTS_FIELD)) else emptyMap()
        if (receipts == null) return result(PushItemStatus.PERMANENT_FAILURE, "Invalid mutation receipt history")
        if (receipts.values.any { it.version > remoteVersion }) return result(PushItemStatus.PERMANENT_FAILURE, "Invalid remote server version")
        receipts[mutation.mutationId]?.let {
            return result(PushItemStatus.ACKNOWLEDGED, version = it.version, updatedAt = it.updatedAt)
        }
        if (remote?.isDraft == true) {
            return result(PushItemStatus.BLOCKED_REMOTE_DRAFT, "Legacy cloud draft preserved; owner review required before replacing it.")
        }
        if (remote != null && remote.schemaVersion > 1) {
            return result(PushItemStatus.PERMANENT_FAILURE, "Unsupported remote schema version")
        }
        if (remote?.deleted == true && mutation.operation == "DELETE") {
            return result(PushItemStatus.ACKNOWLEDGED, version = remoteVersion, updatedAt = remote.updatedAt)
        }
        if (remote?.deleted == true && mutation.operation == "UPSERT") {
            return result(PushItemStatus.CONFLICT, "Remote tombstone cannot be resurrected", remoteVersion, remote.updatedAt, remote)
        }
        if (remote != null && (remoteVersion > (mutation.serverVersion ?: 0L) || (mutation.serverVersion == null && remoteVersion == 0L))) {
            return result(PushItemStatus.CONFLICT, "Remote document has higher or unknown server version", remoteVersion, remote.updatedAt, remote)
        }
        if (remoteVersion == Long.MAX_VALUE) return result(PushItemStatus.PERMANENT_FAILURE, "Remote server version exhausted")
        val nextVersion = remoteVersion + 1L
        val updatedAt = when (val value = mutation.payload["updatedAt"]) {
            null -> nowUtc
            is Number -> parseVersion(value) ?: return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Invalid mutation timestamp")
            is String -> value.toLongOrNull() ?: return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Invalid mutation timestamp")
            else -> return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Invalid mutation timestamp")
        }
        if (updatedAt < 0L) return result(PushItemStatus.MALFORMED_LOCAL_MUTATION, "Invalid mutation timestamp")
        val nextReceipts = receipts.toMutableMap()
        nextReceipts[mutation.mutationId] = Receipt(nextVersion, updatedAt)
        val retainedReceipts = nextReceipts.entries.sortedWith(compareByDescending<Map.Entry<String, Receipt>> { it.value.version }.thenBy { it.key })
            .take(RECEIPT_LIMIT).associate { it.key to mapOf("serverVersion" to it.value.version, "updatedAt" to it.value.updatedAt) }
        val payload = mutation.payload.toMutableMap().apply {
            put("id", mutation.entityId)
            put("ownerUid", ownerUid)
            put("deleted", mutation.operation == "DELETE")
            put("serverVersion", nextVersion)
            put("updatedAt", updatedAt)
            put(RECEIPTS_FIELD, retainedReceipts)
        }
        return Decision(PushItemResult(mutation.mutationId, mutation.entityId, PushItemStatus.ACKNOWLEDGED,
            nextVersion, updatedAt), payload)
    }

    private fun parseVersion(value: Any?): Long? = when (value) {
        null -> 0L
        is Byte, is Short, is Int, is Long -> (value as Number).toLong()
        is Float, is Double -> {
            val number = (value as Number).toDouble()
            if (number.isFinite() && number == number.toLong().toDouble()) number.toLong() else null
        }
        is String -> value.toLongOrNull()
        else -> null
    }

    private fun readReceipts(value: Any?): Map<String, Receipt>? {
        if (value == null) return emptyMap()
        if (value !is Map<*, *>) return null
        val receipts = mutableMapOf<String, Receipt>()
        for ((key, raw) in value) {
            if (key !is String || key.isBlank() || raw !is Map<*, *> || !raw.containsKey("serverVersion") || !raw.containsKey("updatedAt")) return null
            val version = parseVersion(raw["serverVersion"]) ?: return null
            val updatedAt = parseVersion(raw["updatedAt"]) ?: return null
            if (version <= 0L || updatedAt < 0L) return null
            receipts[key] = Receipt(version, updatedAt)
        }
        return receipts
    }
}
