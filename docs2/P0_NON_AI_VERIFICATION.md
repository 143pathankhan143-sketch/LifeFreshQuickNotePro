# P0 — non-AI CRM release verification (16 December 2026)

Branch: `arena/ddfc0222-lifefreshquicknotepro` (base `c114fe829dad3e7926fcf12ec3ffbf78be0d1c73`).
Status: **code and static checks only; Android build, installation and runtime verification are blocked.**
No APK/AAB, screenshots, provider traffic capture, or runtime CRM verification is claimed.

## Source changes in this branch

- `app/src/main/java/com/example/MainActivity.kt`: the global voice controller, permission launcher, lifecycle observer and effects are created only inside the compile-time AI gate; disabled voice destinations return no route.
- `app/src/main/java/com/example/ui/screens/AIScreen.kt`: direct composition returns before requesting `AIChatViewModel`; the enabled content is isolated.
- `app/src/main/java/com/example/voice/VoiceNavigator.kt` and `VoiceCapabilities.kt`: disabled AI chat/history destinations return `null`; the active voice capability set is empty while AI is disabled.
- `app/src/main/java/com/example/voice/android/VoiceAppController.kt` and `VoiceMicUi.kt`: direct controller operations are no-ops while disabled; its loop/input are lazy; the mic and confirmation UI independently return nothing.
- `app/src/main/java/com/example/ai/chat/provider/{AIProviderRouter,GeminiProvider,GroqProvider,OpenRouterProvider,TavilySearchClient}.kt`: disabled default router does not instantiate providers; HTTP clients are lazy, and the existing disabled guards still precede requests and key reads.
- `app/src/main/java/com/example/ai/chat/repository/AIChatRepository.kt`: the full AI instruction/date is lazy; disabled send/retry/restore remain no-ops.
- `app/src/main/java/com/example/ai/chat/voice/{AiTts,AiVoicePlayer,GeminiTtsClient,GroqTtsClient}.kt`: cloud clients and the device-handler setup are lazy; disabled stops do not initialize AI audio.
- `app/src/main/java/com/example/data/repository/AIServiceRepository.kt`: the default validation HTTP client is lazy; disabled validation remains guarded.
- `app/src/main/java/com/example/ui/viewmodel/CRMViewModel.kt`: the AI Room repository is lazy so normal CRM initialization does not access the AI DAO. The database tables and stored data are unchanged.
- `app/src/test/java/com/example/ai/chat/AIReleaseGateTest.kt`: adds disabled direct controller/routes, default router/chat repository and no-initialization source regressions to the existing provider/validation/search/TTS/credential/Room tests.
- `app/src/test/java/com/example/voice/VoiceNavigatorTest.kt`: AI destinations are absent when disabled; CRM destinations remain registered.
- `app/src/test/java/com/example/ui/NonAiEntrypointsComposeTest.kt`: direct AI screen, mic, confirmation and API-key composition must emit no UI and must not request an AI view model.

The root `app/build.gradle.kts` already sets `AI_FEATURES_ENABLED=false` globally and empty Gemini/Groq BuildConfig fields; it was not changed in this branch. The root `settings.gradle.kts` includes only `:app`. `LifeFresh quicknote pro original/` is a separate tracked historical snapshot, not the active build module; it was not modified.

## Checks and exact results

| Command/check | Result |
| --- | --- |
| `gradle :app:assembleDebug :app:bundleRelease :app:testDebugUnitTest` | Exit `127`: `gradle: command not found` |
| `gradle :app:assembleDebug` | Exit `127`: `gradle: command not found` |
| `gradle :app:bundleRelease` | Exit `127`: `gradle: command not found` |
| `gradle :app:testDebugUnitTest --tests com.example.ai.chat.AIReleaseGateTest --tests com.example.ui.NonAiEntrypointsComposeTest --tests com.example.voice.VoiceNavigatorTest` | Exit `127`: `gradle: command not found`; no tests ran |
| `./gradlew :app:assembleDebug :app:bundleRelease :app:testDebugUnitTest` | Exit `127`: `./gradlew: No such file or directory` |
| `adb devices` | Exit `127`: `adb: command not found` |
| `adb install -r app/build/outputs/apk/debug/app-debug.apk` | Exit `127`: `adb: command not found`; no APK exists |
| `git diff --check` | Passed (exit `0`) |
| Tree-sitter Kotlin grammar on changed Kotlin files | 21 files parsed; 0 syntax error nodes. This is not Kotlin/Android compilation. |
| Python XML parse: English, Hindi, Tamil and Urdu `strings.xml` | 945 unique strings in each locale; no duplicate names. |
| Manifest/static flag checks | `RECORD_AUDIO` absent; exact alarm, foreground media playback and notifications retained; global flag `false`; empty Gemini/Groq BuildConfig fields; guarded AI UI, routes, provider/search/TTS; AI Room entities retained. |

Gradle wrapper/JAR, `java`, `javac`, `kotlinc`, Android SDK/`sdkmanager`, `adb`, and `emulator` were not available. `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, and `GRADLE_HOME` were unset. No APK/AAB was found. The root `debug.keystore` and release upload keystore were also absent; signing has not been verified. The project’s debug build explicitly references `debug.keystore`.

## Pending runtime verification (not performed)

Run on an Android-capable machine with the project’s Java/Gradle/SDK and debug keystore available, then use a provisioned device/emulator:

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:bundleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The checkout currently has no wrapper; use an approved Gradle installation/wrapper if restoring the toolchain. For a signed release AAB, provide the owner’s signing configuration through a secure CI/environment, not Git or chat. Verify from the fresh artifacts, not from a Boolean alone:

1. Open Dashboard, Leads, Reports, Settings and Profile; confirm no AI tab, chat/history, mic/FAB, Agent Mode, model picker, quota/usage, web search or API-key UI. Try disabled direct routes/entry points.
2. Capture provider traffic (Gemini, Groq, OpenRouter and Tavily), including key validation, background and AI TTS; verify zero AI-provider requests. Separate Firebase/CRM traffic from AI provider traffic.
3. Exercise lead CRUD/search/filter/archive/restore, reminders/alarms and custom audio, PDF reports, authentication, cloud sync and backup/restore. Confirm drafts stay local-only and are included in explicit local backup; do not delete existing cloud drafts.
4. Capture screenshots and artifact hashes/results from the actual device/build. Preserve stored chat and encrypted BYOK credentials; do not submit to Play or claim publication.

No other Master Fix Plan batch is started while P0 awaits verification and owner review.
