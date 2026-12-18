# LifeFresh QuickNote Pro

Native Android **CRM + Quick Notes** app (Kotlin / Jetpack Compose), originally generated in
Google AI Studio and converted from the LifeFresh CRM. Offline-first by design: Room is the
source of truth, Firestore is an optional sync target.

**Application ID (Android package):** `com.lifefreshcrm.pro` · **Version:** 1.0.1 (code 4)
**Source namespace:** `com.example` · **minSdk:** 24 · **targetSdk / compileSdk:** 36

## First public release: non-AI business CRM (16 December 2026)

LifeFresh QuickNote Pro is a **business CRM and productivity application** for lead management, customer records, follow-up reminders, call history, notes and PDF reports. It is **not** a wellness, medical, healthcare, diagnosis or treatment application. Existing optional health-condition information is **sensitive customer-provided information for CRM recordkeeping only**; users must have permission to store and process third-party information.

- **AI is disabled for all build variants** through the single compile-time flag `AI_FEATURES_ENABLED=false` in `app/build.gradle.kts`. AI chat, Agent Mode, AI voice commands, AI TTS, speech recognition, Tavily, API-key settings and provider validation are inaccessible; there are no runtime or hidden settings switches. No AI network calls or background processing occur. This does not disable CRM, reminders, alarms, custom audio, Firebase/cloud sync, backup, PDF or four-language support.
- Embedded developer Gemini/Groq keys are empty. Existing encrypted per-account BYOK credentials and stored AI chat data/Room tables are preserved, not used or deleted; credentials are never exposed through the disabled settings screen. The AI source remains for dedicated post-launch readiness; prior BYOK-only decisions are superseded for this release.
- Drafts are **local-only**, included in explicit local backups and never uploaded. Existing cloud drafts are preserved for owner review, not automatically erased. Cloud sync is optional and separate from AI.
- **Public policy / Play operations:** data retention and account deletion verification, public deletion-request URL and support operations remain subject to verification. The owner-provided support address is `lifefresh101@gmail.com`. No public policy URL has been supplied or verified, and no Play submission or publication is claimed. See the [release privacy scope](docs2/A0_Privacy_Policy_Scope.md), [master plan](LifeFresh_QuickNote_Pro_Master_Fix_Plan.md) and [release Data Safety / listing draft](docs2/RELEASE_NON_AI_DISCLOSURES.md).

> This repository previously shipped the whole project inside
> `remix-lifefresh-quick-note-pro.zip`. The zip has been unpacked so the sources,
> build scripts and docs are real, reviewable files. The original archive is still
> recoverable from git history (commit `df85c4a`).

---

## Feature map

| Area | What it does | Key code |
| --- | --- | --- |
| **Dashboard** | Lead analytics, performance overview, pending/completed counts | `ui/screens/DashboardTab.kt` |
| **Leads** | Lead CRUD, native search, multi-select filters, bulk ops, WhatsApp follow-up | `ui/screens/LeadsTab.kt`, `leads/` |
| **AI (disabled)** | Source/data preserved for post-launch readiness; inaccessible, with no AI network calls | `config/ReleaseFeatureFlags.kt`, `ai/chat/` |
| **Reminders** | Exact alarms, 10 ringtones, snooze/dismiss/complete actions, boot reschedule | `audio/`, `reminder/` |
| **Sync** | Outbox / conflict / checkpoint tables, WorkManager auto-sync | `sync/` |
| **Reports** | PDF export via FileProvider | `pdf/PdfGenerator.kt`, `ui/screens/ReportsTab.kt` |
| **i18n** | English + Hindi, Tamil, Urdu; runtime string packs | `data/AppStrings.kt`, `res/values-*/` |
| **Account** | Firebase auth, multi-account isolation, account deletion | `account/`, `ui/viewmodel/AuthViewModel.kt` |

## Tech stack

