package com.example.auth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailChangeCoordinatorTest {
    private val passwordAccount = EmailChangeSupport.Account(
        uid = "user-a",
        email = "old@example.com",
        isAnonymous = false,
        providerIds = setOf("password")
    )

    @Test
    fun passwordAccountReauthenticatesBeforeVerification() = runBlocking {
        val gateway = FakeEmailChangeGateway(passwordAccount)

        val result = EmailChangeCoordinator(gateway).request(" New@Example.com ", "correct-password")

        assertTrue(result is EmailChangeSupport.Result.VerificationSent)
        assertEquals("New@Example.com", (result as EmailChangeSupport.Result.VerificationSent).newEmail)
        assertEquals(listOf("reauth", "verify"), gateway.events)
        assertEquals(1, gateway.reauthenticateCalls)
        assertEquals(1, gateway.verifyCalls)
    }

    @Test
    fun googleManagedAccountIsRejectedBeforeAnyFirebaseCall() = runBlocking {
        val gateway = FakeEmailChangeGateway(passwordAccount.copy(providerIds = setOf("google.com")))

        val result = EmailChangeCoordinator(gateway).request("new@example.com", "password")

        assertEquals(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.GOOGLE_PROVIDER), result)
        assertTrue(gateway.events.isEmpty())
    }

    @Test
    fun passwordAccountCannotProceedWithBlankPassword() = runBlocking {
        val gateway = FakeEmailChangeGateway(passwordAccount)

        val result = EmailChangeCoordinator(gateway).request("new@example.com", " ")

        assertEquals(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.PASSWORD_REQUIRED), result)
        assertTrue(gateway.events.isEmpty())
    }

    @Test
    fun reauthenticationFailureDoesNotSendVerificationEmail() = runBlocking {
        val gateway = FakeEmailChangeGateway(
            account = passwordAccount,
            reauthFailure = EmailChangeException(EmailChangeSupport.Reason.REAUTHENTICATION_FAILED)
        )

        val result = EmailChangeCoordinator(gateway).request("new@example.com", "wrong-password")

        assertEquals(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.REAUTHENTICATION_FAILED), result)
        assertEquals(listOf("reauth"), gateway.events)
        assertEquals(0, gateway.verifyCalls)
    }

    @Test
    fun accountSwitchAfterReauthenticationStopsBeforeVerification() = runBlocking {
        val gateway = FakeEmailChangeGateway(
            account = passwordAccount,
            switchOnReauth = true
        )

        val result = EmailChangeCoordinator(gateway).request("new@example.com", "correct-password")

        assertEquals(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.ACCOUNT_CHANGED), result)
        assertEquals(listOf("reauth"), gateway.events)
        assertEquals(0, gateway.verifyCalls)
    }

    @Test
    fun accountSwitchAfterVerificationIsNeverReportedAsSuccess() = runBlocking {
        val gateway = FakeEmailChangeGateway(
            account = passwordAccount,
            switchOnVerify = true
        )

        val result = EmailChangeCoordinator(gateway).request("new@example.com", "correct-password")

        assertEquals(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.ACCOUNT_CHANGED), result)
        assertEquals(listOf("reauth", "verify"), gateway.events)
    }

    @Test
    fun duplicateEmailFailureIsClassifiedForTruthfulUi() = runBlocking {
        val gateway = FakeEmailChangeGateway(
            account = passwordAccount,
            verifyFailure = EmailChangeException(EmailChangeSupport.Reason.EMAIL_ALREADY_IN_USE)
        )

        val result = EmailChangeCoordinator(gateway).request("taken@example.com", "correct-password")

        assertEquals(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.EMAIL_ALREADY_IN_USE), result)
        assertEquals(listOf("reauth", "verify"), gateway.events)
    }

    private class FakeEmailChangeGateway(
        private var account: EmailChangeSupport.Account?,
        private val reauthFailure: EmailChangeException? = null,
        private val verifyFailure: EmailChangeException? = null,
        private val switchOnReauth: Boolean = false,
        private val switchOnVerify: Boolean = false
    ) : EmailChangeGateway {
        val events = mutableListOf<String>()
        var reauthenticateCalls = 0
        var verifyCalls = 0

        override fun currentAccount(): EmailChangeSupport.Account? = account

        override suspend fun reauthenticatePassword(expectedUid: String, accountEmail: String, password: String) {
            events += "reauth"
            reauthenticateCalls += 1
            reauthFailure?.let { throw it }
            if (switchOnReauth) {
                account = account?.copy(uid = "user-b", email = "b@example.com")
            }
        }

        override suspend fun verifyBeforeUpdateEmail(expectedUid: String, newEmail: String) {
            events += "verify"
            verifyCalls += 1
            verifyFailure?.let { throw it }
            if (switchOnVerify) {
                account = account?.copy(uid = "user-b", email = "b@example.com")
            }
        }
    }
}
