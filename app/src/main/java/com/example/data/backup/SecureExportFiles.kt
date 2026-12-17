package com.example.data.backup

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID

/** Only generated JSON/PDF exports are eligible for a FileProvider URI. */
object SecureExportFiles {
    private const val REPORT_DIR = "reports"
    private const val BACKUP_DIR = "backups"
    private const val DOWNLOAD_DIR = "downloads"
    private const val TEMP_MAX_AGE = 24L * 60L * 60L * 1000L
    private val namePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,119}")

    data class PreparedShare(val file: File, val intent: Intent)

    fun safeName(name: String): String {
        require(namePattern.matches(name) && !name.contains("..")) { "Invalid export file name" }
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(extension == "json" || extension == "pdf") { "Unsupported export file type" }
        return name
    }

    fun mimeType(name: String): String = when (safeName(name).substringAfterLast('.').lowercase(Locale.ROOT)) {
        "json" -> "application/json"
        else -> "application/pdf"
    }

    fun newShareFile(context: Context, extension: String, displayName: String? = null): File {
        require(extension == "json" || extension == "pdf") { "Unsupported share extension" }
        val dir = shareDirectory(context, extension)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create share directory")
        cleanupOldShares(dir, System.currentTimeMillis())
        if (displayName != null) {
            val name = safeName(displayName)
            require(name.substringAfterLast('.').lowercase(Locale.ROOT) == extension) { "Mismatched share extension" }
            return reserveTarget(dir, name)
        }
        return File.createTempFile("LifeFresh_", ".$extension", dir)
    }

    fun shareJson(context: Context, text: String, displayName: String): Intent =
        prepareJsonShare(context, text, displayName).intent

    /** Keep the file only after the chooser is actually launched; callers own failure cleanup. */
    fun prepareJsonShare(context: Context, text: String, displayName: String, ensureActive: () -> Unit = {}): PreparedShare {
        require(text.isNotBlank()) { "Cannot share an empty backup" }
        val name = safeName(displayName)
        require(mimeType(name) == "application/json") { "Expected a JSON export" }
        val file = newShareFile(context, "json", name)
        var temp: File? = null
        return try {
            val output = File.createTempFile("backup_", ".tmp", file.parentFile)
            temp = output
            FileOutputStream(output).use { writeJson(it, text, ensureActive); it.fd.sync() }
            ensureActive()
            if (!output.renameTo(file)) throw IOException("Cannot publish shared backup")
            PreparedShare(file, shareFile(context, file))
        } catch (e: Exception) {
            file.delete(); throw e
        } finally {
            temp?.delete()
        }
    }

    internal fun writeJson(output: OutputStream, text: String, ensureActive: () -> Unit = {}) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        var offset = 0
        while (offset < bytes.size) {
            ensureActive()
            val count = minOf(8192, bytes.size - offset)
            output.write(bytes, offset, count)
            offset += count
        }
        ensureActive()
        output.flush()
    }

    fun shareFile(context: Context, file: File): Intent {
        val extension = file.extension.lowercase(Locale.ROOT)
        require(extension == "json" || extension == "pdf") { "Unsupported share extension" }
        require(file.isFile && file.canonicalPath.startsWith(shareDirectory(context, extension).canonicalPath + File.separator)) { "File is outside the share directory" }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun saveToDownloads(context: Context, displayName: String, mime: String, writer: (OutputStream) -> Unit): Uri? {
        val name = safeName(displayName)
        require(mime == mimeType(name)) { "Mismatched export MIME type" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            return publishToMediaStore(name, mime,
                insert = { values -> resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) },
                open = { uri -> resolver.openOutputStream(uri, "w") },
                publish = { uri, values -> resolver.update(uri, values, null, null) > 0 },
                delete = { uri -> resolver.delete(uri, null, null) }, writer = writer)

        }
        // Pre-Q: no legacy public write/Uri.fromFile. This is an app-private Downloads folder.
        val dir = File(context.filesDir, DOWNLOAD_DIR)
        var temp: File? = null
        var target: File? = null
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create private Downloads")
            val targetFile = reserveTarget(dir, name)
            target = targetFile
            val tempFile = File.createTempFile("export_", ".tmp", dir)
            temp = tempFile
            FileOutputStream(tempFile).use { raw ->
                val counted = CountingOutputStream(raw)
                writer(counted)
                if (counted.count == 0L) throw IOException("Empty export")
                counted.flush(); raw.fd.sync()
            }
            if (!tempFile.renameTo(targetFile)) throw IOException("Cannot publish private download")
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
        } catch (e: CancellationException) {
            temp?.delete(); target?.delete(); throw e
        } catch (_: Exception) {
            temp?.delete(); target?.delete(); null
        }
    }

    internal fun publishToMediaStore(
        name: String, mime: String, insert: (ContentValues) -> Uri?, open: (Uri) -> OutputStream?,
        publish: (Uri, ContentValues) -> Boolean, delete: (Uri) -> Unit, writer: (OutputStream) -> Unit
    ): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        var uri: Uri? = null
        var published = false
        try {
            val inserted = insert(values) ?: return null
            uri = inserted
            val output = open(inserted) ?: throw IOException("Cannot open download output")
            output.use { raw ->
                val counted = CountingOutputStream(raw)
                writer(counted)
                if (counted.count == 0L) throw IOException("Empty export")
                counted.flush()
            }
            val finished = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (!publish(inserted, finished)) throw IOException("Cannot publish download")
            published = true
            return inserted
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            if (!published) uri?.let { runCatching { delete(it) } }
        }
    }

    fun savePdf(context: Context, file: File, displayName: String): Uri? = saveToDownloads(context, displayName, "application/pdf") { output ->
        FileInputStream(file).use { copy(it, output) }
    }

    fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    fun displayLocation(context: Context, uri: Uri): String = if (uri.authority == "${context.packageName}.fileprovider") context.getString(com.example.R.string.backup_location_private) else context.getString(com.example.R.string.backup_location_downloads)

    fun deleteShare(context: Context, file: File) {
        val extension = file.extension.lowercase(Locale.ROOT)
        if (extension != "json" && extension != "pdf") return
        val root = shareDirectory(context, extension).canonicalPath + File.separator
        if (file.isFile && file.canonicalPath.startsWith(root)) file.delete()
    }

    fun cleanupOldJsonShares(context: Context) {
        val dir = shareDirectory(context, "json")
        if (dir.isDirectory) cleanupOldShares(dir, System.currentTimeMillis())
    }

    private fun shareDirectory(context: Context, extension: String): File = File(context.cacheDir, if (extension == "pdf") REPORT_DIR else BACKUP_DIR)

    private fun reserveTarget(dir: File, name: String): File {
        val original = File(dir, name)
        if (original.createNewFile()) return original
        val stem = name.substringBeforeLast('.').take(70)
        val extension = name.substringAfterLast('.')
        repeat(10) {
            val candidate = File(dir, "$stem-${UUID.randomUUID()}.$extension")
            if (candidate.createNewFile()) return candidate
        }
        throw IOException("Cannot create unique export file")
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var count = 0L
            private set
        override fun write(value: Int) { delegate.write(value); count++ }
        override fun write(buffer: ByteArray, offset: Int, length: Int) { delegate.write(buffer, offset, length); count += length }
        override fun flush() = delegate.flush()
        override fun close() = delegate.close()
    }

    private fun cleanupOldShares(dir: File, now: Long) {
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (file.extension.equals("pdf", true) || file.extension.equals("json", true) || (file.extension.equals("tmp", true) && (file.name.startsWith("report_") || file.name.startsWith("backup_")))) && file.lastModified() < now - TEMP_MAX_AGE) file.delete()
        }
    }
}
