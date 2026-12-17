package com.example.ai.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.ai.chat.config.AIConfig
import com.example.ai.chat.model.ChatMessage
import com.example.ai.chat.model.ChatRole
import com.example.ai.chat.model.ChatUiState
import com.example.ai.chat.provider.AIProvider
import com.example.ai.chat.provider.AIProviderResult
import com.example.ai.chat.provider.AIProviderRouter
import com.example.ai.chat.provider.GeminiProvider
import com.example.ai.chat.provider.GroqProvider
import com.example.ai.chat.provider.OpenRouterProvider
import com.example.ai.chat.provider.TavilySearchClient
import com.example.ai.chat.repository.DefaultAIChatRepository
import com.example.ai.chat.voice.AiTts
import com.example.ai.chat.voice.AiVoicePlayer
import com.example.ai.chat.voice.GeminiTtsClient
import com.example.ai.chat.voice.GroqTtsClient
import com.example.ai.chat.voice.VoiceInputHelper
import com.example.config.ReleaseFeatureFlags
import com.example.data.ActiveAccountStore
import com.example.data.database.AIChatMessageEntity
import com.example.data.database.AIChatSessionEntity
import com.example.data.database.AppDatabase
import com.example.data.repository.AIServiceRepository
import com.example.data.security.AIQuotaManager
import com.example.data.security.ByokCredentialStore
import com.example.data.security.TestCredentialCipher
import com.example.voice.VocalDestination
import com.example.voice.VoiceCapabilities
import com.example.voice.VoiceNavigator
import com.example.voice.VoiceTextDefaults
import com.example.voice.android.VoiceAppController
import com.example.voice.android.VoiceEffectHandler
import com.example.voice.android.VoiceHandoff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Public CRM build: all AI paths must fail closed without touching a provider or user data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AIReleaseGateTest {
    private lateinit var context: Context
    private var oldGemini: (() -> String)? = null
    private var oldGroq: (() -> String)? = null
    private var oldOpenRouter: (() -> String)? = null
    private var oldTavily: (() -> String)? = null
    private var oldAgent: (() -> Boolean)? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        oldGemini = AIConfig.customGeminiApiKeyProvider
        oldGroq = AIConfig.customGroqApiKeyProvider
        oldOpenRouter = AIConfig.customOpenRouterApiKeyProvider
        oldTavily = AIConfig.customTavilyApiKeyProvider
        oldAgent = AIConfig.agentModeProvider
    }

    @After
    fun tearDown() {
        AIConfig.customGeminiApiKeyProvider = oldGemini
        AIConfig.customGroqApiKeyProvider = oldGroq
        AIConfig.customOpenRouterApiKeyProvider = oldOpenRouter
        AIConfig.customTavilyApiKeyProvider = oldTavily
        AIConfig.agentModeProvider = oldAgent
        ActiveAccountStore.clearActiveUid(context)
        AIQuotaManager.overrideCredentialCipherForTesting(null)
        VoiceHandoff.clear()
    }

    @Test
    fun publicBuildFlagIsOffAndMirrorsTheOnlyBuildSetting() {
        assertFalse(BuildConfig.AI_FEATURES_ENABLED)
        assertFalse(ReleaseFeatureFlags.AI_FEATURES_ENABLED)
        assertEquals(BuildConfig.AI_FEATURES_ENABLED, ReleaseFeatureFlags.AI_FEATURES_ENABLED)
        val gradle = read("app/build.gradle.kts")
        assertTrue(gradle.contains("buildConfigField(\"boolean\", \"AI_FEATURES_ENABLED\", \"false\")"))
        assertFalse(gradle.contains("buildConfigField(\"boolean\", \"AI_FEATURES_ENABLED\", \"true\")"))
        assertEquals("", BuildConfig.GEMINI_API_KEY)
        assertEquals("", BuildConfig.GROQ_API_KEY)
    }

    @Test
    fun disabledRouterNeverInspectsOrCallsConfiguredProviders() = runBlocking {
        var inspected = 0
        var calls = 0
        var tokens = 0
        val provider = object : AIProvider {
            override val name = "Synthetic"
            override val isConfigured: Boolean get() { inspected++; return true }
            override suspend fun generateResponse(messages: List<ChatMessage>, systemInstruction: String): AIProviderResult {
                calls++
                return AIProviderResult.Success("synthetic", name)
            }
            override suspend fun generateStreamingResponse(messages: List<ChatMessage>, systemInstruction: String, onToken: (String) -> Unit): AIProviderResult {
                calls++
                onToken("synthetic")
                return AIProviderResult.Success("synthetic", name)
            }
        }
        val router = AIProviderRouter(listOf(provider))
        val failure = router.routeChatStreaming(listOf(ChatMessage(role = ChatRole.USER, content = "synthetic")), "system") { tokens++ }
        assertTrue(failure is AIProviderResult.Failure)
        assertFalse((failure as AIProviderResult.Failure).isRetryable)
        assertEquals(ReleaseFeatureFlags.AI_DISABLED_MESSAGE, failure.errorMessage)
        assertEquals(0, inspected)
        assertEquals(0, calls)
        assertEquals(0, tokens)
    }

    @Test
    fun concreteProvidersAndValidationNeverReadKeysOrMakeHttpRequests() = runBlocking {
        var keyReads = 0
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { requests++; error("Unexpected HTTP request") }.build()
        val key = { keyReads++; "synthetic-key" }
        val providers = listOf(
            GeminiProvider(apiKeyProvider = key, client = client),
            GroqProvider(apiKeyProvider = key, client = client),
            OpenRouterProvider(apiKeyProvider = key, client = client)
        )
        for (provider in providers) {
            assertFalse(provider.isConfigured)
            val failure = provider.generateResponse(listOf(ChatMessage(role = ChatRole.USER, content = "synthetic")), "system")
            assertTrue(failure is AIProviderResult.Failure)
            assertFalse((failure as AIProviderResult.Failure).isRetryable)
            assertEquals(ReleaseFeatureFlags.AI_DISABLED_MESSAGE, failure.errorMessage)
        }
        val repository = AIServiceRepository(client)
        for (result in listOf(
            repository.testGeminiKey("synthetic"), repository.testGroqKey("synthetic"),
            repository.testOpenRouterKey("synthetic"), repository.testTavilyKey("synthetic")
        )) {
            assertTrue(result.isFailure)
            assertEquals(ReleaseFeatureFlags.AI_DISABLED_MESSAGE, result.exceptionOrNull()?.message)
        }
        assertEquals(0, keyReads)
        assertEquals(0, requests)
    }

    @Test
    fun chatCannotBuildSnapshotSearchSendOrRetry() = runBlocking {
        var calls = 0
        val provider = object : AIProvider {
            override val name = "Synthetic"
            override val isConfigured = true
            override suspend fun generateResponse(messages: List<ChatMessage>, systemInstruction: String): AIProviderResult {
                calls++
                return AIProviderResult.Success("synthetic", name)
            }
            override suspend fun generateStreamingResponse(messages: List<ChatMessage>, systemInstruction: String, onToken: (String) -> Unit): AIProviderResult = generateResponse(messages, systemInstruction)
        }
        val repository = DefaultAIChatRepository(AIProviderRouter(listOf(provider)))
        var snapshots = 0
        repository.setCrmSnapshotProvider { snapshots++; "synthetic CRM" }
        AIConfig.customTavilyApiKeyProvider = { calls++; "synthetic" }
        repository.sendMessage("search the web for synthetic data")
        repository.retry()
        repository.restoreMessages(listOf(ChatMessage(role = ChatRole.USER, content = "synthetic")))
        repository.addLocalAssistantMessage("synthetic")
        assertEquals(ChatUiState(), repository.uiState.value)
        assertEquals(0, snapshots)
        assertEquals(0, calls)
    }

    @Test
    fun searchCloudTtsDeviceTtsAndSpeechRecognitionAreInaccessible() = runBlocking {
        var keyReads = 0
        AIConfig.customGeminiApiKeyProvider = { keyReads++; "synthetic" }
        AIConfig.customGroqApiKeyProvider = { keyReads++; "synthetic" }
        AIConfig.customOpenRouterApiKeyProvider = { keyReads++; "synthetic" }
        AIConfig.customTavilyApiKeyProvider = { keyReads++; "synthetic" }
        AIConfig.agentModeProvider = { keyReads++; true }
        assertEquals("", AIConfig.geminiApiKey)
        assertEquals("", AIConfig.groqApiKey)
        assertEquals("", AIConfig.openrouterApiKey)
        assertEquals("", AIConfig.tavilyApiKey)
        assertFalse(AIConfig.isAgentMode)
        assertFalse(TavilySearchClient.hasKey())
        assertTrue(TavilySearchClient.search("synthetic").isEmpty())
        assertFalse(GeminiTtsClient.isConfigured())
        assertFalse(GroqTtsClient.isConfigured())
        assertFalse(GroqTtsClient.canSpeak(context, "synthetic"))
        assertNull(GeminiTtsClient.synthesize(context, "synthetic"))
        assertTrue(GroqTtsClient.synthesizeAll(context, "synthetic").isEmpty())
        assertFalse(AiVoicePlayer.isNaturalEnabled(context))
        assertFalse(AiVoicePlayer.speakSuspend(context, "synthetic"))
        AiVoicePlayer.testSpeak(context, "synthetic")
        AiTts.ensure(context)
        assertFalse(AiTts.isSpeaking())
        var recognition = false
        val voice = VoiceInputHelper(context)
        assertFalse(voice.isAvailable())
        voice.start({ recognition = true }, { recognition = true })
        assertFalse(recognition)
        assertFalse(voice.isListening)
        assertEquals(0, keyReads)
        VoiceHandoff.post("synthetic")
        assertNull(VoiceHandoff.prompts.value)
        assertNull(VoiceHandoff.consumeIfFresh())
    }

    @Test
    fun savedCredentialsAndPreferencesAreNotDeletedOrReactivated() {
        AIQuotaManager.overrideCredentialCipherForTesting(TestCredentialCipher())
        ActiveAccountStore.setActiveUid(context, "synthetic-release-owner")
        val prefs = context.getSharedPreferences("daily_ai_usage_prefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("agent_mode_enabled", true).putBoolean("ai_voice_reply_enabled", true)
            .putBoolean("ai_bolo_mode_enabled", true).putBoolean("ai_tts_natural_enabled", true).commit()
        assertTrue(AIQuotaManager.saveCustomGeminiKey(context, "synthetic-key").success)
        assertEquals("synthetic-key", AIQuotaManager.getCustomGeminiKey(context))
        assertTrue(AIQuotaManager.hasChatProviderKey(context))
        assertFalse(AIQuotaManager.canExecuteAI(context))
        assertFalse(AIQuotaManager.isAgentModeEnabled(context))
        assertFalse(AIQuotaManager.isVoiceReplyEnabled(context))
        assertFalse(AIQuotaManager.isBoloModeEnabled(context))
        assertFalse(AIQuotaManager.isNaturalTtsEnabled(context))
        assertTrue(prefs.getBoolean("agent_mode_enabled", false))
        assertTrue(prefs.getBoolean("ai_voice_reply_enabled", false))
        assertTrue(prefs.getBoolean("ai_bolo_mode_enabled", false))
        assertTrue(prefs.getBoolean("ai_tts_natural_enabled", false))
        assertEquals("synthetic-key", AIQuotaManager.getCustomGeminiKey(context))
        context.getSharedPreferences(ByokCredentialStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        prefs.edit().clear().commit()
    }

    @Test
    fun disabledVoiceRoutesAndDirectControllerCannotStartOrDispatch() {
        assertNull(VoiceNavigator.routeFor(VocalDestination.AI_CHAT))
        assertNull(VoiceNavigator.routeFor(VocalDestination.AI_HISTORY))
        assertEquals("dashboard", VoiceNavigator.routeFor(VocalDestination.DASHBOARD))
        assertEquals("leads", VoiceNavigator.routeFor(VocalDestination.LEADS))
        assertEquals("reports", VoiceNavigator.routeFor(VocalDestination.REPORTS))
        assertEquals("settings", VoiceNavigator.routeFor(VocalDestination.SETTINGS))
        assertTrue(VoiceCapabilities.CURRENT.isEmpty())

        var callbacks = 0
        var knownVoiceReads = 0
        val handler = object : VoiceEffectHandler {
            override fun navigate(destination: VocalDestination) { callbacks++ }
            override fun back() { callbacks++ }
            override fun askAI(prompt: String) { callbacks++ }
            override fun showConfirmCard(prompt: String?) { callbacks++ }
            override fun navAnnouncement(destination: VocalDestination): String? { callbacks++; return null }
            override fun onSessionChanged(active: Boolean) { callbacks++ }
            override fun onListeningChanged(listening: Boolean) { callbacks++ }
            override fun onSpeakingChanged(speaking: Boolean) { callbacks++ }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = VoiceAppController(
                context = context,
                texts = VoiceTextDefaults.hinglish(),
                handler = handler,
                scope = scope,
                knownVoices = { knownVoiceReads++; emptySet() }
            )
            assertFalse(controller.isSessionActive)
            assertFalse(controller.isListening)
            controller.startSession()
            controller.toggleMic()
            controller.cancelSession()
            controller.abandonSilently()
            controller.onExecutionFinished()
            controller.stopSpeaking()
            controller.shutdown()
            assertEquals(0, callbacks)
            assertEquals(0, knownVoiceReads)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun disabledDefaultRouterAndDirectChatRepositoryStayInactive() = runBlocking {
        val result = AIProviderRouter().routeChat(emptyList(), "synthetic")
        assertTrue(result is AIProviderResult.Failure)
        assertEquals(ReleaseFeatureFlags.AI_DISABLED_MESSAGE, (result as AIProviderResult.Failure).errorMessage)
        assertFalse(result.isRetryable)
        val repository = DefaultAIChatRepository()
        repository.sendMessage("synthetic")
        repository.retry()
        repository.restoreMessages(listOf(ChatMessage(role = ChatRole.USER, content = "synthetic")))
        assertEquals(ChatUiState(), repository.uiState.value)
    }

    @Test
    fun storedChatRemainsInRoomWithoutActivatingAi() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val owner = "synthetic-release-owner"
            val session = AIChatSessionEntity(ownerUid = owner, id = "session", title = "Stored chat")
            val message = AIChatMessageEntity(ownerUid = owner, id = "message", sessionId = session.id,
                text = "Stored message", sender = "USER")
            db.aiChatDao.insertSession(session)
            db.aiChatDao.insertMessage(message)
            assertEquals(session, db.aiChatDao.getSessionById(owner, session.id))
            assertEquals(listOf(message), db.aiChatDao.getMessagesForSessionList(owner, session.id))
            assertTrue(db.aiChatDao.getMessagesForSessionList("synthetic-other-owner", session.id).isEmpty())
            assertFalse(ReleaseFeatureFlags.AI_FEATURES_ENABLED)
        } finally {
            db.close()
        }
    }

    @Test
    fun aiScreenAndGlobalVoiceAreNotInitializedInDisabledBuilds() {
        val main = read("app/src/main/java/com/example/MainActivity.kt")
        val voice = main.substringAfter("val onVoiceMicTap:").substringBefore("// Alarm triggers observed")
        assertTrue(voice.contains("= if (ReleaseFeatureFlags.AI_FEATURES_ENABLED)"))
        assertTrue(voice.contains("} else null"))
        assertTrue(voice.indexOf("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED)") < voice.indexOf("VoiceAppController("))
        assertTrue(voice.indexOf("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED)") < voice.indexOf("rememberLauncherForActivityResult"))
        assertTrue(voice.indexOf("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED)") < voice.indexOf("lifecycle.addObserver"))
        val launcherTail = voice.substringAfter("val voiceMicPermissionLauncher").substringBefore("} else null")
        val callbackName = Regex("val\\s+(\\w+)\\s*:\\s*\\(\\)\\s*->\\s*Unit\\s*=\\s*\\{")
            .find(launcherTail)?.groupValues?.get(1) ?: error("voice tap callback must be named, not a trailing lambda")
        assertTrue(launcherTail.trimEnd().endsWith(callbackName))
        assertTrue(launcherTail.contains("voiceMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)"))
        val screen = read("app/src/main/java/com/example/ui/screens/AIScreen.kt").substringBefore("private fun AIScreenContent")
        assertFalse(screen.contains("chatViewModel: AIChatViewModel = viewModel()"))
        assertTrue(screen.indexOf("if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return") < screen.indexOf("chatViewModel ?: viewModel()"))
        val mic = read("app/src/main/java/com/example/voice/android/VoiceMicUi.kt")
        assertEquals(2, Regex("if \\(!ReleaseFeatureFlags\\.AI_FEATURES_ENABLED\\) return").findAll(mic).count())
        val crm = read("app/src/main/java/com/example/ui/viewmodel/CRMViewModel.kt")
        assertTrue(crm.contains("val aiChatRepository by lazy"))
    }

    @Test
    fun navigationSettingsManifestAndRoomPreserveCrmWithoutAiEntrypoints() {
        val main = read("app/src/main/java/com/example/MainActivity.kt")
        for (tab in listOf("dashboard", "leads", "reports", "settings")) {
            assertTrue(main.contains("testTag(\"nav_item_$tab\")"))
        }
        assertEquals(4, Regex("NavigationBarItem\\(").findAll(main).count())
        assertFalse(main.contains("testTag(\"nav_item_ai\")"))
        assertFalse(main.contains("R.string.nav_ai"))
        assertTrue(main.contains("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) {\n                    composable(\"ai\")"))
        assertTrue(main.contains("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED && isMainTab && activeTab != \"ai\")"))
        assertTrue(main.contains("if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return@"))
        val settings = read("app/src/main/java/com/example/ui/screens/SettingsTab.kt")
        for (menu in listOf("my_profile", "app_language", "alarm_settings", "cloud_backup", "account_data")) {
            assertTrue(settings.contains("testTag = \"menu_$menu\""))
        }
        assertFalse(settings.contains("testTag = \"menu_ai_api_keys\""))
        assertFalse(settings.contains("R.string.settings_ai_api_keys_title"))
        assertFalse(settings.contains("onClick = { activeSubScreen = \"api_keys\" }"))
        assertTrue(settings.contains("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) SettingsApiKeysScreen"))
        val profile = read("app/src/main/java/com/example/ui/screens/settings/SettingsProfileScreen.kt")
        assertTrue(profile.contains("if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) AIAssistantConfigCard"))
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertFalse(manifest.contains("android.permission.RECORD_AUDIO"))
        assertTrue(manifest.contains("android.permission.SCHEDULE_EXACT_ALARM"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"))
        assertTrue(manifest.contains("android.permission.POST_NOTIFICATIONS"))
        val database = read("app/src/main/java/com/example/data/database/AppDatabase.kt")
        assertTrue(database.contains("AIChatSessionEntity::class"))
        assertTrue(database.contains("AIChatMessageEntity::class"))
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
