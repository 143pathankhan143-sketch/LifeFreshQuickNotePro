package com.example.audio

import android.content.Context
import android.content.ContentResolver
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import com.example.util.SafeDiagnostics as Log
import java.io.File
import java.io.FileOutputStream

/**
 * Validates and imports a user-picked audio [Uri] (content://) into
 * app-private storage.
 *
 * Safety contract:
 *  - input stream must be non-null and the MIME type must not be a known
 *    non-audio type (decodability of the copied bytes is the hard gate),
 *  - declared size is only a hint — the copy itself is byte-bounded, so
 *    metadata cannot trick the importer into an oversize write,
 *  - unknown declared size is handled safely (bounded copy still applies),
 *  - the file is copied into a same-directory temp file, verified decodable,
 *    then atomically renamed over the target; on ANY failure the previously
 *    stored custom alarm file is left untouched,
 *  - temp leftovers are cleaned up; zero-byte results never replace storage.
 * No blanket storage access is requested or used.
 */
object CustomAlarmAudioImporter {
    private const val TAG = "CustomAlarmAudioImporter"

    /** Bound for imported custom alarm audio. Metadata can lie; this cannot be exceeded. */
    const val MAX_AUDIO_BYTES = CustomAudioImportPolicy.MAX_AUDIO_BYTES
    const val TARGET_FILE_NAME = "custom_alarm.audio"
    private const val BACKUP_FILE_NAME = "custom_alarm.audio.bak"
    private const val TEMP_PREFIX = "custom_alarm.audio.tmp-"

    data class ImportResult(
        val success: Boolean,
        val displayName: String? = null,
        val reason: String? = null
    )

    fun importFromUri(context: Context, uri: Uri): ImportResult {
        val appContext = context.applicationContext
        val resolver = appContext.contentResolver

        // --- MIME type validation (soft gate; see policy). ---
        val mime = try {
            resolver.getType(uri)
        } catch (e: Exception) {
            Log.w(TAG, "Could not query MIME type for picked audio", e)
            null
        }
        if (!CustomAudioImportPolicy.isAcceptedMimeType(mime)) {
            Log.w(TAG, "Rejected non-audio MIME type for custom alarm: $mime")
            return ImportResult(false, null, "unsupported_mime:$mime")
        }

        val displayName = queryDisplayName(resolver, uri) ?: TARGET_FILE_NAME

        // --- Declared size: hint only, enforced for real during the copy. ---
        when (CustomAudioImportPolicy.declaredSizeVerdict(queryDeclaredSize(resolver, uri))) {
            CustomAudioImportPolicy.SizeVerdict.OVERSIZE -> {
                Log.w(TAG, "Declared size exceeds bound; rejecting before copy")
                return ImportResult(false, displayName, "oversize")
            }
            CustomAudioImportPolicy.SizeVerdict.EMPTY -> {
                return ImportResult(false, displayName, "empty")
            }
            else -> Unit // OK or UNKNOWN: proceed with the byte-bounded copy.
        }

        val filesDir = appContext.filesDir ?: return ImportResult(false, displayName, "no_files_dir")
        restoreOrCleanupLeftovers(filesDir)

        val temp = File(filesDir, TEMP_PREFIX + System.currentTimeMillis())

        val input = try {
            resolver.openInputStream(uri)
        } catch (e: SecurityException) {
            Log.w(TAG, "Openable content permission was denied for the picked audio", e)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Unable to open picked audio stream", e)
            null
        } ?: run {
            return ImportResult(false, displayName, "no_stream")
        }

        // --- Byte-bounded copy; the output side never exceeds MAX_AUDIO_BYTES. ---
        val bytesWritten = try {
            input.use { stream ->
                FileOutputStream(temp).use { out ->
                    CustomAudioImportPolicy.copyBounded(stream, out, MAX_AUDIO_BYTES)
                }
            }
        } catch (e: CustomAudioImportPolicy.OversizeException) {
            Log.w(TAG, "Copy exceeded $MAX_AUDIO_BYTES bytes; aborting import")
            temp.delete()
            return ImportResult(false, displayName, "oversize")
        } catch (e: Exception) {
            Log.e(TAG, "Failed copying picked audio to temp file", e)
            temp.delete()
            return ImportResult(false, displayName, "copy_failed")
        }

        if (bytesWritten <= 0L || !temp.exists() || temp.length() == 0L) {
            Log.w(TAG, "Picked audio produced a zero-byte copy; rejecting")
            temp.delete()
            return ImportResult(false, displayName, "empty")
        }

        // --- The copied bytes must actually decode as audio. ---
        if (!isDecodable(temp)) {
            temp.delete()
            return ImportResult(false, displayName, "undecodable")
        }

        // --- Atomic replace with rollback to preserve any prior working file. ---
        val target = File(filesDir, TARGET_FILE_NAME)
        val backup = File(filesDir, BACKUP_FILE_NAME)
        if (backup.exists()) {
            // A leftover backup means a previous import was interrupted; the
            // live target (if any) is the newer good file, so drop the backup.
            backup.delete()
        }

        if (target.exists() && !target.renameTo(backup)) {
            Log.e(TAG, "Could not stage existing alarm file for replacement")
            temp.delete()
            return ImportResult(false, displayName, "replace_failed")
        }
        if (!temp.renameTo(target)) {
            if (backup.exists() && !backup.renameTo(target)) {
                Log.e(TAG, "CRITICAL: rollback of previous custom alarm audio failed")
            }
            temp.delete()
            return ImportResult(false, displayName, "replace_failed")
        }
        if (backup.exists()) {
            backup.delete()
        }
        return ImportResult(true, displayName, null)
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return try {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx != -1) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun queryDeclaredSize(resolver: ContentResolver, uri: Uri): Long? {
        return try {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx != -1 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Prepares the candidate with MediaPlayer; always releases it afterwards. */
    private fun isDecodable(file: File): Boolean {
        var player: MediaPlayer? = null
        return try {
            player = MediaPlayer()
            player.setDataSource(file.absolutePath)
            player.prepare()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Picked audio failed the decodability check", e)
            false
        } finally {
            try {
                player?.release()
            } catch (e: Exception) {
                // Best effort.
            }
        }
    }

    /**
     * Cleans stale temp files from interrupted imports. If a backup survives
     * from a crash mid-replace and the live target is missing, the backup is
     * restored instead of deleted — the user's previous alarm audio wins.
     */
    private fun restoreOrCleanupLeftovers(filesDir: File) {
        try {
            val target = File(filesDir, TARGET_FILE_NAME)
            val backup = File(filesDir, BACKUP_FILE_NAME)
            if (!target.exists() && backup.exists()) {
                if (backup.renameTo(target)) {
                    Log.d(TAG, "Restored previous custom alarm audio from interrupted import")
                }
            } else if (target.exists() && backup.exists()) {
                backup.delete()
            }
            filesDir.listFiles { _, name -> name.startsWith(TEMP_PREFIX) }
                ?.forEach { temp ->
                    if (!temp.delete()) {
                        Log.w(TAG, "Could not delete stale temp file ${temp.name}")
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "Leftover cleanup failed; continuing with import", e)
        }
    }
}
