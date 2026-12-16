# Batch A0 — Baseline aur release decisions

> Historical baseline only. The owner subsequently superseded BYOK-only: the first public release is a non-AI business CRM. AI entry points are disabled across all variants; prior BYOK decisions below are history, not public-release behavior. See [release disclosures](RELEASE_NON_AI_DISCLOSURES.md) and [current privacy scope](A0_Privacy_Policy_Scope.md).

- **Date:** 2026-12-16 (UTC)
- **Branch:** `arena/0acb8560-lifefreshquicknotepro`
- **Arena branch base SHA:** `186970ff5a102eaec824ceb7fd4d825d0e0a2d05`
- **Initial/final HEAD SHA:** `186970ff5a102eaec824ceb7fd4d825d0e0a2d05` (no commit created)
- **Status:** **BLOCKED — baseline inventory aur owner decisions recorded; build/toolchain, Play/signing aur operational verification pending.** A1 start nahi kiya.
- **PR status:** NOT MERGED. A0 completion ke time koi PR create/push/merge/deployment nahi kiya; PR creation/push alag se user ke explicit request par hua.

## Scope implemented

- Root `AGENTS.md` aur nested `LifeFresh quicknote pro original/AGENTS.md` poore padhe; root rules, exact PR authorization aur Hinglish communication follow kiye.
- `LifeFresh_QuickNote_Pro_Master_Fix_Plan.md` poora padha: 690 physical lines (`wc -l`); 691 lines including the final empty split from the reader. Sirf A0 execute kiya; source/config changes nahi kiye.
- Branch, HEAD, worktree aur requested SHA compare kiya. A0 ke specified build/config/README paths aur relevant manifest, XML, Room, signing aur tests ka read-only inventory kiya.
- Baseline commands actually invoke kiye; no toolchain available tha. Owner ke explicit scope instruction ke baad master plan, README aur directly conflicting AI safety/architecture/compliance docs ko documentation-only align kiya. Koi app source/resource, wrapper, keystore, Firebase config, CI, ringtone task, dependency ya application identity change nahi kiya.

## Files changed (exact paths)

- `docs2/A0_Baseline_Report.md` — yeh report (new, untracked; no app source change).
- `docs2/A0_Privacy_Policy_Scope.md` — owner-approved privacy policy scope draft (new, untracked; not published; A5 public/in-app implementation pending).
- `LifeFresh_QuickNote_Pro_Master_Fix_Plan.md` — A0 owner decisions, strict CRM/non-medical scope, A1/A5 privacy and Play requirements aligned.
- `README.md` — owner-approved product/privacy scope, BYOK/per-account/local-draft decisions, historical AI status clarification.
- `docs2/AI_Safety_v1.0.md` — owner scope override and explicit AI non-medical/privacy rules.
- `docs2/AI_Conversation_Rules_v1.0.md` — business CRM framing, sensitive recordkeeping and intentional voice scope; historical clinical wording clarified.
- `docs2/AI_System_v1.0.md` — business CRM architecture framing and historical clinical/wellness claims subordinated to owner scope.
- `docs2/AI_Policy_Engine.md` — healthcare/HIPAA examples clarified as hypothetical, not current product scope or certification.
- `docs2/AI_Compliance_Engine.md` — business CRM compliance framing; healthcare examples not default applicability; master plan A5 gates referenced.
- `docs2/AI_Prompt_Guide_v1.0.md` — owner scope precedence for development prompts; no healthcare certification claim.
- `docs2/AI_Status_Baseline_v3.md` — historical September “pure chatbot” snapshot explicitly distinguished from current owner scope.
- Initial `git status --porcelain=v1 --untracked-files=all`: empty. Initial `git diff --stat 186970ff5a102eaec824ceb7fd4d825d0e0a2d05 HEAD`: empty. Final tracked changes are documentation only; report aur privacy scope draft untracked hain. Koi app source/resource change nahi.

## Findings reproduced (evidence / test)

### Branch aur source revision

