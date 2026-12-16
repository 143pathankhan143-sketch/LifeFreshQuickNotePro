# First public release — non-AI CRM disclosures (16 December 2026)

**Status:** Owner-directed release scope and draft for in-app/public policy and Play Console preparation. No public policy URL was supplied or verified; nothing has been published or submitted to Google Play. This is not a certification of Android runtime, account-deletion behavior, Firebase rules or Play compliance.

## Product and listing draft

- **Title:** LifeFresh QuickNote Pro
- **Short description:** Business CRM for leads, follow-up reminders, call history, notes and PDF reports.
- **Full description draft:** Manage business leads and customer records, schedule follow-up reminders, keep call outcomes and notes, and export PDF reports. Optional Firebase sign-in and cloud backup/sync are available for eligible signed-in accounts. Local backups are available; drafts stay local. English, Hindi, Tamil and Urdu are supported. AI chat, Agent Mode, AI voice commands, AI speech, Tavily search and provider settings are not available in this release. This is a business CRM, not a wellness, medical, diagnosis or treatment app. Existing optional health-condition fields are sensitive customer-provided information for CRM recordkeeping only; users must have permission to store third-party information.
- **Do not advertise:** AI, chatbot, Agent Mode, voice AI, AI TTS, Tavily, AI reporting, developer or BYOK provider access, wellness/healthcare services, medical diagnosis or treatment. The disabled source is not a user-facing feature. Reminders and custom audio are separate from AI.

## Data Safety preparation — actual build scope

| Data / surface | Off-device / receiver | Purpose and controls / review needed |
| --- | --- | --- |
| Names, mobile numbers, lead records, notes, call outcomes and reminders | Stored locally; eligible records may go to Google Cloud Firestore when a signed-in non-anonymous user enables Cloud Backup/Automatic Sync; Cloud Restore downloads them | CRM, backup and sync. Automatic Sync off by default; guest cannot use cloud operations. Drafts never uploaded. Owner must verify final merged SDKs, Firestore paths/rules and retention; do not assume “no collection” just because AI is off. |
| Existing optional health-condition fields | Included in eligible CRM records when cloud backup/sync is explicitly used; stored locally otherwise | Sensitive customer-provided CRM recordkeeping only; not a medical product. Do not blindly declare “no health data.” Assess Play’s actual data categories and declaration with owner; third-party consent is the user’s responsibility. |
| Account email, display name (if available), authentication method and account ID | Google Firebase Authentication for optional account login; account identifier is used for cloud scoping | Account management/authentication. Sign-out does not imply account deletion. Guest data remains local. |
| Drafts | Never uploaded; included in explicit local backup | Existing cloud drafts are preserved for owner review; no automatic deletion or upload. Exported backups are user-controlled. |
| Stored AI chat and encrypted BYOK credentials | Existing data/Room tables retained; no AI provider or AI network calls in this release | Not collected/transmitted by active AI features. Credentials and preferences are not deleted or reactivated. Final Data Safety assessment must consider any retained historical data and owner’s retention choices. |
| Prompts, AI voice/audio, Tavily search, AI-generated responses and reporting | No active AI transmission, speech service, AI reporting endpoint or background AI processing | Do not declare AI data sharing as active in this release; do not claim unsupported provider retention/training assurances. No microphone permission for AI. Custom alarm audio is separate. |
| JSON backups and PDF reports | Saved/shared by user through Android to a chosen location/recipient | User-initiated export; external recipient practices are outside app control. No automatic export/upload. |
| SDK/device/network information | Firebase SDK and Android networking may process data; final resolved dependencies and SDK behavior must be verified | Do not claim no analytics, tracking, identifiers or diagnostics without an artifact/dependency review. Play’s collection, sharing and ephemeral processing definitions must be assessed by owner. |

## Play and policy checklist (owner/console verification still required)

- Privacy policy: public active accessible non-geofenced HTTPS URL, not supplied/verified. Public version must match in-app English/Hindi/Tamil/Urdu policy and date. No public publication is claimed.
- Data Safety: complete actual data types, purposes, optionality, sharing/collection, encryption, deletion and SDK assessment from final build; do not mark data optional if sent without consent. No Console answers were submitted.
- Health apps declaration: all developers must complete it as applicable; accurately describe optional sensitive customer-provided CRM fields, without marketing a health/medical product. No declaration has been submitted.
- Account deletion/retention: owner must verify in-app end-to-end and outside-app deletion request, retention and public URL. No invented grace period, deletion SLA or guarantee is claimed here; existing Settings and policy discrepancies require separate verification, not AI disablement.
- Permissions: AI microphone permission removed; reminders still need notifications/exact alarms and foreground media playback for custom audio. Verify final merged manifest and Play FGS declarations. No native call-log permission was added; call history is manually entered CRM data.
- AI content reporting/medical safety, action authorization, minimization, HTTP/provider behavior and AI-specific A3 work are dedicated post-launch AI readiness. Stored-data protections remain applicable; they do not justify enabling AI in this release.
- Support address supplied by owner: `lifefresh101@gmail.com`; operational verification pending.
