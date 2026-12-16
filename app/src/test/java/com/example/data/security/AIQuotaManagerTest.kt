package com.example.data.security

import android.content.Context
import com.example.data.ActiveAccountStore
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AIQuotaManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AIQuotaManager.overrideCredentialCipherForTesting(TestCredentialCipher())
        ActiveAccountStore.clearActiveUid(context)
        context.getSharedPreferences(ByokCredentialStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(ByokCredentialStore.LEGACY_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        ActiveAccountStore.setActiveUid(context, "synthetic-owner-a")
    }

    @After
    fun tearDown() {
        ActiveAccountStore.clearActiveUid(context)
        context.getSharedPreferences(ByokCredentialStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(ByokCredentialStore.LEGACY_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        AIQuotaManager.overrideCredentialCipherForTesting(null)
    }

    @Test
    fun `no developer quota or provider access without a BYOK chat key`() {
        assertFalse(AIQuotaManager.canExecuteAI(context))
        assertFalse(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.isUnlimited(context))
        assertNull(AIQuotaManager.getCustomGeminiKey(context))
    }

    @Test
    fun `legacy usage counter never grants developer access`() {
        assertEquals(20, AIQuotaManager.getRemainingQuota(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
        AIQuotaManager.incrementUsage(context)
        assertEquals(20, AIQuotaManager.getRemainingQuota(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
    }

    @Test
    fun `custom BYOK Gemini key stays stored but cannot enable AI in public release`() {
        repeat(20) { AIQuotaManager.incrementUsage(context) }
        assertFalse(AIQuotaManager.canExecuteAI(context))
        AIQuotaManager.saveCustomGeminiKey(context, "synthetic-gemini")
        assertTrue(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.isUnlimited(context))
        assertEquals("synthetic-gemini", AIQuotaManager.getCustomGeminiKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))

        AIQuotaManager.saveCustomGeminiKey(context, null)
        assertFalse(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.isUnlimited(context))
        assertNull(AIQuotaManager.getCustomGeminiKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
    }

    @Test
    fun `Groq and OpenRouter keys stay stored but Tavily alone is not a chat key`() {
        AIQuotaManager.saveCustomTavilyKey(context, "synthetic-tavily")
        assertFalse(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))

        AIQuotaManager.saveCustomOpenRouterKey(context, "synthetic-openrouter")
        assertTrue(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
        AIQuotaManager.saveCustomOpenRouterKey(context, null)
        assertFalse(AIQuotaManager.canExecuteAI(context))

        AIQuotaManager.saveCustomGroqKey(context, "synthetic-groq")
        assertTrue(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
    }

    @Test
    fun `account switch and logout never expose another account key`() {
        assertTrue(AIQuotaManager.saveCustomGeminiKey(context, "synthetic-a").success)
        assertEquals("synthetic-a", AIQuotaManager.getCustomGeminiKey(context))
        ActiveAccountStore.setActiveUid(context, "synthetic-owner-b")
        assertNull(AIQuotaManager.getCustomGeminiKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
        assertEquals(CredentialIssue.ACCOUNT_CHANGED, AIQuotaManager.saveCustomGeminiKey(context, "synthetic-stale", "synthetic-owner-a").issue)
        assertTrue(AIQuotaManager.saveCustomGeminiKey(context, "synthetic-b").success)
        ActiveAccountStore.clearActiveUid(context)
        assertNull(AIQuotaManager.getCustomGeminiKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
        ActiveAccountStore.setActiveUid(context, "synthetic-owner-a")
        assertEquals("synthetic-a", AIQuotaManager.getCustomGeminiKey(context))
    }

    @Test
    fun `deviceId retrieval returns a non-blank string without throwing`() {
        val deviceId = AIQuotaManager.getDeviceId(context)
        assertNotNull(deviceId)
        assertTrue(deviceId.isNotBlank())
    }

    @Test
    fun `testGeminiKey fails immediately with blank key`() = kotlinx.coroutines.runBlocking {
        val repo = com.example.data.repository.AIServiceRepository()
        val result = repo.testGeminiKey("   ")
        assertTrue(result.isFailure)
        assertEquals(com.example.config.ReleaseFeatureFlags.AI_DISABLED_MESSAGE, result.exceptionOrNull()?.message)
    }
}
