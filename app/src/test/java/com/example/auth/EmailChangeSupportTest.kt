package com.example.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailChangeSupportTest {
    private val passwordAccount = EmailChangeSupport.Account(
        uid = "user-a",
        email = "old@example.com",
        isAnonymous = false,
        providerIds = setOf("password")
    )

    @Test
    fun passwordAccountWithValidDifferentEmailCanRequestVerification() {
        assertNull(EmailChangeSupport.validate(passwordAccount, "  New@Example.com "))
        assertEquals("New@Example.com", EmailChangeSupport.normalize("  New@Example.com "))
    }

    @Test
    fun missingInvalidSameAndGuestAccountsAreRejected() {
        assertEquals(EmailChangeSupport.Reason.NO_ACCOUNT, EmailChangeSupport.validate(null, "new@example.com"))
        assertEquals(EmailChangeSupport.Reason.EMPTY, EmailChangeSupport.validate(passwordAccount, ""))
        assertEquals(EmailChangeSupport.Reason.INVALID_FORMAT, EmailChangeSupport.validate(passwordAccount, "not-an-email"))
        assertEquals(EmailChangeSupport.Reason.SAME_EMAIL, EmailChangeSupport.validate(passwordAccount, "OLD@example.com"))
        assertEquals(
            EmailChangeSupport.Reason.ANONYMOUS_ACCOUNT,
            EmailChangeSupport.validate(passwordAccount.copy(isAnonymous = true), "new@example.com")
        )
    }

    @Test
    fun googleManagedEmailCannotBeChangedByCrm() {
        val google = passwordAccount.copy(providerIds = setOf("google.com"))
        assertEquals(EmailChangeSupport.Reason.GOOGLE_PROVIDER, EmailChangeSupport.validate(google, "new@example.com"))
        assertEquals(
            EmailChangeSupport.Reason.PROVIDER_UNSUPPORTED,
            EmailChangeSupport.validate(passwordAccount.copy(providerIds = setOf("phone")), "new@example.com")
        )
    }

    @Test
    fun firebaseFailuresAreClassifiedForTruthfulUi() {
        assertEquals(EmailChangeSupport.Reason.RECENT_LOGIN_REQUIRED, EmailChangeSupport.reasonFor("ERROR_REQUIRES_RECENT_LOGIN"))
        assertEquals(EmailChangeSupport.Reason.INVALID_EMAIL, EmailChangeSupport.reasonFor("ERROR_INVALID_EMAIL"))
        assertEquals(EmailChangeSupport.Reason.EMAIL_ALREADY_IN_USE, EmailChangeSupport.reasonFor("ERROR_EMAIL_ALREADY_IN_USE"))
        assertEquals(EmailChangeSupport.Reason.EMAIL_ALREADY_IN_USE, EmailChangeSupport.reasonFor("ERROR_CREDENTIAL_ALREADY_IN_USE"))
        assertEquals(EmailChangeSupport.Reason.NETWORK, EmailChangeSupport.reasonFor("ERROR_NETWORK_REQUEST_FAILED"))
        assertEquals(EmailChangeSupport.Reason.RATE_LIMITED, EmailChangeSupport.reasonFor("ERROR_TOO_MANY_REQUESTS"))
        assertEquals(EmailChangeSupport.Reason.OPERATION_NOT_ALLOWED, EmailChangeSupport.reasonFor("ERROR_OPERATION_NOT_ALLOWED"))
        assertEquals(EmailChangeSupport.Reason.GENERIC, EmailChangeSupport.reasonFor("some-new-firebase-code"))
    }

    @Test
    fun verificationSentResultNamesRequestedAddressWithoutClaimingAccountChanged() {
        val result = EmailChangeSupport.Result.VerificationSent("new@example.com")
        assertTrue(result is EmailChangeSupport.Result.VerificationSent)
        assertEquals("new@example.com", (result as EmailChangeSupport.Result.VerificationSent).newEmail)
    }
}
