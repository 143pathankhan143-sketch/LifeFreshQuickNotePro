package com.example.account


/** Credentials supplied only for the destructive account-deletion operation. */
sealed interface AccountDeletionCredential {
    data class Password(val value: String) : AccountDeletionCredential
    data class GoogleIdToken(val value: String) : AccountDeletionCredential
}

data class DeletionAccount(
    val uid: String,
    val isAnonymous: Boolean,
    val email: String?,
    val providerIds: Set<String>
)

enum class AccountDeletionStage {
    VALIDATION,
    REAUTHENTICATION,
    PREPARATION,
    REMOTE_DATA,
    LOCAL_DATA,
    AUTH_ACCOUNT,
    SESSION
}

enum class AccountDeletionMessage(val fallback: String) {
    NO_ACCOUNT("No signed-in account was found."),
    GUEST("Guest profiles do not have a cloud account. Use Delete Local Data instead."),
    INVALID_OWNER("The active account identifier is invalid."),
    WORKSPACE_CHANGED("The active workspace changed. Sign in again and retry account deletion."),
    PASSWORD_PROVIDER("This account does not use password sign-in."),
    EMAIL_UNAVAILABLE("The account email address is unavailable."),
    PASSWORD_EMPTY("Enter your current password to continue."),
    GOOGLE_PROVIDER("This account is not connected to Google Sign-In."),
    GOOGLE_TOKEN_EMPTY("Google identity verification did not return a valid token."),
    REAUTH_FAILED("Identity verification failed. Check your credentials and try again."),
    PREPARATION_FAILED("Could not safely stop synchronization and reminders."),
    REMOTE_FAILED("Cloud data could not be deleted. No local data or account was removed."),
    ACCOUNT_CHANGED("The signed-in account changed. Deletion was stopped without touching the new account."),
    ACCOUNT_CHANGED_AFTER_REMOTE("The account changed after cloud cleanup. Local data and authentication were not deleted."),
    LOCAL_FAILED("Cloud data was deleted, but local cleanup failed. Retry before using another account."),
    ACCOUNT_CHANGED_AFTER_LOCAL("The account changed during cleanup. Authentication was not deleted."),
    AUTH_FAILED("Cloud and local data were deleted, but the sign-in account could not be removed. Sign in again and retry Delete Account."),
    SESSION_FAILED("The account and data were removed, but session cleanup failed. Restart the app before signing in again.")
}

sealed interface AccountDeletionResult {
    data object Success : AccountDeletionResult

    data class Failure(
        val stage: AccountDeletionStage,
        val message: String,
        val cloudDataDeleted: Boolean = false,
        val localDataDeleted: Boolean = false
    ) : AccountDeletionResult
}

/** Firebase-facing operations kept behind an interface so the orchestration is unit-testable. */
interface AccountDeletionGateway {
    fun currentAccount(): DeletionAccount?
    suspend fun reauthenticate(expectedUid: String, credential: AccountDeletionCredential)
    suspend fun deleteRemoteData(expectedUid: String)
    suspend fun deleteAuthenticationAccount(expectedUid: String)
}

/** Device-facing operations for the active account only. */
interface AccountDeletionLocalStore {
    fun activeUid(): String
    suspend fun prepareForDeletion(expectedUid: String)
    suspend fun clearUserData(expectedUid: String)
    fun clearSession(expectedUid: String)
}

/**
 * Executes account deletion in a guarded order. Every irreversible stage is preceded by an
 * expected-UID check so an account switch cannot redirect deletion to another workspace.
 */
