package com.example.util

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SafeDiagnosticsTest {
    @Test fun diagnosticTextNeverIncludesExceptionMessageOrPayload() {
        val error = IllegalStateException("synthetic@example.test 9876543210 secret-token {\"note\":\"synthetic\"}")
        val text = SafeDiagnostics.diagnosticText("CRMViewModel", error)
        assertEquals("CRMViewModel: IllegalStateException", text)
        assertFalse(text.contains("synthetic"))
        assertFalse(text.contains("9876543210"))
        assertFalse(text.contains("secret-token"))
    }

    @Test fun unsafeTagsAreReplacedAndUserFacingFallbackIsFixed() {
        assertEquals("LifeFresh: diagnostic event", SafeDiagnostics.diagnosticText("synthetic@example.test"))
        assertEquals("Please try again.", SafeDiagnostics.safeMessage(IllegalStateException("synthetic sensitive detail"), "Please try again."))
    }
}
