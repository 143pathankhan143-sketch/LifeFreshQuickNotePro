# A5 Owner Task Pack — LifeFresh QuickNote Pro 1.0.1 (non-AI)

Everything in this file happens **in your browser / on your console / on your device** — I cannot do these. Code-ready inputs (pages, drafts, inventory, this checklist) are already in the repo. Work through in order; each box is one action.

Base: `main` @ 5b413a8 (+ PRs merged per sequence). Signed APK build passes (owner-verified 2026-12-16). App version: 1.0.1, versionCode 2, targetSdk 36, minSdk 24, release minify+shrink ON. AI disabled. No RECORD_AUDIO, no storage permissions, no analytics/ads SDKs.

---

## Step 1 — Host the public policy pages
1. [ ] Create/sign in to a GitHub account you control (or reuse the project repo).
2. [ ] Enable GitHub Pages: repo → **Settings → Pages** → "Deploy from a branch" → select branch `main`, folder `/docs2/public` is NOT selectable; instead copy `privacy.html`, `delete-account.html`, `index.html` into a folder that Pages can serve (e.g. move to `/docs` on a new branch, serve from `/docs`, or a dedicated `gh-pages` branch root).
3. [ ] Open the two public URLs in a private/incognito window: both must return HTTP 200 **without login** and load outside India (no geofencing).
4. [ ] Note the final URLs:
   - PRIVACY_URL: _______________________________
   - DELETE_URL: _______________________________

## Step 2 — Wire URLs in Play Console
1. [ ] **App content → Privacy policy** → paste PRIVACY_URL. Verify it accepts the URL.
2. [ ] **App content → Account deletion** → paste DELETE_URL (this is the "web link" option for account deletion requests).
3. [ ] Keep in-app `legal_release_date` (December 16, 2026) consistent with the public pages; bump both together on any policy edit.

## Step 3 — Live-test the deletion flows (evidence for yourself)
1. [ ] Create a **test account** (not your personal one), add a lead, enable local backup, then Settings → Account data → Delete Account → confirm → reauth → verify: leads gone, auth account gone (sign-in fails), Room cleared.
2. [ ] Send the deletion email flow to yourself; verify you receive the verification email and the process works end-to-end. Screenshot the inbox thread (redact content).
3. [ ] Confirm the SLA promise you can honestly keep (the page says "normally within 30 days" — keep it, or shorten it to what you will actually do).

## Step 4 — Data Safety form (App content → Data safety)
Use `docs2/PRODUCTION_DATA_INVENTORY.md`. Short answers (verify against signed release!):
1. [ ] Data collected: **Name** (account/leads), **Email** (account), **User IDs** (Firebase uid), **Health info** (customer-entered disease fields), **Other app activity** (notes/reminders/call outcomes). **Not collected:** location, contacts, SMS/call logs, photos/camera, audio.
2. [ ] Purposes: **App functionality**; **Account management**. NO analytics/advertising/tracking purposes.
3. [ ] Shared with third parties: **Firebase Auth/Firestore (Google)** for sign-in + optional sync — service-provider processing; disclose honestly, do NOT tick "no data shared" if you rely on Firestore.
4. [ ] Optional: cloud sync is off by default and user-initiated → reflect "optional", not "required".
5. [ ] Security practices: **Data is transmitted over TLS** — true (network security config denies cleartext). **Do NOT claim** at-rest encryption unless you verify it (claim only sandbox isolation).
6. [ ] Deletion questions: in-app delete (Settings → Account data) + DELETE_URL — link DELETE_URL here again if asked for it.
7. [ ] Save, review the preview, and keep a screenshot of the submitted answers (your own record).

## Step 5 — App content declarations
1. [ ] **Health apps declaration** (mandatory for all): app is **not** a health/medical app. Disease fields are customer-entered CRM recordkeeping; the app gives no diagnosis/treatment/advice. Declare the *actual shipped data* (health-condition text) accurately per current Console guidance; do **not** claim "no health data".
2. [ ] **Target audience**: "Business/productivity professionals" (NOT children; do not opt into Families). Age groups: 18+.
3. [ ] **Ads**: No ads — verify no ad SDK ships (there is none; double-check merged deps).
4. [ ] **Content rating** (IARC): answer honestly (utility/business; no violence/sexual/etc.). No false "child-directed" claims.
5. [ ] **Account deletion** requirement: already answered in Step 2/4 — Console now accepts in-app + web URL; both must be real (Steps 1–3).
6. [ ] **Government apps / Financial features / News / COVID-19**: Not applicable for this app.

## Step 6 — Permissions & foreground service (App content → Foreground service declaration)
1. [ ] Declare **FOREGROUND_SERVICE_MEDIA_PLAYBACK** (alarm/reminder audio playback). Purpose: alarm/reminder sound. Be ready to provide a short demo video if Console requests it (screen record of Settings → alarm test → phone rings).
2. [ ] Declare **SCHEDULE_EXACT_ALARM** usage honestly: reminders use it when granted; app has degraded inexact fallback when not granted. This is NOT the restricted USE_EXACT_ALARM permission (do not declare that).
3. [ ] **POST_NOTIFICATIONS**: declared, requested at runtime only in context; app remains usable when denied (reminder sound still plays, notification may not show).
4. [ ] Merged-manifest sanity check on the **signed AAB** (Android Studio → APK/AAB Analyzer): confirm NO RECORD_AUDIO, NO storage permissions, NO SMS/call-log/full-screen intent; exported components are only launcher + declared receivers; FileProvider not exported.

