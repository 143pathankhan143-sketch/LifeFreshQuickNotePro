package com.example.sync

import com.example.data.database.LeadEntity

/** Drafts are device-only; this policy never deletes or rewrites an existing cloud record. */
object DraftSyncPolicy {
    const val LOCAL_ONLY = "LOCAL_ONLY"
    const val QUARANTINE_REASON = "LOCAL_DRAFT"

    fun canSync(lead: LeadEntity): Boolean = !lead.isDraft

    fun canRestoreRemote(isDraft: Boolean, deleted: Boolean): Boolean = !isDraft && !deleted

    fun hasKnownCloudRecord(serverVersion: Long?, remoteUpdatedAt: Long?): Boolean =
        (serverVersion ?: 0L) > 0L || remoteUpdatedAt != null
}
