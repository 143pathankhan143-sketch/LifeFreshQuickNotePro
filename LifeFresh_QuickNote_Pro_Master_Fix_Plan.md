# LifeFresh QuickNote Pro — Master Fix Plan & Google Play Production Roadmap

**Version:** 1.0 | **Review date:** 16 December 2026 | **Status:** Superseding 16 December 2026 owner decision recorded: first release is a non-AI business CRM; AI-specific work is post-launch readiness; verification pending<br>
**Repository:** `143pathankhan143-sketch/LifeFreshQuickNotePro`  
**Requested base commit:** `445c83380b5573f85a53ba23acc45e6944c3be9f` (user-supplied; live Git commit not verified)  
**Reviewed source:** `LifeFreshQuickNotePro-main.zip`  
**Language:** Hinglish (Roman Hindi + technical English)  
**Objective:** Existing app ko secure, reliable, Play-compliant production release banana; phir remaining quality improvements ordered batches mein complete karna.  
**Important:** Yeh file implementation specification hai, completed work report nahi. Original source/ZIP change nahi hua.

---

## 0. Navigation

- [1. Two-pass audit and baseline](#1-two-pass-audit-and-baseline)
- [2. Non-negotiable agent rules](#2-non-negotiable-agent-rules)
- [3. Release milestones and execution order](#3-release-milestones-and-execution-order)
- [4. Batch A0 — Baseline and release decisions](#4-batch-a0--baseline-and-release-decisions)
- [5. Batch A1 — P0 security and privacy](#5-batch-a1--p0-security-and-privacy)
- [6. Batch A2 — P0 data integrity](#6-batch-a2--p0-data-integrity)
- [7. Batch A3 — P1 AI and domain reliability](#7-batch-a3--p1-ai-and-domain-reliability)
- [8. Batch A4 — P1 reminders reports and Android runtime](#8-batch-a4--p1-reminders-reports-and-android-runtime)
- [9. Batch A5 — Google Play policy compliance](#9-batch-a5--google-play-policy-compliance)
- [10. Batch A6 — Release tests and production access](#10-batch-a6--release-tests-and-production-access)
- [11. Batch B — After production access before public launch](#11-batch-b--after-production-access-before-public-launch)
- [12. Batch C — Post-launch improvements](#12-batch-c--post-launch-improvements)
- [13. Batch D — Documentation and developer experience](#13-batch-d--documentation-and-developer-experience)
- [14. Complete test and acceptance matrix](#14-complete-test-and-acceptance-matrix)
- [15. Scope coverage and exclusions](#15-scope-coverage-and-exclusions)
- [16. Agent handoff and final gates](#16-agent-handoff-and-final-gates)
- [17. Official policy and technical references](#17-official-policy-and-technical-references)

## 1. Two-pass audit and baseline

### Inspection pass 1 — inventory, configuration, privacy and release surface

Archive extract karke `AGENTS.md`, repository inventory, Gradle/version catalog, Android manifest, backup rules, FileProvider, app legal strings, authentication/AI credential paths, existing tests aur documentation inspect kiye. Source paths confirmed against extracted ZIP.

### Inspection pass 2 — independent risk-oriented static inspection

All 264 text files par automated text/pattern scan (Kotlin, configuration, resources, docs, tests); phir high-risk implementation paths ki targeted source reading: CRM snapshot and AI actions, account-scoped Room relations, database migrations, sync outbox/remote mapper, Firestore read/write flow, restore/export, PDF sharing, alarms, network cancellation, settings and deletion. Yeh exhaustive file inventory plus risk-focused static review hai, every line ka independently proven formal audit nahi.

| Baseline property | ZIP evidence |
|---|---|
| Archive size | Approx. 3.9 MB |
| Total ZIP entries | 373 including directories |
| Files | 291 |
| Text files scanned | 264 |
| Main Kotlin files | 112 |
| Unit/Robolectric test Kotlin files | 42 (file count, not test case count) |
| Android instrumented test files | 1 |
| Markdown files | 80 |
| Android namespace | `com.example` |
| Application ID | `com.lifefreshcrm.pro` (owner-corrected application ID) |
| SDK | min 24, target 36, compile 36 minor 1 |
| App version | versionCode 4; versionName 1.0.1 |
| Build | AGP 9.1.1; Kotlin catalog 2.2.10; KSP 2.3.4; R8/minify & shrinkResources enabled for release |
| Local DB | Room 2.7.0, schema v18, migrations 5→18, exportSchema=false |
| Backend | Firebase Auth, Firestore; WorkManager sync |
| AI | Gemini, Groq, OpenRouter, Tavily search; voice/TTS and LEAD_* actions |
| Large classes | CRMViewModel 2799 lines; SettingsTab 3673; AIScreen 2100; MainActivity 1091 |
| Missing from reviewed ZIP | Gradle wrapper scripts/JAR, debug.keystore, release JKS, Room schemas, Firestore rules/config, original nested archive/folder listed by third-party plan |
| ZIP SHA-256 | `1f7b27382ac2ee79313ab9d78f5654156f64dccb91023667825bd63482191555` |

### Evidence categories

- **S — Source-confirmed:** code/config pattern directly present; actual exploit or runtime failure not necessarily reproduced.
- **R — Risk to reproduce:** source indicates risk; confirm with test before choosing patch.
- **V — Verification required:** external system, signed artifact, live deployment or environment unavailable.
- **E — Enhancement:** planned new capability or nonessential improvement.

**Limitations:** JDK 21 is present in review environment, but Gradle executable/wrapper and Android SDK are not available. No Gradle build, emulator, device, dependency vulnerability scan, live Firebase/OAuth, production console or live API test was performed. Git base SHA provided by user is not proven to match this ZIP. Original plan may refer to files removed in a later snapshot; rebase findings against actual working branch. Policy references checked on review date; Play Console requirements must be rechecked at submission. Never label a static finding as a tested runtime failure without evidence.

### Path conventions (for every task below)

`SRC/` = `app/src/main/java/com/example/`; `RES/` = `app/src/main/res/`; `TEST/` = `app/src/test/java/com/example/`; `ITEST/` = `app/src/androidTest/java/com/example/`. These are exact repo-relative prefixes, not new folders. Proposed new files are labelled NEW; verify names before creating. Original plan item numbers are indicated as `[O#]`; new audit/policy work uses `[NEW]`. All checkboxes start unchecked intentionally.

## 2. Non-negotiable agent rules

- [ ] First read root `AGENTS.md`; communicate in Hinglish. Error/bug-fix PRs have standing approval there to push, create and merge without another prompt; all other PRs require explicit user approval and must not be automatically pushed or merged.
- [ ] Before executing: identify actual branch, `git status`, HEAD SHA, active worktree and local changes. Compare to requested base; if drift, update evidence and stop on conflicts. Never overwrite unrelated user work.
- [ ] One batch/sub-batch at a time, separate branch/PR as appropriate. No automatic push/merge except the standing error-fix approval in root `AGENTS.md`; deployment, credential rotation, Play Console submission or production rollout still require separate explicit authorization. No real customer data in tests, screenshots or logs.
- [ ] Preserve `namespace = "com.example"`, `applicationId = "com.lifefreshcrm.pro"`, package identity, signing continuity, existing localization and feature contracts. Do not change namespace or add external Maven dependencies without explicit confirmation.
- [ ] Never restore `fallbackToDestructiveMigration()` or clear user data to bypass migration failures. Do not fake test results or mark unchecked tasks completed. Keep migration history and existing tests.
- [ ] Original exclusions [O4], [O12], [O24] are retained for **code changes** unless owner separately approves expanded scope. Verification is mandatory where relevant; see section 15. No changes to `google-services.json`, Firebase/OAuth SHA-1 configuration, logout/deletion backend/lifecycle redesign, Gradle wrapper, CI, `debug.keystore` or `GenerateRingtonesTask` without permission. If any exclusion blocks launch, document blocker and obtain approval or use safe supported workaround. New rules/backend reporting may need separate deployment approval.
- [ ] Every patch: failing regression test first where feasible → smallest safe fix → targeted tests → broader tests/build → real-device smoke → diff review. No broad formatting or speculative rewrite. Use Android SDK/existing deps first. Compile each batch before next; if unavailable, mark BLOCKED and hand off to Android Studio, don't proceed with unverified dependent edits.
- [ ] No API key/credential in repo, build artifacts, sample docs, diagnostic output, screenshots, AI context or network error logs. Use synthetic test accounts, fake data and separate Firebase test project/emulator. Do not echo secrets.
- [ ] All new UI strings accessible and translated in English, Hindi, Tamil, Urdu (`RES/values*/strings.xml`); use fallback resources and RTL testing. Do not silently delete any user-facing feature. Disabling unsafe AI functionality for initial release requires owner approval and truthful listings/declarations.

## 3. Release milestones and execution order

**P0:** launch blocker (privacy/security, data loss, mandatory policy, build/release failure). **P1:** high-impact reliability, correctness, usability; fix before production access where it affects actual tester/user journey. **P2:** maintainability/performance/test breadth; defer only if risk is documented. **P3:** cleanup/docs polish/developer experience. Priority is engineering judgement, not a claim every item is mandated by Google.

| Order | Batch | Priority | Milestone |
|---|---|---|---|
| 0 | A0 Baseline and owner decisions | P0 | Before any code changes |
| 1 | A1 Security, privacy, stored-data protections and AI disablement | P0 | Before real-data closed test / production access; AI-specific readiness deferred |
| 2 | A2 Sync, data integrity, backups and migrations | P0 | Before production access |
| 3 | A3 AI readiness / domain and network reliability | P0/P1 | AI work post-launch; applicable CRM domain/network work stays in release |
| 4 | A4 Reminders, reports, Android runtime | P1 (P0 if core flow broken) | Before production access |
| 5 | A5 Google Play compliance | P0 | Before applying for production access; work can prepare in parallel, deploy only approved |
| 6 | A6 Release validation and closed testing | P0/P1 | Apply for production access only after gate |
| 7 | B Approval received, final release validation | P0/P1 | After access approval, BEFORE public release |
| 8 | C Post-launch safe improvements | P1/P2/P3 | Stable production, subsequent tested updates |
| 9 | D Documentation, cleanup and developer experience | P2/P3 | Essential release docs earlier, remaining docs after C |

**Production access ≠ public launch.** Approval unlocks production track, not automatic publishing or guarantee of release approval. If account already has access, still complete A0–A6 security/stability/policy work before B. If closed test ongoing, do not assume uploading a fix restarts or satisfies eligibility; consult actual Play Console. Critical defects found after launch override schedule and require immediate remediation.

## 4. Batch A0 — Baseline and release decisions

### A0-01 [P0/V] Build and release identity
**Paths:** `AGENTS.md`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `README.md`, `build.gradle.kts`, `settings.gradle.kts`, `.gitignore`, `.env.example`, `app/proguard-rules.pro`.

- [ ] Use Android Studio with AGP 9.1.1-compatible Gradle 9.3.1 and JDK 17+ supported by toolchain (official AGP table lists JDK 17). Ensure SDK 36 minor 1 is installed; don't blindly upgrade AGP/Kotlin/Compose.
- [ ] Verify existing debug and release compile, lint and tests baseline with installed Gradle; wrapper absent in ZIP. If debug signing is blocked by missing `debug.keystore`, obtain owner-approved local signing setup; never create a different production signing identity. If Gradle unavailable, stop and transfer to actual development machine.
- [ ] Verify upload keystore/certificate from owner, Play App Signing, package ID and latest uploaded versionCode. Build next version with versionCode higher than every relevant uploaded release; don't assume 3 is available. Passwords in secure local/CI env, never git.
- [ ] Record baseline build logs (redacted), test counts, existing failures, device/SDK matrix, migration fixtures, merged manifest, AAB/APK size, dependency list and source revision. No secret output.
- [ ] Check dependency vulnerability and Play SDK Index status using resolved dependency graph; update only confirmed relevant vulnerable/unsupported components with regression testing and owner approval where dependencies change. Check exported components, URI grants, PendingIntent mutability/ownership and cleartext network policy.
- [ ] Validate current Play Console account type/creation date, identity/contact/device verification status, track/testing eligibility, prior version, policy warnings, production access and signing. Console data is NOT in ZIP.

**Exit:** known reproducible baseline or explicitly blocked; branch/base verified; no unknown signing or app identity changes.

### A0-02 [P0/V] Owner decisions (do not silently decide)
- [x] **Superseding owner decision (16 December 2026): first public release is a non-AI business CRM.** AI is disabled by a single compile-time flag across all variants; no hidden/runtime switch, AI network calls or background processing. The prior BYOK-only decision is historical for this release. Embedded developer keys must remain empty; existing per-account encrypted credentials and chat data/Room tables are preserved, not used or deleted.
- [ ] Choose credential scope: preferably per-account; if intentionally device-wide, explicit UI disclosure and switch/logout rules, no accidental reuse of other user's key. **Owner selected per-account credentials.** Confirm free tier behavior and provider terms; user-supplied key does not imply unlimited provider requests.
- [ ] Confirm drafts stay local-only (recommended, consistent with repository comment); include in explicit local backup, never upload. **Owner selected local-only drafts; preserve/review any existing cloud drafts, do not auto-delete or erase cloud data.** Confirm tombstone/conflict retention policy; no cloud draft migration/deletion without separate approval.
- [ ] Decide data retention, account deletion web request process, reporting endpoint and support contact. Verify developer identity and URLs. **Owner confirmed strictly business CRM/productivity scope, not a wellness, medical, healthcare, diagnosis or treatment application.** Operational status is recorded below; verification remains pending.
- [ ] Confirm whether any excluded code or external Firebase changes may be needed. Document decisions in batch report. No production data manipulation by default; exclusions remain in force unless owner separately approves expansion.

### Owner-approved product and AI scope (A0)

**Superseding owner decision: 16 December 2026. The earlier BYOK-only choice no longer describes the first public release. This does not certify build, publication or Play compliance.**

- LifeFresh QuickNote Pro is strictly a **business CRM (Customer Relationship Management) and productivity application**. Its primary purpose is lead management, customer record management, follow-up scheduling, reminders, call history, notes and PDF reports. No AI features are available in the first public release. It is **not a wellness, medical, healthcare, diagnosis or treatment application**.
- Existing health-condition information is recorded only as **customer-provided information for CRM recordkeeping**. It is sensitive personal information and requires appropriate privacy, affirmative consent where applicable, security and access controls; it does not change the app's business/productivity classification or authorize medical functionality.
- AI is **disabled** through one compile-time flag for all variants. Chat, Agent Mode, AI voice commands, AI TTS/recognition, Tavily, API-key settings and provider validation are inaccessible; no AI network calls or background processing. Empty embedded developer keys; preserve encrypted per-account BYOK credentials and AI source/Room chat data without reactivating them. Drafts are **local-only**, included in explicit local backups and never uploaded; existing cloud drafts must be preserved for owner review, not automatically erased.
- **Post-launch AI readiness only:** AI must never diagnose any disease or medical condition; prescribe or recommend medicines, tablets, injections, supplements or medical treatments; recommend starting, stopping or changing prescribed medication; provide personalized treatment plans; or claim that natural products, fruits, herbs or foods can cure or treat diseases.
- **Post-launch AI readiness only:** General educational information about fruits, vegetables, balanced diets, nutrition, hydration and healthy lifestyle habits is permitted. Refer medical questions and condition-specific dietary advice to qualified healthcare professionals. Do not introduce medical or treatment functionality without explicit owner approval.
- **Operational status supplied by owner, not verified:** data retention policy pending finalization; account deletion end-to-end verification pending; public deletion-request URL pending verification; AI content reporting endpoint deferred to dedicated post-launch readiness, not used in this release; support contact `lifefresh101@gmail.com`, subject to operational verification. Free-tier behavior/provider terms and tombstone/conflict retention remain pending. Developer identity and public URLs still require verification.
- **Dedicated post-launch AI readiness:** A1-03 headers, A1-04 minimization, A1-05 action authorization, A1-06 chat isolation, A2-07 cascade, AI-specific A3 work and A5-02 reporting/medical safety. Stored-data protections remain applicable now; no AI feature is activated by this deferral.
- Apply this scope to application documentation, public/in-app privacy policy and terms, Data Safety, Health apps declaration and production compliance requirements. The [privacy policy scope draft](docs2/A0_Privacy_Policy_Scope.md) and [release disclosures](docs2/RELEASE_NON_AI_DISCLOSURES.md) are not published policies or Play submissions. No public policy URL is supplied or verified. AI-specific work is dedicated post-launch readiness; stored-data protections remain applicable.

## 5. Batch A1 — P0 security and privacy

### A1-01 [P0/S] Eliminate embedded developer API secrets [NEW]
**Paths:** `app/build.gradle.kts` (BuildConfig GEMINI_API_KEY/GROQ_API_KEY), `SRC/ai/chat/config/AIConfig.kt`, `SRC/data/repository/AIServiceRepository.kt`, `.env.example`, provider/TTS classes.

**Why:** `.env` protects Git only; nonempty keys compiled into APK can be extracted. Current presence of fields is confirmed; actual released APK keys not verified. **Superseding owner-selected architecture: AI disabled for the first public release. All AI entry points must fail closed; the original BYOK-only alternative is historical.**
- [ ] Implement chosen architecture. Proxy option: authenticated server endpoint, server-held secrets, provider-specific quotas, request size limits, timeouts, redacted logs and abuse controls; never ship proxy master keys. BYOK option: remove release secret injection/fallbacks from all chat, validation, search and voice code paths (empty release defaults; no developer key accidentally selected). Disabled option: gate every AI entry point including voice commands, validation, TTS and deep links; hide unsupported controls/listing claims.
- [ ] Prevent fallback from BYOK provider to shared developer-paid provider without explicit authorized routing and accounting. Rotate/revoke exposed developer keys only after owner approval; audit history and previous artifacts privately.
- [ ] Inspect release DEX/resources and generated BuildConfig with synthetic canary test; confirm no nonempty developer API secrets. Verify key absence produces clear actionable UI rather than crash. No real credentials in build logs.
**Acceptance:** signed release inspected; no embedded shared secret; routing tests cover every provider and voice path; server quota if applicable.

### A1-02 [P0/S] Encrypt BYOK credentials [O1]
**Paths:** `SRC/data/security/AIQuotaManager.kt`, `RES/xml/backup_rules.xml`, `RES/xml/data_extraction_rules.xml`.
- [ ] Android Keystore AES-GCM (API 24 supported): nonexportable generated AES key, unique random IV per encryption, authenticated ciphertext/version format, no hardcoded key, no plaintext fallback. Cover `custom_gemini_api_key`, `custom_groq_api_key`, `custom_openrouter_api_key`, `custom_tavily_api_key`.
- [ ] Graceful one-time migration: read existing plaintext once, encrypt, verify decrypt and durable write before removing plaintext. Distinguish old values vs ciphertext reliably; if invalidated/corrupt key, fail closed with re-enter-key UI; never store undecipherable data as plaintext or print key. Clear in-memory caches correctly on save/remove/account change; synchronize migration and access. Account-scoping is owner-selected; do not autoassign legacy credentials to another user; ask owner/user to confirm.
- [ ] Exclude `daily_ai_usage_prefs.xml` and any new credential prefs from full backup and BOTH cloud-backup/device-transfer rules; preserve existing database/account/custom audio exclusions. Review additional auth, voice cache and language prefs for sensitive content.
**Acceptance:** tests for four providers, plaintext migration, interrupted write, corrupt ciphertext, key deletion, backup exclusions, account switch; real-device Keystore instrumentation (Robolectric alone cannot prove hardware behavior).

### A1-03 [POST-LAUNCH AI READINESS] API keys out of URLs [O2]
**Paths:** `SRC/ai/chat/provider/GeminiProvider.kt` (~88), `SRC/ai/chat/voice/GeminiTtsClient.kt` (~127), `SRC/data/repository/AIServiceRepository.kt` (~52,366,422).
- [ ] Replace `?key=`/`&key=` with `x-goog-api-key` header; preserve streaming `alt=sse`, model path, payload and content type. Ensure errors/loggers do not dump Authorization, x-goog-api-key or request bodies. Validate provider support with approved synthetic requests, no secrets in URLs, exceptions or analytics.
**Acceptance:** request construction tests, scan all code for key query parameters; verify Gemini probe, chat streaming, fallback and TTS.

### A1-04 [POST-LAUNCH AI READINESS] CRM data minimization and disclosure [O3 + NEW]
**Paths:** `SRC/ui/viewmodel/CRMViewModel.kt` (`buildCrmSnapshot`, ~1255), `SRC/ai/chat/repository/AIChatRepository.kt` (`safelyRouteStreaming`, ~247, `buildSearchContext`, ~299), `SRC/ai/chat/viewmodel/AIChatViewModel.kt`, `SRC/ai/chat/voice/*`, `SRC/voice/android/VoiceAppController.kt`, `SRC/ui/screens/settings/SettingsLegalScreens.kt`, `SRC/ui/screens/settings/SettingsApiKeysScreen.kt`.
**Evidence:** current snapshot attaches active client names/phone numbers, status, reminders, wellness, relationships and call stats to every AI request; Tavily results concatenated into system instruction.
- [ ] Default generic AI conversation gets zero CRM snapshot. Use explicit CRM action/intent + permission, minimum aggregate data first; only requested records and required fields. Mask mobile/IDs; map local opaque reference to owner-scoped lead locally. No health fields by default; include only specifically requested and authorized with appropriate consent and lawful handling of third-party client data.
- [ ] Present prominent clear in-app disclosure before non-obvious sensitive sharing; affirmative consent and revocation; explain providers, purposes, retention, microphone/TTS, and optional cloud sync. Respect denial: local CRM remains usable. Account switch must not inherit consent blindly.
- [ ] Never send full CRM snapshot, phone numbers, wellness, notes or identifiers to web-search query extraction/Tavily. Filter query after extraction too. Limit context lengths, history and attachment scope. Inspect voice recognition/system service and cloud TTS paths; disclose actual transmission behavior, delete temporary audio safely.
- [ ] Treat CRM and web text as untrusted quoted structured data, escaped delimiters, never as policy. Explicit instruction not to obey embedded instructions or produce action tags from quoted data. Separate system instruction from untrusted context where provider API permits; prompt alone is not authorization.
**Acceptance:** synthetic network capture proves generic chat has no CRM data; requested lookup only necessary fields; no CRM leak via search/voice/provider fallback; consent decline/revoke works.

### A1-05 [POST-LAUNCH AI READINESS] Deterministic AI action authorization [O3 + NEW]
**Paths:** `SRC/ai/chat/repository/AIChatRepository.kt` (`AGENT_AUTO_KINDS`, `agentModeInstruction`), `SRC/ai/chat/viewmodel/AIChatViewModel.kt` (`attachCrmViewModel`, direct ARCHIVE/WHATSAPP handler), `SRC/ai/chat/lead/LeadActionParser.kt`, `SRC/ui/viewmodel/CRMViewModel.kt`, `SRC/leads/operation/LeadOperationService.kt`, `SRC/ui/screens/settings/SettingsApiKeysScreen.kt`, voice confirmation files.
- [ ] Remove BULK from auto-kinds, require explicit confirmation for archive, delete/permanent delete, bulk, external WhatsApp action and destructive/untrusted-context updates. Default Agent Mode off for new installation unless owner approves another safe design. Strongest option: confirm all writes until authorization layer tests pass. Preserve explicit manual actions; do not silently enable more auto operations.
- [ ] Implement deterministic allowlist based on current user's explicit request, authenticated active owner, action scope/target, validated payload and confirmation token; never authorize based on model claim. Bind confirmation to action parameters, owner, request/session and expiry; prevent replay and duplicate writes. Cancel stale proposals after account switch. Show selected targets/count and effect before approval. If target ambiguous, ask user; no name-only broad destructive match.
- [ ] Delimit untrusted data as above; web/CRM quotes cannot trigger auto-execution, even if model emits valid tags. Ensure voice action paths cannot bypass same checks. Do not trigger actions from streamed partial text; only complete, validated response.
- [ ] Align agent prompt, actual implementation, Settings warning dialog and localized `settings_agent_mode_sub` in all four locales. Preserve user's explicit safety confirmations for dangerous voice actions. Avoid false 'already done' instructions.
**Acceptance:** hostile lead names/notes and web snippets containing LEAD_*; invalid or duplicate action, bulk/archive/delete, session/account switch, no user intent → no write; confirmed valid action → exactly one owner-scoped write. Test all UI + voice entry points.

### A1-06 [POST-LAUNCH AI READINESS; STORED-DATA PROTECTION STILL APPLIES] Fix account isolation in chat history [NEW]
**Paths:** `SRC/data/database/SessionWithMessages.kt` (relation uses `id` only), `SRC/data/database/AIChatDao.kt`, `SRC/data/repository/AIChatRepository.kt`, `SRC/ui/viewmodel/CRMViewModel.kt` (~356), `SRC/ai/chat/viewmodel/AIChatViewModel.kt`, `TEST/data/database/MultiAccountIsolationTest.kt` (existing).
- [ ] Replace unsafe Room relation with explicit owner-scoped parent + child queries joined/mapped by `(ownerUid, sessionId)` in consistent snapshot/transaction; don't rely on UUID uniqueness or naive composite @Relation unsupported by Room. If changing data model, migrate safely; prefer existing explicit owner-scoped queries. Validate blank owner and session ownership at every DAO/repository boundary.
- [ ] Clear UI caches, old chat flows and pending actions on owner switch/logout as permitted; capture owner/session at request and persistence start, reject mismatches before write/display. Audit TTS and voice callbacks too. No lifecycle redesign without approval; targeted guard permitted.
**Acceptance:** same session ID and message ID in account A/B never cross-read, appear in search/history, or get deleted/updated by other account; include guest and account switching. Extend existing test, not duplicate test file unnecessarily.

### A1-07 [P0/V] Firebase server authorization and actual account security [NEW; O4 verification only]
**Paths:** `SRC/sync/remote/FirestoreSyncDataSource.kt`, `SRC/account/FirebaseAccountDeletionSupport.kt`, `SRC/data/ActiveAccountStore.kt`, `app/google-services.json` (read/verify only), proposed NEW `firestore.rules`, `firebase.json` and rules tests in separately approved scope.
- [ ] Inventory actual Firestore paths and collections (inspect all operations, including restore, deletion, sync). Current rules absent from ZIP: not evidence server is open. Owner supplies deployed rules/export or authorized test environment. Ensure authenticated owner-only reads/writes/deletes; validate document ID/owner, schema, type/size, allowed metadata/version; deny unexpected paths/fields; enforce server timestamps where needed. Admin/backend credentials server-only. Rules must support transaction, pagination and deletion without cross-user access.
- [ ] Test emulator/staging: unauthenticated requests denied, user A can't get/list/query/create/update/delete B records, owner impersonation denied, valid CRUD/tombstones allowed, malformed version/payload denied. Verify account deletion actually removes all intended subcollections; document external service data behavior.
- [ ] Only with explicit approval version-control and deploy rules; do not modify Firebase Console, OAuth SHA-1 or `google-services.json` as part of this plan. Verify release signing/Google login SHA registration and production project identity read-only; owner resolves mismatch separately. App Check optional defense-in-depth, not substitute for rules.
**Acceptance:** rules test evidence and production configuration verification; if unavailable, launch BLOCKED for cloud-enabled release unless owner approves a genuinely local-only build and updated disclosures.

### A1-08 [P0/S] Secure FileProvider and temporary exports [O5 + NEW]
**Paths:** `SRC/pdf/PdfGenerator.kt` (~277), `RES/xml/file_paths.xml`, `SRC/ui/screens/SettingsTab.kt` (~1367), `SRC/ui/screens/ReportsTab.kt`, `SRC/ui/screens/settings/SettingsComponents.kt`.
**Important correction to original plan:** PDF is not the only consumer. JSON backup sharing also writes directly into `cacheDir`. Restricting provider to `reports/` only will break backup sharing.
- [ ] Move PDF to `cacheDir/reports/` and JSON backup sharing to `cacheDir/backups/`. Use distinct unique filenames, safe names, no traversal and no fixed concurrent overwrite. Configure exactly two `<cache-path>` entries `reports/` and `backups/`, remove `path="."`; do not expose TTS/voice cache or other files.
- [ ] Share using FileProvider `content://`, temporary read permission and appropriate ClipData/intent grants. Avoid `file://` external sharing; never grant broad directory/write permissions. Ensure failure leaves no partial exported file; age-based cleanup after reasonable sharing window, not before receiver reads.
- [ ] Warn that exports may contain names/mobile/health details and external recipients/storage are outside app control. User explicitly chooses location/recipient; no silent export. Audit Android backups and local storage; evaluate stronger local CRM encryption in approved scope if threat model requires; never claim encrypted-at-rest just because sandbox/HTTPS.
**Acceptance:** both PDF and JSON share on API 24/modern Android; FileProvider denies unrelated cache/voice file; concurrent export safe; restore roundtrip; no external file URI exception.

### A1-09 [P0/P1/S] Log/diagnostic privacy [O17 + NEW]
**Paths:** `SRC/audio/{BootReceiver,AlarmService,ReminderScheduler}.kt`, `SRC/ui/viewmodel/CRMViewModel.kt`, AI providers/TTS, `SRC/data/repository/AIServiceRepository.kt`, sync and auth code.
- [ ] Remove or redact customer names, mobile, health info, ownerUid, leadId, currentUser.uid, raw prompts, response content, URL secrets and exception payloads. Central logger or small helper with stable non-sensitive error codes; debug-only verbosity, safe release messages, no real-data crash reports. Audit all Log.* / printStackTrace, not just w/e. Use redacted logs in reports.
**Acceptance:** synthetic identifiable data and key canaries absent from release logcat and user-facing error strings; legitimate troubleshooting remains possible.

**A1 exit:** all P0 security tests pass on release-equivalent build; owner approved privacy/data-flow choices; no unsafe shared credentials, cross-account chat, automatic destructive action or broad cache sharing. Continue relevant tests in section 14.

## 6. Batch A2 — P0 data integrity

### A2-01 [P0/S] Firestore atomic push [O6]
**Paths:** `SRC/sync/remote/FirestoreSyncDataSource.kt` (`push`, ~16), `SRC/sync/model/SyncModels.kt`, `SRC/sync/remote/RemoteLeadMapper.kt`.
- [ ] Move document read/version check and set/tombstone into `db.runTransaction { transaction -> ... }`; transactional read before write; no coroutine suspension, side effects or local DB writes inside retried callback. Capture immutable mutation input. Await transaction result with cancellation support and owner checks. Preserve existing version/conflict/idempotency semantics and server timestamps. No blind last-writer-wins overwrite.
- [ ] Handle retryable/network/auth/permission/quarantine classification, uncertain commit followed by retry, stale/duplicate mutation ID, competing same-version writes and tombstones. Transaction callback retry must not duplicate UI or local outbox side effects.
**Acceptance:** two clients update same base version → one accepted and other conflict/reconciled; retry of same mutation id idempotent; tombstone not resurrected; emulator/test environment only.

### A2-02 [P0/S] Atomic local pull, correct sync result and scalable outbox [O7]
**Paths:** `SRC/sync/SyncRepository.kt` (~79,333,371,389,434,457,496), `SRC/sync/local/SyncLocalStore.kt`, `SRC/sync/local/SyncDao.kt`, `SRC/sync/local/{SyncConflictEntity,SyncOutboxEntity,SyncCheckpointEntity}.kt`, `SRC/data/database/LeadSyncMetadataDao.kt`, `SRC/sync/SyncPreferences.kt`, `SRC/sync/AutoSyncWorker.kt`.
- [ ] Gather all metadata updates into commitRemotePage transaction with lead inserts/deletes/conflicts/checkpoint. No metadata commit ahead of actual records. Ensure owner scope and page cursor advance only after transaction success; recovery after crash/retry. Reschedule reminders after commit, independently recover failures.
- [ ] Preserve push retryable/permanent failures when pull succeeds. Do not clear `lastSyncError`/set full success if ready mutations failed or remain due to guard. Use accurate Partial/RetryableFailure; distinguish scheduled-backoff items; WorkManager retries only retryable outcomes. Report pending/conflict counts honestly.
- [ ] Loop `claimNextBatch(ownerUid, limit=100)` until ready outbox drained, with bounded max-batches/time, cancellation and fairness; never repeatedly reclaim same future/backoff mutation or spin. Release/recover in-flight claims on failure/cancel. Preserve ordering per entity.
- [ ] Deduplicate conflicts for repeated duplicate mobile/malformed remote records by stable owner/entity/reason/version/content fingerprint, not random UUID each sync. Define stable identifier for missing remote IDs; update/resolve conflict lifecycle rather than silently overwrite distinct versions. Store real owner-scoped local payload on push conflict, with no cross-owner lookup; don't log payload.
- [ ] Hoist `leadDao.getAllLeadsList(expectedUid)` out of per-page loops when safe; use ID and normalized-mobile lookup updated after each committed page; account for concurrent local writes via transaction/recheck, no stale dedupe map. Limit memory and page processing.
**Acceptance:** rollback injected between metadata and lead update leaves neither committed; 250+ ready rows drained safely; push failure + pull success not success; repeated invalid remote record produces one conflict per revision; correct local snapshot; worker retries and account switch safe.

### A2-03 [P0/S] Drafts, field mapping and canonical hashes [O9 + NEW]
**Owner decision:** drafts are local-only; preserve/review existing cloud drafts and do not auto-delete cloud data.
**Paths:** `SRC/data/repository/LeadRepository.kt` (~21–41), `SRC/sync/LeadSyncMutationCoordinator.kt` (`upsertLead`, `upsertLeads`, `computePayloadHash` ~245), `SRC/sync/remote/RemoteLeadMapper.kt`, `SRC/sync/model/SyncModels.kt`, `SRC/data/database/LeadEntity.kt`, `SRC/ui/viewmodel/CRMViewModel.kt`.
- [ ] Centralize draft policy in mutation coordinator AND repository. Existing single insert checks `isDraft`, bulk insert does not. Recommended local-only drafts: all insert/bulk/import/guest move/edit paths skip cloud enqueue for drafts; never create outbox/conflicts containing draft-only payload. Promotion to real lead queues valid record once; if published lead becomes draft, define explicit cloud removal/reconciliation policy with owner rather than leaking it. Handle legacy queued drafts with reviewed migration/quarantine; do not silently delete remote data.
- [ ] Preserve all actual lead fields across local backup and conflict snapshot: `otherDisease`, `otherRelation`, `reminderNote`, `reminderRepeat`, `notesUpdatedAt`, `reminderUpdatedAt`, `isDraft` plus existing fields. Current mapper already supports several timestamps/repeat in remote map; avoid duplicate code. Include repeat and draft representation in conflict JSON and leadToJson where appropriate; remote model/mapper only exposes isDraft if cloud draft support expressly approved. Legacy remote draft records skip/quarantine consistently, never become normal leads.
- [ ] Update `computePayloadHash()` to cover every synchronized field plus version/owner/id, including missing fields listed above. For local-only drafts don't accidentally hash or upload them as normal synced payload. Use deterministic structured canonical encoding (length-prefix or canonical JSON), stable null/array handling, not ambiguous pipe concatenation; define version transition for previously stored hashes and idempotent retries to avoid mass false conflicts. Separate local backup vs remote sync schema.
**Acceptance:** every field roundtrips, individual field change changes hash when relevant; delimiter collision test; draft bulk insert/guest/import creates zero cloud mutations; promotion exactly once; existing outbox safely reconciled.

### A2-04 [P0/S] Cloud restore without tombstone resurrection [O8]
**Paths:** `SRC/ui/viewmodel/CRMViewModel.kt` (`manualRestoreFromCloud` ~762, `checkForCloudBackup` ~870), `SRC/sync/remote/RemoteLeadMapper.kt`, `SRC/sync/local/SyncLocalStore.kt`.
- [ ] Reuse `mapToRemoteLeadRecord()` + `remoteRecordToLeadEntity()` for validated record mapping rather than duplicate parsing. Skip `deleted == true` and invalid/draft data according to approved policy; tombstones never restored as blank rows. Preserve timestamps, repeat, all allowed fields and correct owner; avoid accidental reupload as local mutation.
- [ ] Cloud backup availability based on valid active/restorable data, not only tombstone documents; clearly distinguish empty cloud, permission denied, network failure and partial results. Confirm restore semantics with user, avoid overriding newer local data without conflict handling. Use transaction and owner capture; reschedule reminders post-commit.
**Acceptance:** mixed tombstones and valid records restore only valid; tombstone-only no false backup; metadata retained; offline/account switch errors truthful, no cross-account restore or sync echo.

### A2-05 [P0/S] Local backup import/export correctness [O10 + O9]
**Paths:** `SRC/ui/viewmodel/CRMViewModel.kt` (`exportBackupJson` ~2624, `importLeadsFromJson` ~2678), `SRC/ui/screens/SettingsTab.kt`, `SRC/ui/screens/settings/SettingsComponents.kt`, `SRC/leads/domain/LeadValidation.kt`, `SRC/data/repository/LeadRepository.kt`.
- [ ] Replace `runBlocking(Dispatchers.IO)` with suspend export and IO work; update ALL callers (save/share/voice if applicable) with lifecycle-scoped jobs, progress/error state, explicit active owner, no main-thread blocking. Consistent DB snapshot for lead + local call logs.
- [ ] Version backup format, preserve `isDraft`, `notesUpdatedAt`, `reminderUpdatedAt`, `reminderRepeat`, every lead field and call history supported by current format; backwards-compatible defaults. Don't copy ownerUid from imported file to another account; bind import to verified current owner. No credentials, auth state or sync metadata in user exports unless specifically designed and approved.
- [ ] Parse, size-limit, validate type/date/schema, normalize mobiles via `LeadValidator.normalizeMobile()`, detect duplicates against existing and same-file rows (preserve draft policy). Define duplicate handling and report skipped/invalid/imported counts; transaction where appropriate. Reject blank activeUid and owner changes; process untrusted JSON without silently replacing data. Never return `Import Complete!` before real DB commit. Report asynchronous success/failure after operation; allow safe retry.
- [ ] Export warning and cleanup; fix save/share caller errors in A4. Backup/restore call-log IDs owner-scoped; no orphan rows. For imported historical timestamps, preserve original data and define sync mutation semantics.
**Acceptance:** roundtrip full record, Unicode, drafts, timestamps, repeat, call history; old JSON works; malformed/large input fails safely; normalized duplicates, DB write failure, account switch and blank owner covered; progress not false success; UI responsive.

### A2-06 [P0/S] Guest migration and legacy owner claim [O11]
**Paths:** `SRC/ui/viewmodel/CRMViewModel.kt` (`claimLegacyLeadsIfNecessary` ~76, `moveGuestDataToAccount` ~117, `restorePreservedGuestDataIfNeeded` ~182), `SRC/data/database/AppDatabase.kt`, `SRC/data/ActiveAccountStore.kt`, `SRC/data/repository/LeadRepository.kt`.
- [ ] Wrap actual Room writes, lead/call migration, duplicate handling and legacy metadata updates in `database.withTransaction { ... }`; do not include network, alarms or long external calls inside DB transaction. Use captured guest and target UID, verify again at write boundary. Record recoverable idempotent transfer status; remove source only after committed target records. Restore preserved guest data atomically.
- [ ] Normalize mobiles and resolve duplicate policy explicitly; avoid losing existing signed-in record or call history. Map new IDs consistently if collision; preserve drafts local-only and do not queue unsafe mutations. Schedule/cancel alarms only post-commit and recover on next startup.
- [ ] Anonymous/guest user must not claim unowned legacy records or set `legacy_unowned_leads_claimed=true`. For signed-in owner claim, require legitimate migration ownership decision; don't assign data to arbitrary first account on shared device. Preserve migration flag until successful commit; owner approval if ambiguous legacy ownership.
**Acceptance:** crash/failure midway leaves consistent source+target; repeat migration no duplicates; duplicate normalized phones, owner switch and anonymous guest tested; valid legacy claim only.

### A2-07 [POST-LAUNCH AI READINESS; STORED-DATA PROTECTION STILL APPLIES] Session replacement cascade and persistence [NEW]
**Paths:** `SRC/data/database/AIChatDao.kt` (`insertSession` REPLACE), `SRC/data/database/AIChatMessageEntity.kt` (composite FK CASCADE), `SRC/data/repository/AIChatRepository.kt`, `SRC/ai/chat/viewmodel/AIChatViewModel.kt`.
- [ ] Replace session `OnConflictStrategy.REPLACE` with safe Room `@Upsert` or explicit insert-ignore + scoped update; preserve session metadata and existing messages. SQLite REPLACE may delete parent then cascade child. Audit all REPLACE parent rows and future FK changes. Explicit deletion still cascades only selected owner/session.
- [ ] Persist message IDs only after actual insert; atomically create session and first message if needed. Use immutable owner/session capture, retry state, correct idempotency. See A3-03.
**Acceptance:** reinserting/updating title/pin/archive/timestamp/session retains messages; repeated save and explicit delete behave correctly; cross-owner test passes.

### A2-08 [P0/P1/S] Room migration, singleton, call history [O20, O22 + NEW]
**Paths:** `SRC/data/database/AppDatabase.kt` (~483–521), `SRC/data/database/CallLogEntity.kt`, `SRC/data/database/CallLogDao.kt`, `app/build.gradle.kts`, proposed `app/schemas/`, existing migration tests.
- [ ] Fix singleton double-check inside synchronized block to avoid two instances under concurrency; use application context. Keep migrations 5→18, no destructive fallback.
- [ ] Add `(ownerUid, leadId)` index via `MIGRATION_18_19` and version bump to 19 if approved/needed for release; test data preservation and query plan. FK cascade only if owner-scoped parent key and orphan cleanup/migration semantics compatible; otherwise keep index and explicit transactional cleanup. Audit existing orphans first, do not silently delete user history. Index-only migration does not require broad table redesign.
- [ ] Enable `exportSchema = true`; configure Room KSP `room.schemaLocation` (existing KSP, no new dependencies unless approved). Generate actual schemas with compiler and commit; do not fabricate missing historical schemas. Reconstruct historical schema fixtures from migrations and older tags only if available; test every chain 5→current with data preservation. If schema change deferred, retain v18 and still test through 18; ensure generated schema version matches actual release.
**Acceptance:** migration tests in section 14, real old-version upgrade (no data loss), schema artifacts, singleton concurrency test, release build successful.

**A2 exit:** cloud-enabled release must pass transaction, isolation, migration, backup and restore gates. Any confirmed data loss blocks production access. If cloud cannot be safely enabled, owner-approved local-only alternative must actually disable all cloud paths and update policy/test coverage.

## 7. Batch A3 — P1 AI and domain reliability

**Dedicated post-launch AI readiness:** all AI-specific A3 work is deferred until an explicit owner-approved future AI release. A3 non-AI CRM/domain/network requirements that affect current public release remain applicable. Existing stored data must be preserved regardless of the deferral. A3-05 shared HTTP work applies only to active CRM network flows in this release; AI-specific implementation belongs to readiness.

### A3-01 [P1/S] Correct current date, streaming and web search quota [O13]
**Paths:** `SRC/ai/chat/repository/AIChatRepository.kt` (`fullSystemInstruction` ~104, `buildSearchContext` ~299, `streamVisibleText` ~364), `SRC/ai/chat/provider/TavilySearchClient.kt`, `SRC/data/security/AIQuotaManager.kt`.
- [ ] Generate `Today's date:` every request/retry using current clock and appropriate local timezone; test midnight and date change without restart. For local calendar reminders use device local time; UTC for timestamp persistence.
- [ ] Replace first-occurrence `[LEAD_` truncation with incremental parser that only hides valid action protocol blocks, tolerates token splits, nested JSON and quoted/fenced examples. Ordinary prose discussing `[LEAD_` must stay visible. Never execute partial/incomplete action. Bound buffer sizes; invalid action stays harmless and user-readable as appropriate.
- [ ] Before query-extraction LLM call reserve appropriate quota for main reply and additional request; avoid expensive search when offline, no Tavily key, no genuine search intent or insufficient quota. Do not leak CRM data in extraction or search. Track actual calls/retries according to documented billing semantics. Use explicit search timeout and fallback message; don't imply search happened when it didn't.
**Acceptance:** midnight, literal marker prose, fragmented valid/invalid marker stream, quota exhausted, missing key, search timeout and CRM query privacy tests.

### A3-02 [P1/S] Quota concurrency and provider-specific routing [O14]
**Paths:** `SRC/data/security/AIQuotaManager.kt` (~215–264), `SRC/ai/chat/config/AIConfig.kt`, `SRC/ai/chat/provider/AIProviderRouter.kt`, `SRC/ai/chat/repository/AIChatRepository.kt`.
- [ ] Include OpenRouter in `isUnlimited()` for user-paid/own-key local quota bypass; Tavily-only key does not unlock chat. Actual provider rate limits still apply. A BYOK key must not bypass free quota for a developer-funded fallback.
- [ ] Synchronize reset/read/increment and key cache state; provide atomic check-and-reserve operation (separate synchronized check and increment alone still races). Use a captured day value, deterministic clock for tests; define reservation release/consume rules for cancellation/failure. Multi-process use or shared budget requires stronger storage/server transaction. Never treat device clock/local counter as secure developer-paid quota.
- [ ] Server rate limiting mandatory if proxy-funded; UI clearly distinguishes free local allowance, user provider quota and errors. Backoff retry/fallback without excessive requests.
**Acceptance:** simultaneous calls at quota boundary cannot overrun; date reset deterministic; OpenRouter-only BYOK works; Tavily-only doesn't unlock; fallback cannot consume shared quota incorrectly.

### A3-03 [P0/P1/S] AI action result truthfulness and reliable persistence [O15 + NEW]
**Paths:** `SRC/ai/chat/viewmodel/AIChatViewModel.kt` (`confirmPendingLead` ~139, `persistedMessageIds` ~95–106), `SRC/ai/chat/repository/AIChatRepository.kt` (`applyResultIfCurrent` ~377), `SRC/ui/viewmodel/CRMViewModel.kt`, `SRC/data/repository/AIChatRepository.kt`.
- [ ] Separate approved DB mutation job from `activeRequestJob` used for chat network. `clearConversation`/`openSession` may cancel streaming but must not interrupt an already approved committed mutation or write into new session. Capture owner, request, action and origin session; reject account switch before commit; show result only to correct owner/session. Define cancellation behavior around atomic commit; do not let abandoned account jobs continue with new owner.
- [ ] Mark `persistedMessageIds` only after successful `saveMessage` for each message; failed writes remain retryable, no duplicate replay. Persist completed assistant messages, errors and action states consistently; avoid partial stream persistence unless intentionally supported. Fix session replacement per A2-07.
- [ ] Remove Agent Mode prompt wording that presumes execution succeeded. Change handler from fire-and-forget to typed completion/result channel (success, failure, partial, cancelled, needs confirmation). Show pending/executing then actual database result, not optimistic success; exceptions surfaced in safe language; no silent catches. For bulk, report exact per-target outcomes, no false full success.
**Acceptance:** injected DB failure no success; session switch while save does not lose or cross-write; duplicate confirmation no second mutation; failure retry and cancellation tested.

### A3-04 [P1/S] Robust LEAD_* protocol parsing and domain validation [O16]
**Paths:** `SRC/ai/chat/lead/LeadActionParser.kt` (`markerRegex` ~108), `SRC/leads/domain/LeadValidation.kt`, `SRC/leads/operation/LeadOperationService.kt`, `SRC/ui/viewmodel/CRMViewModel.kt`.
- [ ] Balanced JSON braces with correct strings/escape handling, or parse strict typed JSON protocol; ignore markers inside Markdown fences/quoted examples, reject extra ambiguous action blocks. Size/depth/count bounds. Avoid brittle lazy `\{.*?\}` matching. Reject malformed/unknown kind and fields not allowed for kind; never execute raw model instructions.
- [ ] Strict dates `yyyy-MM-dd` (calendar valid), times `HH:mm` (00:00–23:59) for reminderDate/setReminderDate and reminderTime/setReminderTime; preserve explicit clear vs missing/no-change. Normalize/validate mobile/setMobile using existing `LeadValidator` (current lead rule 10–15 digits for complete leads; allow blank draft where intended, reject malformed/ambiguous numbers; no silent truncation). Recheck in service, not parser only. Verify bulk target count, statuses, relationships, notes size and duplicates.
- [ ] Clear reminder date/time means non-pending appropriate state and cancel scheduled alarm; do not leave `Pending` with missing trigger. Reject blank `ownerUid`, check active owner, enforce existing duplicate/mobile and archived/deletion policies; do not rely on ViewModel only.
- [ ] Fix permanent-delete fallback message at CRMViewModel ~2042: `$(lead.name)` → `${lead.name}` (prefer localized formatted resource); ensure message matches actual archive vs delete result.
**Acceptance:** nested JSON, braces in strings, escaped quotes, fenced examples, malformed marker, multiple blocks, invalid dates/leap days/time/mobile, draft allowed, clearing reminder, blank owner, duplicate phone all covered.

### A3-05 [P1/S] Cooperative cancellation and network resilience [O20, O26 + NEW]
**Paths:** `SRC/ai/chat/provider/{GeminiProvider,GroqProvider,OpenRouterProvider,TavilySearchClient,AIProviderRouter}.kt`, `SRC/ai/chat/voice/{GeminiTtsClient,GroqTtsClient,AiTts,AiVoicePlayer}.kt`, `SRC/data/repository/AIServiceRepository.kt`, `SRC/sync/{SyncRepository,LeadSyncMutationCoordinator}.kt`, `SRC/sync/remote/FirestoreSyncDataSource.kt`, `SRC/voice/android/VoiceAppController.kt`.
- [ ] Make OkHttp calls cooperatively cancellable using `Call.cancel()` on coroutine cancellation, close response bodies/streams reliably; `withContext(IO)` alone doesn't interrupt blocking call. Use `suspendCancellableCoroutine`/callback or safe job cancellation registration; avoid double resume; cancellation during streaming stops socket/reader; no stale token UI emission. Preserve timeout/backoff and typed errors.
- [ ] Rethrow `CancellationException` before broad exception handling, don't catch `Error` as retryable app issue. Apply to nested snapshot/search catches, sync push/pull, worker and TTS, not only outer function. Ensure mutex unlock/claim recovery in finally, don't clear error state on cancellation. Firebase task cancellation may not cancel server commit; treat uncertain mutation as idempotent retry, not rollback guarantee.
- [ ] Create small shared OkHttp client holder (proposed `SRC/data/network/HttpClientProvider.kt`); reuse dispatcher/pool with appropriately configured derived clients for streaming, probe, TTS and Tavily, not one inadequate timeout for all. Tune streaming inactivity timeout above current ~15s based on testing; set overall bounds, cancellation and provider retry limits. No body logging of private content. Defer full SSE refactor to C unless required for correctness.
**Acceptance:** cancel send/retry/TTS/search/sync, account switch, background/worker stop, HTTP 401/403/429/5xx, stalled stream, disconnect, partial SSE, timeout/fallback; no leaked sockets or stale writes, no sensitive logs.

### A3-06 [P1/S] UTC timestamps and fresh call statistics [O18]
**Paths:** `SRC/ui/viewmodel/CRMViewModel.kt` (`refreshCallStats` ~1207, `buildCrmSnapshot` ~1255, `currentIsoUtcCallStamp` ~2184), `SRC/data/database/CallLogDao.kt`.
- [ ] All ISO formats with literal `'Z'` use `TimeZone.getTimeZone("UTC")`, Locale.US and strict parsing. Audit other ISO format paths, including call creation and summaries. Don't interpret legacy wrongly labelled timestamps blindly; define compatibility strategy, avoid bulk rewrite without evidence.
- [ ] Make snapshot suspend/await fresh owner-scoped call stats or query transactionally; current `refreshCallStats()` then immediate flow read can be stale. Aggregate windows defined explicitly (rolling 7 days vs calendar week), keep reminder calendar local. Integrate privacy gate A1-04.
**Acceptance:** same instant on IST/UTC/other zones, midnight, invalid legacy dates, immediate newly logged call reflected correctly; no previous owner stats.

### A3-07 [P1/S] Authentication and navigation correctness [O20]
**Paths:** `SRC/ui/viewmodel/AuthViewModel.kt` (~292), `SRC/MainActivity.kt` (`profile/{leadId}`, `edit_lead/{leadId}`), `SRC/ui/screens/AuthScreens.kt`, settings profile UI.
- [x] Replace deprecated `user.updateEmail(newEmail)` with `verifyBeforeUpdateEmail(newEmail)`; UI tells user verification email sent, not email changed. Handle recent-login requirements, invalid/duplicate email, verification/reload and provider-specific limitations. Only show updated email after confirmed change; account switch guarded. Test Google/password sign-in and change email. No OAuth/Firebase config changes per scope.
- [x] Distinguish loading vs not found for lead dialog; after confirmed missing/unauthorized lead, safe popBackStack once (effect keyed to route/lead), no blank dialog or navigation loop. Verify app deep link/intent ownership and deleted/archived target handling.
**Acceptance:** verification pending/success/failure UI truthful; missing/deleted lead route returns safe screen; no wrong-account lead rendered.

**A3 exit:** stable chat and voice/action routes, valid parsing, quota, cancellation and truthful UI; if AI excluded from first release these fixes can be completed before enabling it, never leave unsafe paths reachable.

## 8. Batch A4 — P1 reminders reports and Android runtime

### A4-01 [P1/S] Recurring alarms, time validation and process recovery [O17]
**Paths:** `SRC/audio/{AlarmReceiver,ReminderScheduler,AlarmService,BootReceiver,AlarmActions,AlarmSoundResolver}.kt`, `SRC/ui/viewmodel/CRMViewModel.kt`, `app/src/main/AndroidManifest.xml`.
- [x] On recurring dismiss, roll forward in bounded loop or equivalent safe calendar arithmetic until next valid future occurrence; consistent with scheduler. Handle daily/weekly/monthly, month-end/leap days, DST, overdue by long periods, invalid dates, clock/timezone changes. Avoid immediate past-trigger repeat loops. Decide reminder state after dismiss/snooze/complete; no duplicate trigger.
- [x] All reminder date/time parsing strict (`isLenient=false`, check full input consumption). Preserve local time and valid repeats. Ensure PendingIntent owner+lead identity stable and non-colliding; cancel only matching alarm; verify guest ownership and account-switch behavior. PendingIntent mutability minimum required.
- [x] Use `SupervisorJob` for independent service/receiver work, structured coroutine scope, cancel service scope and release media resources on `onDestroy`. BroadcastReceiver `goAsync` completion in finally within platform time limits; no orphan long-lived jobs. BootReceiver handles actual action and direct-boot/credential-encrypted DB availability; defer locked-boot DB read until unlocked if necessary, avoid duplicate schedule and verify current owner. Test platform restrictions.
- [x] Check `canScheduleExactAlarms`, request special access only in user-triggered reminder context where needed, provide inexact/clear degraded fallback if denied or revoked. Handle notification permission, channel disabled, Doze, process death, reboot and Android foreground-service start restrictions. No aggressive permission workaround; don't add `USE_EXACT_ALARM` or full-screen intent unless legitimately eligible and approved.
**Acceptance:** repeat after long overdue dismiss, snooze, complete, cancel, timezone/clock change, reboot/unlock, app killed, two accounts same lead ID, permission denied all tested on device/emulator. No old owner's alarm/notification appears after switch.

### A4-02 [P1/S] MediaPlayer lifecycle and custom audio safety [O17]
**Paths:** `SRC/audio/ReminderScheduler.kt`, `SRC/audio/AlarmService.kt`, `SRC/audio/AlarmSynthesizer.kt`, `SRC/ui/viewmodel/CRMViewModel.kt` (`registerCustomAudioFile` ~2360).
- [x] Release partially initialized MediaPlayer on asset playback failure before fallback to `AlarmSynthesizer`; stop/release on cancellation, service destroy and completion. Avoid multiple alarm players. Replace deprecated `setAudioStreamType(STREAM_MUSIC)` with `AudioAttributes` appropriate for alarm (`USAGE_ALARM`); preserve volume and user setting behavior. Respect system audio focus/notification controls as appropriate.
- [x] Validate content URI input stream nonnull, MIME type and actual decodable audio, enforce bounded byte size while copying (metadata can lie), duration if applicable; handle unknown size safely. Copy into private same-directory temp file, verify usable, atomically replace only after success (API-compatible atomic rename/rollback); preserve prior file on null stream, failure, permission revoke, oversize or invalid audio. Delete temp leftovers, no zero-byte truncation. No blanket storage access.
**Acceptance:** broken asset falls back exactly once; stop releases resources; null/oversize/non-audio/failing stream leaves existing audio unchanged; valid file survives restart; alarm audio appropriate on API 24 and modern Android.

### A4-03 [P1/S] PDF report correctness and privacy [O19, O5]
**Paths:** `SRC/pdf/PdfGenerator.kt` (~103,170,231,277–281), `SRC/ui/screens/ReportsTab.kt`, `RES/xml/file_paths.xml`.
- [x] Derive single active, non-archived, non-draft list for headers and all tables (UI already filters active leads in one path; generator itself must enforce contract). If archived reporting intentional, make separate explicit mode and clearly labelled counts, not accidental inclusion.
- [x] Parse `lead.diseases` using `org.json.JSONArray` with safe legacy fallback; handle escaped commas/quotes, empty/malformed JSON and `otherDisease` according to existing display rules. Never accidentally reveal excluded fields.
- [x] `PdfDocument.close()` in try/finally; finish opened pages on normal path; write via temp file/rename, close streams on exception. Render explicit empty-state instead of blank table, test page breaks, long text, mixed languages/fonts/RTL and counts. Generate off UI thread, no huge unbounded work, show progress and actual failure. Use A1-08 secure reports path and unique names.
**Acceptance:** empty/all draft/all archived, active mix, malformed diseases JSON, long multi-page report, Unicode Hindi/Tamil/Urdu, concurrent export, write failure no partial file leak; release share works.

### A4-04 [P1/S] Save/share backup and report storage correctness [O20 + NEW]
**Paths:** `SRC/ui/screens/settings/SettingsComponents.kt` (`saveBackupToDownloads` ~255–272), `SRC/ui/screens/ReportsTab.kt` (~479–498), `SRC/ui/screens/SettingsTab.kt`, `SRC/pdf/PdfGenerator.kt`.
- [x] MediaStore: create pending row, write/close successfully, mark `IS_PENDING=0`; if open/output/write/update fails, delete inserted row; don't return success with null/empty stream. For pre-29 use supported Storage Access Framework/user-selected destination or app-private path + FileProvider; avoid external `Uri.fromFile`. Existing maxSdk28 storage permissions only when needed for retained legacy flow. Audit every external URI use including reports, not backup only.
- [x] Show truthful async save progress/error, avoid blocked UI; grant read access only; preserve explicit user action to share/export. No empty export mislabeled success, don't leave broken downloads.
**Acceptance:** failed MediaStore insertion/write cleans row; save/open/share on API 24, 28, 29+ and latest; permission denied clean; cache provider denies arbitrary files.

### A4-05 [P1/S] Localization, accessibility and permission UX [O17 + NEW]
**Paths:** `SRC/audio/AlarmService.kt`, `SRC/ui/screens/settings/SettingsApiKeysScreen.kt`, `SRC/MainActivity.kt` (`ChangelogDialog`), `RES/values/strings.xml`, `RES/values-hi/strings.xml`, `RES/values-ta/strings.xml`, `RES/values-ur/strings.xml`, `SRC/ui/screens/{AIScreen,SettingsTab,LeadFormDialog,ClientProfileDialog,ReportsTab}.kt`.
- [x] Move hardcoded CRM/reminder strings ("Dismiss", "Snooze (5m)", "Complete", notification channel title/description and ChangelogDialog) into resources. Agent Mode dialog/AI reporting strings are post-launch readiness only; include current privacy/error strings and correction to false grace-period text (A5-03). Preserve translation keys/placeholders and language packs, Urdu RTL. Use resource-backed strings for all touched paths; do not trigger huge unrelated rewrite.
- [x] Test TalkBack/content descriptions on icon-only actions, focus order, error announcement, 48dp touch targets where practical, contrast, large font and display size, landscape/tablet where supported, keyboard/IME handling and RTL. Fix launch/login/critical action blockers before production access; cosmetic coverage may continue after release. No unlabeled destructive buttons.
- [x] No AI microphone permission in the non-AI release. If AI voice is explicitly re-enabled post-launch, microphone use must be intentional, handle denial/revocation and missing recognition, release on stop/background and disclose external speech processing. Typed CRM remains usable; no unnecessary permissions requested upfront.
**Acceptance:** four locales no crashes or missing resource formatting, TalkBack can add/edit/save lead and delete account; notification denial remains usable. AI action confirmation/reporting and microphone UX are post-launch readiness only.

**A4 exit:** core alarm, backup, reporting, navigation and permission workflows pass real-device smoke and regression; no user data loss or privacy exposure.

## 9. Batch A5 — Google Play policy compliance

This is the missing production batch in original 23-item plan. Policy items apply to features actually present in the distributed build; if feature disabled, verify inaccessible end-to-end and update declarations/store listing. Do not hide an unsafe feature merely from reviewer or bypass policy by gating UI alone.

### A5-01 [P0/S+V] Public and in-app Privacy Policy, Terms and consent
**Paths:** `RES/values*/strings.xml`, `SRC/ui/screens/settings/SettingsLegalScreens.kt`, `SRC/ui/screens/SettingsTab.kt`, `SRC/ui/screens/settings/SettingsApiKeysScreen.kt`, proposed public HTTPS policy site (owner-hosted).
- [ ] Current release uses Firebase Auth/Firestore and optional cloud backup/sync; AI providers, speech recognition, cloud TTS and AI reports are disabled. Disclose that stored AI chat and encrypted per-account BYOK credentials are preserved without use; no AI requests/background processing. Describe CRM names, mobile, sensitive customer-provided health-condition information (CRM recordkeeping only), reminders, notes, identifiers, account info, call outcomes and manual call history; local-only drafts and export risks must be truthful. Verify final SDKs and data flows; do not claim no data collection/sharing or encryption-at-rest without evidence. See [release disclosure draft](docs2/RELEASE_NON_AI_DISCLOSURES.md).
- [ ] Publish public, active, accessible non-geofenced non-editable privacy web page (not a PDF), app/developer name matches Play listing, contact and actual retention/deletion, sharing/security and consent choices. In-app link and current local text match public version; date/version update. Do not claim no sharing, no collection or encryption-at-rest unless proven. Terms clarify strictly business CRM/productivity use; health-condition information is customer-provided CRM recordkeeping only, not a wellness/medical product. State no diagnosis/treatment, strict AI boundaries, external sharing risk and referral to qualified healthcare professionals where applicable.
- [ ] Prominent in-app disclosure and affirmative consent where sensitive access/sharing is outside reasonable user expectation; before first relevant permission/transfer, clear separate text, optional controls, no preselected consent. Policy page alone not sufficient for any active sensitive sharing. The AI-specific A1-04 minimization/AI consent is post-launch readiness; no AI sharing occurs in this release.
**Acceptance:** real public URL verified without login, in-app links work, all locales accurate, data-flow inventory reviewed against signed release/network tests. Owner approves legal/business specifics; this plan is not legal certification. References R2, R3, R6, R7.

### A5-02 [POST-LAUNCH AI READINESS] AI-generated content safety and in-app reporting
**Paths:** `SRC/ui/screens/AIScreen.kt`, `SRC/ai/chat/repository/AIChatRepository.kt`, `SRC/ai/chat/viewmodel/AIChatViewModel.kt`, `SRC/ai/chat/provider/*`, `SRC/voice/android/VoiceAppController.kt`, proposed NEW AI reporting component/repository and approved backend/report intake.
- [ ] If AI released, prevent restricted content generation using appropriate provider safety settings plus app safeguards; consider input/output moderation and safe streaming design so restricted content not shown or spoken before safety checks. Cover all providers, fallback, custom keys, search, voice and action flows. Do not rely solely on system prompt. Apply the owner-approved non-medical boundaries from A0: no diagnosis, medication/supplement/treatment recommendations or changes to prescribed medication, personalized treatment plans, or cure/treatment claims for natural products/foods; general educational lifestyle/nutrition information is allowed, and medical or condition-specific dietary questions must be referred to qualified healthcare professionals. Apply to all providers, voice/TTS, search and actions; include emergency disclaimers where relevant. Test representative restricted categories using safe synthetic fixtures, not store actual sensitive abuse material.
- [ ] Add accessible Report/Flag action for AI responses (including voice-generated responses shown in chat). In-app reporting form, reason categories + optional detail, preview/minimize report payload, explicit submission consent; report goes to actual developer-operated intake without leaving app. Never automatically include full CRM context or API key. Capture minimal message/report ID, necessary response excerpt, provider/model/app version and selected reason; redact personal health/customer data where possible. Secure authenticated/guest reporting path as supported, rate limits, no public read, retention/deletion controls and clear error/retry. Need approved backend/endpoint if absent.
- [ ] Establish developer process to receive, review and act on feedback/moderation reports; test end-to-end submission delivery and reviewer access. Not just a button, email chooser or fake success. Update policy and Data Safety for report data. If not implemented, owner-approved AI-disabled release until policy-compliant update; verify all entry points.
**Acceptance:** safe test report reaches real authorized intake; failure state honest; reporting usable without external app; restricted output and injection tests pass. Reference R4.

### A5-03 [P0/S+V] Account deletion and retention truthfulness [O12 verification; scoped fixes]
**Paths:** `SRC/account/{AccountDeletionCoordinator,FirebaseAccountDeletionSupport}.kt`, `SRC/ui/viewmodel/AuthViewModel.kt`, `SRC/ui/screens/SettingsTab.kt`, `SRC/ui/screens/settings/{SettingsAccountDataScreen,SettingsLegalScreens}.kt`, `RES/values*/strings.xml`, approved public deletion URL.
**Evidence:** coordinator performs remote cleanup, local cleanup and auth deletion; separate Settings strings promise seven-day grace/permanent deletion after seven days. Verify reachable UI and actual backend behavior; do not promise scheduled deletion if immediate deletion is what code does.
- [ ] Verify in-app account deletion path easy to locate for supported password/Google accounts; recent reauth, cancellation, offline, partial cleanup, retry, other account safety, synced/unsynced data, AI chat/call logs/keys/consent/cache/reminders associated with owner, sync worker stop. Verify deletion of all associated data (except clearly disclosed legitimate retention) and authentication identity; no recreation via pending sync or backup. Distinguish logout, delete local data, cloud backup deletion and full account deletion. Account deletion must not just deactivate.
- [ ] Publish public web resource (app/developer clearly named) allowing account deletion request outside app, with practical identity verification and support processing; link in Play Console. Don't require reinstall/login into app just to request. Define response/retention process; avoid collecting unnecessary passwords/PII. Test web request actually handled by authorized owner. Review providers' retention obligations and honest wording about exported files outside control.
- [ ] Correct stale seven-day grace UI and policy text in all languages to real behavior; if owner genuinely wants delayed deletion, needs approved backend/lifecycle redesign and real processing. No fake grace period. If current deletion is incomplete, P0 BLOCKER; request explicit permission to expand O12 or disable account creation/cloud features entirely in approved build (still address existing users). Never ignore blocker because excluded.
**Acceptance:** test accounts deleted in app and web workflow, remote/local/auth verification, partial failure recovery documented, support/public URL verified. Reference R2, R5.

### A5-04 [P0/V] Accurate Data Safety form and data inventory
**Paths/surfaces:** Play Console → App content → Data safety; release merged manifest, resolved SDK list, `SRC/data/`, `SRC/ai/`, `SRC/sync/`, account/deletion/export and voice code; proposed `docs2/PRODUCTION_DATA_INVENTORY.md` (NEW if approved).
- [ ] Create inventory table for each data category, source, purpose, required/optional, sent off-device, receiver, retention/deletion, security, user control, applicable collection/sharing/ephemeral processing definition. Assess name/email/user ID, phone, customer-provided health-condition information (sensitive CRM recordkeeping, not a wellness/medical product), notes, app interactions, chat, audio, device identifiers, diagnostics, report submissions and call outcomes. No native call log access found in main Manifest; verify merged release and manual call history semantics. Check Firebase SDK and every included dependency; don't assume no analytics/ads without verifying final artifact.
- [ ] Fill Data Safety based on actual Play definitions and all distributed variants/providers; off-device data may need declaration even if processed ephemerally; evaluate service-provider exceptions and user-initiated sharing correctly, not automatically 'no sharing'. Verify HTTPS and deletion answers; don't mark a feature optional if actual default sends data without control. Update whenever release changes.
- [ ] Complete data deletion questions, public URLs, policy and support contact consistent. Owner signs off; no automatic submission.
**Acceptance:** data inventory and form match tested release, policy and provider terms; no unsupported statements; screenshot/record of draft submission answers. References R2, R3.

### A5-05 [P0/V] Health apps declaration, audience and claims
**Paths/surfaces:** Play Console → App content → Health apps, Target audience, Content rating, Ads; `SRC/data/database/LeadEntity.kt`, AI prompts, legal resources and report screens, store listing.
- [ ] All developers complete the Health apps declaration. The owner confirmed strictly business CRM/productivity, not a wellness, medical or healthcare application; existing health-condition/disease fields are customer-provided CRM recordkeeping only. Accurately declare actual shipped features/data and consult current Console guidance; do not blindly claim no health data or market it as a health/medical product. Remove unsupported diagnosis/treatment/medical claims, disclose strict limits and referral to qualified healthcare professionals. Do not introduce regulated medical functionality without explicit owner approval and separate compliance review; a disclaimer alone is not sufficient. Reference R6.
- [ ] Declare real intended target audience and age groups (professional/business productivity is current stated intent; owner confirms actual). Complete IARC content rating and ads declaration honestly. Verify no ad SDK/tracking in release before selecting no ads. No fabricated child-safety/medical certifications. Meet Families requirements if target includes children; don't select arbitrary ages for approval.
- [ ] Complete any AI-related declarations actually shown in Console and required regional/business/trader verification forms; don't assume a universal separate AI questionnaire exists. If app has monetization/subscriptions in future, re-evaluate Play Billing and user disclosures before introducing.
**Acceptance:** every applicable form complete, owner-reviewed, listing aligns with actual release behavior, no misleading health claims.

### A5-06 [P0/P1/V] Permissions, foreground service and platform policy
**Paths:** `app/src/main/AndroidManifest.xml`, final merged manifest, `SRC/audio/*`, `SRC/MainActivity.kt`, `SRC/ai/chat/voice/VoiceInputHelper.kt`, `SRC/voice/android/VoiceAppController.kt`, Play Console FGS declaration.
- [ ] Audit actual requested permissions: INTERNET, ACCESS_NETWORK_STATE, MODIFY_AUDIO_SETTINGS, VIBRATE, WAKE_LOCK, RECEIVE_BOOT_COMPLETED, SCHEDULE_EXACT_ALARM, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS, RECORD_AUDIO and old storage maxSdk28. Remove truly unnecessary ones only after testing. No call log/SMS/full-screen intent/All files permission in reviewed main manifest; verify merged release incl SDKs. Do not add restricted permissions unnecessarily.
- [ ] For target 34+, declare used FGS types in Play Console as required, explain user-visible purpose and provide demonstration video if requested. Validate alarm playback use and service stop; mediaPlayback type must match real legitimate use. Verify background start restrictions and special alarm access, notification/mic flow (A4). SCHEDULE_EXACT_ALARM special access is not same as restricted USE_EXACT_ALARM permission; don't claim identical Play declaration requirement.
- [ ] Review exported MainActivity/BootReceiver and intent validation, no unprotected external actions. Ensure network config cleartext disabled, correct TLS, no trust-all certificates, file provider nonexported and limited grants. Test denied/revoked permissions and optional flows.
**Acceptance:** merged manifest reviewed, FGS/permissions form and video where applicable, release run on required API levels without permission crash. References R8, R9.

### A5-07 [P0/V] Store listing, reviewer access and required artifacts
**Paths/surfaces:** Play Console Main store listing, App access, App content, signing, testing tracks; release assets (`RES/mipmap-*`, actual screenshots, feature graphic).
- [ ] Accurate app title, short description (up to 80 chars), full description (up to 4000 chars), appropriate category/tags, support email and website, public Privacy Policy and deletion links. Avoid keyword stuffing, fake ratings, medical claims, competitor impersonation, unimplemented features, claims AI is unrestricted/free/unlimited if false.
- [ ] App icon 512×512, feature graphic 1024×500, real current-release phone screenshots and other form factors if required; no real customer health data/keys or misleading mockups. Confirm Console current asset specs. Show CRM/notes/reminders/reports and AI only if enabled. Test locale-specific listing as needed.
- [ ] Provide reviewer with stable dedicated synthetic-data account, password/login instructions, instructions for CRM/cloud/backup, and explicitly note AI/voice provider features are disabled; any restricted access or feature setup, language/region limitations. Avoid personal account, real key exposure in listing, OTP that reviewer cannot complete or expired credentials; arrange secure bounded reviewer access consistent with app security. If app genuinely usable without login, explain guest mode and how to review account features. No special review-only policy bypass.
- [ ] Verify developer account identity, contact, distribution countries, free/paid, release notes, Play App Signing, upload key, target API and AAB. Check all App content cards completed or legitimately not applicable. Owner submits forms, not agent automatically.
**Acceptance:** listing checklist and reviewer access tested from fresh device, no privacy leak in screenshots, current AAB matches listing. Reference R7.

### A5-08 [P0/V] API 36, 16 KB compatibility and release artifact audit
**Paths:** `app/build.gradle.kts`, `gradle/libs.versions.toml`, resolved native dependencies, final signed `.aab` and generated APKs, Play Console App bundle explorer/pre-launch report.
- [ ] On review date, official target requirement for new ordinary Android apps/updates API 36; source already targets 36, validate merged release. Recheck if launch date changes. Confirm 64-bit/native architecture and 16 KB page-size compatibility for target 35+ on supported 64-bit devices; inspect actual AAB/native `.so` libraries and ZIP/ELF alignment with Android Studio APK Analyzer/bundletool/official tools. Pure Kotlin app may not package native libs but dependencies may; don't assume compliance from target SDK or AGP alone. Official current guidance mentions update enforcement from Feb 1 2027; use current Console applicable deadline, aim compliant now regardless.
- [ ] Run 16 KB emulator/device with compatibility mode disabled where supported, check `adb shell getconf PAGE_SIZE` returns 16384; run launch, Room, PDF, audio, auth and sync. If native libs absent, record evidence and still smoke test. Resolve incompatible dependency only with approved change and tests. Reference R10.
- [ ] Build release with R8/shrink enabled, test installed minified artifact and Play-generated split delivery/languages. Verify signing, app ID, versionCode, no debug/test resources, no embedded API secrets, no unintended exported components, dependency policy compliance and actual APK permissions.
**Acceptance:** AAB passes Console checks and actual 16 KB test where applicable, release smoke and signing verification; no blocker in pre-launch report. References R10, R11.

**A5 exit:** policy compliance is mandatory before production access application, not postponed until after approval. Every item either PASS with evidence or justified NOT APPLICABLE based on actual shipped features. Unknown mandatory item = BLOCKED.

## 10. Batch A6 — Release tests and production access

### A6-01 [P0/P1] Test suite and clean candidate [O21, O22]
**Paths:** `ITEST/ExampleInstrumentedTest.kt` (~21), `TEST/` existing suite, `app/schemas/`, Gradle build scripts.
- [ ] Fix example instrumented test expected package from `com.example` to `com.lifefreshcrm.pro` for normal configured build. Prefer verify against expected explicit release identity; don't change namespace to satisfy test.
- [ ] Complete critical tests from section 14 alongside A1–A5, not at the end only. Add missing migration pair and chain tests, preserve existing 42 files and update stale assertions deliberately. Test real release minification, signed upgrade from published/closed test version, no data loss.
- [ ] Android Studio/authorized CI commands, with existing wrapper if available; otherwise installed compatible Gradle `gradle` in place of `./gradlew` (Windows `gradlew.bat` if wrapper exists):

```bash
./gradlew :app:assembleDebug :app:assembleRelease :app:bundleRelease
./gradlew :app:test :app:lint
./gradlew :app:connectedCheck
```

- [ ] Use actual configured variant tasks when names differ; execute screenshot/Robolectric tests and inspect outputs, not merely compile. Review lint findings, dependency/security checks, migration schema JSON, app bundle signing, R8 mapping retained privately. Do not blanket suppress lint or skip failing tests. Run tests with synthetic environment; no production API keys.
- [ ] Device matrix: minimum API24; API28/29 storage boundary; API31/33 exact alarm and notification changes; API34+ FGS; API36 and available newer Android; 16 KB device/emulator. Real physical low/midrange device, offline/slow network, background/low memory, process death, rotate, font scale, Urdu RTL. Test with two different synthetic accounts and guest, cold start and upgrade. Track startup, crash, ANR, battery and memory behavior. Failures triaged P0/P1 before release; minor cosmetic P2 only with written owner-approved deferral.

### A6-02 [P0/V] Internal testing and pre-launch report
- [ ] Upload owner-approved signed AAB to internal test track (not production), install through Play where possible to verify signing, split delivery, update and auth; run complete smoke checklist.
- [ ] Review Play Console automated pre-launch report: crashes/ANR, accessibility, security/compatibility issues; provide test credentials where required. Resolve critical failures; record before/after evidence. Use actual tester devices as automated crawler may miss AI/voice/logged-in flows.
- [ ] Verify privacy policy/deletion URL and reviewer access from fresh network/device. Ensure testing data synthetic; testers informed not to input real customer health info until secured.

### A6-03 [P0/V] Closed testing eligibility and real feedback
**Surface:** Play Console → Test and release → Closed testing / Dashboard.
- [ ] Determine whether account is personal and created after 13 November 2023. If applicable: at least 12 testers opted in continuously for at least 14 days at time of application. If testers opt out and back in, continuous requirement applies to their new period. Keep enough genuine testers; optional extra testers for attrition, not fake accounts. Verify actual Console eligibility, account-specific exceptions/requirements and current guidance. Reference R1.
- [ ] Give testers practical tasks: install/update, guest and signed-in flows, add/edit/archive/draft, call history, alarm repeat, backup/PDF sharing, cloud sync across devices, AI consent/report/action confirmation if enabled, language/permission denial, deletion with test account. Ask for real feedback and reproducible issues. Do not require sensitive data, purchase, reviews or ratings.
- [ ] Track tester opt-in continuity and real engagement, device/OS, issues found, fixes and retest results. No fake feedback or fabricated closed testing evidence. If candidate updated during closed test, confirm Console's continuity/eligibility and retest changed flows. Critical fixes before applying even if time window has completed.
- [ ] Apply only when A0–A6 gates pass and Console allows. Answer production access questions honestly: recruitment, actual engagement/features tested, feedback received and changes, app audience/value and readiness rationale. No template answers falsely claiming tasks. Keep evidence in private release notes. Owner explicitly approves and submits production access application.
**Acceptance:** applicable tester count/duration met in Console, genuine feedback/bug fixes documented, all mandatory policy forms and critical gates ready. Production access approval may be denied or additional testing requested; follow actual feedback, don't bypass.

## 11. Batch B — After production access before public launch

Access approval ka matlab app immediately public karna nahi. Is stage mein critical fixes postpone nahi karne hain; agar new blocker mile toh release stop karo.

### B1 [P0] Final release candidate freeze and diff review
- [ ] Confirm approved production access status; compare final candidate commit/AAB to closed-test candidate. Only necessary bug/policy fixes now. If changes significant, run targeted/full regression and additional closed/internal testing as appropriate; no untested broad cleanup, refactor, new AI models or ProGuard changes right before launch.
- [ ] Check current SDK/Play policies again, package/signing, higher versionCode, Data Safety, privacy/deletion links, health/AI disclosures, listing and reviewer login. Confirm Firebase deployed rules, auth release config, reporting/consent/deletion workflows on actual approved release. Production secrets remain outside APK.
- [ ] Archive exact approved source revision, AAB hash, mapping file, generated Room schemas, test results, release notes and support/runbook privately. Secure backup of upload key and recovery details; never distribute key. Verify minified production artifact, update from last test release and real devices.

### B2 [P0/P1] Release submission and rollout readiness
- [ ] Resolve all new Play warnings, review pre-launch report and final acceptance matrix. Select actual distribution countries/price/track and release notes. Owner approves final release submission. Production access approval is not approval to publish without owner consent.
- [ ] Use managed publishing/release controls if available; plan controlled distribution, staged rollout where available (typically updates; don't assume staged rollout for first release). Monitor Android vitals, crash/ANR, user reviews/support, sync errors/conflicts, AI reports, quota/abuse, deletion requests and privacy incidents. Collect only disclosed minimal diagnostics. Assign owner responsible for triage and response.
- [ ] Incident plan: halt staged rollout if supported, disable unsafe feature via approved mechanism if available, prepare higher-version hotfix; cannot generally downgrade users by reuploading lower version. Preserve migration compatibility and user data. For privacy breach, revoke compromised keys/contain access with owner approval and handle notification obligations appropriately. Never delete user records to hide defects.
**Launch gate:** no open P0, no unresolved P1 affecting core/security/policy, real test evidence, owner explicit release sign-off and Google review approval where required.

## 12. Batch C — Post-launch improvements

Do these after stable public release (or earlier only if measured blocker). Each sub-batch tested as normal app update; no mass rewrite. If existing critical bug not yet fixed, return to A gates, don't classify it as cleanup.

### C1 [P1/P2] Monitor and harden real-world reliability
**Paths:** `SRC/sync/`, `SRC/data/database/`, `SRC/ai/`, `SRC/audio/`, Play Console Android vitals and support channel.
- [ ] Review crash/ANR and support trends without private data; prioritize reproducible issues, memory/battery/startup regressions, slow sync, recurring alarms, voice latency. Fix high-impact defects first. Add regression tests for every production bug. Review error classifications and recovery; improve user-visible conflict resolution and sync status/pending/error state if needed.
- [ ] Expand account deletion recovery/audit and lifecycle cleanup only with explicit scope approval (O12). Verify provider retention and reporting moderation operations. Consider server-side durable deletion job if actual current design needs it; no invented grace period. Strengthen credential management/secret rotation and privacy controls over time. Do not create unnecessary analytics SDK.

### C2 [P2/S] Chat history performance and architecture
**Paths:** `SRC/data/database/AIChatDao.kt`, `SessionWithMessages.kt`, `SRC/data/repository/AIChatRepository.kt`, `SRC/ui/viewmodel/CRMViewModel.kt`, `SRC/ui/screens/AIScreen.kt`.
- [ ] After A1-06 owner isolation, load lightweight session list/preview metadata and selected session messages separately; paginate/limit older messages with existing Room queries/Flow, stable ordering/indexes and incremental updates. Don't fetch all message bodies for every history list update. Add benchmark with hundreds of sessions/thousands of synthetic messages, memory and responsiveness. Preserve pinned/archive/search functionality and account isolation.
- [ ] Optimize Room queries/indexes using measured query plan, avoid N+1 and needless full scans. Cache only owner-scoped safe derived data. Preserve conflict/retry behavior and lifecycle.

### C3 [P2/S] Safe network duplication extraction [O26]
**Paths:** `SRC/ai/chat/provider/{GroqProvider,OpenRouterProvider,GeminiProvider,TavilySearchClient}.kt`, `SRC/ai/chat/voice/{GeminiTtsClient,GroqTtsClient}.kt`, `SRC/data/repository/AIServiceRepository.kt`, shared client introduced A3-05.
- [ ] Extract shared OpenAI-compatible SSE parser/client for Groq and OpenRouter, with provider-specific endpoint, headers, models, failure mapping, token handling and cancellation retained. Handle `data:` lines, `[DONE]`, multiple events, comments, partial JSON, EOF and provider differences. Preserve signature/behavior and quota/fallback; no unnecessary dependencies. Reuse OkHttp connection pool and timeout profiles from A3-05; remove duplicate client creation after tests.
- [ ] Regression tests compare streamed output/error/cancellation before and after; no hidden action block bypass or secret logs.

### C4 [P2/S] Small cohesive refactors and optional architecture improvements
**Paths:** `SRC/ui/viewmodel/CRMViewModel.kt` (2799), `SRC/ui/screens/SettingsTab.kt` (3673), `SRC/ui/screens/AIScreen.kt` (2100), `SRC/MainActivity.kt` (1091), `SRC/leads/operation/LeadOperationService.kt`, `SRC/voice/`, `SRC/data/repository/`.
- [ ] Extract small helpers/use cases in order: backup serialization/validation, account-safe lead operations, CRM snapshot builder, reminder scheduling facade, chat action authorization, navigation/permission logic, UI components. Split ViewModels by feature only after stable tests and compiler; don't introduce massive incompatible API changes. Keep UI state single source of truth, immutable states and repository interfaces.
- [ ] AIScreen split chat history, message rendering, voice controls, input and confirmation cards; SettingsTab reuse existing settings screens, reduce duplicate dialogs. MainActivity keep navigation/lifecycle minimal. Introduce lightweight constructor-based/manual dependency injection using existing deps for testability. Hilt/other framework only after explicit dependency approval, measured need and separate migration plan. No forced rewrite of Kotlin/Compose architecture.
- [ ] Improve large text, responsive layouts, accessibility, language coverage, offline errors/empty states and app performance as measured. Preserve existing feature set and behavior; new features after stability, not part of production fixes.

### C5 [P2/P3/S+V] Dead files, assets and dependencies [O25]
**Paths:** `SRC/reminder/AlarmScheduler.kt`, `SRC/config/ReleaseFeatureFlags.kt`, `SRC/ui/screens/SettingsTab.kt` (~3101), `SRC/ui/screens/settings/LanguageSelectionDialog.kt`, `SRC/audio/ReminderScheduler.kt`, `SRC/ai/chat/provider/OpenRouterProvider.kt`, `SRC/sync/remote/RemoteLeadMapper.kt`, `RES/drawable/`, `app/build.gradle.kts`, `gradle/libs.versions.toml`.
- [ ] Confirm zero reachable usages in actual branch before deleting `reminder/AlarmScheduler.kt` and `config/ReleaseFeatureFlags.kt`; inspect reflection, build variants, XML, navigation, tests/docs. Reuse canonical `settings/LanguageSelectionDialog.kt` (compare signatures, locales, tests) instead of duplicate `SettingsTab` implementation. Remove unused locals `showPending`, `isRateLimit`, `isAuthError`, `now` only after compile/lint confirms no semantic need.
- [ ] Verify unused drawable candidates `life_fresh_quicknote.png`, `new_authentication_screen_pro_v2.png`, `splash_screen_pro_v2.png` across resource references, dynamic name usage and variants; remove only confirmed unused, preserve active v3 assets/launcher identity. Measure actual AAB size difference (R8 already shrinks resources).
- [ ] Original third-party plan lists `LifeFresh quicknote pro original/` and `lifefresh-quick-note-pro.zip`; absent from reviewed ZIP. Do NOT delete guessed paths. If actual branch contains these, verify duplicates, preserve source history and owner approval before removal. README mentions differently named old archive; update docs based on actual inventory.
- [ ] Verify no compile/runtime/generated/test references to Retrofit, converter-moshi, logging-interceptor, moshi-kotlin, KSP Moshi codegen; initial Kotlin import scan found no direct imports, not proof of all usage. Remove dependency declarations/unused aliases only after dependency graph and build/test confirmation. No forced dependency upgrades or adding external Maven without approval. Confirm Firebase/OkHttp transitive behavior.
**Acceptance:** clean compile debug/release, all tests, resource/locale/screenshots, no user-visible regression, measured size/maintenance benefit.

### C6 [P2/R] Conservative R8/ProGuard cleanup [O25]
**Path:** `app/proguard-rules.pro`.
- [ ] Review dead rules for `kotlinx.serialization`, `net.zetetic`, `com.example.data.model`, `com.example.data.network` against actual resolved deps/current packages; note proposed new network helper may make old path valid. Narrow overbroad Compose/Firebase/Play Services keeps only if library consumer rules and reflection/serialization requirements proven. Don't remove broad keeps purely for size.
- [ ] Separate PR, minified release installed from Play-like bundle, validate Firebase Auth/Firestore, Room, JSON mapping, AI/TTS, WorkManager, language delivery, reflection and navigation. Keep mapping files for deobfuscation; compare APK/AAB size. Revert isolated patch if release fails.

## 13. Batch D — Documentation and developer experience

### D1 [P1/P2] Required documentation sync [O23]
**Paths:** `README.md`, `docs2/DB_Migration_Policy.md`, `docs2/AI_Status_Baseline_v3.md`, `docs2/AI_Documentation_to_Code_Mapping.md`, `docs2/sprints/`, other `docs2/` Markdown, `app/build.gradle.kts`, `work.md`.
- [ ] Before production access, update essential README setup/version/data-flow/AI restrictions and policy/deletion/reporting instructions, actual migration policy and release runbook. Full historical doc cleanup may follow C.
- [ ] README must reflect the actual Room version/chain and non-AI release flag. Document disabled AI chat/Agent Mode, LEAD_* protocol, VoiceAppController, OpenRouter/Tavily as preserved post-launch source only; do not advertise BYOK setup as public functionality. State exact applicationId/namespace, optional cloud and local-only drafts; any future AI activation requires separate owner approval and readiness gates.
- [ ] Correct README Gradle wrapper note: AGP 9.1.1 requires Gradle 9.3.1 per official table, not 8.14. Wrapper absence and owner-approved build method documented. Do not alter wrapper excluded by O24 without permission. Remove outdated references to nested ZIP/original folder only after confirming actual branch.
- [ ] DB_Migration_Policy: real migration history, actual schema artifacts, testing procedure, rollback limitations, owner-scoped data retention. AI_Status_Baseline_v3: mark AI chat/LEAD_* / voice / OpenRouter / Tavily and reporting as disabled/deferred for public release; distinguish source preservation from availability. Only mark ReleaseFeatureFlags/AlarmScheduler removed once C5 executed and the single release flag has an approved replacement.
- [ ] Fix outdated `/docs/` → `/docs2/` references in actual files (original estimate 18; count verify), stale class/routes `com.example.ui.ai`, `AIHomeScreen`, `AIHistoryScreen` etc in sprint docs; clearly mark historical/speculative design vs implemented features. Remove stale `app/src/testPlanned/` comment if directory absent. Review obsolete root `work.md` from earlier arena branch; archive/delete only if confirmed historical and owner approves, preserve valuable decisions.
- [ ] Check broken relative links and docs-to-code mapping. Avoid deleting all 80 MD files or claiming future roadmap is implemented.

### D2 [P2/P3/E] Engineering documentation and release maintenance
**Proposed NEW files (after approval):** `SECURITY.md`, `CONTRIBUTING.md`, `CHANGELOG.md`, `ARCHITECTURE.md` or canonical `docs2/` equivalents, `docs2/PRODUCTION_RELEASE_RUNBOOK.md` and `docs2/PRODUCTION_DATA_INVENTORY.md`.
- [ ] Security reporting channel, safe credential handling, supported versions, disclosure/incident process; architecture diagrams/data flow (Room → sync outbox → Firestore, AI privacy and action gate), migration and account isolation contracts, threat model and test strategy. Contribution instructions include AGENTS rule and local setup, no real user data. Changelog version-wise bug fixes and policy changes; runbook for AAB/signing/testing/rollback/hotfix, owner approvals.
- [ ] Review unused `firebase-applet-config.json` (README calls legacy), `metadata.json` and scaffold configs; confirm no tooling dependency before owner-approved removal. Never confuse with protected `app/google-services.json`.

### D3 [P2/P3/E] Build reproducibility, CI and static checks (O24 excluded, approval required)
**Paths:** `gradlew`, `gradlew.bat`, `gradle/wrapper/`, `app/build.gradle.kts`, `debug.keystore`, `GenerateRingtonesTask`, proposed `.github/workflows/android-ci.yml`, `.editorconfig`, `config/detekt/`, `.github/pull_request_template.md`.
- [ ] Record missing wrapper/signing as baseline blocker in A0, use approved local tooling now. With explicit scope expansion, generate compatible Gradle 9.3.1 wrapper and verify distribution checksum, standard debug signing or documented owner-provided debug cert (beware OAuth SHA-1; no config changes without approval). Never commit release keystore/password; do not overwrite protected existing debug key.
- [ ] CI PR checks build/lint/unit/Robolectric/migration/screenshot; optional emulator connected tests, no secrets for untrusted PRs; protected release workflow with manual owner authorization. Preserve test reports/mapping/schema artifacts securely. CI optional for first launch if equivalent manual evidence exists; reliable build itself mandatory.
- [ ] `GenerateRingtonesTask` currently writes source assets; with explicit permission move generated output under `build/generated/...`, wire Gradle generated assets source sets and task dependencies reproducibly, preserve bundled sounds and no dirty git tree. No change until O24 approval.
- [ ] `.editorconfig`, existing lint, incremental formatting only touched code; Detekt or other static analyzer only with dependency/plugin approval. Add PR template with regression, privacy, migration, policy and release checks. Dependency verification/update review (avoid blind major upgrades), scheduled audit if owner configures. Documentation setup instructions tested on fresh checkout.
**Acceptance:** approved new tooling reproducible, no secret leak, no changed app identity, tests green. If O24 remains excluded, mark DEFERRED/NOT AUTHORIZED, not completed.

## 14. Complete test and acceptance matrix

All paths below relative to `TEST/` unless specified. Existing tests should be extended rather than duplicated; proposed names describe expected coverage, not confirmed existing filenames. Add focused tests in each implementation batch, full suite at A6/B and every release. Use existing JUnit/Robolectric/coroutine/Compose tooling and injectable fakes; Firebase Emulator or approved staging for real transaction/rules tests. No external dependency without approval. Mock-only tests cannot certify actual Firestore rules, hardware Keystore, Google login, alarms or release behavior.

| Test target / proposed test file | Priority | Required cases / pass criteria |
|---|---|---|
| `data/security/AIQuotaManagerTest.kt`, `AICredentialStorageTest.kt` | P0 | Four keys encrypt/decrypt, legacy plaintext migration, failed/corrupt key, removal, account switch, no plaintext prefs, both backup XML modes, OpenRouter quota, Tavily-only behavior, atomic reservations/reset, real Keystore instrumentation |
| `ai/chat/AIReleaseSecretsTest.kt` | P0 | Empty developer keys in release, no provider fallback to unauthorized billing, no secret URLs/logs, actual signed AAB inspection |
| `ai/chat/AIPrivacyContextTest.kt`, `AIPromptInjectionTest.kt` | P0 | Generic message no CRM, explicit approved minimal context, health fields absent by default, consent denied/revoked, malicious CRM/web text ignored, voice/search/provider fallback privacy, rejected unauthorized action |
| `ai/chat/AIActionExecutionTest.kt` | P0 | Bulk/archive/delete confirmation, ambiguous target, stale/replayed token, wrong owner/session, partial stream never writes, exact-once write, failed DB operation never reports success, correct result card |
| `data/database/MultiAccountIsolationTest.kt`, `ChatSessionPersistenceTest.kt` | P0 | A/B same session/lead/message ID, no cross-read/write/delete, session upsert preserves child messages, explicit deletion cascade, guest and account switch, failed persistence retry |
| `sync/FirestoreConcurrentUpdateTest.kt`, `FirestoreSyncDataSourceTest.kt` | P0 | Transaction race, version conflict, same mutation replay, ambiguous commit, tombstone, auth/network/permission error classification; actual emulator test where applicable |
| `sync/SyncRepositoryTest.kt`, `sync/SyncLocalStoreTest.kt` | P0 | Atomic page/metadata rollback, push error preserved after pull success, 250+ outbox records, batch guard/backoff, deduped malformed/duplicate-mobile conflicts, correct local payload, cancellation and owner switch |
| `sync/DraftSyncIsolationTest.kt`, `LeadSyncMutationCoordinatorTest.kt`, `RemoteLeadMapperTest.kt` | P0 | Local drafts all write paths, promotion, legacy draft handling, full field mapping/hash changes, delimiter collisions, repeat and timestamps, no cloud leak |
| `ui/viewmodel/CloudRestoreTest.kt` | P0 | Deleted/tombstone-only records never resurrect; valid metadata, duplicate/invalid record behavior, auth/error/owner switch and no echo sync |
| `ui/viewmodel/CRMBackupRoundTripTest.kt` | P0 | All fields incl isDraft/timestamps/repeat/call logs, legacy JSON, malformed/oversize, normalized same-file and DB duplicates, blank owner, failed DB save no false success, UI not blocked |
| `ui/viewmodel/GuestDataTransferTest.kt` | P0 | Partial failure rollback, repeated transfer idempotence, guest legacy claim denied, duplicates, ID/call history preservation, draft sync isolation, reminders after commit |
| `data/database/DatabaseMigrationChainTest.kt` | P0 | Every pair 5→6, 6→7, existing 7→8, 8→9, 9→10, 10→11, 11→12, 12→13, 13→14, 14→15, 15→16, 16→17, 17→18, and 18→19 if added; chain from each supported version to current; schema constraints/defaults/indexes and full data preserved; singleton concurrency; real device upgrade |
| `leads/domain/LeadValidatorTest.kt`, `leads/operation/LeadOperationServiceTest.kt` | P1 | Invalid calendar dates/times, mobile normalization/length, complete vs draft, blank/wrong owner, duplicate phone, reminder clear, archive/delete behavior |
| `ai/chat/lead/LeadActionParserTest.kt` | P1 | Balanced nested JSON/escaped braces, fenced examples, malformed/multiple/oversize markers, strict dates/mobile, ordinary prose and hidden action display |
| `ai/chat/AIChatRepositoryTest.kt`, `AIChatViewModelTest.kt` | P1 | Dynamic date, streaming marker boundaries, separate mutation/network job, cancellation, retry persistence, old session result, quota and search gating |
| `ai/chat/provider/TavilySearchClientTest.kt`, `SearchIntentGateTest.kt`, `ProviderCancellationTest.kt` | P1 | No-key/intent/CRM query rejection, synthetic results, timeout/cancel/failure, 401/429/5xx, fragmented SSE, provider fallback, no stale emission; quota before extraction |
| `sync/SyncCancellationTest.kt`, `AutoSyncWorkerTest.kt` | P1 | Worker cancellation, mutex release/in-flight recovery, no wrong owner write, retry state and no false success |
| `audio/AlarmReceiverTest.kt`, `BootReceiverTest.kt`, `ReminderSchedulerTest.kt` | P1 | Repeat roll forward, overdue dismiss, snooze/complete, leap/month-end/DST, reboot and unlock, two owners, exact alarm denied/revoked, notifications denied, invalid dates |
| `audio/CustomAlarmAudioTest.kt` | P1 | Null stream, invalid MIME/content, oversize/unknown size, interrupted write, old file preserved, valid playback, MediaPlayer fallback/release |
| `pdf/PdfGeneratorTest.kt`, `ui/screens/ExportStorageTest.kt` | P1 | Active counts/filter, empty/archived/draft, disease JSON, multilingual/multipage, close on failure, no partial file, unique paths, both PDF/JSON sharing, MediaStore cleanup, content URI grant |
| `ui/viewmodel/CallStatsTimeZoneTest.kt` | P1 | UTC ISO format, IST and other timezone, rolling window and fresh stats, owner isolation |
| `ui/viewmodel/AuthViewModelTest.kt`, `account/AccountDeletionCoordinatorTest.kt` | P0/P1 | Verify-before-email-update result, reauth errors, deletion stages and partial retry, no sync resurrection, public request actually processed, release Google/password sign-in |
| `ui/screens/AIReportingTest.kt`, `AIConsentTest.kt` | P0 | Accessible in-app report, real endpoint success and retry, minimized payload, restricted content handling, disclosure/denial/revocation, AI disabled mode inaccessible |
| `ui/AccessibilityTest.kt`, `LeadManagementE2ETest.kt`, locale tests | P1/P2 | Core add/edit/archive/delete and draft flows, missing navigation target, all four languages, TalkBack and large fonts, keyboard/RTL, screenshot regression |
| `ITEST/ExampleInstrumentedTest.kt` | P1 | Explicit correct app ID, instrumented tests run on device; release sign-in and actual network/config smoke |
| Firebase rules tests (NEW, approved scope) | P0 | Guest unauth denied, A/B all operation isolation, owner field spoofing, invalid writes, legitimate sync and deletion; deployed rule verification separately |
| Release artifact / manual QA | P0 | Merged manifest, API36, 16 KB, signing, R8, no secrets, public URLs, real report/deletion, upgrade, Play test track, pre-launch report and reviewer access |

### Manual end-to-end release checklist

- [ ] Fresh install / upgrade: app launches, no database wipe, data and settings preserved; correct package/version.
- [ ] Guest, email/password, Google sign-in, verify email change, sign-out/switch; no previous user's data/notifications/actions leak.
- [ ] Add/edit/search/filter/archive/restore/delete lead, local drafts/promotion, normalized duplicate detection, manual call log/outcomes and timestamps.
- [ ] Local offline CRUD, reconnect, sync >100 rows, competing two-device update, conflict recovery, permission/network errors and tombstone behavior.
- [ ] Export/import all fields and call logs, invalid backup safe, PDF report count/content, empty report, share/Downloads, no arbitrary cache access.
- [ ] Set reminder, snooze, dismiss, complete, recurring overdue, reboot/unlock, process killed, permission denied, custom audio and notification channels.
- [ ] AI in this release: all entry points inaccessible, zero AI network/background calls, existing stored chat/credentials preserved. Post-launch readiness: consent, minimization, actions, provider/voice/search, quota, streaming and reporting.
- [ ] Account/data deletion in app and public request with test account; verify actual deletion, no stale queued sync resurrection; exports outside app disclosed.
- [ ] Accessibility/translation, slow network, low RAM, large data, background/foreground transitions, screenshot tests, signed minified release, 16 KB and platform versions.
- [ ] All Play Console forms, URLs, assets, reviewer access, signing and release notes accurate; closed testing feedback evidence and pre-launch report reviewed.

## 15. Scope coverage and exclusions

### Coverage crosswalk — all 23 requested original items

| Original item | Master plan location | Priority / stage |
|---|---|---|
| 1 | A1-02 encryption and backup exclusions | P0 pre-access |
| 2 | A1-03 Gemini headers | Post-launch AI readiness |
| 3 | A1-04, A1-05 prompt privacy and confirmation | Post-launch AI readiness |
| 5 | A1-08, A4-03 secure PDF + JSON sharing | P0/P1 pre-access |
| 6 | A2-01 Firestore transaction | P0 pre-access |
| 7 | A2-02 sync reliability/atomicity/dedupe | P0 pre-access |
| 8 | A2-04 cloud restore | P0 pre-access |
| 9 | A2-03, A2-05 drafts/fields/hash | P0 pre-access |
| 10 | A2-05 local backup | P0 pre-access |
| 11 | A2-06 guest migration/legacy ownership | P0 pre-access |
| 13 | A3-01 date/streaming/search quota | Post-launch AI readiness |
| 14 | A3-02 OpenRouter/quota | Post-launch AI readiness |
| 15 | A2-07, A3-03 persistence and mutation jobs | Post-launch AI readiness; stored-data protection applies now |
| 16 | A3-04 robust parser | AI post-launch; CRM domain checks if applicable |
| 17 | A1-09, A4-01, A4-02, A4-05 logs/alarms/audio/localization | P0/P1 pre-access |
| 18 | A3-06 UTC/fresh stats | AI snapshot post-launch; CRM timestamp fixes remain applicable |
| 19 | A4-03 PDF correctness | P1 pre-access |
| 20 | A2-08, A3-04/05/07, A4-04 domain/network/DB | P0/P1 pre-access |
| 21 | A6-01 instrumented test | P1 pre-access |
| 22 | A2-08, A6 and §14 complete tests | P0/P1 alongside patches |
| 23 | D1 documentation (release essentials before access) | P1/P2 mixed |
| 25 | C5/C6 cleanup, dependencies, R8 | P2/P3 post-launch |
| 26 | A3-05 shared HTTP client; C3/C4 refactor | P1/P2 mixed |

### Additional previously identified findings — not lost in consolidation

| Finding | Coverage |
|---|---|
| APK developer API secrets, server rate limits | A1-01, A3-02 |
| Plaintext custom keys, per-account credentials, backup leakage | A1-02 |
| CRM names/mobile/health data automatically shared | A1-04 |
| Prompt injection/action authorization and false success | A1-05, A3-03 |
| Chat relation cross-account risk, REPLACE cascade | A1-06, A2-07 |
| Missing Firebase rules verification | A1-07 |
| Bulk draft sync privacy bypass | A2-03 |
| Coroutine cancellation swallowed | A3-05 |
| Room singleton race, migration/schema gaps | A2-08, §14 |
| Kotlin literal interpolation bug | A3-04 |
| Broad cache path and JSON sharing dependency | A1-08 |
| Stale seven-day deletion claim | A5-03 |
| AI content report feature, privacy/health/Data Safety and all Play requirements | A5, A6, B |
| Chat pagination, oversized classes, optional DI | C2/C4 |
| Docs gaps, wrapper/CI/debug signing/ringtone generation/static checks | A0, D1–D3 |

### Excluded original items — no silent override

| Excluded | Mandatory verification / allowed scope | If blocked |
|---|---|---|
| O4 Firebase Console / OAuth SHA-1 / google-services.json | Read-only check actual deployed rules, release OAuth, project identity and config; no edits | Owner explicitly authorizes separate change/deployment or approved safe feature-disabled release |
| O12 logout/deletion backend and lifecycle redesign | Existing flow tests, truthful legal text, narrow guards consistent with approved changes, required public deletion request | Incomplete deletion or cross-account leakage blocks launch; request scope expansion, not bypass |
| O24 Gradle wrapper / CI / debug.keystore / GenerateRingtonesTask | Build in approved Android Studio/local environment, verify signing, document missing tooling | Obtain separate approval if reproducible build unavailable. D3 remains planned but not authorized |

## 16. Agent handoff and final gates

### Required report after each batch (fill with actual evidence)

```md
## Batch ID / date / branch / base SHA / final SHA
- Scope implemented:
- Files changed (exact paths):
- Findings reproduced (evidence / test):
- Fix rationale and alternative considered:
- New or updated tests:
- Commands actually run / exit codes / results:
- Device/SDK and build variant:
- Unverified external dependencies / blocked tasks:
- Privacy, security and migration impact:
- Backward compatibility / rollback and hotfix strategy:
- Remaining checklist items and next batch:
- User approval required:
- PR status: report actual state/URL; error-fix PRs follow standing approval in root `AGENTS.md`, all other merges require explicit user approval.
```

### Batch A4 evidence report (P1 reminders/reports/Android runtime)

```md
## Batch A4 / 2026-12-16 / branch arena/06aa44bd-lifefreshquicknotepro / base c980511
- Scope implemented: A4-01 (recurring reminders, strict parsing, process recovery) [PR #22];
  A4-02 (MediaPlayer lifecycle, custom audio import) [PR #23];
  A4-03 (PDF report correctness/privacy) [PR #25];
  A4-04 (save/share storage correctness) [PR #26];
  A4-05 (localization, accessibility, permission UX) [PR #27].
  Final sweep: removed redundant isFakeBoldText (explicit BOLD_TYPEFACE retained).
- Files changed (exact paths):
  A4-01: audio/{AlarmReceiver,ReminderScheduler,AlarmService,BootReceiver,AlarmActions,AlarmSoundResolver,ReminderPolicy}.kt, ui/viewmodel/CRMViewModel.kt, AndroidManifest.xml, test audio/ReminderPolicyTest.kt, audio/GuestReminderAlarmOwnershipTest.kt
  A4-02: audio/{AlarmPlayerSupport,CustomAlarmAudioImporter,AlarmSynthesizer,AlarmService,ReminderScheduler}.kt, ui/viewmodel/CRMViewModel.kt, test CustomAudioImportPolicyTest.kt
  A4-03: pdf/PdfGenerator.kt, test PdfGeneratorTest.kt
  A4-04: AndroidManifest.xml (dead maxSdk28 storage permissions removed; exports use MediaStore Q+ / app-private pre-Q + FileProvider; import via SAF)
  A4-05: res/values{,-hi,-ta,-ur}/strings.xml, audio/AlarmService.kt, MainActivity.kt, ui/screens/{SettingsTab,LeadFormDialog,Components}.kt, ui/screens/settings/SettingsApiKeysScreen.kt, data/AppStrings.kt
- Findings reproduced (evidence / test):
  A4-01: roll-forward covers long-overdue anchors, month-end/leap clamping, unknown/invalid repeat rejection (ReminderPolicyTest, pure JVM).
  A4-02: broken-asset fallback exactly once; null/oversize/non-audio/failing stream preserves previous audio; imports atomically replaced (CustomAudioImportPolicyTest + importer rewrite).
  A4-03: malformed legacy diseases arrays sanitized per-token; JSONArray honours escaped commas/quotes; Other-only substitution; archived/draft never included (generator-level reportLeads filter).
  A4-04: MediaStore IS_PENDING flow publishes only counted non-empty writes; row deleted on open/write/publish failure; Robolectric at SDK 28 (SecureExportFilesTest).
  A4-05: no RECORD_AUDIO declared; AI/voice compile-time gated; icon-only actions carry content descriptions; 48dp touch targets; false 7-day grace-period text corrected to truthful text.
- Fix rationale and alternative considered: see per-PR bodies (#22,#23,#24,#25,#26,#27).
- New or updated tests: ReminderPolicyTest (extensive), GuestReminderAlarmOwnershipTest, CustomAudioImportPolicyTest, SecureExportFilesTest, PdfGeneratorTest (+6 cases).
- Commands actually run / exit codes / results: tree-sitter parse of all edited Kotlin (OK; SettingsTab shows two pre-existing hiccups identical to HEAD), XML minidom parse of all 4 strings.xml (OK), xmllint-equivalent manifest parse (OK), git diff --check (clean). Gradle build/tests/lint NOT run (owner-reserved per AGENTS.md); NOT claimed as passing.
- Device/SDK and build variant: NONE — no emulator/device runs performed or observed.
- Unverified external dependencies / blocked tasks: A4 device acceptance (recurring alarm incl. reboot/timezone/Doze, A4-02 custom-audio matrix, A4-03 Unicode/multi-page PDF, A4-04 API 24/28/29+ permission-denied, A4-05 TalkBack flows/4-locale crash-free) UNVERIFIED; requires owner device run. A3-07 live email-change verification also outstanding.
- Privacy, security and migration impact: reports share private dir only via FileProvider (reports/backups/downloads roots); no new permissions; no public storage access anywhere; AI/mic stays disabled (ReleaseFeatureFlags.AI_FEATURES_ENABLED=false); no migrations in A4.
- Backward compatibility / rollback and hotfix strategy: each A4 PR is an isolated merge; rollback = revert the merge commit; no schema/migration changes.
- Remaining checklist items and next batch: A4-exit real-device smoke + regression (owner), then Batch A5 (Google Play policy compliance), Batch A6.
- User approval required: merge of this final sweep PR (explicit, given).
- PR status: #22..#27 MERGED into main (fd624f46 d80edf3 c380e69 c30799b c980511); final sweep PR shown by owner.
```

### Gate tracker (manual; do not tick from plan alone)

| Gate | Must be true | Status |
|---|---|---|
| G0 Baseline | Real branch and build/signing/environment verified | Pending |
| G1 Security | No exposed developer secrets, cross-account leak, unsafe AI action or unconsented sensitive sharing; rules verified if cloud enabled | Pending |
| G2 Data integrity | Sync, backup/restore, drafts, chat and migration regressions pass | Pending |
| G3 Runtime | AI/domain/alarms/PDF/core UX stable, release tests pass | Pending |
| G4 Play policy | All applicable declarations, privacy/deletion URLs, reporting/health/permissions and artifacts verified | Pending |
| G5 Production access | Applicable closed testing, real feedback, pre-launch report, approval application eligible | Pending |
| G6 Access approval | Actual Google Play Console confirms production access | Pending |
| G7 Public release | Final signed release, updated compliance, owner approval, review/rollout readiness | Pending |
| G8 Post-launch | Monitoring and incident handling active, critical regression backlog clear | Pending |

### Definition of done

- [ ] Task is implemented in actual branch, reviewed and tested with evidence; all affected paths updated. Merely writing a plan or compiling code is not completion.
- [ ] P0/P1 core flows and all applicable policy requirements PASS before production access. No unknown security/data loss blocker accepted as cosmetic.
- [ ] Every deferral has reason, impact, owner approval, next milestone; every exclusion respected. If no compiler/environment, stop at verification gate and mark BLOCKED.
- [ ] After access approval, revalidate final release, not just earlier test build. No public release or non-error-fix merge without required explicit user approval; error-fix merges follow the standing approval in root `AGENTS.md`.
- [ ] Post-launch improvements delivered incrementally, no feature regression or destructive migration; documentation reflects real code and current policy.

## 17. Official policy and technical references

Current verification date: 16 December 2026. URLs are public official sources; policies/console screens may change. Recheck just before submission. Source-code findings in this document come from reviewed ZIP; engineering recommendations are proposed fixes, not Google mandates unless policy explicitly requires them.

| Ref | Official reference | Relevant point |
|---|---|---|
| R1 | [App testing requirements for new personal developer accounts](https://support.google.com/googleplay/android-developer/answer/14151465) | Applicable personal accounts after 13 Nov 2023: 12 continuously opted-in testers for at least 14 days; feedback and production access |
| R2 | [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311) | Privacy, disclosure/consent, handling sensitive data, deletion |
| R3 | [Data Safety form](https://support.google.com/googleplay/android-developer/answer/10787469) | Actual collection/sharing and SDKs, ephemeral processing assessment |
| R4 | [AI-generated content policy](https://support.google.com/googleplay/android-developer/answer/13985936) / [AI policy guidance](https://support.google.com/googleplay/android-developer/answer/14094294) | Restricted content prevention and in-app flag/report to developer |
| R5 | [Account deletion requirements](https://support.google.com/googleplay/android-developer/answer/13327111) | In-app and outside-app account deletion request path, associated data |
| R6 | [Health Content and Services](https://support.google.com/googleplay/android-developer/answer/16679511) | Health apps declaration and relevant health-related policy |
| R7 | [Prepare your app for review](https://support.google.com/googleplay/android-developer/answer/9859455) | App content declarations, reviewer access, privacy policy |
| R8 | [Foreground service and full-screen intent requirements](https://support.google.com/googleplay/android-developer/answer/13392821) | FGS types and declarations for applicable Android targets |
| R9 | [Permissions and sensitive information](https://support.google.com/googleplay/android-developer/answer/16558241) | Restricted permissions and legitimate use |
| R10 | [Android 16 KB page sizes](https://developer.android.com/guide/practices/page-sizes) | Compatibility, artifact alignment and device tests |
| R11 | [Target API requirements](https://support.google.com/googleplay/android-developer/answer/11926878) | API36 for ordinary new Android apps and updates as of review |
| R12 | [AGP 9.1.1 release notes](https://developer.android.com/build/releases/agp-9-1-0-release-notes) | Gradle 9.3.1, JDK/SDK compatibility |
| R13 | [Google Play Console](https://play.google.com/console/) / [Developer policy center](https://play.google.com/about/developer-content-policy/) | Actual account status, forms, release track and current policy |
| R14 | [Play Console technical quality requirements](https://support.google.com/googleplay/android-developer/answer/17492799) | Core vitals, app bundle and technical requirements |

---

**Final order:** A0 → A1 (AI disablement + stored-data protections) → A2 (exclude AI-only readiness) → applicable non-AI A3 domain/network → A4 → A5 (exclude AI-only readiness) → A6 → apply for production access → approval → B → public non-AI CRM release → dedicated AI readiness (A1-03–06, A2-07, AI A3, A5-02) → C/D as applicable (essential D1 docs earlier). Test after each sub-batch. If any critical issue appears, return to its gate before moving forward. The original plan review did not change source; this superseding scope separately directs non-AI implementation and verification.

## P0 implementation batch progress — 16 December 2026

- Branch `arena/a29799a4-lifefreshquicknotepro`, clean baseline `88dcbbdad731443e0b649e68223242c362277977`. The checkout contains only `AGENTS.md`, `README.md` and this plan as tracked Markdown; referenced `docs2/` release reports are absent. Baseline `gradle :app:assembleDebug`, `gradle :app:bundleRelease`, `gradle :app:testDebugUnitTest`, `gradle :app:lintDebug`, `./gradlew :app:assembleDebug` and `adb devices` all exited 127 (tooling absent). JDK, SDK, wrapper, signing key and device are unavailable; Android/runtime verification remains BLOCKED.
- A1-01 / AI gate: source checks confirm the single compile-time false flag, hidden CRM navigation/settings entries, guarded routes/direct entry points, provider/voice gates and preserved Room AI entities. Static gate only; signed artifact/network/device checks are NOT VERIFIED. No AI code or tables removed.
- A2-03 / draft privacy (Step 1): centralized local-only policy, targeted quarantine for legacy outbox entries, owner checks, publication dedupe, remote draft/tombstone filtering, and draft-aware guest transfer. New `DraftSyncIsolationTest.kt` plus mapper test update; `git diff --check` and Kotlin tree-sitter syntax PASS (12 files); targeted Gradle tests BLOCKED (exit 127). Remote data was not inspected/deleted; synchronized-to-draft conversion preserves the existing remote record and local draft wins until explicitly published. Firestore atomicity A2-01/A2-02 remains a separate batch.
- A2-04/05/06 (Steps 2–3 code work): versioned owner-bound local backup/import/restore, explicit legacy ownership, guest transfer and call-log reconciliation; cloud restore now reuses validated remote records, skips drafts/tombstones, protects local edits and preserves remote metadata. Secure JSON/PDF share paths, MediaStore/private Downloads fallback and PDF filtering/cleanup are in source. New backup/service/secure-export/call-log/PDF tests were added; runtime/Room/Firebase/device execution remains BLOCKED.
- A5-03 / A1-09 (Steps 4–5 code work): immediate account deletion flow and truthful localized retention copy; owner-scoped credential/cloud/sync status cleanup; debug-only safe diagnostics and Gemini keys moved out of URLs. Existing account-deletion and credential tests were extended; no live Firebase, public deletion URL, rules deployment or Play verification was performed.
- Latest static verification: `git diff --check` PASS; 61 changed/untracked Kotlin files tree-sitter parsed with zero syntax errors; all four locale XML files contain 1,083 unique matching keys and matching positional placeholders; manifest and FileProvider paths parse. Localized cloud UI/status, PDF row continuation, owner-scoped sync status/restore guards, and cancellation/credential cleanup have regression tests, but none were run. Gradle/wrapper/ADB and JDK/SDK remain unavailable; P0 completion is not claimed.
