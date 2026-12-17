package com.example.auth

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Production Firebase adapter. No Auth or Firestore configuration is changed here. */
class FirebaseEmailChangeGateway(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : EmailChangeGateway {
    override fun currentAccount(): EmailChangeSupport.Account? {
        val user = auth.currentUser ?: return null
        return EmailChangeSupport.Account(
            uid = user.uid,
            email = user.email,
            isAnonymous = user.isAnonymous,
            providerIds = user.providerData.map { it.providerId }.toSet()
        )
    }

    override suspend fun reauthenticatePassword(
        expectedUid: String,
        accountEmail: String,
        password: String
    ) {
        requireCurrentUser(expectedUid).reauthenticate(
            EmailAuthProvider.getCredential(accountEmail, password)
        ).awaitEmailTask(verifyStage = false)
        requireCurrentUser(expectedUid)
    }

    override suspend fun verifyBeforeUpdateEmail(expectedUid: String, newEmail: String) {
        requireCurrentUser(expectedUid).verifyBeforeUpdateEmail(newEmail)
            .awaitEmailTask(verifyStage = true)
        requireCurrentUser(expectedUid)
    }

    private fun requireCurrentUser(expectedUid: String) = auth.currentUser?.takeIf {
        !it.isAnonymous && it.uid == expectedUid
    } ?: throw EmailChangeException(EmailChangeSupport.Reason.ACCOUNT_CHANGED)

    private suspend fun Task<*>.awaitEmailTask(verifyStage: Boolean) {
        suspendCancellableCoroutine<Unit> { continuation ->
            addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    continuation.resume(Unit)
                } else {
                    continuation.resumeWithException(
                        task.exception?.toEmailException(verifyStage)
                            ?: EmailChangeException(baseReason(verifyStage))
                    )
                }
            }
        }
    }

    private fun Throwable.toEmailException(verifyStage: Boolean): EmailChangeException {
        val mapped = EmailChangeSupport.reasonFor((this as? FirebaseAuthException)?.errorCode)
        val reason = when {
            verifyStage -> mapped
            mapped == EmailChangeSupport.Reason.GENERIC -> EmailChangeSupport.Reason.REAUTHENTICATION_FAILED
            else -> mapped
        }
        return EmailChangeException(reason, cause = this)
    }

    private fun baseReason(verifyStage: Boolean): EmailChangeSupport.Reason =
        if (verifyStage) EmailChangeSupport.Reason.GENERIC else EmailChangeSupport.Reason.REAUTHENTICATION_FAILED
}