- `git branch --show-current` ne Arena branch confirm kiya; `git rev-parse HEAD` aur Arena base SHA exactly match hue. `git worktree list --porcelain` ne ek active worktree confirm kiya; local changes initially nahi the.
- Plan mein separately listed `445c83380b5573f85a53ba23acc45e6944c3be9f` is shallow checkout mein available nahi tha (`git cat-file -e ...`: object missing; `git rev-parse --is-shallow-repository`: `true`). Isliye us SHA se comparison/ancestry claim nahi kiya. Arena branch note ka base exact match hai; koi branch switch, fetch, overwrite ya conflict resolution nahi kiya.
- Plan ke reviewed ZIP ka stated SHA `1f7b27382ac2ee79313ab9d78f5654156f64dccb91023667825bd63482191555` hai; current tracked `lifefresh-quick-note-pro.zip` ka SHA `147ca24368a38fac5baac79709689d258a361758bd53467d7412835f922eea3a` hai. Yeh alag archive/source evidence hai, release artifact nahi; ZIP ka size 3,741,915 bytes hai. Root `app/` ko actual checkout source maana; nested `LifeFresh quicknote pro original/` ko code target nahi banaya.

### Build, SDK aur signing

| Check | Actual evidence |
| --- | --- |
| Gradle 9.3.1 | Installed executable nahi mila; `gradle --version` exit `127`. Wrapper scripts/JAR/properties repo mein absent; no wrapper generated. |
| Java/JDK | `java -version` exit `127`; `javac`/`JAVA_HOME` bhi available nahi mile. JDK 17+ is baseline requirement; installed version verify nahi ho saka. |
| Android SDK 36 minor 1 | `sdkmanager --list_installed` exit `127`; SDK environment vars aur standard SDK paths absent; `local.properties` absent. SDK/platform installation verified nahi. |
| Android Studio/device | `studio`, `studio.sh`, `android-studio` aur `adb` nahi mile; `adb devices` exit `127`; no device/emulator evidence. |
| Config identity | `app/build.gradle.kts`: namespace `com.example`; applicationId `com.lifefreshcrm.pro.inkgql`; minSdk `24`; targetSdk `36`; compileSdk `36` minor `1`; versionCode `2`; versionName `1.0.1`. Koi identity change nahi kiya. |
| Tool versions declared | `gradle/libs.versions.toml`: AGP `9.1.1`; Kotlin `2.2.10`; KSP `2.3.4`; Room `2.7.0`; Firebase BOM `34.12.0`; OkHttp `4.10.0`; Robolectric `4.16.1`; Roborazzi `1.59.0`. Ye declarations hain, resolved dependency graph nahi. |
| Signing config | Root `debug.keystore` absent; custom debug config usi file ko reference karta hai. Default release keystore `lifefresh-quicknote-pro-upload.jks` absent; `KEYSTORE_PATH` unset. Release config tabhi assigned hoti hai jab file exists; owner ke signing env variables unset the (values read/printed nahi kiye). Play App Signing/upload certificate/latest uploaded version unverified. Version `3` available maan kar change nahi kiya. |
| AI build inputs | `.env` absent; `.env.example` mein Gemini/Groq keys blank; environment variables unset. `app/build.gradle.kts` nonempty inputs ko BuildConfig mein inject kar sakta hai. Actual released APK/DEX ya historical key exposure verify nahi hui; koi key value read/printed nahi kiya. |

- README `gradle wrapper --gradle-version 8.14` aur Room schema `v13` dikhata hai; plan ke required Gradle `9.3.1` aur actual `AppDatabase` `v18` se mismatch hai. Yeh documentation mismatch record kiya; unrelated README Gradle/Room mismatch fixes aur wrapper change D1/D3 approval/order ke liye defer hain. A0 mein sirf owner scope documentation edit kiya; in mismatches ko fix nahi kiya.
- `git ls-files` ne tracked wrapper, keystore, `firestore.rules`, `firebase.json`, dependency-scanner config, Gradle verification metadata aur `.github/workflows` absent dikhaye. Ye server-side Firebase rules ke open hone ka proof nahi hai; deployed rules/production project verification owner se chahiye.

### Tests, migrations aur artifacts