## Step 7 — Store listing (Main store listing)
1. [ ] **Title** (≤30 chars): `LifeFresh QuickNote Pro`
2. [ ] **Short description** (≤80 chars): `Business CRM: leads, follow-ups, reminders, call notes, PDF reports & backups` (≤80 — count before submission)
3. [ ] **Full description** (≤4000 chars) — paste, verify counts, adjust honestly:
```
LifeFresh QuickNote Pro is a business CRM for professionals who manage customer relationships: lead tracking, follow-up reminders, call notes, PDF reports and secure backup — all in one clean, fast app.

WHY LIFEFRESH
• Leads dashboard: active, pending and complete customers at a glance
• Follow-up reminders with loud alarms, snooze and recurring schedules
• Manual call logging: outcomes, timestamps and notes per customer
• Professional PDF reports you can download and share
• Local JSON backup/restore; optional encrypted cloud sync (off by default)
• Works in English, हिन्दी, اردو and தமிழ் — fully localized
• Light and dark themes; clean, premium design

BUILT FOR BUSINESS, NOT CLINICAL USE
LifeFresh is a customer-relationship tool. Disease/health fields are optional notes you choose to keep about customers (CRM recordkeeping only). The app provides no medical or wellness advice and is not a healthcare product.

PRIVACY FIRST
• Works offline for your daily CRM tasks
• Guest mode: use without an account — data stays on your device
• Automatic Cloud Sync is OFF by default; enable it only if you want backup/sync
• AI features are disabled in this release
• Delete your account and data anytime from Settings

Support: lifefresh101@gmail.com
```
4. [ ] **Category**: Business / Productivity (choose in Console; tags sparingly, no keyword stuffing).
5. [ ] **Contact email**: lifefresh101@gmail.com. **Website**: your policy site root (e.g. https://<user>.github.io/lifefresh-policies/). Privacy/deletion URLs as in Steps 1–2.
6. [ ] **Screenshots** (required): real phone screenshots of the CURRENT release with SYNTHETIC data only — Dashboard, Leads list, Lead detail, Reports, Alarm/reminder settings. No real customer disease data, no API keys, no debug chrome. At least 2, up to 8.
7. [ ] **Feature graphic** 1024×500: draft available at `docs2/assets/feature-graphic-1024x500.jpg` (replace with your brand if you want).
8. [ ] **App icon** 512×512: export/scale the app icon from the project (don't design a different one).
9. [ ] **Release notes**: "First release: CRM leads, follow-ups with alarms, call notes, PDF reports, local backup & optional cloud sync. AI disabled."

## Step 8 — Reviewer access (App access)
1. [ ] Create a **dedicated reviewer account** with synthetic data (e.g. 3 demo customers, 1 reminder set for "tomorrow 9 AM", one completed lead).
2. [ ] App access instructions (paste in Console):
```
Guest mode works fully offline without login — use it to review dashboard, leads, reminders, reports and backup/share.
For account features: sign in with the reviewer account below; do not use real data.
Reviewer account: <email> / <password>
Notes: AI/voice features are intentionally disabled in this build. Cloud Sync is off by default (enable in Settings → Cloud Backup if reviewing sync). Alarm test: Settings → Alarm Settings → set a reminder 2 minutes ahead.
```
3. [ ] No OTP/2FA blocks for the reviewer; no expiring credentials; never reuse your personal account.
4. [ ] Do NOT expose real API keys; BYOK screen may be shown but keys are irrelevant in this release.

## Step 9 — Release artifact audit (A5-08; before applying for production access)
1. [ ] Rebuild the signed AAB from a clean `main` (your Termux flow): `build-lifefresh-signed-apk` (or bundle task).
2. [ ] **Target API**: already 36 — keep; Console enforces it for new apps/updates.
3. [ ] **16 KB compatibility**: run on a 16 KB emulator/device with compatibility mode OFF (`adb shell getconf PAGE_SIZE` → 16384) and smoke: launch, Room migration, PDF export, alarm sound, sign-in, manual sync. Pure Kotlin has no native libs; if any dependency ships `.so`, verify alignment via APK Analyzer/bundletool.
4. [ ] **Minified artifact**: install the release (not debug) build; walk the app; confirm no missing-class crashes (R8 rules); verify in-app language switch, reminders, PDF share, account deletion screen all open.
5. [ ] **Play App Signing**: confirm enabled; upload key = this AAB; note certificate SHA/fingerprint; keep `lifefresh-quicknote-pro-upload.jks` backed up (separate from release notes).
6. [ ] **Deobfuscation mapping**: upload R8 mapping (Console uploads prompt) — do not commit the .jks or mapping to this repo.
7. [ ] Pre-launch report from Play (internal track): zero crashes before applying for production access.

## Step 10 — A4 device smoke (do on this signed build)
Alarm ring test (recurring + snooze + complete) · kill app → reboot → alarm still fires · timezone change · custom audio import (valid/invalid/oversize) · PDF download+share (Hindi/Tamil/Urdu sample lead) · backup export→import round trip · Settings→Account deletion on a throwaway account · TalkBack swipe path for: add lead → edit → save → delete. Note results; failures come back to me as errors to fix.

## Step 11 — After everything above passes
**Batch A6**: internal track → closed testing with ≥12 opted-in testers for ≥14 days (personal accounts) → apply for production access with evidence. Only after Google approves: public launch.

---

## Status ledger
- [ ] Step 1 hosting
- [ ] Step 2 Console links
- [ ] Step 3 deletion evidence
- [ ] Step 4 Data safety
- [ ] Step 5 declarations
- [ ] Step 6 FGS/permissions
- [ ] Step 7 listing + graphics
- [ ] Step 8 reviewer access
- [ ] Step 9 artifact audit
- [ ] Step 10 device smoke
- [ ] Step 11 A6

Maintainer: keep this file updated; anything failing or unknown must be marked BLOCKED, not assumed.