class AccountDeletionCoordinator(
    private val gateway: AccountDeletionGateway,
    private val localStore: AccountDeletionLocalStore,
    private val messageProvider: (AccountDeletionMessage) -> String = { it.fallback }
) {
    suspend fun delete(credential: AccountDeletionCredential): AccountDeletionResult {
        val account = gateway.currentAccount()
            ?: return failure(AccountDeletionStage.VALIDATION, AccountDeletionMessage.NO_ACCOUNT)

        if (account.isAnonymous) {
            return failure(
                AccountDeletionStage.VALIDATION,
                AccountDeletionMessage.GUEST
            )
        }
        if (account.uid.isBlank()) {
            return failure(AccountDeletionStage.VALIDATION, AccountDeletionMessage.INVALID_OWNER)
        }
        if (localStore.activeUid() != account.uid) {
            return failure(
                AccountDeletionStage.VALIDATION,
                AccountDeletionMessage.WORKSPACE_CHANGED
            )
        }

        val credentialError = validateCredential(account, credential)
        if (credentialError != null) {
            return failure(AccountDeletionStage.REAUTHENTICATION, credentialError)
        }

        try {
            gateway.reauthenticate(account.uid, credential)
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (t: Throwable) {
            return failure(
                AccountDeletionStage.REAUTHENTICATION,
                AccountDeletionMessage.REAUTH_FAILED
            )
        }

        if (!isSameActiveAccount(account.uid)) {
            return accountChangedFailure()
        }

        try {
            localStore.prepareForDeletion(account.uid)
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (t: Throwable) {
            return failure(
                AccountDeletionStage.PREPARATION,
                AccountDeletionMessage.PREPARATION_FAILED
            )
        }

        if (!isSameActiveAccount(account.uid)) {
            return accountChangedFailure()
        }

        try {
            gateway.deleteRemoteData(account.uid)
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (t: Throwable) {
            return failure(
                AccountDeletionStage.REMOTE_DATA,
                AccountDeletionMessage.REMOTE_FAILED
            )
        }

        if (!isSameActiveAccount(account.uid)) {
            return failure(
                AccountDeletionStage.VALIDATION,
                AccountDeletionMessage.ACCOUNT_CHANGED_AFTER_REMOTE,
                cloudDataDeleted = true
            )
        }

        try {
            localStore.clearUserData(account.uid)
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (t: Throwable) {
            return failure(
                AccountDeletionStage.LOCAL_DATA,
                AccountDeletionMessage.LOCAL_FAILED,
                cloudDataDeleted = true
            )
        }

        if (!isSameActiveAccount(account.uid)) {
            return failure(
                AccountDeletionStage.VALIDATION,
                AccountDeletionMessage.ACCOUNT_CHANGED_AFTER_LOCAL,
                cloudDataDeleted = true,
                localDataDeleted = true
            )
        }

        try {
            gateway.deleteAuthenticationAccount(account.uid)
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (t: Throwable) {
            return failure(
                AccountDeletionStage.AUTH_ACCOUNT,
                AccountDeletionMessage.AUTH_FAILED,
                cloudDataDeleted = true,
                localDataDeleted = true
            )
        }

        try {
            localStore.clearSession(account.uid)
        } catch (t: kotlinx.coroutines.CancellationException) {
            throw t
        } catch (_: Throwable) {
            return failure(AccountDeletionStage.SESSION, AccountDeletionMessage.SESSION_FAILED, cloudDataDeleted = true, localDataDeleted = true)
        }
        return AccountDeletionResult.Success
    }

    private fun validateCredential(
        account: DeletionAccount,
        credential: AccountDeletionCredential
    ): AccountDeletionMessage? {
        return when (credential) {
            is AccountDeletionCredential.Password -> when {
                "password" !in account.providerIds -> AccountDeletionMessage.PASSWORD_PROVIDER
                account.email.isNullOrBlank() -> AccountDeletionMessage.EMAIL_UNAVAILABLE
                credential.value.isBlank() -> AccountDeletionMessage.PASSWORD_EMPTY
                else -> null
            }

            is AccountDeletionCredential.GoogleIdToken -> when {
                "google.com" !in account.providerIds -> AccountDeletionMessage.GOOGLE_PROVIDER
                credential.value.isBlank() -> AccountDeletionMessage.GOOGLE_TOKEN_EMPTY
                else -> null
            }
        }
    }

    private fun isSameActiveAccount(expectedUid: String): Boolean {
        val current = gateway.currentAccount()
        return current != null &&
            !current.isAnonymous &&
            current.uid == expectedUid &&
            localStore.activeUid() == expectedUid
    }

    private fun accountChangedFailure() = failure(
        AccountDeletionStage.VALIDATION,
        AccountDeletionMessage.ACCOUNT_CHANGED
    )

    private fun failure(
        stage: AccountDeletionStage,
        message: AccountDeletionMessage,
        cloudDataDeleted: Boolean = false,
        localDataDeleted: Boolean = false
    ) = AccountDeletionResult.Failure(stage, messageProvider(message), cloudDataDeleted, localDataDeleted)
}