- Static inventory: 42 unit/Robolectric Kotlin files aur 315 `@Test` annotations; 1 instrumented Kotlin file aur 1 `@Test` annotation. Ye source inventory hai, executed/passed/failed test counts nahi. A0 mein koi Android test run nahi hua; existing failures unknown hain.
- `app/src/test/java/com/example/data/database/Migration7To8Test.kt` (2 annotations) aur `Migration8To9Test.kt` (1 annotation) present; `MultiAccountIsolationTest.kt` present. `AppDatabase.kt` mein `MIGRATION_5_6` se `MIGRATION_17_18` tak 13 migration pairs registered hain; `version = 18`, `exportSchema = false`, `app/schemas/` absent. Destructive fallback source mein commented/disabled hai; change nahi kiya. Baaki migration pairs/chains aur old-device upgrade unverified.
- Instrumented example statically `com.example` expect karta hai, jabki configured application ID `com.lifefreshcrm.pro.inkgql` hai. A6-01 mein fix planned; abhi change/test result claim nahi.
- `app/build/` absent; merged manifest, debug/release APK, AAB, size, lint report, dependency report aur test XML available nahi. A0 baseline logs neeche listed command attempts ke actual exit codes hain, successful build logs nahi.

### Static manifest, URI, PendingIntent aur dependency checks

- Main manifest: `MainActivity` exported launcher; `BootReceiver` exported with boot/locked-boot intent filters; `AlarmReceiver`, `AlarmService` aur `FileProvider` non-exported. FileProvider `grantUriPermissions=true`; `file_paths.xml` `cache-path path="."` exposes the whole cache scope by configuration (runtime exploit not tested). Sharing ke PDF aur JSON dono consumers hain; planned A1-08 narrowing mein dono preserve karne hain.
- `network_security_config.xml` base config `cleartextTrafficPermitted="false"` aur system trust anchors dikhata hai; merged manifest/network runtime unverified.
- `ReminderScheduler.kt` aur `AlarmService.kt` ke PendingIntent call sites `FLAG_IMMUTABLE` use karte hain, owner/lead/action identifiers request-code aur alarm data mein use hote hain. Mutability flag present hai; ownership collisions, account-switch/guest behavior aur real device runtime abhi unverified. `AlarmService` `setFullScreenIntent` use karta hai; main manifest mein `USE_FULL_SCREEN_INTENT` permission nahi dikh raha. A4/A5 verification planned, yeh A0 runtime finding nahi.
- `SettingsComponents.kt` aur `ReportsTab.kt` legacy/app-specific storage fallbacks mein `Uri.fromFile` return karte hain; external sharing aur API boundary runtime unverified. A4-04 ke liye record kiya; change nahi kiya.
- Version catalog mein 54 library aliases aur 6 plugin aliases declare hain; active/resolved graph, dependency vulnerability aur Play SDK Index verification Gradle aur owner-approved environment ke bina nahi hui. Koi dependency update nahi kiya.
- Firebase config read-only sanitized inventory: project ID `lifefresh-quicknote-pro`; Android clients `com.lifefreshcrm.pro` aur `com.lifefreshcrm.pro.inkgql`. Base package client mein 2 Android OAuth certificate-hash entries, suffix client mein 0 the. Yeh checked-in config evidence hai, not proof of deployed Firebase/Play configuration, release SHA-1 registration ya Google sign-in. Koi key/hash value print nahi kiya; protected config edit nahi kiya.

## Fix rationale and alternative considered

- A0 baseline/decisions ka batch hai: source patch ya dependency/wrapper change unnecessary aur plan ke exclusions ke against hoga. Installed Gradle absent tha, isliye plan ke explicit instruction par stop kiya; local wrapper generate, keystore create, dependency update ya alternate production identity try nahi kiya.
- Android Studio/authorized development machine par existing build scripts ke saath compatible installed Gradle/JDK/SDK use karna next safe path hai. Agar owner approved tooling setup chahiye, wrapper/debug signing O24 permission alag se required hai; production upload key ya passwords chat/Git mein nahi maange.
- Owner ne BYOK-only, per-account credentials aur local-only drafts explicitly select kiye; existing cloud drafts preserve/review, no auto-delete. AI-disabled alternative ab owner approval ke bina choose nahi kiya gaya. Documentation-only alignment A0 mein kiya; runtime/privacy policy implementation A1/A5 ke gates par pending hai.

