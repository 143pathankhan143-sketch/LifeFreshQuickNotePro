package com.example.data.security

import android.content.SharedPreferences
import java.security.MessageDigest

/** Provider identifiers are also used in authenticated data and never contain account identifiers. */
enum class CredentialProvider(val id: String, val legacyKey: String, val label: String) {
    GEMINI("gemini", "custom_gemini_api_key", "Gemini"),
    GROQ("groq", "custom_groq_api_key", "Groq"),
    OPENROUTER("openrouter", "custom_openrouter_api_key", "OpenRouter"),
    TAVILY("tavily", "custom_tavily_api_key", "Tavily")
}

enum class CredentialIssue {
    NO_ACCOUNT,
    ACCOUNT_CHANGED,
    STORAGE_UNAVAILABLE,
    REENTER_REQUIRED
}

data class CredentialRead(val key: String? = null, val issue: CredentialIssue? = null)

data class CredentialResult(val issue: CredentialIssue? = null, val claimed: Set<CredentialProvider> = emptySet()) {
    val success: Boolean get() = issue == null
}

data class LegacyCredentialStatus(
    val providers: Set<CredentialProvider> = emptySet(),
    val issue: CredentialIssue? = null
)

internal class CredentialCipherException(val issue: CredentialIssue) : Exception()

internal interface CredentialCipher {
    fun encrypt(plaintext: String, aad: String, replaceInvalidated: Boolean = false): String
    fun decrypt(ciphertext: String, aad: String): String
}

/** A small boundary so interrupted commits can be tested without mocking Android's editor. */
internal interface CredentialPreferences {
    fun getString(key: String): String?
    fun contains(key: String): Boolean
    fun commit(changes: Map<String, String?>): Boolean
}

internal class SharedPreferencesCredentialPreferences(private val prefs: SharedPreferences) : CredentialPreferences {
    override fun getString(key: String): String? = try {
        prefs.getString(key, null)
    } catch (_: ClassCastException) {
        null // contains() still distinguishes a malformed non-string value from absence.
    }

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun commit(changes: Map<String, String?>): Boolean {
        if (changes.isEmpty()) return true
        val all = prefs.all
        val before = changes.keys.associateWith { all[it] }
        val editor = prefs.edit()
        changes.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putString(key, value) }
        if (editor.commit()) return true

        // Android can update the in-memory map before a disk commit fails. Restore that map
        // synchronously; apply() also schedules a best-effort disk rollback. Never expose it as saved.
        val rollback = prefs.edit()
        before.forEach { (key, value) ->
            when (value) {
                null -> rollback.remove(key)
                is String -> rollback.putString(key, value)
                is Boolean -> rollback.putBoolean(key, value)
                is Int -> rollback.putInt(key, value)
                is Long -> rollback.putLong(key, value)
                is Float -> rollback.putFloat(key, value)
                is Set<*> -> rollback.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> rollback.remove(key)
            }
        }
        rollback.apply()
        return false
    }
}

/**
 * Account-scoped encrypted values plus unowned legacy values. No plaintext key is cached.
 * The caller supplies the same monitor as account switching so a stale UI cannot write to a new owner.
 */
