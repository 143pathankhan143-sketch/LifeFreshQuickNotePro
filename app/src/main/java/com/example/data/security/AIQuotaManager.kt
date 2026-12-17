package com.example.data.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import com.example.data.ActiveAccountStore
import com.example.config.ReleaseFeatureFlags
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AIQuotaManager {

    /** Legacy local counter only; it does not grant access or imply a free tier. */
    const val MAX_DAILY_FREE_QUOTA = 20
    private const val PREFS_NAME = "daily_ai_usage_prefs"
    private const val KEY_NATURAL_TTS_ENABLED = "ai_tts_natural_enabled"
    private const val KEY_TTS_VOICE_NAME = "ai_tts_voice_name"
    private const val KEY_VOICE_REPLY_ENABLED = "ai_voice_reply_enabled"
    private const val KEY_BOLO_MODE_ENABLED = "ai_bolo_mode_enabled"
    private const val KEY_AGENT_MODE_ENABLED = "agent_mode_enabled"
    private const val KEY_USAGE_COUNT = "daily_usage_count"
    private const val KEY_LAST_USAGE_DATE = "last_usage_date"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        return try {
            val id = Settings.Secure.getString(
                context.applicationContext.contentResolver,
                Settings.Secure.ANDROID_ID
            )
            if (!id.isNullOrBlank()) id else "unknown_device"
        } catch (e: Exception) {
            "unknown_device"
        }
    }

    private fun getTodayDateString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private var credentialContext: Context? = null
    private var credentialStore: ByokCredentialStore? = null
    private var credentialCipherOverride: CredentialCipher? = null

    private fun store(context: Context): ByokCredentialStore = synchronized(ActiveAccountStore.lock) {
        val app = context.applicationContext
        if (credentialContext !== app || credentialStore == null) {
            credentialContext = app
            credentialStore = ByokCredentialStore(
                securePrefs = SharedPreferencesCredentialPreferences(
                    app.getSharedPreferences(ByokCredentialStore.PREFS_NAME, Context.MODE_PRIVATE)
                ),
                legacyPrefs = SharedPreferencesCredentialPreferences(
                    app.getSharedPreferences(ByokCredentialStore.LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                ),
                cipher = credentialCipherOverride ?: AndroidKeystoreCredentialCipher(),
                activeUid = { ActiveAccountStore.getActiveUid(app) },
                lock = ActiveAccountStore.lock
            )
        }
        credentialStore!!
    }

    /** No plaintext is cached. This also invalidates encrypted snapshots on account changes. */
    fun clearCredentialCache(context: Context): Unit = synchronized(ActiveAccountStore.lock) {
        if (credentialContext === context.applicationContext) credentialStore?.clearCache()
        Unit
    }

    fun clearAccountCredentials(context: Context, expectedUid: String): CredentialResult = try {
        store(context).clearAccount(expectedUid)
    } catch (_: Exception) {
        CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
    }

    /** Test-only injection; production always defaults to Android Keystore. */
    internal fun overrideCredentialCipherForTesting(cipher: CredentialCipher?) = synchronized(ActiveAccountStore.lock) {
        credentialCipherOverride = cipher
        credentialStore = null
        credentialContext = null
    }

    fun getCredentialOwner(context: Context): String = try {
        ActiveAccountStore.getActiveUid(context)
    } catch (_: Exception) {
        ""
    }

    fun getCredentialRead(context: Context, provider: CredentialProvider, expectedUid: String? = null): CredentialRead = try {
        store(context).read(provider, expectedUid)
    } catch (_: Exception) {
        CredentialRead(issue = CredentialIssue.STORAGE_UNAVAILABLE)
    }

    fun migrateLegacyCredentials(context: Context): CredentialResult = try {
        CredentialResult(store(context).migrateLegacy())
    } catch (_: Exception) {
        CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
    }

    fun getLegacyCredentialStatus(context: Context): LegacyCredentialStatus = try {
        store(context).legacyStatus()
    } catch (_: Exception) {
        LegacyCredentialStatus(issue = CredentialIssue.STORAGE_UNAVAILABLE)
    }

    fun claimLegacyCredentials(context: Context, expectedUid: String? = null): CredentialResult = try {
        store(context).claimLegacy(expectedUid)
    } catch (_: Exception) {
        CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
    }

    fun discardLegacyCredentials(context: Context, expectedUid: String? = null): CredentialResult = try {
        store(context).discardLegacy(expectedUid)
    } catch (_: Exception) {
        CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
    }

    fun getCustomGeminiKey(context: Context): String? = getCredentialRead(context, CredentialProvider.GEMINI).key
    fun getCustomGroqKey(context: Context): String? = getCredentialRead(context, CredentialProvider.GROQ).key
    fun getCustomOpenRouterKey(context: Context): String? = getCredentialRead(context, CredentialProvider.OPENROUTER).key
    fun getCustomTavilyKey(context: Context): String? = getCredentialRead(context, CredentialProvider.TAVILY).key

    private fun saveCredential(context: Context, provider: CredentialProvider, key: String?, expectedUid: String?): CredentialResult = try {
        store(context).save(provider, key, expectedUid)
    } catch (_: Exception) {
        CredentialResult(CredentialIssue.STORAGE_UNAVAILABLE)
    }

    fun saveCustomGeminiKey(context: Context, key: String?, expectedUid: String? = null): CredentialResult =
        saveCredential(context, CredentialProvider.GEMINI, key, expectedUid)

    fun saveCustomGroqKey(context: Context, key: String?, expectedUid: String? = null): CredentialResult =
        saveCredential(context, CredentialProvider.GROQ, key, expectedUid)

    fun saveCustomOpenRouterKey(context: Context, key: String?, expectedUid: String? = null): CredentialResult =
        saveCredential(context, CredentialProvider.OPENROUTER, key, expectedUid)

    fun saveCustomTavilyKey(context: Context, key: String?, expectedUid: String? = null): CredentialResult =
        saveCredential(context, CredentialProvider.TAVILY, key, expectedUid)

    /** Agent Mode: when ON, the AI's lead actions run without a confirmation card. */
    fun isAgentModeEnabled(context: Context): Boolean =
        ReleaseFeatureFlags.AI_FEATURES_ENABLED && getPrefs(context).getBoolean(KEY_AGENT_MODE_ENABLED, false)

    fun setAgentModeEnabled(context: Context, enabled: Boolean) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        getPrefs(context).edit().putBoolean(KEY_AGENT_MODE_ENABLED, enabled).apply()
    }

    /** Voice replies (TTS): the AI speaks its answers aloud for users who
     *  cannot read. Uses the phone's built-in TTS engine. */
    fun isVoiceReplyEnabled(context: Context): Boolean =
        ReleaseFeatureFlags.AI_FEATURES_ENABLED && getPrefs(context).getBoolean(KEY_VOICE_REPLY_ENABLED, false)

    fun setVoiceReplyEnabled(context: Context, enabled: Boolean) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        getPrefs(context).edit().putBoolean(KEY_VOICE_REPLY_ENABLED, enabled).apply()
    }

    /** Bolo mode: hands-free loop - the app listens again automatically after
     *  every answer and applies card actions on a spoken "haan"/"nahi". */
    fun isBoloModeEnabled(context: Context): Boolean =
        ReleaseFeatureFlags.AI_FEATURES_ENABLED && getPrefs(context).getBoolean(KEY_BOLO_MODE_ENABLED, false)

    fun setBoloModeEnabled(context: Context, enabled: Boolean) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        getPrefs(context).edit().putBoolean(KEY_BOLO_MODE_ENABLED, enabled).apply()
    }

    /** Natural cloud voice for spoken replies when a user key is configured.
     *  Device TTS remains the fallback; provider limits may apply. */
    fun isNaturalTtsEnabled(context: Context): Boolean =
        ReleaseFeatureFlags.AI_FEATURES_ENABLED && getPrefs(context).getBoolean(KEY_NATURAL_TTS_ENABLED, true)

    fun setNaturalTtsEnabled(context: Context, enabled: Boolean) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        getPrefs(context).edit().putBoolean(KEY_NATURAL_TTS_ENABLED, enabled).apply()
    }

    /** Selected Gemini TTS voice name; "auto" maps to Kore (stable, no random gender). */
    fun getTtsVoiceName(context: Context): String =
        getPrefs(context).getString(KEY_TTS_VOICE_NAME, "Kore") ?: "Kore"

    fun setTtsVoiceName(context: Context, name: String) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        getPrefs(context).edit().putString(KEY_TTS_VOICE_NAME, name).apply()
    }

    private fun checkAndResetDailyUsageIfNeeded(prefs: SharedPreferences): Int {
        val today = getTodayDateString()
        val lastDate = prefs.getString(KEY_LAST_USAGE_DATE, null)
        return if (lastDate != today) {
            prefs.edit()
                .putString(KEY_LAST_USAGE_DATE, today)
                .putInt(KEY_USAGE_COUNT, 0)
                .apply()
            0
        } else {
            prefs.getInt(KEY_USAGE_COUNT, 0)
        }
    }

    /** BYOK only: a local usage counter never grants developer-paid access. */
    fun canExecuteAI(context: Context): Boolean = ReleaseFeatureFlags.AI_FEATURES_ENABLED && hasChatProviderKey(context)

    fun incrementUsage(context: Context) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
        val prefs = getPrefs(context)
        val currentCount = checkAndResetDailyUsageIfNeeded(prefs)
        prefs.edit()
            .putString(KEY_LAST_USAGE_DATE, getTodayDateString())
            .putInt(KEY_USAGE_COUNT, currentCount + 1)
            .apply()
    }

    fun getRemainingQuota(context: Context): Int {
        val prefs = getPrefs(context)
        val currentCount = if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) checkAndResetDailyUsageIfNeeded(prefs)
            else prefs.getInt(KEY_USAGE_COUNT, 0)
        return (MAX_DAILY_FREE_QUOTA - currentCount).coerceAtLeast(0)
    }

    /** Chat can use Gemini, Groq or OpenRouter; Tavily is search-only. */
    fun hasChatProviderKey(context: Context): Boolean = try {
        store(context).hasChatProviderKey()
    } catch (_: Exception) {
        false
    }

    fun hasChatProviderKey(context: Context, expectedUid: String): Boolean = try {
        store(context).hasChatProviderKey(expectedUid)
    } catch (_: Exception) {
        false
    }

    /** Legacy name: means a BYOK chat key exists, not unlimited provider usage. */
    fun isUnlimited(context: Context): Boolean = ReleaseFeatureFlags.AI_FEATURES_ENABLED && hasChatProviderKey(context)

    fun getDailyUsageCount(context: Context): Int {
        val prefs = getPrefs(context)
        return if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) checkAndResetDailyUsageIfNeeded(prefs)
            else prefs.getInt(KEY_USAGE_COUNT, 0)
    }
}