## Owner decisions received (A0-02)

| Topic | Owner decision / status |
| --- | --- |
| AI release mode | **BYOK-only**; embedded developer keys empty; no developer-paid fallback. |
| Credential scope | **Per-account**; account switch/logout par cross-account key reuse nahi. |
| Drafts | **Local-only**; explicit local backup mein include, never upload. Existing cloud drafts preserve/review; automatic deletion/erasure nahi. |
| Product scope | **Strictly business CRM and productivity**; not wellness, medical, healthcare, diagnosis or treatment. Primary: leads, customer records, follow-ups, reminders, call history, notes and AI-assisted CRM operations. |
| Health-condition data | Customer-provided information for CRM recordkeeping only; sensitive personal information, appropriate privacy/consent/security/access controls required. |
| AI boundaries | Never diagnose; prescribe/recommend medicines, tablets, injections, supplements or medical treatments; recommend starting/stopping/changing prescribed medication; provide personalized treatment plans; or claim natural products/fruits/herbs/foods cure/treat diseases. General educational fruits/vegetables/balanced diets/nutrition/hydration/healthy lifestyle permitted. Medical questions and condition-specific dietary advice → qualified healthcare professionals. No medical/treatment functionality without explicit owner approval. |
| Retention | Data retention policy pending finalization; tombstone/conflict retention still pending. |
| Account deletion | End-to-end verification pending; public deletion-request URL pending verification. |
| Reporting | AI content reporting endpoint pending implementation and verification. |
| Support | `lifefresh101@gmail.com`, subject to operational verification. |
| Other | Free-tier/provider terms, developer identity/public URLs and excluded-scope changes still require verification/approval as applicable. |

Owner ne master plan, application documentation, privacy policy, AI safety rules aur production compliance requirements ko exact scope se align karne ko kaha. Is A0 turn mein documentation alignment kiya; actual public/in-app privacy policy publication/resources aur runtime AI safety implementation A1/A5 mein pending hain. Koi medical/treatment feature introduce nahi kiya.

## New or updated tests

- Koi Android test add/update/run nahi kiya. A0 is verification/decisions batch; static annotations counted only. Initial static inventory helper mein Python 3.11 f-string quoting error aayi (exit `1`), corrected helper rerun hua (exit `0`); yeh Android test failure nahi thi.

## Commands actually run / exit codes / results

| Command/check | Exit | Result |
| --- | --- | --- |
| `git status --short --branch`; `git status --porcelain=v1 --untracked-files=all` | `0` | Correct branch; initial worktree clean. |
| `git rev-parse HEAD`; `git rev-parse --verify 186970ff5a102eaec824ceb7fd4d825d0e0a2d05^{commit}` | `0` | Both exact SHA match. |
| `git rev-parse --is-shallow-repository`; `git worktree list --porcelain` | `0` | Shallow clone; one worktree at repository root. |
| `git diff --stat 186970ff5a102eaec824ceb7fd4d825d0e0a2d05 HEAD` | `0` | No diff at baseline. |
| `git cat-file -e 445c83380b5573f85a53ba23acc45e6944c3be9f^{commit}` | `128` | Requested plan SHA unavailable locally; not compared. |
| `gradle --version` | `127` | `gradle` executable not found. |
| `gradle :app:assembleDebug :app:assembleRelease :app:bundleRelease` | `127` | Not started; no APK/AAB. |
| `gradle :app:test :app:lint` | `127` | Not started; no test/lint results. |
| `gradle :app:connectedCheck` | `127` | Not started; no device tests. |
| `gradle :app:dependencies --configuration releaseRuntimeClasspath` | `127` | Not started; no resolved graph. |
| `java -version`; `sdkmanager --list_installed`; `adb devices` | `127` each | Executables not found. |
| Python static inventory / TOML parsing / sanitized Firebase JSON | `0` after correction | Static file/config counts and non-secret presence only. |
| `sha256sum lifefresh-quick-note-pro.zip`; `git ls-files ...`; `rg -n ...` | `0` | Current ZIP hash, tracked inventory and static source references. |
| `git diff --check`; report/draft whitespace and structural verification | `0` final | Initial `git diff --check` exit `2` due trailing whitespace in modified master header; fixed, rerun passed. Report/draft structure and whitespace verified. No Android build implied. |
| Python documentation scope/link/structure checks | `0` | Owner decisions, strict boundaries, A5 pending status, canonical links and changed-file scope verified; not Android tests. |

