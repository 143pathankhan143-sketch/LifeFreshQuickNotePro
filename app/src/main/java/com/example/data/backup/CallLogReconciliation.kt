package com.example.data.backup

import com.example.data.calls.CallTimestamp
import com.example.data.database.CallLogEntity
import java.util.UUID
import java.util.Locale

/** Rebinds call history without overwriting ID collisions or duplicating equivalent entries. */
object CallLogReconciliation {
    private data class Signature(val leadId: String, val callTime: String, val outcome: String, val note: String)

    private fun signature(log: CallLogEntity) = Signature(log.leadId, CallTimestamp.key(log.callTime), log.outcome.trim().lowercase(Locale.ROOT), log.note)

    fun forTarget(
        source: List<CallLogEntity>,
        existing: List<CallLogEntity>,
        ownerUid: String,
        leadIds: Map<String, String>
    ): List<CallLogEntity> {
        require(ownerUid.isNotBlank()) { "Target owner is required" }
        val owned = existing.filter { it.ownerUid == ownerUid }
        val ids = owned.mapTo(mutableSetOf()) { it.id }
        val signatures = owned.mapTo(mutableSetOf(), ::signature)
        val result = mutableListOf<CallLogEntity>()
        for (log in source) {
            val leadId = leadIds[log.leadId] ?: continue
            val target = log.copy(ownerUid = ownerUid, leadId = leadId)
            if (!signatures.add(signature(target))) continue
            var id = target.id
            if (id.isBlank() || !ids.add(id)) {
                do { id = UUID.randomUUID().toString() } while (!ids.add(id))
            }
            result.add(target.copy(id = id))
        }
        return result
    }
}
