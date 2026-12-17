package com.example.auth

/** Firebase-facing operations kept behind an interface so the email-change flow is unit-testable. */
interface EmailChangeGateway {
    fun currentAccount(): EmailChangeSupport.Account?
    suspend fun reauthenticatePassword(expectedUid: String, accountEmail: String, password: String)
    suspend fun verifyBeforeUpdateEmail(expectedUid: String, newEmail: String)
}

/**
 * Sends the verification email only after a same-account reauthentication. Firebase may deliver the
 * new email change later; this coordinator never reports the account email as changed.
 */
class EmailChangeCoordinator(
    private val gateway: EmailChangeGateway
) {
    suspend fun request(newEmail: String, currentPassword: String?): EmailChangeSupport.Result {
        val account = gateway.currentAccount()
        EmailChangeSupport.validate(account, newEmail)?.let { reason ->
            return EmailChangeSupport.Result.Failed(reason)
        }
        val expectedUid = account?.uid?.takeIf { it.isNotBlank() }
            ?: return EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.NO_ACCOUNT)
        val accountEmail = account.email?.takeIf { it.isNotBlank() }
            ?: return EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.NO_ACCOUNT)
        if (currentPassword.isNullOrBlank()) {
            return EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.PASSWORD_REQUIRED)
        }

        try {
            gateway.reauthenticatePassword(expectedUid, accountEmail, currentPassword)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: EmailChangeException) {
            return EmailChangeSupport.Result.Failed(e.reason)
        } catch (_: Throwable) {
            return EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.REAUTHENTICATION_FAILED)
        }

        if (!isSameAccount(expectedUid)) {
            return EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.ACCOUNT_CHANGED)
        }

        val requestedEmail = EmailChangeSupport.normalize(newEmail)
        try {
            gateway.verifyBeforeUpdateEmail(expectedUid, requestedEmail)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: EmailChangeException) {
            return EmailChangeSupport.Result.Failed(e.reason)
        } catch (_: Throwable) {
            return EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.GENERIC)
        }

        return if (isSameAccount(expectedUid)) {
            EmailChangeSupport.Result.VerificationSent(requestedEmail)
        } else {
            EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.ACCOUNT_CHANGED)
        }
    }

    private fun isSameAccount(expectedUid: String): Boolean = gateway.currentAccount()?.uid == expectedUid
}
