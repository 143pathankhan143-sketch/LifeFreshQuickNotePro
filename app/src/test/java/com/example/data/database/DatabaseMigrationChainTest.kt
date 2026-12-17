package com.example.data.database

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationChainTest {
    private lateinit var context: Context
    private val names = mutableListOf<String>()

    @Before fun setUp() { context = ApplicationProvider.getApplicationContext() }

    @After fun tearDown() { names.forEach { context.deleteDatabase(it) } }

    @Test fun everyMigrationPreservesRowsAndCreatesExpectedSchema() {
        assertEquals((5 until 19).toList(), DATABASE_MIGRATIONS.map { it.startVersion })
        assertEquals((6..19).toList(), DATABASE_MIGRATIONS.map { it.endVersion })
        for (migration in DATABASE_MIGRATIONS) {
            val name = fixture(migration.startVersion)
            val helper = helper(name, migration.startVersion)
            try {
                val db = helper.writableDatabase
                db.execSQL("PRAGMA foreign_keys=ON")
                assertEquals(1, scalar(db, "PRAGMA foreign_keys")?.toInt())
                val before = snapshot(db)
                migrate(db, migration)
                assertPreserved(before, snapshot(db), "${migration.startVersion}->${migration.endVersion}")
                assertEffects(db, migration.endVersion)
                assertTrue("foreign key violation at ${migration.endVersion}", rows(db, "PRAGMA foreign_key_check").isEmpty())
            } finally { helper.close() }
        }
    }

    @Test fun roomOpensEverySupportedUpgradeChainWithoutDataLoss() = runBlocking {
        for (start in 5 until 19) {
            val name = fixture(start)
            val raw = helper(name, start)
            val before = try { snapshot(raw.writableDatabase) } finally { raw.close() }
            val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(*DATABASE_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                val db = room.openHelper.writableDatabase
                assertEquals("version from $start", 19, db.version)
                assertPreserved(before, snapshot(db), "$start->19")
                assertFinalDefaults(db)
                assertIndex(db, "call_logs", "index_call_logs_ownerUid_leadId", listOf("ownerUid", "leadId"))
                assertCallLogPlan(db)
                assertTrue("foreign key violation from $start", rows(db, "PRAGMA foreign_key_check").isEmpty())
                val owner = if (start >= 10) "owner-a" else ""
                assertEquals("lead-a", room.leadDao.getLeadById("lead-a", owner)?.id)
                if (start >= 18) {
                    assertEquals("shared-log", room.callLogDao.getLogsForLead("owner-a", "lead-a").single().id)
                    assertEquals("orphan-log", room.callLogDao.getOrphansForOwner("owner-a").single().id)
                }
            } finally { room.close() }
        }
    }

    @Test fun migration11To12PreservesChildrenWithForeignKeysEnabled() {
        val name = fixture(11)
        val helper = helper(name, 11)
        try {
            val db = helper.writableDatabase
            db.execSQL("PRAGMA foreign_keys=ON")
            assertEquals(1, scalar(db, "PRAGMA foreign_keys")?.toInt())
            assertEquals(2, scalar(db, "SELECT COUNT(*) FROM ai_chat_messages")?.toInt())
            migrate(db, MIGRATION_11_12)
            assertEquals(2, scalar(db, "SELECT COUNT(*) FROM ai_chat_messages")?.toInt())
            assertEquals("User's message", scalar(db, "SELECT text FROM ai_chat_messages WHERE id='message-a'"))
            assertEquals("AI response", scalar(db, "SELECT text FROM ai_chat_messages WHERE id='message-b'"))
            assertEquals("", scalar(db, "SELECT ownerUid FROM ai_chat_messages WHERE id='message-a'"))
            assertEquals("", scalar(db, "SELECT ownerUid FROM ai_chat_sessions WHERE id='session-a'"))
            assertEquals("session-a", scalar(db, "SELECT sessionId FROM ai_chat_messages WHERE id='message-a'"))
            assertTrue(rows(db, "PRAGMA foreign_key_check").isEmpty())
            assertEquals(0, scalar(db, "SELECT COUNT(*) FROM sqlite_temp_master WHERE name='migration_11_12_chat_messages'")?.toInt())
            db.execSQL("DELETE FROM ai_chat_sessions WHERE ownerUid='' AND id='session-a'")
            assertEquals(0, scalar(db, "SELECT COUNT(*) FROM ai_chat_messages")?.toInt())
        } finally { helper.close() }
    }

    @Test fun migration18To19PreservesHistoryAndOrphansAndAddsOnlyOwnerLeadIndex() {
        val name = fixture(18)
        val helper = helper(name, 18)
        try {
            val db = helper.writableDatabase
            val before = snapshot(db)["call_logs"]!!
            assertFalse(indexes(db, "call_logs").contains("index_call_logs_ownerUid_leadId"))
            migrate(db, MIGRATION_18_19)
            assertEquals(before, snapshot(db)["call_logs"])
            assertIndex(db, "call_logs", "index_call_logs_ownerUid_leadId", listOf("ownerUid", "leadId"))
            assertCallLogPlan(db)
            assertTrue(rows(db, "PRAGMA foreign_key_list(call_logs)").isEmpty())
            assertEquals(3, scalar(db, "SELECT COUNT(*) FROM call_logs")?.toInt())
            assertEquals("missing-lead", scalar(db, "SELECT leadId FROM call_logs WHERE id='orphan-log'"))
        } finally { helper.close() }
    }

    private fun fixture(version: Int): String {
        val name = "migration_chain_${UUID.randomUUID()}.db"
        names += name
        val helper = helper(name, version)
        try {
            val db = helper.writableDatabase
            db.execSQL("PRAGMA foreign_keys=ON")
            seed(db, 5)
            for (migration in DATABASE_MIGRATIONS.filter { it.startVersion < version }) {
                migrate(db, migration)
                seed(db, migration.endVersion)
            }
            db.execSQL("PRAGMA user_version = $version")
        } finally { helper.close() }
        return name
    }

    private fun helper(name: String, version: Int): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) { createV5(db) }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                }).build()
        )

    // The v5 lead shape comes from the existing v7 migration fixture; obsolete v5 tables
    // are represented only to check their explicit 5->6 removal. Later tables are built
    // from the production migrations, not fabricated compiler schema artifacts.
    private fun createV5(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE leads (
            id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, mobile TEXT NOT NULL,
            diseases TEXT NOT NULL, otherDisease TEXT NOT NULL, relation TEXT NOT NULL,
            otherRelation TEXT NOT NULL, status TEXT NOT NULL, reminderDate TEXT NOT NULL,
            reminderTime TEXT NOT NULL, reminderNote TEXT NOT NULL, reminderStatus TEXT NOT NULL,
            notes TEXT NOT NULL, archived INTEGER NOT NULL, lastCall TEXT, timestamp INTEGER NOT NULL
        )""")
        for (table in listOf("review_queue", "audit_entries", "knowledge_cache", "chat_sessions")) {
            db.execSQL("CREATE TABLE $table (id TEXT PRIMARY KEY)")
        }
    }

    private fun seed(db: SupportSQLiteDatabase, version: Int) {
        when (version) {
            5 -> {
                insertLead(db, "lead-a", "Lead A", "9876543210", "VIP", 1, "2026-12-15T08:00:00Z", 1700000000000L)
                insertLead(db, "lead-b", "Lead B", "9876543211", "", 0, null, 1700000000001L)
                for (table in listOf("review_queue", "audit_entries", "knowledge_cache", "chat_sessions")) {
                    db.execSQL("INSERT INTO $table (id) VALUES ('legacy')")
                }
            }
            7 -> {
                db.execSQL("INSERT INTO ai_chat_sessions (id,title,createdTimestamp,updatedTimestamp,isPinned) VALUES (?,?,?,?,?)",
                    arrayOf("session-a", "Legacy session", 1700000000000L, 1700000000002L, 1))
                db.execSQL("INSERT INTO ai_chat_sessions (id,title,createdTimestamp,updatedTimestamp,isPinned) VALUES (?,?,?,?,?)",
                    arrayOf("session-empty", "Empty session", 1700000000003L, 1700000000004L, 0))
                insertMessage(db, "message-a", "session-a", "User's message", "USER", 1, 0, 1, null)
                insertMessage(db, "message-b", "session-a", "AI response", "AI", 0, 1, 0, "LEAD_ADD")
            }
            8 -> db.execSQL("INSERT INTO lead_sync_metadata (leadId,localUpdatedAt,remoteUpdatedAt,syncState,deleted,deletedAt,lastError,retryCount) VALUES (?,?,?,?,?,?,?,?)",
                arrayOf<Any?>("lead-a", 1700000000000L, 1700000000001L, "SYNCED", 0, null, "legacy note", 2))
            9 -> db.execSQL("INSERT INTO sync_checkpoint (scopeId,remoteCursor,lastRunId,lastRunStartedAtUtc,lastRunCompletedAtUtc,lastSuccessfulSyncAtUtc,lastPhase,lastMessage,schemaVersion) VALUES (?,?,?,?,?,?,?,?,?)",
                arrayOf<Any?>("leads:fixture", "cursor", "run", 10L, 11L, 12L, "IDLE", "legacy", 1))
            10 -> {
                db.execSQL("UPDATE leads SET ownerUid='owner-a' WHERE id='lead-a'")
                db.execSQL("UPDATE leads SET ownerUid='owner-b' WHERE id='lead-b'")
                db.execSQL("INSERT INTO sync_outbox (mutationId,entityType,entityId,operation,localVersion,payloadHash,state,attemptCount,createdAtUtc,updatedAtUtc,nextAttemptAtUtc,lastErrorClass,lastErrorMessage) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("mutation-a", "LEAD", "lead-a", "UPSERT", 4L, "hash", "PENDING", 2, 20L, 21L, 22L, null, null))
                db.execSQL("INSERT INTO sync_conflicts (conflictId,entityType,entityId,localPayload,remotePayload,winner,reason,detectedAtUtc,resolved,resolvedAtUtc) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("conflict-a", "LEAD", "lead-a", "local", "remote", "LOCAL", "fixture", 30L, 0, null))
            }
            12 -> {
                db.execSQL("INSERT INTO ai_chat_sessions (ownerUid,id,title,createdTimestamp,updatedTimestamp,isPinned) VALUES (?,?,?,?,?,?)",
                    arrayOf("owner-b", "session-a", "Other owner", 1700000000005L, 1700000000006L, 0))
                db.execSQL("INSERT INTO ai_chat_messages (ownerUid,id,sessionId,text,sender,timestamp,isError,isOfflineWarning,isConfirmation,actionCardType) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("owner-b", "message-a", "session-a", "Other owner message", "USER", 1700000000007L, 0, 0, 0, null))
            }
            18 -> {
                db.execSQL("INSERT INTO call_logs (ownerUid,id,leadId,callTime,outcome,note) VALUES (?,?,?,?,?,?)",
                    arrayOf("owner-a", "shared-log", "lead-a", "2026-12-16T09:00:00Z", "answered", "Keep history"))
                db.execSQL("INSERT INTO call_logs (ownerUid,id,leadId,callTime,outcome,note) VALUES (?,?,?,?,?,?)",
                    arrayOf("owner-b", "shared-log", "lead-b", "2026-12-16T10:00:00Z", "callback", "Other owner"))
                db.execSQL("INSERT INTO call_logs (ownerUid,id,leadId,callTime,outcome,note) VALUES (?,?,?,?,?,?)",
                    arrayOf("owner-a", "orphan-log", "missing-lead", "2026-12-16T11:00:00Z", "no_answer", "Do not delete"))
            }
        }
    }

    private fun insertLead(db: SupportSQLiteDatabase, id: String, name: String, mobile: String, notes: String, archived: Int, lastCall: String?, timestamp: Long) {
        db.execSQL("INSERT INTO leads (id,name,mobile,diseases,otherDisease,relation,otherRelation,status,reminderDate,reminderTime,reminderNote,reminderStatus,notes,archived,lastCall,timestamp) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            arrayOf<Any?>(id, name, mobile, "[\"Diabetes\"]", "Other", "Self", "Other relation", "Pending", "2026-12-20", "09:30", "Follow up", "Pending", notes, archived, lastCall, timestamp))
    }

    private fun insertMessage(db: SupportSQLiteDatabase, id: String, session: String, text: String, sender: String, error: Int, warning: Int, confirmation: Int, card: String?) {
        db.execSQL("INSERT INTO ai_chat_messages (id,sessionId,text,sender,timestamp,isError,isOfflineWarning,isConfirmation,actionCardType) VALUES (?,?,?,?,?,?,?,?,?)",
            arrayOf<Any?>(id, session, text, sender, 1700000000008L, error, warning, confirmation, card))
    }

    private fun migrate(db: SupportSQLiteDatabase, migration: Migration) {
        db.beginTransaction()
        try {
            migration.migrate(db)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        db.execSQL("PRAGMA user_version = ${migration.endVersion}")
    }

    private fun snapshot(db: SupportSQLiteDatabase): Map<String, Map<String, Map<String, String?>>> {
        val tables = listOf("leads", "ai_chat_sessions", "ai_chat_messages", "lead_sync_metadata", "sync_outbox", "sync_conflicts", "sync_checkpoint", "call_logs")
        return tables.filter { tableExists(db, it) }.associateWith { table ->
            rows(db, "SELECT * FROM $table").associateBy { row -> key(table, row) }
        }
    }

    private fun key(table: String, row: Map<String, String?>): String = when (table) {
        "leads" -> row["id"]!!
        "ai_chat_sessions", "ai_chat_messages", "call_logs" -> "${row["ownerUid"] ?: ""}|${row["id"]!!}"
        "lead_sync_metadata" -> row["leadId"]!!
        "sync_outbox" -> row["mutationId"]!!
        "sync_conflicts" -> row["conflictId"]!!
        "sync_checkpoint" -> row["scopeId"]!!
        else -> error(table)
    }

    private fun assertPreserved(before: Map<String, Map<String, Map<String, String?>>>, after: Map<String, Map<String, Map<String, String?>>>, label: String) {
        for ((table, oldRows) in before) for ((key, oldRow) in oldRows) {
            val newRow = after[table]?.get(key)
            assertNotNull("$label $table $key was removed", newRow)
            for ((column, value) in oldRow) assertEquals("$label $table $key $column", value, newRow!![column])
        }
    }

    private fun assertEffects(db: SupportSQLiteDatabase, to: Int) {
        when (to) {
            6 -> for (table in listOf("review_queue", "audit_entries", "knowledge_cache", "chat_sessions")) assertFalse(tableExists(db, table))
            7 -> {
                assertTrue(tableExists(db, "ai_chat_sessions"))
                assertTrue(tableExists(db, "ai_chat_messages"))
                assertIndex(db, "ai_chat_messages", "index_ai_chat_messages_sessionId", listOf("sessionId"))
            }
            8 -> assertTrue(tableExists(db, "lead_sync_metadata"))
            9 -> {
                assertTrue(tableExists(db, "sync_outbox")); assertTrue(tableExists(db, "sync_conflicts")); assertTrue(tableExists(db, "sync_checkpoint"))
                assertEquals("PENDING", scalar(db, "SELECT syncState FROM lead_sync_metadata WHERE leadId='lead-b'"))
                assertEquals("1", scalar(db, "SELECT localVersion FROM lead_sync_metadata WHERE leadId='lead-b'"))
                assertEquals("0", scalar(db, "SELECT localVersion FROM lead_sync_metadata WHERE leadId='lead-a'"))
                assertNull(scalar(db, "SELECT serverVersion FROM lead_sync_metadata WHERE leadId='lead-a'"))
                assertEquals("", scalar(db, "SELECT originDeviceId FROM lead_sync_metadata WHERE leadId='lead-a'"))
            }
            10 -> {
                assertEquals("", scalar(db, "SELECT ownerUid FROM leads WHERE id='lead-a'"))
                assertDefault(db, "leads", "ownerUid", "''")
            }
            11 -> {
                assertEquals("owner-a", scalar(db, "SELECT ownerUid FROM lead_sync_metadata WHERE leadId='lead-a'"))
                assertEquals("owner-b", scalar(db, "SELECT ownerUid FROM lead_sync_metadata WHERE leadId='lead-b'"))
                assertEquals("owner-a", scalar(db, "SELECT ownerUid FROM sync_outbox WHERE mutationId='mutation-a'"))
                assertEquals("owner-a", scalar(db, "SELECT ownerUid FROM sync_conflicts WHERE conflictId='conflict-a'"))
                assertIndex(db, "sync_outbox", "index_sync_outbox_ownerUid_entityType_entityId_operation_localVersion", listOf("ownerUid", "entityType", "entityId", "operation", "localVersion"), true)
            }
            12 -> {
                assertEquals("", scalar(db, "SELECT ownerUid FROM ai_chat_sessions WHERE id='session-a'"))
                assertEquals("", scalar(db, "SELECT ownerUid FROM ai_chat_messages WHERE id='message-a'"))
                assertIndex(db, "ai_chat_messages", "index_ai_chat_messages_ownerUid_sessionId", listOf("ownerUid", "sessionId"))
                assertIndex(db, "ai_chat_messages", "index_ai_chat_messages_sessionId", listOf("sessionId"))
                val fk = rows(db, "PRAGMA foreign_key_list(ai_chat_messages)")
                assertEquals(mapOf("ownerUid" to "ownerUid", "sessionId" to "id"), fk.associate { it["from"]!! to it["to"]!! })
                assertTrue(fk.all { it["on_delete"] == "CASCADE" })
            }
            13 -> { assertDefault(db, "leads", "notesUpdatedAt", "0"); assertDefault(db, "leads", "reminderUpdatedAt", "0") }
            14 -> assertDefault(db, "leads", "isDraft", "0")
            15 -> assertDefault(db, "ai_chat_messages", "responseDurationMs", "0")
            16 -> assertDefault(db, "ai_chat_sessions", "isArchived", "0")
            17 -> assertDefault(db, "leads", "reminderRepeat", "'none'")
            18 -> assertTrue(tableExists(db, "call_logs"))
            19 -> { assertIndex(db, "call_logs", "index_call_logs_ownerUid_leadId", listOf("ownerUid", "leadId")); assertCallLogPlan(db) }
        }
    }

    private fun assertFinalDefaults(db: SupportSQLiteDatabase) {
        assertEquals("0", scalar(db, "SELECT notesUpdatedAt FROM leads WHERE id='lead-a'"))
        assertEquals("0", scalar(db, "SELECT reminderUpdatedAt FROM leads WHERE id='lead-a'"))
        assertEquals("0", scalar(db, "SELECT isDraft FROM leads WHERE id='lead-a'"))
        assertEquals("none", scalar(db, "SELECT reminderRepeat FROM leads WHERE id='lead-a'"))
        assertDefault(db, "leads", "notes", "''")
        assertDefault(db, "leads", "archived", "0")
        assertDefault(db, "leads", "timestamp", "0")
        assertDefault(db, "leads", "ownerUid", "''")
        assertDefault(db, "lead_sync_metadata", "ownerUid", "''")
        assertDefault(db, "lead_sync_metadata", "localVersion", "0")
        assertDefault(db, "lead_sync_metadata", "originDeviceId", "''")
        assertDefault(db, "sync_outbox", "ownerUid", "''")
        assertDefault(db, "sync_conflicts", "ownerUid", "''")
        assertDefault(db, "ai_chat_sessions", "ownerUid", "''")
        assertDefault(db, "ai_chat_sessions", "isArchived", "0")
        assertDefault(db, "ai_chat_messages", "ownerUid", "''")
        assertDefault(db, "ai_chat_messages", "responseDurationMs", "0")
    }

    private fun assertDefault(db: SupportSQLiteDatabase, table: String, column: String, expected: String) {
        val row = rows(db, "PRAGMA table_info($table)").single { it["name"] == column }
        assertEquals("$table.$column", expected, row["dflt_value"])
    }

    private fun indexes(db: SupportSQLiteDatabase, table: String): List<String> = rows(db, "PRAGMA index_list($table)").map { it["name"]!! }

    private fun assertIndex(db: SupportSQLiteDatabase, table: String, name: String, columns: List<String>, unique: Boolean = false) {
        assertTrue("missing $name", indexes(db, table).contains(name))
        assertEquals(columns, rows(db, "PRAGMA index_info($name)").map { it["name"]!! })
        val row = rows(db, "PRAGMA index_list($table)").single { it["name"] == name }
        assertEquals(if (unique) "1" else "0", row["unique"])
    }

    private fun assertCallLogPlan(db: SupportSQLiteDatabase) {
        val plan = rows(db, "EXPLAIN QUERY PLAN SELECT * FROM call_logs WHERE ownerUid = ? AND leadId = ? ORDER BY callTime DESC LIMIT 50", arrayOf("owner-a", "lead-a"))
            .map { it["detail"]!! }
        assertTrue("query plan: $plan", plan.any { it.contains("index_call_logs_ownerUid_leadId") })
    }

    private fun tableExists(db: SupportSQLiteDatabase, name: String): Boolean = scalar(db, "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='$name'") == "1"

    private fun scalar(db: SupportSQLiteDatabase, sql: String): String? = db.query(sql).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun rows(db: SupportSQLiteDatabase, sql: String, args: Array<out Any?> = emptyArray()): List<Map<String, String?>> =
        db.query(sql, args).use { cursor ->
            val result = mutableListOf<Map<String, String?>>()
            while (cursor.moveToNext()) {
                val row = linkedMapOf<String, String?>()
                for (i in cursor.columnNames.indices) row[cursor.getColumnName(i)] = cursor.getString(i)
                result += row
            }
            result
        }
}
