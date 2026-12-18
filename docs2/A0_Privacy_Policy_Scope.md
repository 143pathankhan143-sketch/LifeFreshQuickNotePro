# Privacy Policy Scope — LifeFresh QuickNote Pro (release 1.0.1, non-AI)

Status: scope definition for the public Privacy Policy (A5-01). Not legal advice; owner reviews and approves wording. The in-app policy screen (`SettingsPrivacyScreen`) and the public page must match.

## Facts this release is based on (verified against code, 2026-12-16, base c980511+)

- **AI is disabled at compile time** (`ReleaseFeatureFlags.AI_FEATURES_ENABLED == false`, `BuildConfig.AI_FEATURES_ENABLED = false`). No AI provider, reporting or speech service is called by this release. Stored AI chat history and encrypted per-account BYOK credentials are preserved without use.
- **Data entered by the user**: names, mobile numbers, relation, health-condition/disease fields (optional, customer-provided CRM recordkeeping only), notes, tags/status, follow-up reminders, manual call outcomes and call history. Leads, drafts (local-only), rooms Room DB. Not a wellness/medical/healthcare application; no diagnosis/treatment; consult qualified healthcare professionals.
- **Authentication**: Google Firebase Authentication (anonymous/guest use is local-only; no cloud features for guests). Email, display name (when available), auth method, account identifier.
- **Cloud (optional, off by default)**: Google Cloud Firestore — only when a signed-in, non-anonymous user explicitly enables Cloud Backup/Restore/Automatic Sync. Syncs **leads** (`users/{uid}/leads`) plus the user document. Automatic Sync is off by default. Drafts are never uploaded. No other Firestore collections exist in this release.
- **Local-only data**: Room database (leads incl. diseases, notes, reminders), call history, drafts, AI chat history (preserved, unused), preferences. Room migrations ship with the app.
- **Diagnostics/logs**: `SafeDiagnostics` scrubbed logging only; no analytics or crash-reporting SDK is included. A release smoke check should confirm logcat is free of PII (A1-09 dependent).
- **No** SDKs for: analytics, ads, crash reporting, location (play-services-location commented out), camera, contacts, SMS. `logging-interceptor` and `retrofit` are declared but **unused** in code (release audit flags these for removal review).
- **Permissions**: INTERNET, ACCESS_NETWORK_STATE, MODIFY_AUDIO_SETTINGS, VIBRATE, WAKE_LOCK, RECEIVE_BOOT_COMPLETED, SCHEDULE_EXACT_ALARM, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS. No storage permissions, no RECORD_AUDIO, no call-log/SMS/full-screen-intent.
- **Exports/sharing**: JSON backups and PDF reports via app-private staging + FileProvider (read-grant only, isolated roots `cache/reports`, `cache/backups`, `files/downloads`) or the device Downloads folder (API 29+: MediaStore; pre-29: app-private). Sharing happens only through user-initiated chooser; once shared, the recipient's policy applies.
- **Account deletion** (Settings → Account data): explicit confirmation + identity reauth; deletes Firestore user document and leads, Room data for the owner (leads, call logs, AI chat, sync metadata), cancels reminders/notifications, clears AI credentials, signs out. **No scheduled grace period** — deletion starts after confirmation and verification; it is immediate, not soft/deactivated.
- **Exported files** outside the app cannot be removed by the app or developer; wording must say so.
- **Children**: not directed at children; do not add Families declarations unless an owner decision changes the target audience (A5-05).

## Required public page (owner-hosted, non-geofenced, non-editable, app/developer named)

1. Identity of controller (developer name + contact email lifefresh101@gmail.com).
2. What data (above), why, retention and the real deletion behavior (above).
3. Sharing disclosures: Firebase Auth/Firestore (Google), user-initiated exports; no AI providers in this release; nothing else leaves the device without a user action.
4. Security honesty: sandbox + HTTPS/TLS; no guaranteed absolute security; device/account configuration matters.
5. Consent choices: cloud sync is opt-in and off by default; no pre-checked consent; permissions requested only in context.
6. Policy change process + Last Updated date matching the app (currently December 16, 2026).

## Consent surfaces needed in-app (A5-01 bullet 3, this release)

- First-run/permission disclosures for notifications and exact alarms (already in-context in this release).
- No sensitive sharing outside reasonable expectation occurs in this release; no AI consent flow ships.
- Backup/export actions show size/format and require explicit tap; sharing uses the system chooser.

## Open owner decisions (blockers, not silently decided)

- Public policy/deletion URLs and hosting (GitHub Pages is acceptable); support process for web deletion requests.
- Whether to keep or remove unused dependencies (`logging-interceptor`, `retrofit`) before release (owner-approved only).
- Final store claims and target audience confirmation.
