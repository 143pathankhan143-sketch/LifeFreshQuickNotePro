package com.example.data.backup

import com.example.data.database.CallLogEntity
import com.example.data.database.LeadEntity
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
class LocalBackupCodecTest {
    @Test fun versionTwoRoundTripsEveryLeadFieldUnicodeDraftAndCallHistory() {
        val lead = lead("synthetic-id", "synthetic-owner").copy(
            name = "Synthetic ग्राहक", mobile = "9876543210", diseases = "[\"A, B\",\"தமிழ்\"]", otherDisease = "Other detail",
            relation = "Other", otherRelation = "Relation detail", status = "Complete", reminderDate = "2028-02-29", reminderTime = "23:59",
            reminderNote = "Synthetic reminder", reminderStatus = "Dismissed", reminderRepeat = "monthly", notes = "Synthetic नोट्स",
            archived = true, lastCall = "2026-12-16T08:00:00.123Z", timestamp = 101L, notesUpdatedAt = 202L, reminderUpdatedAt = 303L, isDraft = true
        )
        val log = CallLogEntity("synthetic-owner", "log-id", lead.id, "2026-12-16T08:00:00.123Z", "callback", "Synthetic call")
        val foreign = log.copy(ownerUid = "other-owner", id = "foreign-log")
        val encoded = LocalBackupCodec.encode(listOf(lead), listOf(log, foreign))
        val root = JSONObject(encoded)
        assertEquals(LocalBackupCodec.FORMAT, root.getString("format"))
        assertEquals(LocalBackupCodec.VERSION, root.getInt("version"))
        assertFalse(root.has("ownerUid"))
        assertFalse(root.has("syncState"))
        val encodedLead = root.getJSONArray("leads").getJSONObject(0)
        assertFalse(encodedLead.has("ownerUid"))
        assertFalse(encodedLead.has("syncState"))
        assertFalse(encodedLead.has("authToken"))
        val encodedLog = encodedLead.getJSONArray("callLogs").getJSONObject(0)
        assertFalse(encodedLog.has("ownerUid"))
        assertFalse(encodedLog.has("leadId"))
        assertEquals(1, encodedLead.getJSONArray("callLogs").length())
        val parsed = LocalBackupCodec.parse(encoded, "new-owner", 999L)
        assertEquals(0, parsed.invalid)
        assertEquals(lead.copy(ownerUid = "new-owner"), parsed.records.single().lead)
        assertEquals(log.copy(ownerUid = "new-owner"), parsed.records.single().logs.single())
    }

    @Test fun legacyArrayDefaultsAndStringDiseasesRemainCompatible() {
        val old = JSONArray().put(JSONObject().apply {
            put("id", "old-id"); put("name", "Synthetic"); put("mobile", "+91 98765-43210"); put("diseases", "Legacy")
            put("callLogs", JSONArray().put(JSONObject().apply { put("callTime", "2026-12-16T08:00:00Z"); put("outcome", "ANSWERED") }))
        }).toString()
        val parsed = LocalBackupCodec.parse(old, "synthetic-owner", 123L)
        assertEquals(1, parsed.version)
        val record = parsed.records.single()
        assertEquals("919876543210", record.lead.mobile)
        assertEquals("[\"Legacy\"]", record.lead.diseases)
        assertEquals("none", record.lead.reminderRepeat)
        assertEquals(123L, record.lead.timestamp)
        assertEquals(0L, record.lead.notesUpdatedAt)
        assertFalse(record.lead.isDraft)
        assertEquals("answered", record.logs.single().outcome)
        assertTrue(record.logs.single().id.isNotBlank())
    }

    @Test fun legacyDraftAliasRemainsLocalEvenIfIsDraftIsFalse() {
        val data = JSONArray().put(JSONObject().apply { put("id", "legacy"); put("name", "Synthetic"); put("mobile", "9876543210"); put("isDraft", false); put("draft", true) }).toString()
        assertTrue(LocalBackupCodec.parse(data, "synthetic-owner").records.single().lead.isDraft)
    }

