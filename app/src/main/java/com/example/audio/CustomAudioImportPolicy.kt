package com.example.audio

import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Pure, unit-testable policy for custom alarm audio import. No Android
 * dependencies.
 */
internal object CustomAudioImportPolicy {

    /** Bound for imported custom alarm audio. Metadata can lie; this cannot be exceeded. */
    const val MAX_AUDIO_BYTES = 5L * 1024 * 1024 // 5 MiB

    private val ACCEPTED_NEUTRAL_MIME_TYPES = setOf(
        "application/octet-stream",
        "application/ogg",
        "application/x-ogg",
        "application/x-flac",
        "binary/octet-stream"
    )

    class OversizeException(message: String) : Exception(message)

    enum class SizeVerdict {
        /** Size is positive and within bounds. */
        OK,

        /** Size unknown (provider did not report it) — caller must rely on the bounded copy. */
        UNKNOWN,

        /** Provider declared an empty file. */
        EMPTY,

        /** Provider declared a file larger than the bound. */
        OVERSIZE
    }

    /**
     * Soft MIME gate: rejects only positively known non-audio types.
     * `null` or absent MIME is accepted (some providers do not report one);
     * the decodability check of the copied bytes is the hard gate.
     */
    fun isAcceptedMimeType(mime: String?): Boolean {
        val lower = mime?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim() ?: return true
        return lower.startsWith("audio/") || lower in ACCEPTED_NEUTRAL_MIME_TYPES
    }

    fun declaredSizeVerdict(size: Long?): SizeVerdict = when {
        size == null -> SizeVerdict.UNKNOWN
        size <= 0L -> SizeVerdict.EMPTY
        size > MAX_AUDIO_BYTES -> SizeVerdict.OVERSIZE
        else -> SizeVerdict.OK
    }

    /**
     * Copies at most [maxBytes] bytes. Throws [OversizeException] as soon as
     * the input proves larger than the bound, so a hostile or lying provider
     * can never cause an unbounded write. Returns the bytes written.
     */
    fun copyBounded(input: InputStream, output: OutputStream, maxBytes: Long = MAX_AUDIO_BYTES): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw OversizeException("custom alarm audio exceeds $maxBytes bytes")
            }
            output.write(buffer, 0, read)
        }
        output.flush()
        return total
    }
}
