package com.example.data.backup

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SecureExportFilesTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val uri = Uri.parse("content://media/external/downloads/1")

    @Test fun onlyPdfAndJsonBasenamesAreAccepted() {
        assertEquals("LifeFresh_Backup.json", SecureExportFiles.safeName("LifeFresh_Backup.json"))
        assertEquals("application/pdf", SecureExportFiles.mimeType("report.pdf"))
        listOf("../private.json", "/tmp/a.pdf", "a.txt", "a..json", ".hidden.pdf").forEach { name ->
            try { SecureExportFiles.safeName(name); fail("accepted $name") } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun mediaStorePublishesOnlyAfterSuccessfulWriteAndClose() {
        var inserted: ContentValues? = null
        var published: ContentValues? = null
        var deleted = false
        val output = ByteArrayOutputStream()
        val result = SecureExportFiles.publishToMediaStore("backup.json", "application/json",
            insert = { inserted = it; uri }, open = { output }, publish = { _, values -> published = values; true }, delete = { deleted = true }) { it.write("synthetic".toByteArray()) }
        assertEquals(uri, result)
        assertEquals(1, inserted?.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertEquals(Environment.DIRECTORY_DOWNLOADS, inserted?.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        assertEquals(0, published?.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertEquals("synthetic", output.toString())
        assertFalse(deleted)
    }

    @Test fun mediaStoreCleansInsertedRowOnOpenWriteAndPublishFailure() {
        var deletes = 0
        val delete: (Uri) -> Unit = { deletes++ }
        assertNull(SecureExportFiles.publishToMediaStore("backup.json", "application/json", { uri }, { null }, { _, _ -> true }, delete) {})
        assertEquals(1, deletes)
        assertNull(SecureExportFiles.publishToMediaStore("backup.json", "application/json", { uri }, { ByteArrayOutputStream() }, { _, _ -> true }, delete) { throw IOException("synthetic") })
        assertEquals(2, deletes)
        assertNull(SecureExportFiles.publishToMediaStore("backup.json", "application/json", { uri }, { ByteArrayOutputStream() }, { _, _ -> false }, delete) { it.write("synthetic".toByteArray()) })
        assertEquals(3, deletes)
    }

    @Test fun emptyOutputIsNotPublished() {
        var deleted = false
        assertNull(SecureExportFiles.publishToMediaStore("empty.json", "application/json", { uri }, { ByteArrayOutputStream() }, { _, _ -> true }, { deleted = true }) {})
        assertTrue(deleted)
        assertNull(SecureExportFiles.saveToDownloads(context, "empty.json", "application/json") {})
        try { SecureExportFiles.shareJson(context, "", "empty.json"); fail("empty backup shared") } catch (_: IllegalArgumentException) { }
    }

    @Test fun shareUsesReadOnlyContentUriAndRejectsFilesOutsideShareDirectory() {
        val intent = SecureExportFiles.shareJson(context, "{}", "LifeFresh_Backup.json")
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("application/json", intent.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        assertNotNull(intent.clipData)
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        val outside = File(context.cacheDir, "outside.json").apply { writeText("{}") }
        try { SecureExportFiles.shareFile(context, outside); fail("outside file accepted") } catch (_: IllegalArgumentException) { }
        outside.delete()
        File(context.cacheDir, "backups").listFiles()?.forEach { if (it.name.startsWith("LifeFresh_Backup")) it.delete() }
    }

    @Test fun cleanupDoesNotDeleteLookalikeDirectoriesOutsideCache() {
        val outsideDir = File(context.filesDir, "reports").apply { mkdirs() }
        val outside = File(outsideDir, "outside.pdf").apply { writeText("synthetic") }
        SecureExportFiles.deleteShare(context, outside)
        assertTrue(outside.isFile)
        outside.delete(); outsideDir.delete()
        val inside = SecureExportFiles.newShareFile(context, "pdf", "cleanup.pdf")
        SecureExportFiles.deleteShare(context, inside)
        assertFalse(inside.exists())
    }

    @Test fun shareNameCollisionsAreUniqueAndTypesUseSeparateRoots() {
        val jsonA = SecureExportFiles.newShareFile(context, "json", "LifeFresh_Collision.json")
        val jsonB = SecureExportFiles.newShareFile(context, "json", "LifeFresh_Collision.json")
        val pdf = SecureExportFiles.newShareFile(context, "pdf", "LifeFresh_Collision.pdf")
        assertNotEquals(jsonA.canonicalPath, jsonB.canonicalPath)
        assertEquals("backups", jsonA.parentFile?.name)
        assertEquals("reports", pdf.parentFile?.name)
        assertTrue(jsonA.exists() && jsonB.exists() && pdf.exists())
        jsonA.delete(); jsonB.delete(); pdf.delete()
    }

    @Test fun preparedShareExposesTheFileForCallerCleanup() {
        val prepared = SecureExportFiles.prepareJsonShare(context, "{}", "LifeFresh_Prepared.json")
        assertTrue(prepared.file.isFile)
        assertEquals(Intent.ACTION_SEND, prepared.intent.action)
        SecureExportFiles.deleteShare(context, prepared.file)
        assertFalse(prepared.file.exists())
    }

    @Test fun cancellationDuringSharePreparationCleansTargetAndTempFiles() {
        val dir = File(context.cacheDir, "backups")
        val before = dir.listFiles()?.map { it.name }.orEmpty().toSet()
        try {
            SecureExportFiles.prepareJsonShare(context, "{}", "LifeFresh_Cancelled.json") { throw CancellationException("synthetic") }
            fail("expected cancellation")
        } catch (_: CancellationException) { }
        assertFalse(File(dir, "LifeFresh_Cancelled.json").exists())
        assertEquals(before, dir.listFiles()?.map { it.name }.orEmpty().toSet())
    }

    @Test fun cancellationDuringDownloadCleansInsertedRowAndPropagates() {
        var deleted = false
        try {
            SecureExportFiles.publishToMediaStore("cancel.json", "application/json", { uri }, { ByteArrayOutputStream() }, { _, _ -> true }, { deleted = true }) {
                throw CancellationException("synthetic")
            }
            fail("expected cancellation")
        } catch (_: CancellationException) { }
        assertTrue(deleted)
    }

    @Test fun oldJsonSharesAreCleanedWithoutDeletingRecentFiles() {
        val old = SecureExportFiles.newShareFile(context, "json", "LifeFresh_Old.json")
        val recent = SecureExportFiles.newShareFile(context, "json", "LifeFresh_Recent.json")
        assertTrue(old.setLastModified(System.currentTimeMillis() - 25L * 60L * 60L * 1000L))
        SecureExportFiles.cleanupOldJsonShares(context)
        assertFalse(old.exists())
        assertTrue(recent.exists())
        recent.delete()
    }

    @Test fun pre29DownloadIsPrivateAndFailedWriteLeavesNoPartialFile() {
        val uri = SecureExportFiles.saveToDownloads(context, "LifeFresh_Private.json", "application/json") { it.write("synthetic".toByteArray()) }
        assertNotNull(uri)
        assertEquals("content", uri?.scheme)
        assertEquals("${context.packageName}.fileprovider", uri?.authority)
        assertEquals("App Downloads (private)", SecureExportFiles.displayLocation(context, uri!!))
        val before = File(context.filesDir, "downloads").listFiles()?.map { it.name }.orEmpty()
        assertNull(SecureExportFiles.saveToDownloads(context, "LifeFresh_Failed.json", "application/json") { throw IOException("synthetic") })
        val after = File(context.filesDir, "downloads").listFiles()?.map { it.name }.orEmpty()
        assertEquals(before, after)
        File(context.filesDir, "downloads").listFiles()?.forEach { if (it.name.startsWith("LifeFresh_Private")) it.delete() }
    }
}
