package com.example.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(
    tableName = "lead_sync_metadata",
    primaryKeys = ["ownerUid", "leadId"]
)
data class LeadSyncMetadataEntity(
    @ColumnInfo(defaultValue = "''")
    val ownerUid: String = "",
    val leadId: String,
    val localUpdatedAt: Long,
    val remoteUpdatedAt: Long? = null,
    val syncState: String = "PENDING",
    val deleted: Boolean = false,
    val deletedAt: Long? = null,
    val lastError: String? = null,
    val retryCount: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val localVersion: Long = 0L,
    val serverVersion: Long? = null,
    @ColumnInfo(defaultValue = "''")
    val originDeviceId: String = ""
)
