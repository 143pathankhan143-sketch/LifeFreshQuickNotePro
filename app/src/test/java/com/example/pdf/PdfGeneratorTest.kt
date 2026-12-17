package com.example.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.LeadEntity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PdfGeneratorTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun reportFileHasPdfSignatureAndOnlyActiveNonDraftData() {
        val leads = listOf(lead("pending", "Pending"), lead("complete", "Complete"), lead("draft", "Pending").copy(isDraft = true), lead("archived", "Pending").copy(archived = true))
        assertEquals(listOf("pending", "complete"), PdfGenerator.reportLeads(leads).map { it.id })
        val file = PdfGenerator.generateCrmReport(context, leads)
        assertTrue(file.isFile)
        assertTrue(file.canonicalPath.startsWith(File(context.cacheDir, "reports").canonicalPath + File.separator))
        assertEquals("%PDF", file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
        assertTrue(file.length() > 100)
        assertFalse(file.readText(Charsets.ISO_8859_1).contains("draft@example.test"))
        assertFalse(file.readText(Charsets.ISO_8859_1).contains("archived@example.test"))
        file.delete()
    }

    @Test fun oversizedRowsAreSplitAcrossPagesWithoutDroppingLines() {
        assertEquals(0, PdfGenerator.rowChunkLines(100, 23f, 24f, 11.5f, 12f))
        assertEquals(1, PdfGenerator.rowChunkLines(100, 24f, 24f, 11.5f, 12f))
        assertEquals(2, PdfGenerator.rowChunkLines(100, 35f, 24f, 11.5f, 12f))
        assertEquals(100, PdfGenerator.rowChunkLines(100, 1500f, 24f, 11.5f, 12f))
        assertEquals(0, PdfGenerator.rowChunkLines(0, 700f, 24f, 11.5f, 12f))
    }

    @Test fun diseasesHandleArrayCommaLegacyAndOther() {
        assertEquals("One, Two", PdfGenerator.diseaseLabels("[\"One\",\"Two\"]", ""))
        assertEquals("One, Two", PdfGenerator.diseaseLabels("One, Two", ""))
        assertEquals("Synthetic detail", PdfGenerator.diseaseLabels("[\"Other\"]", "Synthetic detail"))
        assertEquals("Other", PdfGenerator.diseaseLabels("Other", ""))
        assertEquals("", PdfGenerator.diseaseLabels("", ""))
    }

    private fun lead(id: String, status: String) = LeadEntity(id, "$id@example.test", "9876543210", "[]", "", "Self", "", status, "", "", "", "Pending", ownerUid = "synthetic-owner")
}
