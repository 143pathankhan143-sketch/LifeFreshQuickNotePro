package com.example.data.backup

import com.example.data.database.CallLogEntity
import com.example.data.database.CallOutcomes
import com.example.data.database.LeadEntity
import com.example.leads.domain.LeadValidator
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Version 1 is the legacy top-level array; version 2 is the explicit envelope below. */
object LocalBackupCodec {
    const val FORMAT = "LifeFreshCRMBackup"
    const val VERSION = 2
    const val MAX_BYTES = 10 * 1024 * 1024
    const val MAX_RECORDS = 10_000
    const val MAX_CALL_LOGS_PER_LEAD = 1_000
    const val MAX_TOTAL_CALL_LOGS = 100_000
    private const val MAX_JSON_DEPTH = 64
    private val idPattern = Regex("[A-Za-z0-9._:-]{1,128}")
    private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val timePattern = Regex("[0-9]{2}:[0-9]{2}")
    private val isoPattern = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})(?:\\.([0-9]{1,3}))?(Z|[+-][0-9]{2}:?[0-9]{2})")

    data class Record(val lead: LeadEntity, val logs: List<CallLogEntity>)
    data class Parsed(val version: Int, val total: Int, val records: List<Record>, val invalid: Int)

    fun isEmpty(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        return try {
            validateNesting(trimmed)
            when (trimmed.first()) {
                '[' -> JSONArray(trimmed).length() == 0
                '{' -> JSONObject(trimmed).optJSONArray("leads")?.length() == 0
                else -> false
            }
        } catch (_: Exception) { false }
    }

    fun readBounded(stream: InputStream, ensureActive: () -> Unit = {}): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var size = 0
        while (true) {
            ensureActive()
            val read = stream.read(buffer)
            if (read <= 0) break
            size += read
            if (size > MAX_BYTES) throw BackupException(BackupError.TOO_LARGE)
            output.write(buffer, 0, read)
        }
        ensureActive()
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return try { decoder.decode(ByteBuffer.wrap(output.toByteArray())).toString() } catch (_: Exception) {
            throw BackupException(BackupError.INVALID_JSON)
        }
    }

    fun encode(leads: List<LeadEntity>, logs: List<CallLogEntity>, ensureActive: () -> Unit = {}): String {
        if (leads.size > MAX_RECORDS) throw BackupException(BackupError.TOO_MANY_RECORDS)
        val grouped = logs.groupBy { it.ownerUid to it.leadId }
        val ids = mutableSetOf<Pair<String, String>>()
        var totalLogs = 0
        for (lead in leads) {
            ensureActive()
            val key = lead.ownerUid to lead.id
            if (lead.id.isBlank() || !ids.add(key)) throw BackupException(BackupError.EXPORT_INVALID)
            val count = grouped[key]?.size ?: 0
            if (count > MAX_CALL_LOGS_PER_LEAD) throw BackupException(BackupError.TOO_MANY_RECORDS)
            totalLogs += count
            if (totalLogs > MAX_TOTAL_CALL_LOGS) throw BackupException(BackupError.TOO_MANY_RECORDS)
        }
        val array = JSONArray()
        var compactBytes = 0L
        for (lead in leads) {
            ensureActive()
            val leadLogs = grouped[lead.ownerUid to lead.id].orEmpty()
            if (leadLogs.any { it.id.isBlank() }) throw BackupException(BackupError.EXPORT_INVALID)
            val obj = JSONObject().apply {
                put("id", lead.id); put("name", lead.name); put("mobile", lead.mobile)
                put("diseases", diseases(lead.diseases)); put("otherDisease", lead.otherDisease)
                put("relation", lead.relation); put("otherRelation", lead.otherRelation); put("status", lead.status)
                put("reminderDate", lead.reminderDate); put("reminderTime", lead.reminderTime)
                put("reminderNote", lead.reminderNote); put("reminderStatus", lead.reminderStatus); put("reminderRepeat", lead.reminderRepeat)
                put("notes", lead.notes); put("archived", lead.archived); put("lastCall", lead.lastCall ?: JSONObject.NULL)
                put("timestamp", lead.timestamp); put("notesUpdatedAt", lead.notesUpdatedAt); put("reminderUpdatedAt", lead.reminderUpdatedAt)
                put("isDraft", lead.isDraft)
                if (leadLogs.isNotEmpty()) put("callLogs", JSONArray().apply {
                    leadLogs.forEach { log -> put(JSONObject().apply {
                        put("id", log.id); put("callTime", log.callTime); put("outcome", log.outcome); put("note", log.note)
                    }) }
                })
            }
            // Never publish a backup that this app would discard on import. The same parser
            // also protects field limits for records that predate the current validation.
            try { parseRecord(obj, lead.ownerUid, lead.timestamp) } catch (e: BackupException) {
                if (e.error == BackupError.TOO_MANY_RECORDS) throw e
                throw BackupException(BackupError.EXPORT_INVALID)
            } catch (_: Exception) { throw BackupException(BackupError.EXPORT_INVALID) }
            // Compact size is a lower bound: stop early for very large accumulated data;
            // the exact pretty-printed UTF-8 size is checked below before returning.
            compactBytes += obj.toString().toByteArray(Charsets.UTF_8).size.toLong() + 1L
            if (compactBytes > MAX_BYTES) throw BackupException(BackupError.TOO_LARGE)
            array.put(obj)
        }
        ensureActive()
        val text = JSONObject().apply { put("format", FORMAT); put("version", VERSION); put("leads", array) }.toString(2)
        ensureActive()
        if (text.length > MAX_BYTES || text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) throw BackupException(BackupError.TOO_LARGE)
        return text
    }

    fun parse(text: String, ownerUid: String, now: Long = System.currentTimeMillis(), ensureActive: () -> Unit = {}): Parsed {
        ensureActive()
        if (ownerUid.isBlank()) throw BackupException(BackupError.ACCOUNT_CHANGED)
        if (text.length > MAX_BYTES || text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) throw BackupException(BackupError.TOO_LARGE)
        if (text.isBlank()) throw BackupException(BackupError.EMPTY)
        val trimmed = text.trim()
        val version: Int
        val array: JSONArray
        try {
            validateNesting(trimmed)
            when (trimmed.first()) {
                '[' -> { version = 1; array = JSONArray(trimmed) }
                '{' -> {
                    val root = JSONObject(trimmed)
                    val rawVersion = if (root.has("version")) root.get("version") else if (root.has("formatVersion")) root.get("formatVersion") else 1
                    version = when (rawVersion) {
                        is Int -> rawVersion
                        is Long -> if (rawVersion in 1L..Int.MAX_VALUE.toLong()) rawVersion.toInt() else -1
                        else -> -1
                    }
                    if (version !in 1..VERSION) throw BackupException(BackupError.UNSUPPORTED_VERSION)
                    if (root.has("format") && root.opt("format") != FORMAT) throw BackupException(BackupError.INVALID_JSON)
                    array = root.optJSONArray("leads") ?: throw BackupException(BackupError.INVALID_JSON)
                }
                else -> throw BackupException(BackupError.INVALID_JSON)
            }
        } catch (e: BackupException) { throw e } catch (_: Exception) { throw BackupException(BackupError.INVALID_JSON) }
        if (array.length() == 0) throw BackupException(BackupError.EMPTY)
        if (array.length() > MAX_RECORDS) throw BackupException(BackupError.TOO_MANY_RECORDS)
        val records = mutableListOf<Record>()
        var invalid = 0
        var callLogs = 0
        for (i in 0 until array.length()) {
            ensureActive()
            val obj = array.optJSONObject(i)
            if (obj == null) { invalid++; continue }
            val rawLogs = obj.optJSONArray("callLogs")?.length() ?: 0
            if (rawLogs > MAX_CALL_LOGS_PER_LEAD) throw BackupException(BackupError.TOO_MANY_RECORDS)
            callLogs += rawLogs
            if (callLogs > MAX_TOTAL_CALL_LOGS) throw BackupException(BackupError.TOO_MANY_RECORDS)
            try {
                val record = parseRecord(obj, ownerUid, now)
                records.add(record)
            } catch (e: BackupException) { if (e.error == BackupError.TOO_MANY_RECORDS) throw e; invalid++ } catch (_: Exception) { invalid++ }
        }
        return Parsed(version, array.length(), records, invalid)
    }

    private fun parseRecord(obj: JSONObject, owner: String, now: Long): Record {
        val isDraft = boolean(obj, "isDraft", false) || boolean(obj, "draft", false)
        val name = string(obj, "name", "", 200).trim()
        val mobileRaw = string(obj, "mobile", "", 64).trim()
        if (mobileRaw.any { !it.isDigit() && it !in setOf(' ', '+', '-', '(', ')') }) invalid()
        val mobile = LeadValidator.normalizeMobile(mobileRaw)
        if (!isDraft && (name.isBlank() || mobile.length !in 10..15)) invalid()
        if (isDraft && mobile.length > 15) invalid()
        val suppliedId = string(obj, "id", "", 128).trim()
        if (suppliedId.isNotEmpty() && (!idPattern.matches(suppliedId) || suppliedId == "." || suppliedId == "..")) invalid()
        val id = suppliedId.ifEmpty { UUID.randomUUID().toString() }
        if (isDraft && name.isBlank() && mobile.isBlank() && !obj.has("id") && string(obj, "notes", "", 20_000).isBlank()) invalid()
        val reminderDate = string(obj, "reminderDate", "", 10)
        val reminderTime = string(obj, "reminderTime", "", 5)
        if (reminderDate.isNotEmpty() && !validDate(reminderDate)) invalid()
        if (reminderTime.isNotEmpty() && !validTime(reminderTime)) invalid()
        if (!isDraft && (reminderDate.isEmpty() != reminderTime.isEmpty())) invalid()
        val repeat = string(obj, "reminderRepeat", "none", 16).trim().lowercase(Locale.ROOT).ifBlank { "none" }
        if (repeat !in setOf("none", "daily", "weekly", "monthly")) invalid()
        val lastCall = nullableString(obj, "lastCall", 64)?.takeIf { it.isNotBlank() }
        if (lastCall != null && !validIso(lastCall)) invalid()
        val lead = LeadEntity(
            id = id, name = name, mobile = mobile, diseases = parseDiseases(obj),
            otherDisease = string(obj, "otherDisease", "", 2_000), relation = string(obj, "relation", "Self", 200),
            otherRelation = string(obj, "otherRelation", "", 2_000), status = string(obj, "status", "Pending", 64).ifBlank { "Pending" },
            reminderDate = reminderDate, reminderTime = reminderTime, reminderNote = string(obj, "reminderNote", "", 20_000),
            reminderStatus = string(obj, "reminderStatus", "Pending", 64).ifBlank { "Pending" }, reminderRepeat = repeat,
            notes = string(obj, "notes", "", 20_000), archived = boolean(obj, "archived", false), lastCall = lastCall,
            timestamp = number(obj, "timestamp", now), notesUpdatedAt = number(obj, "notesUpdatedAt", 0L),
            reminderUpdatedAt = number(obj, "reminderUpdatedAt", 0L), isDraft = isDraft, ownerUid = owner
        )
        val logs = parseLogs(obj, owner, id)
        return Record(lead, logs)
    }

    private fun parseDiseases(obj: JSONObject): String {
        if (!obj.has("diseases") || obj.isNull("diseases")) return "[]"
        val raw = obj.get("diseases")
        val array = when (raw) {
            is JSONArray -> raw
            is String -> if (raw.isBlank()) JSONArray() else if (raw.trim().startsWith("[") || raw.trim().startsWith("{")) {
                try { JSONArray(raw) } catch (_: Exception) { invalid() }
            } else JSONArray().put(raw)
            else -> invalid()
        }
        if (array.length() > 100) invalid()
        val values = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val value = array.opt(i)
            if (value !is String || value.length > 2_000) invalid()
            if (value.trim().isNotEmpty()) values.add(value.trim())
        }
        return JSONArray(values).toString()
    }

    private fun diseases(raw: String): JSONArray = try { JSONArray(raw) } catch (_: Exception) {
        if (raw.isBlank()) JSONArray() else JSONArray().put(raw)
    }

    private fun parseLogs(obj: JSONObject, owner: String, leadId: String): List<CallLogEntity> {
        if (!obj.has("callLogs") || obj.isNull("callLogs")) return emptyList()
        val array = obj.optJSONArray("callLogs") ?: invalid()
        if (array.length() > MAX_CALL_LOGS_PER_LEAD) throw BackupException(BackupError.TOO_MANY_RECORDS)
        val logs = mutableListOf<CallLogEntity>()
        val ids = mutableSetOf<String>()
        val seen = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val log = array.optJSONObject(i) ?: invalid()
            val time = string(log, "callTime", "", 64)
            val outcome = CallOutcomes.normalize(string(log, "outcome", "", 32)) ?: invalid()
            if (!validIso(time)) invalid()
            val note = string(log, "note", "", 200)
            val suppliedId = string(log, "id", "", 128).trim()
            if (suppliedId.isNotEmpty() && (!idPattern.matches(suppliedId) || suppliedId == "." || suppliedId == "..")) invalid()
            val signature = "$time|$outcome|$note"
            if (signature in seen) continue
            seen.add(signature)
            val id = suppliedId.ifEmpty { UUID.nameUUIDFromBytes("$leadId|$signature".toByteArray(Charsets.UTF_8)).toString() }
            if (!ids.add(id)) invalid()
            logs.add(CallLogEntity(owner, id, leadId, time, outcome, note))
        }
        return logs
    }

    private fun string(obj: JSONObject, key: String, default: String, max: Int): String {
        if (!obj.has(key) || obj.isNull(key)) return default
        val value = obj.get(key)
        if (value !is String || value.length > max) invalid()
        return value
    }

    private fun nullableString(obj: JSONObject, key: String, max: Int): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.get(key)
        if (value !is String || value.length > max) invalid()
        return value.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun boolean(obj: JSONObject, key: String, default: Boolean): Boolean {
        if (!obj.has(key) || obj.isNull(key)) return default
        return when (val value = obj.get(key)) {
            is Boolean -> value
            is String -> when (value.trim().lowercase(Locale.ROOT)) { "true" -> true; "false" -> false; else -> invalid() }
            else -> invalid()
        }
    }

    private fun number(obj: JSONObject, key: String, default: Long): Long {
        if (!obj.has(key) || obj.isNull(key)) return default
        val value = obj.get(key)
        val result = when (value) {
            is Int -> value.toLong(); is Long -> value
            is String -> value.takeIf { it.matches(Regex("[0-9]+")) }?.toLongOrNull() ?: invalid()
            else -> invalid()
        }
        if (result < 0L) invalid()
        return result
    }

    private fun validDate(value: String): Boolean {
        if (!datePattern.matches(value)) return false
        val parts = value.split('-').map(String::toInt)
        if (parts[0] !in 1900..9999) return false
        return try {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply { isLenient = false; clear(); set(parts[0], parts[1] - 1, parts[2]) }
            cal.timeInMillis; true
        } catch (_: Exception) { false }
    }

    private fun validTime(value: String): Boolean = timePattern.matches(value) && value.substring(0, 2).toInt() in 0..23 && value.substring(3, 5).toInt() in 0..59

    private fun validIso(value: String): Boolean {
        val match = isoPattern.matchEntire(value) ?: return false
        val parts = match.groupValues
        if (!validDate("${parts[1]}-${parts[2]}-${parts[3]}")) return false
        if (parts[4].toInt() !in 0..23 || parts[5].toInt() !in 0..59 || parts[6].toInt() !in 0..59) return false
        val zone = parts[8]
        if (zone == "Z") return true
        val offset = zone.removePrefix("+").removePrefix("-").replace(":", "")
        return offset.length == 4 && offset.substring(0, 2).toInt() in 0..18 && offset.substring(2, 4).toInt() in 0..59 && (offset.substring(0, 2).toInt() != 18 || offset.substring(2, 4).toInt() == 0)
    }

    private fun validateNesting(text: String) {
        var depth = 0
        var inString = false
        var escaped = false
        for (char in text) {
            if (inString) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') inString = false
            } else when (char) {
                '"' -> inString = true
                '[', '{' -> if (++depth > MAX_JSON_DEPTH) throw BackupException(BackupError.INVALID_JSON)
                ']', '}' -> if (--depth < 0) throw BackupException(BackupError.INVALID_JSON)
            }
        }
        if (depth != 0 || inString) throw BackupException(BackupError.INVALID_JSON)
    }

    private fun invalid(): Nothing = throw BackupException(BackupError.INVALID_RECORD)
}

