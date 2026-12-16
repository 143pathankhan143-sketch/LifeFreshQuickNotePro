package com.example.ai.chat

import com.example.BuildConfig
import com.example.ai.chat.config.AIConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Guards the BYOK-only release boundary without making provider requests. */
class AIByokPolicyTest {
    private var oldGemini: (() -> String)? = null
    private var oldGroq: (() -> String)? = null
    private var oldOpenRouter: (() -> String)? = null
    private var oldTavily: (() -> String)? = null

    @Before
    fun captureAndClearProviders() {
        oldGemini = AIConfig.customGeminiApiKeyProvider
        oldGroq = AIConfig.customGroqApiKeyProvider
        oldOpenRouter = AIConfig.customOpenRouterApiKeyProvider
        oldTavily = AIConfig.customTavilyApiKeyProvider
        AIConfig.customGeminiApiKeyProvider = null
        AIConfig.customGroqApiKeyProvider = null
        AIConfig.customOpenRouterApiKeyProvider = null
        AIConfig.customTavilyApiKeyProvider = null
    }

    @After
    fun restoreProviders() {
        AIConfig.customGeminiApiKeyProvider = oldGemini
        AIConfig.customGroqApiKeyProvider = oldGroq
        AIConfig.customOpenRouterApiKeyProvider = oldOpenRouter
        AIConfig.customTavilyApiKeyProvider = oldTavily
    }

    @Test
    fun releaseBuildConfigCannotContainDeveloperProviderKeys() {
        assertEquals("", BuildConfig.GEMINI_API_KEY)
        assertEquals("", BuildConfig.GROQ_API_KEY)
    }

    @Test
    fun missingOrFailingUserProvidersNeverUseADeveloperFallback() {
        assertEquals("", AIConfig.geminiApiKey)
        assertEquals("", AIConfig.groqApiKey)
        assertEquals("", AIConfig.openrouterApiKey)
        assertEquals("", AIConfig.tavilyApiKey)
        assertFalse(AIConfig.isGeminiConfigured)
        assertFalse(AIConfig.isGroqConfigured)

        AIConfig.customGeminiApiKeyProvider = { throw IllegalStateException("synthetic failure") }
        AIConfig.customGroqApiKeyProvider = { throw IllegalStateException("synthetic failure") }
        assertEquals("", AIConfig.geminiApiKey)
        assertEquals("", AIConfig.groqApiKey)
    }

    @Test
    fun onlyTheMatchingUserProviderSuppliesItsKey() {
        AIConfig.customGeminiApiKeyProvider = { "  synthetic-gemini  " }
        AIConfig.customGroqApiKeyProvider = { "  synthetic-groq  " }
        AIConfig.customOpenRouterApiKeyProvider = { "  synthetic-openrouter  " }
        AIConfig.customTavilyApiKeyProvider = { "  synthetic-tavily  " }
        assertEquals("synthetic-gemini", AIConfig.geminiApiKey)
        assertEquals("synthetic-groq", AIConfig.groqApiKey)
        assertEquals("synthetic-openrouter", AIConfig.openrouterApiKey)
        assertEquals("synthetic-tavily", AIConfig.tavilyApiKey)

        AIConfig.customGeminiApiKeyProvider = { " " }
        assertEquals("", AIConfig.geminiApiKey)
        assertEquals("synthetic-groq", AIConfig.groqApiKey)
    }

    @Test
    fun buildAndRuntimeDoNotReadDeveloperKeyEnvironmentOrBuildConfigFallbacks() {
        val gradle = read("app/build.gradle.kts")
        assertFalse(gradle.contains("System.getenv(\"GEMINI_API_KEY\")"))
        assertFalse(gradle.contains("System.getenv(\"GROQ_API_KEY\")"))
        assertFalse(gradle.contains("envProps.getProperty(\"GEMINI_API_KEY\")"))
        assertFalse(gradle.contains("envProps.getProperty(\"GROQ_API_KEY\")"))
        assertTrue(gradle.contains("buildConfigField(\"String\", \"GEMINI_API_KEY\", \"\\\"\\\"\")"))
        assertTrue(gradle.contains("buildConfigField(\"String\", \"GROQ_API_KEY\", \"\\\"\\\"\")"))

        val config = read("app/src/main/java/com/example/ai/chat/config/AIConfig.kt")
        assertFalse(config.contains("BuildConfig.GEMINI_API_KEY"))
        assertFalse(config.contains("BuildConfig.GROQ_API_KEY"))
        assertFalse(config.contains("DEFAULT_GEMINI_API_KEY"))
        assertFalse(config.contains("DEFAULT_GROQ_API_KEY"))

        val template = read(".env.example")
        assertFalse(template.contains("GEMINI_API_KEY="))
        assertFalse(template.contains("GROQ_API_KEY="))
    }

    @Test
    fun settingsExplainByokInsteadOfAdvertisingDeveloperFreeChats() {
        for (file in listOf("SettingsApiKeysScreen.kt", "SettingsComponents.kt")) {
            val source = read("app/src/main/java/com/example/ui/screens/settings/$file")
            assertFalse(source.contains("MAX_DAILY_FREE_QUOTA"))
            assertFalse(source.contains("free daily quota", ignoreCase = true))
            assertFalse(source.contains("Unlimited AI Queries"))
            assertTrue(source.contains("R.string.settings_ai_byok_ready"))
            assertTrue(source.contains("R.string.settings_ai_byok_required"))
        }
        for (locale in listOf("values", "values-hi", "values-ta", "values-ur")) {
            val strings = read("app/src/main/res/$locale/strings.xml")
            assertTrue(strings.contains("name=\"settings_ai_access\""))
            assertTrue(strings.contains("name=\"settings_ai_byok_ready\""))
            assertTrue(strings.contains("name=\"settings_ai_byok_required\""))
        }
    }

    private fun read(relative: String): String {
        System.getProperty("lifefresh.repo.dir")?.let { root ->
            val direct = File(root, relative)
            if (direct.isFile) return direct.readText()
        }
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        error("missing $relative")
    }
}
