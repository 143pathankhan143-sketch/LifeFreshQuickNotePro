# LifeFresh QuickNote Pro

Native Android **CRM + Quick Notes** app (Kotlin / Jetpack Compose), originally generated in
Google AI Studio and converted from the LifeFresh CRM. Offline-first by design: Room is the
source of truth, Firestore is an optional sync target.

**Package:** `com.lifefreshcrm.pro.inkgql` · **Version:** 1.0.1 (code 2)
**minSdk:** 24 · **targetSdk / compileSdk:** 36

## Owner-approved product and privacy scope (A0 — 16 December 2026)

LifeFresh QuickNote Pro is strictly a **business CRM (Customer Relationship Management) and productivity application**, not a wellness, medical, healthcare, diagnosis or treatment application. Its purpose is lead management, customer record management, follow-up scheduling, reminders, call history, notes and AI-assisted CRM operations. Existing health-condition information is recorded only as **customer-provided information for CRM recordkeeping**; it is sensitive personal information and must receive appropriate privacy, consent, security and access controls.

- AI release mode: **BYOK-only**; embedded developer keys must stay empty, with no fallback to developer-paid providers. Credentials are **per-account**; account switching must not reuse another user’s key.
- Drafts are **local-only**, included in explicit local backups and never uploaded. Existing cloud drafts must be preserved for owner review, not automatically erased.
- AI must never diagnose; prescribe or recommend medicines, tablets, injections, supplements or medical treatments; recommend starting, stopping or changing prescribed medication; provide personalized treatment plans; or claim that natural products, fruits, herbs or foods can cure or treat diseases. General educational information about fruits, vegetables, balanced diets, nutrition, hydration and healthy lifestyle habits is permitted. Refer medical questions and condition-specific dietary advice to qualified healthcare professionals. No medical/treatment functionality without explicit owner approval.
- **Privacy policy / public operations:** data retention policy is pending finalization; end-to-end account deletion and public deletion-request URL verification are pending; AI content reporting endpoint is pending implementation/verification. Support: `lifefresh101@gmail.com` (operational verification pending). This is an owner-approved documentation scope, not a published policy or a claim that runtime safeguards are complete. Public/in-app privacy policy and terms alignment is required in A5; AI runtime safeguards are gated by A1/A5.

See the [Master Fix Plan A0 owner scope](LifeFresh_QuickNote_Pro_Master_Fix_Plan.md#owner-approved-product-and-ai-scope-a0), [A0 baseline/decision report](docs2/A0_Baseline_Report.md) and [privacy policy scope draft](docs2/A0_Privacy_Policy_Scope.md) (not published). Older `docs2/` wellness/clinical wording is historical/speculative and does not define the current product scope.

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
| **AI chat** | AI-assisted CRM operations; owner-selected BYOK-only release target, with strict non-medical boundaries; runtime/privacy gates remain pending | `ai/chat/`, `ui/screens/AIScreen.kt` |
| **Reminders** | Exact alarms, 10 ringtones, snooze/dismiss/complete actions, boot reschedule | `audio/`, `reminder/` |
| **Sync** | Outbox / conflict / checkpoint tables, WorkManager auto-sync | `sync/` |
| **Reports** | PDF export via FileProvider | `pdf/PdfGenerator.kt`, `ui/screens/ReportsTab.kt` |
| **i18n** | English + Hindi, Tamil, Urdu; runtime string packs | `data/AppStrings.kt`, `res/values-*/` |
| **Account** | Firebase auth, multi-account isolation, account deletion | `account/`, `ui/viewmodel/AuthViewModel.kt` |

## Tech stack

Compose + Material 3 · Navigation Compose · Room 2.7 (schema v13, migrations 5→13) ·
Retrofit + OkHttp + Moshi · Firebase Auth & Firestore · WorkManager · Play Feature Delivery ·
JUnit + Robolectric + Roborazzi (screenshot tests) · AGP 9.1.1 · Kotlin 2.2.10

---

## Run locally

**Prerequisites:** [Android Studio](https://developer.android.com/studio) and a JDK 17+.

1. Open Android Studio → **Open** → select this project directory.
   Allow Android Studio to fix any import incompatibilities.
2. Create your secrets file and add a Gemini key (Groq is optional):
   ```bash
   cp .env.example .env
   # then edit .env and set GEMINI_API_KEY=...
   ```
   Keys are injected into `BuildConfig` by `app/build.gradle.kts`; they are never hardcoded.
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
gradle wrapper --gradle-version 8.14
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

`docs2/` holds the specification set for the AI subsystem.

- **Current owner scope and production gates:** `LifeFresh_QuickNote_Pro_Master_Fix_Plan.md` (A0 decisions) and `docs2/A0_Baseline_Report.md`.
  `docs2/AI_Status_Baseline_v3.md` is a historical September 2026 snapshot; its
  “pure chatbot” and agent-removal statements are not the current owner release
  scope. Current source/feature verification and safe AI-assisted CRM operations
  remain subject to the master plan gates.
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