enum class BackupError { INVALID_JSON, UNSUPPORTED_VERSION, TOO_LARGE, TOO_MANY_RECORDS, EMPTY, INVALID_RECORD, EXPORT_INVALID, ACCOUNT_CHANGED, DATABASE, CANCELLED }

class BackupException(val error: BackupError) : Exception(error.name)

fun backupErrorMessage(error: BackupError?, context: android.content.Context? = null): String {
    val resource = when (error) {
        BackupError.INVALID_JSON -> com.example.R.string.backup_error_json
        BackupError.UNSUPPORTED_VERSION -> com.example.R.string.backup_error_version
        BackupError.TOO_LARGE -> com.example.R.string.backup_error_size
        BackupError.TOO_MANY_RECORDS -> com.example.R.string.backup_error_records
        BackupError.EMPTY -> com.example.R.string.backup_error_empty
        BackupError.INVALID_RECORD -> com.example.R.string.backup_error_invalid
        BackupError.EXPORT_INVALID -> com.example.R.string.backup_error_export_invalid
        BackupError.ACCOUNT_CHANGED -> com.example.R.string.backup_error_account
        BackupError.DATABASE -> com.example.R.string.backup_error_database
        BackupError.CANCELLED -> com.example.R.string.backup_error_cancelled
        null -> com.example.R.string.backup_error_unknown
    }
    return if (context != null) context.getString(resource) else when (error) {
        BackupError.INVALID_JSON -> "This is not a valid LifeFresh backup. Choose a valid JSON backup file."
        BackupError.UNSUPPORTED_VERSION -> "This backup version is not supported by this app. Use a compatible backup or update the app."
        BackupError.TOO_LARGE -> "The backup exceeds 10 MB. Choose a smaller file or reduce the data to export."
        BackupError.TOO_MANY_RECORDS -> "The backup exceeds the record limit (10,000 leads; 1,000 call logs per lead; 100,000 total). Choose a smaller file or reduce the data to export."
        BackupError.EMPTY -> "The backup contains no records."
        BackupError.INVALID_RECORD -> "No valid records were found. Check the backup contents and try again."
        BackupError.EXPORT_INVALID -> "Some local records cannot be exported in a compatible backup. Check their fields and try again."
        BackupError.ACCOUNT_CHANGED -> "The active account or workspace changed or is unavailable. Return to the intended account and try again."
        BackupError.DATABASE -> "The backup could not be saved. No partial import was committed; try again."
        BackupError.CANCELLED -> "The backup operation was cancelled. No success was reported."
        null -> "The backup operation could not be completed. Please try again."
    }
}
