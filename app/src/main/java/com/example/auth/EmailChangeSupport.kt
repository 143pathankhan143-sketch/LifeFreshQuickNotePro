package com.example.auth

class EmailChangeException(
    val reason: EmailChangeSupport.Reason,
    message: String? = null,
    cause: Throwable? = null
) : Exception(message ?: reason.name, cause)

/** Pure, unit-testable policy for the email-change flow. Firebase code stays behind EmailChangeGateway. */
object EmailChangeSupport {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    data class Account(
        val uid: String,
        val email: String?,
        val isAnonymous: Boolean,
        val providerIds: Set<String>
    )

    enum class Reason {
        EMPTY,
        PASSWORD_REQUIRED,
        INVALID_FORMAT,
        SAME_EMAIL,
        ANONYMOUS_ACCOUNT,
        GOOGLE_PROVIDER,
        PROVIDER_UNSUPPORTED,
        INVALID_EMAIL,
        EMAIL_ALREADY_IN_USE,
        RECENT_LOGIN_REQUIRED,
        REAUTHENTICATION_FAILED,
        NETWORK,
        RATE_LIMITED,
        OPERATION_NOT_ALLOWED,
        ACCOUNT_CHANGED,
        NO_ACCOUNT,
        GENERIC
    }

    sealed interface Result {
        data class VerificationSent(val newEmail: String) : Result
        data class Failed(val reason: Reason) : Result
    }

    fun normalize(email: String): String = email.trim()

    fun isValidEmail(email: String): Boolean {
        val normalized = normalize(email)
        return normalized.length <= 254 && EMAIL_REGEX.matches(normalized)
    }

    fun passwordProviderAvailable(providerIds: Set<String>): Boolean = providerIds.any { it == "password" }

    fun googleProvider(providerIds: Set<String>): Boolean = providerIds.any { it == "google.com" }

    fun validate(account: Account?, requestedEmail: String): Reason? {
        val requested = normalize(requestedEmail)
        if (account == null || account.uid.isBlank()) return Reason.NO_ACCOUNT
        if (account.isAnonymous) return Reason.ANONYMOUS_ACCOUNT
        if (googleProvider(account.providerIds)) return Reason.GOOGLE_PROVIDER
        if (!passwordProviderAvailable(account.providerIds)) return Reason.PROVIDER_UNSUPPORTED
        if (requested.isBlank()) return Reason.EMPTY
        if (!isValidEmail(requested)) return Reason.INVALID_FORMAT
        if (!account.email.isNullOrBlank() && account.email.equals(requested, ignoreCase = true)) {
            return Reason.SAME_EMAIL
        }
        return null
    }

    fun reasonFor(code: String?): Reason {
        val normalized = code
            ?.trim()
            ?.lowercase()
            ?.removePrefix("error_")
            ?.replace('-', '_')
            ?: return Reason.GENERIC
        return when (normalized) {
            "requires_recent_login",
            "user_token_expired",
            "invalid_user_token",
            "token_expired" -> Reason.RECENT_LOGIN_REQUIRED
            "invalid_email" -> Reason.INVALID_EMAIL
            "email_already_in_use",
            "email_exists",
            "credential_already_in_use",
            "provider_already_linked" -> Reason.EMAIL_ALREADY_IN_USE
            "network_request_failed",
            "network_error",
            "internal_error" -> Reason.NETWORK
            "too_many_requests",
            "quota_exceeded" -> Reason.RATE_LIMITED
            "operation_not_allowed" -> Reason.OPERATION_NOT_ALLOWED
            "invalid_login_credentials",
            "wrong_password",
            "invalid_credential" -> Reason.REAUTHENTICATION_FAILED
            else -> Reason.GENERIC
        }
    }
}
