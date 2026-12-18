package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Pure policy tests for the custom alarm audio import: MIME gating, declared
 * size hints and the byte-bounded copy that overrides lying metadata.
 */
class CustomAudioImportPolicyTest {

    // ---------- MIME gate ----------

    @Test
    fun mimeGate_acceptsAudioAndNeutralTypes() {
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("audio/mpeg"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("audio/wav"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("audio/x-m4a"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("AUDIO/MPEG"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("audio/mpeg; charset=binary"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("application/octet-stream"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType("application/ogg"))
        assertTrue(CustomAudioImportPolicy.isAcceptedMimeType(null))
    }

    @Test
    fun mimeGate_rejectsKnownNonAudioTypes() {
        assertFalse(CustomAudioImportPolicy.isAcceptedMimeType("image/png"))
        assertFalse(CustomAudioImportPolicy.isAcceptedMimeType("application/pdf"))
        assertFalse(CustomAudioImportPolicy.isAcceptedMimeType("text/plain"))
        assertFalse(CustomAudioImportPolicy.isAcceptedMimeType("video/mp4"))
        assertFalse(CustomAudioImportPolicy.isAcceptedMimeType("application/json"))
    }

    // ---------- declared size verdicts ----------

    @Test
    fun declaredSizeVerdict_classifiesSizes() {
        assertEquals(CustomAudioImportPolicy.SizeVerdict.UNKNOWN, CustomAudioImportPolicy.declaredSizeVerdict(null))
        assertEquals(CustomAudioImportPolicy.SizeVerdict.EMPTY, CustomAudioImportPolicy.declaredSizeVerdict(0L))
        assertEquals(CustomAudioImportPolicy.SizeVerdict.EMPTY, CustomAudioImportPolicy.declaredSizeVerdict(-1L))
        assertEquals(CustomAudioImportPolicy.SizeVerdict.OK, CustomAudioImportPolicy.declaredSizeVerdict(1L))
        assertEquals(
            CustomAudioImportPolicy.SizeVerdict.OK,
            CustomAudioImportPolicy.declaredSizeVerdict(CustomAudioImportPolicy.MAX_AUDIO_BYTES)
        )
        assertEquals(
            CustomAudioImportPolicy.SizeVerdict.OVERSIZE,
            CustomAudioImportPolicy.declaredSizeVerdict(CustomAudioImportPolicy.MAX_AUDIO_BYTES + 1)
        )
    }

    // ---------- byte-bounded copy ----------

    @Test
    fun copyBounded_copiesSmallPayloadCompletely() {
        val payload = ByteArray(4096) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        val written = CustomAudioImportPolicy.copyBounded(ByteArrayInputStream(payload), out, maxBytes = 8192L)
        assertEquals(payload.size.toLong(), written)
        assertEquals(payload.size, out.size())
        org.junit.Assert.assertArrayEquals(payload, out.toByteArray())
    }

    @Test
    fun copyBounded_throwsWhenInputExceedsLimit() {
        val payload = ByteArray(10_000) { 1 }
        val out = ByteArrayOutputStream()
        val thrown = assertThrows(CustomAudioImportPolicy.OversizeException::class.java) {
            CustomAudioImportPolicy.copyBounded(ByteArrayInputStream(payload), out, maxBytes = 5_000L)
        }
        assertTrue(thrown.message!!.contains("5000"))
    }

    @Test
    fun copyBounded_exactLimitIsAccepted() {
        val payload = ByteArray(5_000) { 7 }
        val out = ByteArrayOutputStream()
        val written = CustomAudioImportPolicy.copyBounded(ByteArrayInputStream(payload), out, maxBytes = 5_000L)
        assertEquals(5_000L, written)
    }

    @Test
    fun copyBounded_emptyInputYieldsZeroBytes() {
        val out = ByteArrayOutputStream()
        val written = CustomAudioImportPolicy.copyBounded(ByteArrayInputStream(ByteArray(0)), out, maxBytes = 1024L)
        assertEquals(0L, written)
        assertEquals(0, out.size())
    }

    @Test
    fun copyBounded_unknownSizeStreamIsStillBounded() {
        // Simulates a provider whose declared size is unknown: an unbounded-looking
        // stream must still be cut off at the limit.
        val infinite = object : java.io.ByteArrayInputStream(ByteArray(0)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                java.util.Arrays.fill(b, off, off + len, 3)
                return len
            }
        }
        val out = ByteArrayOutputStream()
        assertThrows(CustomAudioImportPolicy.OversizeException::class.java) {
            CustomAudioImportPolicy.copyBounded(infinite, out, maxBytes = 1_000_000L)
        }
    }
}