## Device/SDK and build variant

- Actual device/emulator/SDK matrix: **not available**. No debug/release variant compiled, installed or tested. Config target `36`; required SDK `36` minor `1`; min `24` is static source only. 16 KB device/emulator and physical smoke unverified.
- Release `isMinifyEnabled=true`, `isShrinkResources=true` configured; R8 artifact, signing and split delivery unverified. No APK/AAB size to report.

## Unverified external dependencies / blocked tasks

- Play Console account type/creation date, identity/contact/device verification, production access, track/testing eligibility, prior uploaded version(s), policy warnings, signing and current Play App Signing status unverified; no console access/evidence supplied. No external calls, submission, deployment ya credential rotation kiya.
- Owner-supplied upload certificate/keystore verification, latest versionCode, release OAuth registration and deployed Firebase rules unverified. Keystore/password/API keys share na karein; owner private verification/certificate fingerprint (if appropriate) ya sanitized evidence de sakta hai.
- Resolved dependency graph, vulnerability/Play SDK Index status, merged manifest, build/lint/tests, real-device smoke aur artifact inspection all BLOCKED by missing toolchain/SDK, not marked pass.

## Privacy, security and migration impact

- No app data, credentials, Firebase config, signing identity, dependencies or database changed. No destructive migration introduced, no cloud writes, no real customer data in tests/logs. Static potential risks above are recorded, not claimed as reproduced runtime exploits.
- Core A0 owner decisions recorded; retention, provider terms, deletion/reporting operations aur Firebase/exclusion scope silently decide nahi kiya. Public/in-app policy text aur runtime safeguards abhi A1/A5 mein pending hain; documentation update ko implementation/compliance pass nahi maana.

## Backward compatibility / rollback and hotfix strategy

- No application change; rollback not needed. Current source/identity/signing/migrations untouched. Future batches app changes ke liye failing regression first, smallest safe patch, targeted/broader tests, real-device smoke aur diff review required. No destructive fallback; no lower version upload ya signing identity replacement.

## Remaining checklist items and next batch

- A0-01 exit: explicitly **BLOCKED** (toolchain/SDK absent); branch/base from Arena verified. Owner signing/Play evidence aur release identity confirmation still pending.
- A0-02: core owner decisions **RECEIVED and documented**; operational verification, free-tier/provider terms, tombstone/conflict retention aur exclusions remain pending. No A1 task executed; next is A1 P0 security/privacy only after A0 blockers/decisions are resolved enough to proceed safely.

## User approval required

1. **Confirmed (no re-approval needed):** BYOK-only, per-account credentials, local-only drafts with existing cloud drafts preserved/reviewed, strict business CRM/productivity and non-medical boundaries. No medical/treatment functionality without explicit owner approval.
2. **Still pending:** free-tier/provider terms; tombstone/conflict retention; data retention policy; account-deletion end-to-end and public URL verification; AI reporting endpoint implementation/verification; developer identity/public URLs; support operational verification. Owner-provided support: `lifefresh101@gmail.com`.
3. Exclusions O4/O12/O24 remain in place: no Firebase/OAuth `google-services.json` edits, deletion lifecycle/backend redesign, wrapper/CI/debug signing/ringtone task changes without separate explicit scope approval. Firebase deployed rules read-only verification remains mandatory; if launch blocked, owner approval ya safe supported alternative chahiye. No automatic push/merge/deployment or production data manipulation.
4. Android Studio/development machine access ya sanitized baseline evidence: Gradle `9.3.1`, JDK `17+`, SDK `36` minor `1`, approved debug signing; Play/upload signing and latest uploaded versionCode verification. Secrets/passwords share na karein.
