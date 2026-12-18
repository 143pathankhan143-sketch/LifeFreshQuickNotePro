# Release Disclosures — LifeFresh QuickNote Pro 1.0.1 (non-AI)

Status: internal draft for Play Console preparation (A5-01/A5-04/A5-07). Owner publishes and approves all public text. Nothing here is a public claim until owner-published. Date: 2026-12-16, base c980511+working tree.

## Release disclosure (what ships in this build)

- AI features (chat, agents, voice, Agent Mode) are **disabled at compile time**; no AI provider, reporting or speech endpoint is reachable from this build. The UI entry points are absent (nav has exactly Dashboard/Leads/Reports/Settings) or disabled.
- Stored AI chat history and encrypted per-account BYOK credentials from earlier use are preserved on-device without use; they are never sent anywhere by this build.
- Anonymous/guest mode is local-only; Google Firebase Authentication for accounts; Cloud Backup/Restore/Automatic Sync is optional, **off by default**, signed-in non-guest only; only CRM leads + the user document sync; drafts never leave the device.
- Firebase Firestore content = customer-entered CRM data (names, mobiles, relation, diseases/health fields, notes, reminder details, status). Disease fields are customer-provided CRM recordkeeping only; the app is not a wellness, medical or healthcare product and provides no diagnosis/treatment.
- No analytics, ads, crash reporting or tracking SDKs. No location, camera, contacts, SMS, call-log access. Export/sharing is user-initiated via system chooser/Downloads.
- Declared permissions only as listed in `AndroidManifest.xml` (see plan A5-06). No legacy storage permissions (removed in A4-04), no microphone permission.

## Data Safety draft answers (must be verified with the signed release; owner signs)

See [PRODUCTION_DATA_INVENTORY.md](PRODUCTION_DATA_INVENTORY.md) for the full table. Short form:

- **Personal info**: name, email, user IDs — collected, account functionality, optional cloud; optional, user-initiated.
- **Health info**: customer-provided disease/health-condition fields — sensitive; CRM recordkeeping; optional; only leaves device with cloud sync toggle ON.
- **App activity**: manual call outcomes/call history — collected, app functionality, **not shared off-device** (local-only); optional.
- **Files and docs**: backups/reports created by the user; shared only via user action; app cannot control copies after sharing.
- **Security practices**: data in transit over TLS; data at rest protected by Android sandbox (no encryption-at-rest claim unless independently verified); data can be deleted in-app; deletion URL to be supplied by owner.
- **Not collected**: location, contacts, SMS/call logs (system), photos/camera, audio (microphone disabled in non-AI release).

## Store listing draft guardrails (A5-07 inputs)

- Title ≤ 30 chars as supported; short description ≤ 80; full ≤ 4000. Business CRM; lead management; reminders; reports; backup.
- **No AI claims** (feature disabled); no health/medical claims; no "works for any business free/unlimited" claims; no fake ratings; no competitor names.
- Screenshots must use synthetic data only (no real customer health info or API keys).
- Reviewer access instructions: synthetic account, no OTP blocker, note guest mode; explicitly state AI/voice disabled.
- Support: lifefresh101@gmail.com; public privacy + deletion URLs must match Console links.

## What this document does NOT do

- It does not submit or fill any Play Console form; owner does, using the inventory doc as evidence.
- It is not a public page; public pages must be non-editable, active, non-geofenced and named after the app/developer.
- It is not legal certification; owner may amend for business/legal requirements (e.g. trader verification forms).
