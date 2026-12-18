# Production Data Inventory — LifeFresh QuickNote Pro (1.0.1, non-AI)

Status: A5-04 draft inventory for Play Console → App content → Data safety. Keep in sync with the signed release artifact. **Owner signs the form; this document is evidence, not legal certification.** Verified against code at base c980511 + working tree (2026-12-16).

Legend: OOD = sent off device; DEC = data collection definition (Play definitions apply at submission time).

| Category (Play) | Source / feature | Examples | Required? | OOD? | Receiver | Retention / deletion | Security | User control |
|---|---|---|---|---|---|---|---|---|
| Name | Lead form | customer names entered by user | Optional (entered) | Only if cloud sync enabled | Google Cloud Firestore | Until user deletes lead or account; local wipe on account deletion | Firebase Auth TLS; Firestore rules not verified by this doc — owner verifies server rules | Per-lead delete; full local/cloud wipe via Account deletion |
| Phone number | Lead form, WhatsApp intent | mobile numbers | Optional | Only if cloud sync enabled; wa.me links are user-initiated browser/app handoff | Google Cloud Firestore; WhatsApp only on explicit user tap | Same as above | TLS in transit; device at rest = OS sandbox | WhatsApp only on tap |
| Health info (Health & fitness) — **sensitive CRM recordkeeping, not a wellness/medical product** | Disease picker / otherDisease field | e.g. Diabetes, other | Optional | Only if cloud sync enabled (leads) | Google Cloud Firestore | Same as above | TLS; Firestore rules owner-verified | Per-lead edit/delete; account deletion wipes |
| Notes / app content | Notes field, reminder notes, coaching | free text | Optional | Only if cloud sync enabled | Google Cloud Firestore | Same as above | TLS | Per-record delete; account deletion |
| App interactions / app activity | App usage inside the app | screens used, language, theme | Stored locally (prefs) | No SDK collects this | none | until uninstall/reset | sandbox | app settings |
| Identifiers (user IDs, account IDs) | Firebase Auth | Firebase uid (not shown in UI) | required for accounts | On sign-in/out operations | Google Firebase Auth | deleted with account (Auth delete) | TLS | account deletion |
| Email | Firebase Auth | sign-in email | required for accounts | Google processing on sign-in | Google Firebase Auth | deleted with account | TLS | account deletion |
| Diagnostics / logs | SafeDiagnostics | redacted debug logs | none shipped as SDK | none (no crash/log SDK) | none | n/a | redaction rules (A1-09) | n/a |
| Call history / app activity (manual) | Call outcome + manual entry | outcome, timestamps, notes | Optional | **Not synced** — local-only in Room | none | deleted with account deletion (callLogDao.deleteForOwner) | sandbox | edit/delete per record |
| Files & docs (user-generated exports) | JSON backup / PDF export / share | backup.json, report.pdf | user-initiated | Only when user shares/saves | none forced; user-chosen app/Downloads | app cannot delete exported copies; staging copies auto-expire (24h) and share copies are cleaned on failure | FileProvider read-grant, isolated roots, no public storage writes | full control via system chooser |
| AI chat history + BYOK keys | preserved, UNUSED (AI disabled) | stored messages, encrypted provider keys | not collected this release | never sent (no provider calls) | none | cleared on account deletion | AES via Android Keystore (A1-02) | account deletion |
| Device or other IDs | none (no ad SDK, no analytics) | — | — | none | — | — | — | — |
| Location | none (dependency commented out) | — | — | none | — | — | — | — |

## Off-device flows actually present (complete list)

1. **Firebase Authentication** — Google sign-in and anonymous sessions; email/uid processed by Google. Required for signed-in features only; guest mode exists without an account (local-only).
2. **Google Cloud Firestore** — only if the user enables cloud features (they are optional, off by default). Uploads: leads documents + user document. Deletion: user document + leads subcollection server-verified delete loop.
3. **Google Play services (sign-in UI delivery)** — account picker for Google sign-in.
4. **User-initiated share exports** — Android chooser; app grants read-only URI permission.
5. **Play Feature Delivery** — language-pack delivery is wired but `REMOTE_MANIFEST_URL == null`; **closed code path**, no network fetch occurs this release.
6. **No** AI, speech, TTS, analytics, ads, crash-reporting, or location network calls in this release (verify network traffic with a capture before submission).

## Service-provider / user-initiated considerations (do NOT answer blindly)

- Firestore = service provider processing on the developer's behalf; still a data flow to disclose honestly.
- Exported files shared by the user = user-initiated sharing to choosing third parties; disclose as such.
- Ephemeral processing: none currently (no on-device-only ephemeral server processing). Do not claim "ephemeral" without Verification.
- Cloud sync off-by-default must be reflected accurately in the form (not marked mandatory/required).

## Deletion / retention questions (must match real behavior)

- In-app deletion: available in Settings → Account data for password/Google accounts; identity reauth required; deletes Firestore user document + leads (server-verified batches of 400), Room leads/call logs/AI chat/sync metadata, reminders + notifications, AI credentials; immediate — **no grace period**; account is signed out and cannot be recreated via pending sync (outbox cleared).
- Outside-app deletion request path: **needs a public web resource** (A5-03) — not yet provided; plan requires owner to publish and link in Console.
- Legacy cloud drafts: preserved for owner review, not auto-erased — disclose.
- Exported files: remain outside app control — disclose; the app/dev cannot recall them.

## Verification steps before Console submission (owner)

- [ ] Merge-manifest audit of the **signed release** (no RECORD_AUDIO, no storage, no SMS/call-log/full-screen intent; exported components sanity).
- [ ] Network capture on release build (airplane mode + sign-in + sync toggle) — confirm only Google endpoints.
- [ ] Firestore security rules review (owner has Firebase access) — read/write owner-scoped only.
- [ ] Confirm no account recovery from server-side backups/restores recreates deleted leads (documented behavior tested).
- [ ] Re-verify every dependency actually ships (`logging-interceptor`, `retrofit` are declared but unused — remove or justify before submission).
- [ ] Owner completes the Data Safety form + signs; record draft answers and date in this file.

## Open items / blockers

- Public deletion-request URL + process (A5-03) — owner action.
- Store listing claims and health-declaration answers (A5-05) — owner decision; app is CRM/productivity, not wellness/medical.
- If any of the above cannot be verified, mark the item BLOCKED rather than assume.