internal class ByokCredentialStore(
    private val securePrefs: CredentialPreferences,
    private val legacyPrefs: CredentialPreferences,
    private val cipher: CredentialCipher,
    private val activeUid: () -> String,
    private val lock: Any = Any()
) {
    // Only encrypted snapshots are held here. Reads always authenticate the current stored value;
    // this also detects key deletion/invalidation or external corruption even in the same process.
    private val encryptedSnapshots = mutableMapOf<String, String>()
    private var snapshotOwner: String? = null

    fun clearCache() = synchronized(lock) {
        encryptedSnapshots.clear()
        snapshotOwner = null
    }

    private fun syncOwner(uid: String?) {
        if (snapshotOwner != uid) {
            encryptedSnapshots.clear()
            snapshotOwner = uid
        }
    }

    fun read(provider: CredentialProvider, expectedUid: String? = null): CredentialRead = synchronized(lock) {
        try {
            migrateLegacy()
            val owner = resolveOwner(expectedUid)
            syncOwner(owner.uid)
            if (owner.issue != null) return@synchronized CredentialRead(issue = owner.issue)
            readAccount(owner.uid!!, provider)
        } catch (e: Exception) {
            CredentialRead(issue = issueOf(e))
        }
    }

    fun hasChatProviderKey(expectedUid: String? = null): Boolean = synchronized(lock) {
        try {
            val owner = resolveOwner(expectedUid)
            syncOwner(owner.uid)
            if (owner.issue != null) return@synchronized false
            migrateLegacy()
            listOf(CredentialProvider.GEMINI, CredentialProvider.GROQ, CredentialProvider.OPENROUTER)
                .any { readAccount(owner.uid!!, it).key != null }
        } catch (_: Exception) {
            false
        }
    }

    fun save(provider: CredentialProvider, key: String?, expectedUid: String? = null): CredentialResult = synchronized(lock) {
        val owner = resolveOwner(expectedUid)
        syncOwner(owner.uid)
        if (owner.issue != null) return@synchronized CredentialResult(owner.issue)
        migrateLegacy() // Best effort: an unrelated malformed legacy entry must not block an explicit re-entry.
        clearCache()
        val clean = key?.trim()?.takeIf { it.isNotBlank() }
        val storageKey = accountKey(owner.uid!!, provider)
        if (clean == null) return@synchronized clearAccountKey(storageKey)
        try {
            val encrypted = cipher.encrypt(clean, aad(accountScope(owner.uid), provider), replaceInvalidated = true)
            if (cipher.decrypt(encrypted, aad(accountScope(owner.uid), provider)) != clean) {
                return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            }
            if (!securePrefs.commit(mapOf(storageKey to encrypted))) {
                return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            }
            if (securePrefs.getString(storageKey) != encrypted ||
                cipher.decrypt(encrypted, aad(accountScope(owner.uid), provider)) != clean
            ) {
                return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            }
            CredentialResult()
        } catch (e: Exception) {
            CredentialResult(issueOf(e))
        }
    }

    /** Explicit account deletion only: do not migrate or assign unowned legacy credentials. */
    fun clearAccount(expectedUid: String): CredentialResult = synchronized(lock) {
        val owner = resolveOwner(expectedUid)
        if (owner.issue != null) return@synchronized CredentialResult(owner.issue)
        try {
            val keys = CredentialProvider.entries.map { accountKey(owner.uid!!, it) }
            val changes = keys.filter { securePrefs.contains(it) }.associateWith { null }
            if (changes.isNotEmpty() && !securePrefs.commit(changes)) return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            if (keys.any { securePrefs.contains(it) }) return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            clearCache()
            CredentialResult()
        } catch (e: Exception) {
            CredentialResult(issueOf(e))
        }
    }

    /** Encrypts old unowned values without assigning them to the currently active account. */
    fun migrateLegacy(): CredentialIssue? = synchronized(lock) {
        try {
            val toWrite = linkedMapOf<String, String?>()
            val toVerify = linkedMapOf<String, Pair<String, CredentialProvider>>()
            val toRemove = linkedMapOf<String, String?>()
            var issue: CredentialIssue? = null

            for (provider in CredentialProvider.entries) {
                if (!legacyPrefs.contains(provider.legacyKey)) continue
                val raw = legacyPrefs.getString(provider.legacyKey)
                if (raw == null) {
                    issue = CredentialIssue.REENTER_REQUIRED
                    continue
                }
                val clean = raw.trim()
                if (clean.isBlank()) {
                    toRemove[provider.legacyKey] = null
                    continue
                }
                val pendingKey = legacyKey(provider)
                val pending = securePrefs.getString(pendingKey)
                if (securePrefs.contains(pendingKey) && pending == null) {
                    issue = CredentialIssue.REENTER_REQUIRED
                    continue
                }
                if (clean.startsWith(CredentialEnvelope.PREFIX)) {
                    // The old preference was plaintext in supported releases. Never treat a
                    // ciphertext-looking value there as a new plaintext key or autoassign it.
                    if (pending != null && pending == clean) {
                        try {
                            val verified = cipher.decrypt(pending, aad(LEGACY_SCOPE, provider))
                            toWrite[pendingKey] = pending
                            toVerify[pendingKey] = verified to provider
                            toRemove[provider.legacyKey] = null
                        } catch (e: Exception) {
                            issue = issueOf(e)
                        }
                    } else {
                        issue = CredentialIssue.REENTER_REQUIRED
                    }
                    continue
                }
                if (pending != null) {
                    try {
                        if (cipher.decrypt(pending, aad(LEGACY_SCOPE, provider)) != clean) {
                            issue = CredentialIssue.REENTER_REQUIRED
                            continue
                        }
                        // Recommit the same envelope before cleanup: a previous commit may have
                        // updated memory but failed on disk, or the process may have stopped here.
                        toWrite[pendingKey] = pending
                        toVerify[pendingKey] = clean to provider
                    } catch (e: Exception) {
                        issue = issueOf(e)
                        continue
                    }
                } else {
                    try {
                        val encrypted = cipher.encrypt(clean, aad(LEGACY_SCOPE, provider))
                        if (cipher.decrypt(encrypted, aad(LEGACY_SCOPE, provider)) != clean) {
                            issue = CredentialIssue.STORAGE_UNAVAILABLE
                            continue
                        }
                        toWrite[pendingKey] = encrypted
                        toVerify[pendingKey] = clean to provider
                    } catch (e: Exception) {
                        issue = issueOf(e)
                        continue
                    }
                }
                toRemove[provider.legacyKey] = null
            }

            if (toWrite.isNotEmpty()) {
                if (!securePrefs.commit(toWrite)) return@synchronized CredentialIssue.STORAGE_UNAVAILABLE
                for ((storageKey, value) in toVerify) {
                    if (securePrefs.getString(storageKey) != toWrite[storageKey] ||
                        cipher.decrypt(toWrite[storageKey]!!, aad(LEGACY_SCOPE, value.second)) != value.first
                    ) {
                        return@synchronized CredentialIssue.STORAGE_UNAVAILABLE
                    }
                }
            }
            if (toRemove.isNotEmpty()) {
                if (!legacyPrefs.commit(toRemove)) return@synchronized CredentialIssue.STORAGE_UNAVAILABLE
                if (toRemove.keys.any { legacyPrefs.contains(it) }) return@synchronized CredentialIssue.STORAGE_UNAVAILABLE
            }
            issue
        } catch (e: Exception) {
            issueOf(e)
        }
    }

    fun legacyStatus(): LegacyCredentialStatus = synchronized(lock) {
        val migrationIssue = migrateLegacy()
        val providers = linkedSetOf<CredentialProvider>()
        var issue = migrationIssue
        for (provider in CredentialProvider.entries) {
            try {
                if (legacyPrefs.contains(provider.legacyKey)) providers += provider
            } catch (e: Exception) {
                issue = issueOf(e)
            }
            try {
                val pendingKey = legacyKey(provider)
                if (securePrefs.contains(pendingKey)) {
                    providers += provider
                    val pending = securePrefs.getString(pendingKey)
                    if (pending == null) {
                        issue = CredentialIssue.REENTER_REQUIRED
                    } else {
                        try {
                            cipher.decrypt(pending, aad(LEGACY_SCOPE, provider))
                        } catch (e: Exception) {
                            issue = issueOf(e)
                        }
                    }
                }
            } catch (e: Exception) {
                issue = issueOf(e)
            }
        }
        LegacyCredentialStatus(providers, issue)
    }

    /** Only called after an explicit UI confirmation; never overwrites an existing account key. */
    fun claimLegacy(expectedUid: String? = null): CredentialResult = synchronized(lock) {
        val owner = resolveOwner(expectedUid)
        syncOwner(owner.uid)
        if (owner.issue != null) return@synchronized CredentialResult(owner.issue)
        val migrationIssue = migrateLegacy()
        if (migrationIssue != null) return@synchronized CredentialResult(migrationIssue)
        val uid = owner.uid!!
        val writes = linkedMapOf<String, String?>()
        val verifications = linkedMapOf<String, Pair<String, CredentialProvider>>()
        val pendingRemovals = linkedMapOf<String, String?>()
        val claimed = linkedSetOf<CredentialProvider>()
        try {
            for (provider in CredentialProvider.entries) {
                val pendingKey = legacyKey(provider)
                if (!securePrefs.contains(pendingKey)) continue
                val pending = securePrefs.getString(pendingKey) ?: return@synchronized CredentialResult(CredentialIssue.REENTER_REQUIRED)
                val value = cipher.decrypt(pending, aad(LEGACY_SCOPE, provider))
                val accountKey = accountKey(uid, provider)
                if (securePrefs.contains(accountKey)) {
                    val accountValue = securePrefs.getString(accountKey)
                    if (accountValue != null) {
                        try {
                            if (cipher.decrypt(accountValue, aad(accountScope(uid), provider)) == value) {
                                pendingRemovals[pendingKey] = null
                            }
                        } catch (_: Exception) {
                            // Keep pending data; the user can clear or re-enter the corrupt account key.
                        }
                    }
                    continue
                }
                val encrypted = cipher.encrypt(value, aad(accountScope(uid), provider))
                if (cipher.decrypt(encrypted, aad(accountScope(uid), provider)) != value) {
                    return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
                }
                writes[accountKey] = encrypted
                verifications[accountKey] = value to provider
                pendingRemovals[pendingKey] = null
                claimed += provider
            }
            if (writes.isNotEmpty()) {
                if (!securePrefs.commit(writes)) return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
                for ((storageKey, value) in verifications) {
                    if (securePrefs.getString(storageKey) != writes[storageKey] ||
                        cipher.decrypt(writes[storageKey]!!, aad(accountScope(uid), value.second)) != value.first
                    ) {
                        return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
                    }
                }
            }
            if (pendingRemovals.isNotEmpty() && !securePrefs.commit(pendingRemovals)) {
                return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE, claimed)
            }
            clearCache()
            CredentialResult(claimed = claimed)
        } catch (e: Exception) {
            CredentialResult(issueOf(e))
        }
    }

    /** Discards unowned data only after explicit user action; never removes account-scoped keys. */
    fun discardLegacy(expectedUid: String? = null): CredentialResult = synchronized(lock) {
        val owner = resolveOwner(expectedUid)
        syncOwner(owner.uid)
        if (owner.issue != null) return@synchronized CredentialResult(owner.issue)
        try {
            val raw = CredentialProvider.entries.filter { legacyPrefs.contains(it.legacyKey) }
                .associate { it.legacyKey to null }
            if (raw.isNotEmpty() && !legacyPrefs.commit(raw)) return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            val pending = CredentialProvider.entries.map(::legacyKey).filter { securePrefs.contains(it) }
                .associateWith { null }
            if (pending.isNotEmpty() && !securePrefs.commit(pending)) return@synchronized CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
            clearCache()
            CredentialResult()
        } catch (e: Exception) {
            CredentialResult(issueOf(e))
        }
    }

    private fun readAccount(uid: String, provider: CredentialProvider): CredentialRead {
        val key = accountKey(uid, provider)
        if (!securePrefs.contains(key)) {
            encryptedSnapshots.remove(key)
            return CredentialRead()
        }
        val encrypted = securePrefs.getString(key) ?: return CredentialRead(issue = CredentialIssue.REENTER_REQUIRED)
        encryptedSnapshots[key] = encrypted
        return try {
            val value = cipher.decrypt(encrypted, aad(accountScope(uid), provider))
            if (value.isBlank()) CredentialRead(issue = CredentialIssue.REENTER_REQUIRED) else CredentialRead(value)
        } catch (e: Exception) {
            encryptedSnapshots.remove(key)
            CredentialRead(issue = issueOf(e))
        }
    }

    private fun clearAccountKey(storageKey: String): CredentialResult = try {
        if (securePrefs.contains(storageKey) && !securePrefs.commit(mapOf(storageKey to null))) {
            CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
        } else if (securePrefs.contains(storageKey)) {
            CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
        } else {
            CredentialResult()
        }
    } catch (e: Exception) {
        CredentialResult(issueOf(e))
    }

    private fun resolveOwner(expectedUid: String?): OwnerResolution = try {
        val current = activeUid()
        if (current.isBlank() || expectedUid?.isBlank() == true) OwnerResolution(issue = CredentialIssue.NO_ACCOUNT)
        else if (expectedUid != null && expectedUid != current) OwnerResolution(issue = CredentialIssue.ACCOUNT_CHANGED)
        else OwnerResolution(uid = current)
    } catch (_: Exception) {
        OwnerResolution(issue = CredentialIssue.STORAGE_UNAVAILABLE)
    }

    private data class OwnerResolution(val uid: String? = null, val issue: CredentialIssue? = null)

    private fun issueOf(e: Exception): CredentialIssue = when (e) {
        is CredentialCipherException -> e.issue
        else -> CredentialIssue.STORAGE_UNAVAILABLE
    }

    companion object {
        const val PREFS_NAME = "lifefresh_ai_credentials"
        const val LEGACY_PREFS_NAME = "daily_ai_usage_prefs"
        private const val LEGACY_SCOPE = "legacy"

        fun accountKey(uid: String, provider: CredentialProvider): String = "v1_${accountScope(uid)}_${provider.id}"
        fun legacyKey(provider: CredentialProvider): String = "v1_${LEGACY_SCOPE}_${provider.id}"
        fun aad(scope: String, provider: CredentialProvider): String = "lifefresh/byok/v1/$scope/${provider.id}"

        private fun accountScope(uid: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8))
            val hex = "0123456789abcdef"
            return "account_" + buildString(digest.size * 2) {
                digest.forEach { byte ->
                    val value = byte.toInt() and 0xff
                    append(hex[value ushr 4])
                    append(hex[value and 0x0f])
                }
            }
        }
    }
}