    @Test fun malformedTypeDateTimeAndUnsupportedVersionFailSafely() {
        val invalid = JSONArray().put(JSONObject().apply { put("name", "Synthetic"); put("mobile", "9876543210"); put("reminderDate", "2027-02-29"); put("reminderTime", "12:00") })
            .put(JSONObject().apply { put("name", "Synthetic"); put("mobile", "9876543210"); put("reminderDate", "2028-02-29"); put("reminderTime", "24:00") })
            .put(JSONObject().apply { put("name", 42); put("mobile", "9876543210") })
        val parsed = LocalBackupCodec.parse(invalid.toString(), "synthetic-owner")
        assertEquals(3, parsed.invalid)
        assertTrue(parsed.records.isEmpty())
        assertError(BackupError.UNSUPPORTED_VERSION) { LocalBackupCodec.parse("{\"version\":99,\"leads\":[]}", "synthetic-owner") }
        assertError(BackupError.INVALID_JSON) { LocalBackupCodec.parse("{bad", "synthetic-owner") }
        assertError(BackupError.EMPTY) { LocalBackupCodec.parse("[]", "synthetic-owner") }
    }

    @Test fun emptyDetectionSupportsLegacyAndVersionTwoEnvelopes() {
        assertTrue(LocalBackupCodec.isEmpty("[]"))
        assertTrue(LocalBackupCodec.isEmpty(LocalBackupCodec.encode(emptyList(), emptyList())))
        assertFalse(LocalBackupCodec.isEmpty("{\"leads\":[{}]}"))
        assertFalse(LocalBackupCodec.isEmpty("{invalid"))
    }