Compose + Material 3 · Navigation Compose · Room 2.7 (schema v18, migrations 5→18) ·
Retrofit + OkHttp + Moshi · Firebase Auth & Firestore · WorkManager · Play Feature Delivery ·
JUnit + Robolectric + Roborazzi (screenshot tests) · AGP 9.1.1 · Kotlin 2.2.10

---

## Run locally

**Prerequisites:** [Android Studio](https://developer.android.com/studio) and a JDK 17+.

1. Open Android Studio → **Open** → select this project directory.
   Allow Android Studio to fix any import incompatibilities.
2. No AI keys or `.env` file are required for this release. The public build flag is off, and embedded provider keys are empty. Do not add secrets to the repository.
3. **First build only:** `app/build.gradle.kts` wires the debug build to a `debug.keystore`
   that is not committed. Either drop a `debug.keystore` in the project root, or delete the
   line `signingConfig = signingConfigs.getByName("debugConfig")` from the `debug` block.
4. Run on an emulator or physical device.
5. If you have previously published this app from AI Studio,
   [request an upload key reset](https://support.google.com/googleplay/android-developer/answer/9842756)
   in the Google Play Console.

### Gradle wrapper

The upstream archive did **not** include `gradlew`, `gradlew.bat` or
`gradle/wrapper/gradle-wrapper.jar`. Generate them once locally with an installed Gradle:

```bash
gradle wrapper --gradle-version 9.3.1
```

Or just let Android Studio manage the build.

## Tests

```bash
./gradlew test            # unit + Robolectric + Roborazzi screenshots
./gradlew connectedCheck  # instrumented (needs a device/emulator)
```

## Project layout

```
app/                     Android module (Kotlin/Compose)
  src/main/java/com/example/
    ai/chat/             chatbot: provider router, models, formatter, repository
    leads/               manual lead-form validation + shared save operation
    audio/  reminder/    alarms, ringtones, scheduling, boot receiver
    sync/                outbox, conflicts, checkpoints, Firestore data source
    data/                Room DB, repositories, language packs, AI quota
    ui/                  screens (Compose), theme, viewmodels
  src/test/java/         unit + Robolectric test classes
docs2/                   AI/engineering specification docs + sprints/
gradle/libs.versions.toml  version catalog
```

## Documentation notes

`docs2/` holds historical AI specifications and dedicated post-launch readiness work; it does not describe public-release functionality.

- **Current owner scope and production gates:** `LifeFresh_QuickNote_Pro_Master_Fix_Plan.md` (A0 decisions) and `docs2/A0_Baseline_Report.md`.
  `docs2/AI_Status_Baseline_v3.md` is a historical September 2026 snapshot; its
  earlier BYOK-only and AI-assisted CRM scope has been superseded: this release is non-AI.
  AI work belongs to dedicated post-launch readiness; stored-data protections still apply.
- `docs2/DB_Migration_Policy.md` — Room migration rules (no destructive
  fallbacks, batched version bumps, migration tests mandatory).
- `docs2/AI_Documentation_to_Code_Mapping.md` — the original (July 2026)
  spec-to-code audit; kept as **history** (it predates the current
  parser/voice/chat stack). Its verdict at the time: **2 implemented ·
  28 partially implemented · 34 not implemented · 3 documentation-only**.

Two known documentation/code mismatches to keep in mind:

* `docs2/sprints/Sprint_01_*` and `Sprint_02_*` describe a `com.example.ui.ai` package
  (`AITokens.kt`, `AIHomeScreen.kt`, `AIHistoryScreen.kt`, routes `ai_home`, `ai_history`, …)
  that **does not exist** in this source snapshot.
* The docs reference `/docs/...` paths, but the folder in this repo is `/docs2/...`.

## Security note

`firebase-applet-config.json` is a leftover from the AI Studio applet scaffold — nothing in
`app/src` reads it. `app/google-services.json` (project `lifefresh-quicknote-pro`) is the
config actually used by the Firebase Gradle plugin. Review both before any public release and
rotate any key that has lived in a public repository.
