package com.example.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(
    tableName = "leads",
    primaryKeys = ["ownerUid", "id"]
)
data class LeadEntity(
    val id: String,
    val name: String,
    val mobile: String,
    val diseases: String,       // JSON list format e.g., ["Diabetes", "High BP"]
    val otherDisease: String,
    val relation: String,
    val otherRelation: String,
    val status: String,         // "Pending" or "Complete"
    val reminderDate: String,   // "yyyy-MM-dd" or empty
    val reminderTime: String,   // "HH:mm" or empty
    val reminderNote: String,
    val reminderStatus: String, // "Pending", "Completed", "Dismissed" etc.
    @ColumnInfo(defaultValue = "none")
    val reminderRepeat: String = "none", // "none", "daily", "weekly", "monthly"
    // These SQL defaults mirror the historical table rebuild for Room schema validation.
    @ColumnInfo(defaultValue = "''")
    val notes: String = "",
    @ColumnInfo(defaultValue = "0")
    val archived: Boolean = false,
    val lastCall: String? = null, // ISO-8601 instant with explicit zone; new writes use UTC Z
    @ColumnInfo(defaultValue = "0")
    val timestamp: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0")
    val notesUpdatedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val reminderUpdatedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val isDraft: Boolean = false, // true = incomplete lead kept in the Drafts section (device-local, never synced)
    @ColumnInfo(defaultValue = "''")
    val ownerUid: String = ""
)
