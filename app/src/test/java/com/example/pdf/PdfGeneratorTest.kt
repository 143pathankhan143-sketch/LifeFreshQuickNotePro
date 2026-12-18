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

    @Test fun diseasesHandleEscapedCommasAndQuotes() {
        // JSON arrays honour escaped commas: the comma inside a string is NOT a separator.
        assertEquals("Other, Quoted, comma", PdfGenerator.diseaseLabels("[\"Other\",\"Quoted, comma\"]", ""))
        assertEquals("A\"B", PdfGenerator.diseaseLabels("[\"A\\\"B\"]", ""))
        // Non-string entries are skipped safely.
        assertEquals("x, y", PdfGenerator.diseaseLabels("[\"x\",5,\"y\"]", ""))
        // Empty array renders as empty.
        assertEquals("", PdfGenerator.diseaseLabels("[]", ""))
        // otherDisease is only substituted for explicit "Other" entries, never appended on its own.
        assertEquals("x", PdfGenerator.diseaseLabels("[\"x\"]", "Unrelated detail"))
    }

    @Test fun diseasesHandleMalformedLegacyInput() {
        // Unterminated array falls back to legacy splitting without crashing.
        assertEquals("a, b", PdfGenerator.diseaseLabels("[\"a\", \"b\"", ""))
        assertEquals("a, b", PdfGenerator.diseaseLabels("[a, b", ""))
        // Completely unparseable content still returns a trimmed, printable label.
        assertEquals("a, b", PdfGenerator.diseaseLabels("a, b,", ""))
        // Trailing garbage in a plain string is harmless.
        assertEquals("Diabetes", PdfGenerator.diseaseLabels("Diabetes,", ""))
    }

    @Test fun combiningMarkDetectionForComplexScripts() {
        // Devanagari vowel sign (combining), Arabic fatha (combining)
        assertTrue(PdfGenerator.isCombiningMark('\u093E'))
        assertTrue(PdfGenerator.isCombiningMark('\u064E'))
        assertFalse(PdfGenerator.isCombiningMark('A'))
        assertFalse(PdfGenerator.isCombiningMark('\u0915')) // Devanagari KA consonant is not a combining mark
    }

    private fun lead(id: String, status: String) = LeadEntity(id, "$id@example.test", "9876543210", "[]", "", "Self", "", status, "", "", "", "Pending", ownerUid = "synthetic-owner")
}