    @Test fun boundedUtf8InputRejectsOversizeAndMalformedEncoding() {
        assertError(BackupError.TOO_LARGE) { LocalBackupCodec.readBounded(ByteArrayInputStream(ByteArray(LocalBackupCodec.MAX_BYTES + 1))) }
        assertError(BackupError.INVALID_JSON) { LocalBackupCodec.readBounded(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28))) }
        assertEquals("[]", LocalBackupCodec.readBounded(ByteArrayInputStream("[]".toByteArray())))
    }

    @Test fun duplicateCallHistoryWithinRecordIsNotDuplicated() {
        val log = JSONObject().apply { put("callTime", "2026-12-16T08:00:00Z"); put("outcome", "answered"); put("note", "Synthetic") }
        val array = JSONArray().put(JSONObject().apply { put("id", "id"); put("name", "Synthetic"); put("mobile", "9876543210"); put("callLogs", JSONArray().put(log).put(log)) })
        assertEquals(1, LocalBackupCodec.parse(array.toString(), "synthetic-owner").records.single().logs.size)
    }

    @Test fun equivalentOffsetHistoryIsDeduplicatedWithoutRewritingTheFirstSpelling() {
        val first = JSONObject().apply { put("callTime", "2026-12-16T13:30:00+05:30"); put("outcome", "answered"); put("note", "Synthetic") }
        val equivalent = JSONObject().apply { put("callTime", "2026-12-16T08:00:00.000Z"); put("outcome", "ANSWERED"); put("note", "Synthetic") }
        val array = JSONArray().put(JSONObject().apply { put("id", "id"); put("name", "Synthetic"); put("mobile", "9876543210"); put("callLogs", JSONArray().put(first).put(equivalent)) })
        val parsed = LocalBackupCodec.parse(array.toString(), "synthetic-owner")
        assertEquals(listOf("2026-12-16T13:30:00+05:30"), parsed.records.single().logs.map { it.callTime })
        assertEquals(1, parsed.records.single().logs.size)
    }

    @Test fun exportRejectsLeadPerLeadAndTotalCallLogLimitsBeforeSerialization() {
        val leads = List(LocalBackupCodec.MAX_RECORDS + 1) { lead("lead-$it", "synthetic-owner") }
        assertError(BackupError.TOO_MANY_RECORDS) { LocalBackupCodec.encode(leads, emptyList()) }
        val one = lead("one", "synthetic-owner")
        val tooMany = List(LocalBackupCodec.MAX_CALL_LOGS_PER_LEAD + 1) { log(one, "log-$it") }
        assertError(BackupError.TOO_MANY_RECORDS) { LocalBackupCodec.encode(listOf(one), tooMany) }
        val manyLeads = List(101) { lead("lead-$it", "synthetic-owner") }
        val total = manyLeads.flatMapIndexed { index, item ->
            if (index < 100) List(LocalBackupCodec.MAX_CALL_LOGS_PER_LEAD) { log(item, "$index-$it") }
            else listOf(log(item, "overflow"))
        }
        assertError(BackupError.TOO_MANY_RECORDS) { LocalBackupCodec.encode(manyLeads, total) }
    }

    @Test fun exportRejectsOversizeUnicodeAndUnimportableLocalFields() {
        val unicode = List(180) { lead("unicode-$it", "synthetic-owner").copy(notes = "क".repeat(20_000)) }
        assertError(BackupError.TOO_LARGE) { LocalBackupCodec.encode(unicode, emptyList()) }
        val item = lead("id", "synthetic-owner")
        assertError(BackupError.EXPORT_INVALID) { LocalBackupCodec.encode(listOf(item.copy(notes = "x".repeat(20_001))), emptyList()) }
        assertError(BackupError.EXPORT_INVALID) { LocalBackupCodec.encode(listOf(item.copy(lastCall = "not-a-date")), emptyList()) }
        assertError(BackupError.EXPORT_INVALID) { LocalBackupCodec.encode(listOf(item.copy(id = "")), emptyList()) }
        assertError(BackupError.EXPORT_INVALID) { LocalBackupCodec.encode(listOf(item), listOf(log(item, "id").copy(note = "x".repeat(201)))) }
    }

    @Test fun exportIgnoresForeignAndOrphanHistoryWithoutCountingIt() {
        val item = lead("id", "synthetic-owner")
        val own = log(item, "own")
        val foreign = own.copy(ownerUid = "foreign", id = "foreign")
        val orphan = own.copy(leadId = "missing", id = "orphan")
        val parsed = LocalBackupCodec.parse(LocalBackupCodec.encode(listOf(item), listOf(own, foreign, orphan)), "synthetic-owner")
        assertEquals(listOf("own"), parsed.records.single().logs.map { it.id })
    }

    @Test fun deeplyNestedAndOversizedRawHistoryAreRejectedBeforeRecordValidation() {
        val nested = "[".repeat(100) + "]".repeat(100)
        assertError(BackupError.INVALID_JSON) { LocalBackupCodec.parse(nested, "synthetic-owner") }
        assertFalse(LocalBackupCodec.isEmpty(nested))
        val logs = JSONArray().apply { repeat(LocalBackupCodec.MAX_CALL_LOGS_PER_LEAD + 1) { put(JSONObject().put("callTime", "2026-12-16T08:00:00Z").put("outcome", "answered")) } }
        val invalidRecord = JSONArray().put(JSONObject().put("name", 42).put("mobile", "9876543210").put("callLogs", logs))
        assertError(BackupError.TOO_MANY_RECORDS) { LocalBackupCodec.parse(invalidRecord.toString(), "synthetic-owner") }
    }

    @Test fun cancellationCallbacksAreHonoredByReadEncodeAndParse() {
        val item = lead("id", "synthetic-owner")
        val cancel: () -> Unit = { throw CancellationException("synthetic") }
        fun assertCancelled(action: () -> Unit) {
            try { action(); fail("expected cancellation") } catch (_: CancellationException) { }
        }
        assertCancelled { LocalBackupCodec.readBounded(ByteArrayInputStream("[]".toByteArray()), cancel) }
        assertCancelled { LocalBackupCodec.encode(listOf(item), emptyList(), cancel) }
        assertCancelled { LocalBackupCodec.parse("[]", "synthetic-owner", ensureActive = cancel) }
    }

    @Test fun importLeadAndPerLeadHistoryCapsRemainEnforced() {
        val records = JSONArray().apply { repeat(LocalBackupCodec.MAX_RECORDS + 1) { put(JSONObject().put("name", "Synthetic").put("mobile", "9876543210")) } }
        assertError(BackupError.TOO_MANY_RECORDS) { LocalBackupCodec.parse(records.toString(), "synthetic-owner") }
        val logs = JSONArray().apply { repeat(LocalBackupCodec.MAX_CALL_LOGS_PER_LEAD + 1) { put(JSONObject().put("callTime", "2026-12-16T08:00:00Z").put("outcome", "answered")) } }
        val record = JSONArray().put(JSONObject().put("name", "Synthetic").put("mobile", "9876543210").put("callLogs", logs))
        assertError(BackupError.TOO_MANY_RECORDS) { LocalBackupCodec.parse(record.toString(), "synthetic-owner") }
    }

    private fun assertError(expected: BackupError, action: () -> Unit) {
        try { action(); fail("expected $expected") } catch (e: BackupException) { assertEquals(expected, e.error) }
    }

    private fun log(lead: LeadEntity, id: String) = CallLogEntity(lead.ownerUid, id, lead.id, "2026-12-16T08:00:00Z", "answered", "Synthetic")
    private fun lead(id: String, owner: String) = LeadEntity(id, "Synthetic", "9876543210", "[]", "", "Self", "", "Pending", "", "", "", "Pending", ownerUid = owner)
}
