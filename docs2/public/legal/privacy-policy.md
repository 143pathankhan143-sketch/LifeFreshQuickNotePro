# Privacy Policy — LifeFresh QuickNote Pro

**Application:** LifeFresh QuickNote Pro (Android)
**Application ID:** `com.lifefreshcrm.pro`
**Developer:** LifeFresh Pro (as shown in the inspected in-app About screen; some public project documentation uses “LifeFresh”). The exact legal entity is not verified in the inspected source
**Support / privacy contact (displayed by the app):** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
**Current release:** versionName `1.0.1`, versionCode `4`
**Effective date:** December 16, 2026
**Last updated:** December 16, 2026
**Source verification reference:** `2594b16ec99a5263fd7183a86eca4b06a3eec161`

> This policy describes the Android application and its currently inspected source. It is documentation, not legal advice or a certification of Google Play approval. The developer and legal owner must review and publish the final public text.

## 1. Application information

LifeFresh QuickNote Pro is an Android business CRM and productivity application. It is developed for professionals who manage customer relationships, leads, follow-ups, reminders, notes, call history, reports and backups.

The inspected release:

- is published under application ID `com.lifefreshcrm.pro`;
- uses source namespace `com.example`;
- requires Android API 24 or later and is configured for Android API 36;
- identifies its release as versionName `1.0.1`, versionCode `4`;
- supports English, Hindi, Tamil and Urdu;
- is not a wellness, medical, healthcare, diagnosis or treatment application.

The in-app About screen reads the application version from build configuration. The date used in this policy is intentionally aligned with the in-app legal date string (`December 16, 2026`) and must be updated whenever the policy or release disclosures change.

## 2. Application purpose

LifeFresh QuickNote Pro helps a user:

- create, edit, search, filter, archive, restore and delete lead and customer records;
- record customer contact details, lead status, relationships, notes and follow-up information;
- set reminders and alarms for follow-ups;
- record manual call outcomes and call-history notes;
- create local JSON backups and restore them;
- export PDF reports and share backups or reports through an explicitly selected Android share target;
- optionally use Cloud Backup, Cloud Restore or Automatic Sync for eligible CRM leads;
- keep an app workspace scoped to a signed-in account or a guest workspace on the device.

### Health-related fields are not medical functionality

The app contains optional health-condition, disease or other issue fields that a user can enter as part of a customer record. These fields are sensitive, customer-provided CRM recordkeeping information only.

The app does **not**:

- diagnose a disease or medical condition;
- prescribe or recommend medicines;
- provide treatment plans or clinical guidance;
- act as a medical device or healthcare service;
- replace advice from a qualified healthcare professional.

If medical decisions are involved, users must consult a qualified healthcare professional.

## 3. Personal and sensitive information

The exact information in the app depends on what the user enters. The inspected application can contain the following categories.

### 3.1 Account and identity information

- Email address used to create or sign in to an email/password account.
- Display name entered during email registration or updated in the profile screen.
- Google account email and display information made available through Google Sign-In, when the user chooses Google Sign-In.
- Authentication method: email/password, Google Sign-In or anonymous/guest authentication.
- Firebase account identifier (`uid`), used internally for account isolation, account operations and data deletion. It is not shown as a public identifier in the user interface.
- Authentication state, account provider and whether the user is a registered or anonymous/guest account.
- Sign-in and account-deletion processing data handled by Firebase Authentication.

Passwords submitted by the user are processed by Firebase Authentication for sign-in and re-authentication. The app does not intentionally store the plain password in the Room database or place the password in PDF exports.

### 3.2 Customer and lead information

- Customer or lead names.
- Mobile numbers and manually entered contact details.
- Relationship or other relationship entered by the user.
- Lead status, archived/draft state, timestamps and notes.
- Follow-up details: reminder date, time, note, status and repeat setting.
- Notes and reminders entered by the user.
- Last-call summary stored on the lead record.
- Manual call history: call time, outcome and note.
- Health-condition, disease or other-issue fields entered by the user.
- Other user-entered text and metadata in the lead record.

### 3.3 Sensitive health-related information

Health-condition, disease or other-issue fields may reveal sensitive information about a third party. They are optional and are used strictly as CRM recordkeeping fields. They are not used to generate diagnoses, treatment recommendations or medical advice, and they are not evidence that the user or customer has consented to a particular use outside the app.

Users who enter information about another person must have a lawful basis and any permission required to store and process that person’s information.

### 3.4 Device, sync and backup information

- Random app-generated sync device identifier (not an advertising identifier).
- Local database and workspace identifiers tied to the Firebase account identifier or guest workspace.
- Sync metadata, synchronization state, pending operations, retry state, conflict data and checkpoints.
- Last successful sync, last sync attempt, last error and cloud-restore state.
- Application preferences such as language, theme and reminder settings.
- Random sync device identifier and schema metadata included in eligible cloud lead documents.
- Export and sharing metadata needed to create files and show them in the share chooser.

### 3.5 Files created or selected by the user

- JSON backup files, which can contain names, mobile numbers, relation, disease or issue fields, notes, reminders, timestamps, draft state and call-history entries.
- PDF reports, which can contain active, non-draft, non-archived lead names, mobile numbers, relationships and disease or issue labels.
- Files explicitly selected for import or export by the user.
- Copies saved in device storage, Downloads, MediaStore or another app chosen by the user.

### 3.6 Preserved, unused AI-related data

The source contains AI chat sessions, AI chat messages and encrypted AI credential storage. In the inspected release, AI features are disabled at compile time. Existing data preserved on the device is not actively used to provide an AI feature in this release. The following are retained but not transmitted by the release:

- locally stored AI chat sessions and messages, scoped to the relevant account;
- encrypted per-account provider credentials;
- unused local quota or mode flags associated with AI functionality.

See [Section 12](#12-ai-features-and-existing-ai-data).

### 3.7 Information not declared or not found in the inspected source

The inspected application source does **not** declare permissions for location, camera, contacts, SMS, the phone’s native call log or microphone use in the release manifest. It also does not include advertising, ad-conversion, or third-party analytics SDK integrations in the dependency catalog inspected for this review. This is a source-level finding, not a guarantee for modified builds, side-loaded versions, device system logs or every future release.

## 4. Purpose of data collection and processing

LifeFresh QuickNote Pro processes information for the following purposes.

| Data category | Purpose |
| --- | --- |
| Names, mobile numbers and lead details | Create, display, edit, filter, search, archive and delete customer records; manage relationships and lead status. |
| Relationship and other-issue fields | Store customer-provided context required by the user’s CRM workflow. |
| Health-condition, disease or other-issue fields | Record optional customer-provided information for CRM administration only. This is not used to diagnose, treat or provide medical advice. |
| Notes and reminder information | Support follow-up scheduling, customer history and user-created reminders. |
| Manual call outcomes and call history | Record user-tapped call activity and outcomes. The app does not read the phone’s native call log. |
| Account email, display name and authentication data | Provide registration, sign-in, profile operation, password reset, re-authentication, account switching, logout and account deletion. |
| Sync preferences and sync metadata | Operate optional cloud backup, restore, automatic synchronization, retry, conflict handling and deletion tombstones. |
| Exported JSON/PDF files | Allow the user to back up data or create reports and share them explicitly. |
| Language, theme and alarm preferences | Provide localized interface, appearance and reminder behavior. |
| AI chat and credential stores | Preserve historical/per-account data while the AI feature is disabled; delete account-scoped AI data on verified account deletion. |

The developer does not use this data for advertising, cross-app tracking or the sale of personal information. No legitimate interest, consent or other legal basis can be asserted without considering the specific jurisdiction and organization using the app.

### Third-party customer information

If a user enters information about another person, the user is responsible for:

- having permission or another lawful basis to store and process it;
- providing any required notice to that person;
- entering accurate and non-deceptive information;
- protecting the data from unauthorized recipients;
- complying with applicable privacy, employment, professional, consumer and data-protection laws.

The developer cannot verify whether a user entered information lawfully.

## 5. Local data storage

### 5.1 Room database

CRM data is stored primarily in the Room database named in the source as `lifefresh_database`, currently at schema version 19. The application uses account-scoped or workspace-scoped access patterns so that records for different accounts are kept separate where applicable.

The Room database includes entities for:

- leads;
- manual call logs;
- AI chat sessions and messages;
- lead synchronization metadata;
- sync outbox items;
- sync conflicts;
- sync checkpoints.

The database is inside the application’s private storage and is ordinarily subject to Android application sandbox rules. It is not presented by this policy as universally encrypted at rest; see [Section 10](#10-data-security).

### 5.2 Device-only functionality

The following functionality is designed to operate on the device:

- Local CRM records and drafts.
- Local call history.
- Local notes and reminders.
- Draft leads, which remain local-only and are not selected for cloud upload.
- Local JSON backup creation and import.
- Local reminder scheduling and alarm playback.
- Local language and theme preferences.
- Local AI-chat history and credentials while AI is disabled.

Local data may be removed or affected by:

- uninstalling the app;
- clearing the app’s storage;
- deleting local app data;
- deleting the local workspace or active account;
- device reset, loss, damage or storage failure;
- Android backup or device-migration behavior as permitted by the device and OS rules.

Uninstalling the app normally removes its app-private local data. The developer cannot guarantee recovery of data that was not exported or backed up before uninstall, reset or device failure.

### 5.3 Guest accounts

A guest session uses Firebase Anonymous Authentication but does not receive cloud features. Guest data is stored as a separate local workspace and remains on the device unless the user exports, shares, migrates or deletes it.

Guest users cannot use Cloud Backup, Cloud Restore or Automatic Sync. Guest account deletion is not available as a cloud-account operation; the user can use **Delete Local Data** to remove guest records and related workspace data. If a guest later signs in, the app can offer to move or merge guest records into the signed-in account according to the in-app flow.

### 5.4 Account isolation

The source uses Firebase UID-scoped rows and local data-access helpers. Signing out is not the same as deleting data. Account and guest workspaces can remain on the device so the user can switch back, subject to Android storage behavior.

### 5.5 Local-only drafts

Draft leads are explicitly assigned local-only treatment in the source. They are not uploaded by cloud backup, automatic synchronization or cloud restore; they may be included in an explicit local JSON backup created by the user. Pre-existing cloud drafts preserved for owner review are not automatically uploaded or erased by the draft policy.

### 5.6 Local call history

Manual call history is stored on-device in Room. The app does not claim to have read the device’s native call log. Full call-history rows are not uploaded as a separate cloud collection. However, the lead record’s `lastCall` timestamp/summary is part of the lead and can be included in eligible cloud lead synchronization.

## 6. Account and authentication

### 6.1 Supported sign-in methods

The inspected app supports:

- email and password registration/sign-in;
- Google Sign-In;
- anonymous/guest sign-in;
- password reset by email;
- profile name update;
- email change with verification flow;
- password update and re-authentication;
- logout and account deletion.

### 6.2 Firebase Authentication

Authentication is handled by Google Firebase Authentication. Google processes authentication requests, email/password credentials for email accounts, Google identity assertions for Google Sign-In, and anonymous sessions for guest use. The app receives authentication state and account identifiers from Firebase.

The password’s storage, hashing and authentication verification are handled by Firebase Authentication rather than by a plain-text password field in the CRM database. Re-authentication is required for destructive account deletion and for certain sensitive account changes.

### 6.3 Guest mode

Guest mode is intended for limited, local-only use. It does not provide cloud sync or account recovery. Guest data can be moved into an authenticated account by following the in-app migration prompt when available.

### 6.4 Account identifiers

Internal account identifiers are used for workspace isolation, remote paths, sync metadata, account deletion and credential protection. They are not equivalent to a public username and should not be disclosed unnecessarily. Users should not publish account identifiers or include them with support secrets unless a verified support process explicitly requests a non-secret identifier.

### 6.5 Account switching and logout

Signing out cancels active reminders for the outgoing workspace and removes the active-workspace marker. It does **not** delete local or cloud CRM data, call history, drafts, AI data or Firebase Authentication account records.

### 6.6 Account deletion

In-app account deletion is different from logout. It requires explicit confirmation and identity re-authentication, starts after verification and attempts to delete the associated cloud and local data before deleting the Firebase sign-in account. Deletion is not a scheduled grace-period operation in this release.

See [Account Deletion](account-deletion.md) and [Data Deletion](data-deletion.md).

## 7. Cloud services

### 7.1 Google Cloud Firestore

Eligible CRM records may be stored in Google Cloud Firestore at:

`users/{uid}/leads/{leadId}`

The inspected source uses the Firestore user document for account deletion and legacy pending-deletion checks, and the `leads` subcollection for eligible CRM records. It does not add unrelated collections to the app’s normal cloud-sync flow.

Eligible lead data can include names, mobile numbers, relationship information, other-issue fields, status, notes, reminder data, archived state, timestamps, draft state as applicable to local records, last-call summary, schema metadata and a random application device identifier.

Call-history rows are not uploaded as a separate Firestore collection. The lead’s last-call summary is part of the lead document and can sync.

### 7.2 Cloud Backup and Cloud Restore

Cloud Backup and Cloud Restore are user-initiated actions for registered, non-anonymous accounts. Cloud Restore is a manual restore flow; the app asks the user to review and confirm restore behavior rather than silently replacing data.

### 7.3 Automatic Sync

Automatic Sync:

- is off by default;
- is available only to signed-in, non-anonymous accounts;
- uses WorkManager with a connected-network constraint;
- uses a periodic sync interval and retry behavior in the source;
- uploads changed eligible records and deletion tombstones when it runs;
- does not upload draft leads;
- can be disabled by account deletion and is disabled during the account-deletion flow.

Cloud sync may be partial or delayed. Network state, Firebase Authentication state, Firestore availability, retry limits, pending operations, account mismatch or data conflicts can affect when records appear on another device.

### 7.4 Guest restrictions

Guest/anonymous accounts cannot create cloud backups, restore cloud backups or use Automatic Sync. Attempting those actions produces an in-app sign-in requirement or disabled behavior.

### 7.5 Cloud data retention

Cloud data remains in Firestore until one of the applicable events occurs:

- the user deletes the individual lead;
- the user deletes Cloud Backup data;
- the user deletes the account;
- Google completes deletion or removes residual service copies according to its terms and retention systems;
- a court, law-enforcement demand or other legal requirement requires different handling.

No fixed cloud-retention period is promised by this policy because the duration depends on the user’s actions and provider behavior. The developer has not independently verified that Google retains no copies in provider backups after deletion.

### 7.6 Conditions for transmission

Data can be transmitted to Google when the user:

- signs in, registers, re-authenticates, changes email or signs in with Google;
- explicitly starts Cloud Backup or Cloud Restore;
- enables Automatic Sync and a sync job runs while the network is connected;
- deletes the cloud backup, which requires Firestore reads and deletion batches;
- requests account deletion, which requires server-side reads and batch deletes;
- opens a user-initiated share/export action, in which case the chosen recipient—not this app—will receive the shared file;
- downloads or installs a Play-delivered language package when that flow is available in the installation, subject to Google Play delivery behavior.

The app does not send CRM data to AI providers in this release.

## 8. Android permissions

The following permissions are direct declarations in the inspected application manifest. A signed production artifact must be checked separately for merged permissions before publication.

| Permission | Purpose in this release |
| --- | --- |
| `android.permission.INTERNET` | Allows Firebase Authentication, Firestore sync, cloud backup/restore and account deletion to use the network. |
| `android.permission.ACCESS_NETWORK_STATE` | Allows sync code and scheduling to respect connected-network status. |
| `android.permission.MODIFY_AUDIO_SETTINGS` | Supports reminder alarm audio playback and volume behavior. |
| `android.permission.VIBRATE` | Supports vibration for reminders/alarms where configured. |
| `android.permission.WAKE_LOCK` | Helps reminder/alarm playback wake or keep the device available for the required alarm flow. |
| `android.permission.RECEIVE_BOOT_COMPLETED` | Allows reminders and alarms to be rescheduled after device reboot. |
| `android.permission.SCHEDULE_EXACT_ALARM` | Enables precise scheduling for reminder alarms. Android may require user or system permission; if unavailable, the app can use degraded or inexact behavior. |
| `android.permission.FOREGROUND_SERVICE` | Allows the alarm service to run in the foreground while actively serving the alarm flow. |
| `android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Identifies the foreground service type used for alarm/reminder audio playback. |
| `android.permission.POST_NOTIFICATIONS` | Requests notification permission on supported Android versions so reminders can post notifications. |

The inspected direct manifest does not declare `USE_EXACT_ALARM`, `RECORD_AUDIO`, legacy external-storage permissions, `READ_SMS`, `READ_CALL_LOG`, `CAMERA`, `ACCESS_FINE_LOCATION` or `ACCESS_COARSE_LOCATION`.

Google Play Firebase SDK behavior, merged library permissions and generated release artifacts are separate verification items. This policy must not be used to claim that no platform or provider processes authentication data.

## 9. Backup, import, export and sharing

### 9.1 JSON backup creation

The user can create a JSON backup through **Settings → Cloud Backup → Export JSON Backup** or the equivalent backup tool in the current UI. The backup is user-initiated and may contain sensitive CRM information, drafts and call history.

The codec validates size, record count, nesting depth, field constraints and version. The current format is `LifeFreshCRMBackup`, version 2. The app applies limits, including a 10 MB file cap, 10,000 lead records, 1,000 call-log entries per lead and 100,000 call-log entries overall.

### 9.2 Import and restore

The user can choose a JSON backup file to import or restore. Import:

- requires the active account or guest workspace to remain stable;
- validates and deduplicates records;
- preserves pending/explicit deletions so an import does not silently resurrect deleted records;
- imports call history associated with imported or matching leads;
- reports invalid, duplicate, conflicting or failed records rather than pretending they all succeeded.

### 9.3 Local backup restore

Local backup restore is explicit and user-initiated. It is distinct from Cloud Restore and from Android system backup. It does not require cloud AI or provider access.

### 9.4 PDF report generation

The Reports screen creates a PDF containing active, non-draft, non-archived lead information, including names, mobile numbers, relationships and disease or issue labels. PDF generation occurs on the device. The app can save the PDF through Android’s Downloads/MediaStore flow on supported versions or share it through FileProvider to a user-selected application.

### 9.5 FileProvider and private files

Generated JSON/PDF files are staged in isolated application-private or cache locations and exposed through `FileProvider` with read-only URI grants and short validity-style handling where applicable. Private Downloads or app-private staging must not automatically be added to public storage merely because an export exists. Older device behavior may use app-private `files/downloads` rather than public `Downloads`.

### 9.6 Android backup and device transfer

The application sets Android backup behavior with `allowBackup="true"` but excludes the Room database and high-value shared preferences, AI credentials, custom alarm audio and private `downloads/` from cloud backup and device transfer through the inspected rules. This means Android system backup is not a reliable way to move the complete CRM database to another installation.

### 9.7 Limits of exported files

Once a file reaches another app, cloud drive, email recipient, external storage location or printer, the app can no longer delete or control that copy. The receiving application or service is responsible for its own data handling. Users should review contacts, recipients and device storage before sharing.

Android private cache is not the same as a permanent deletion of files already copied elsewhere. The app cleans some internal staging and share files, but cannot reach copies outside its controlled storage.

## 10. Data security

The inspected release uses or enforces the following measures:

- **Android sandbox:** app-private Room storage and files are isolated by Android from other ordinary applications.
- **Owner-scoped data access:** the code uses UID-scoped DAO queries and account/workspace guards to reduce cross-account reads or writes.
- **HTTPS/TLS transport:** the network security configuration disables cleartext traffic by default; Firebase and Firestore use encrypted transport.
- **Firebase authorization:** Firebase Authentication identifies the signed-in account; account-deletion and sync paths check the expected UID before irreversible actions.
- **Credential protection:** account-scoped AI provider credentials, when present, are encrypted using AES-GCM with an Android Keystore-generated key and authenticated with account-scoped context. Plain credentials are not intentionally cached.
- **File sharing:** FileProvider grants read-only access to generated files and limits shares to supported JSON/PDF files.
- **Logging:** `SafeDiagnostics` does not log full exception messages, payloads or stack traces and is effectively inert in release builds; debug-only logs should be checked separately before shipping.
- **Deletion ordering:** account deletion re-checks the expected UID before cloud cleanup, local cleanup, auth deletion and session cleanup; unexpected account changes stop the flow.

The CRM Room database is **not** claimed to be encrypted as a whole at rest by a separate database cipher. The developer does not claim that TLS, sandboxing, Keystore encryption of credentials or Firestore rules make every copy risk-free. Security depends on device integrity, screen lock, account security, Google services, backup settings, OS updates and user behavior.

The inspected repository does not contain or independently verify live Firestore security rules. The developer is responsible for maintaining rules that limit each user to the intended document paths and permissions.

## 11. Third-party services

| Service | Role in this release |
| --- | --- |
| Google Firebase Authentication | Email/password, Google Sign-In and anonymous/guest authentication; re-authentication and account deletion. |
| Google Cloud Firestore | Optional cloud backup, restore, sync, deletion tombstones and account-data deletion for signed-in users. |
| Google Play services Authentication | Account picker and credential handling for Google Sign-In. |
| Google Play Feature Delivery / SplitCompat | On-demand language-delivery infrastructure; the custom remote language-pack manifest URL is set to `null`, so the remote pack code path is closed in this release. |
| Android platform services | AlarmManager, WorkManager, notifications, foreground service, FileProvider and MediaStore. |
| Google Play | Distribution, Play-delivered language packages, App content declarations and store review. |

The inspected dependency catalog and direct manifest do not declare advertising, ads measurement, ad identifiers, or a third-party crash-reporting/analytics SDK. Retrofit, OkHttp, logging interceptor and AI provider client code exist in the source tree but AI paths are disabled at compile time for this release.

Google may process data according to Google’s own privacy terms, Firebase/Firestore service documentation and the developer’s Firebase project configuration. Google’s role as a service provider does not remove the developer’s responsibility to disclose and protect data flowing to Google.

## 12. AI features and existing AI data

### 12.1 Disabled at compile time

The inspected Gradle configuration sets:

`BuildConfig.AI_FEATURES_ENABLED = "false"`

and `ReleaseFeatureFlags.AI_FEATURES_ENABLED` reads that compile-time value. No runtime setting, account setting, saved key or remote configuration in this release can turn AI functionality on.

### 12.2 Unavailable functionality

In this release, the following are unavailable to users:

- AI Chat;
- AI Agent Mode;
- AI voice assistant and AI voice commands;
- AI speech recognition;
- AI text-to-speech;
- Tavily web search;
- Gemini, Groq and OpenRouter services through the AI screens;
- AI provider configuration and AI chat cards exposed by the normal release UI.

The app’s navigation and screens gate these paths behind the compile-time flag. Source-level verification shows that AI provider endpoints are not reachable through the disabled release flow.

### 12.3 Existing AI data and credentials

Existing AI chat sessions, AI messages and encrypted per-account AI credentials may remain on the device because deleting or using them is not required to keep them safe. In this release:

- existing AI chat data is preserved without user-facing AI functionality;
- encrypted per-account credentials are preserved without being used;
- unencrypted/legacy key handling performs migration to encrypted storage where applicable;
- no AI network request should be made by the disabled feature path;
- account deletion attempts to clear account-scoped AI messages, sessions and credentials.

### 12.4 No AI transmission claim beyond source verification

This review checked source code and build configuration. It did **not** perform a packet capture or independent runtime network audit. Therefore, the correct statement is: the inspected source disables AI transmission paths, and the release does not intentionally send CRM data, prompts, audio or credentials to AI providers. It is not a claim that every modified build or every device can never transmit data.

### 12.5 Future activation

If AI functionality is enabled in a future release, this policy, Terms of Use, Data Safety form, store listing, health-data disclosures, children/target-audience disclosures and account-deletion documentation must be updated before that release is published. Future AI activation may involve Gemini, Groq, OpenRouter, Tavily, speech services, reporting/flagging and potentially AI-generated content. No such functionality is authorized by this release.

## 13. Data retention

LifeFresh QuickNote Pro does not promise a fixed number of days for every category. Retention depends on the user’s actions, account state and the applicable provider/system.

| Data category | Retention condition |
| --- | --- |
| Local Room database records | Until the user deletes the lead/record, deletes local data, deletes the account, clears app storage, uninstalls the app or the OS removes app data. |
| Local drafts | Until the user deletes or migrates them, deletes local data, deletes the account, clears storage or uninstalls the app. |
| Local AI chat data and encrypted credentials | Until account deletion or another explicit app data-clearing action applicable to the data; not used while AI is disabled. |
| Firestore lead records | Until an eligible delete/tombstone is processed, Cloud Backup deletion is executed, account deletion is completed, or provider service handling/legal requirements apply. |
| Sync outbox, conflicts and checkpoints | Until successful sync/cleanup, user deletion of cloud backup, local data deletion, or account deletion. Deletion may block local data reset if unresolved pending operations exist. |
| Firebase Authentication account | Until the user completes account deletion. Logout does not delete it. |
| Export/shared copies | Until the user or recipient deletes those copies outside the app; the app cannot delete them. |
| Support request emails | Retained only for as long as reasonably needed to verify and process the request; the exact deletion window is not verified and must be confirmed by the owner. |
| Android backup copies | Subject to device/OS backup settings and the app’s backup exclusions; not a complete CRM backup mechanism. |

If the developer becomes legally required to retain specific data, the developer must disclose that retention requirement and the categories retained. No regulatory or law-enforcement retention schedule is claimed in this release because none has been verified.

## 14. Account and data deletion

Users can delete their accounts from inside the app, or request help through the public deletion-request page.

### In-app deletion

Open the app, sign in, go to **Settings → Account & Data → Delete Account**, confirm the destructive dialog and re-authenticate when prompted. The app cancels reminders and pending sync work before removing cloud and local records where the flow can proceed, then deletes the Firebase Authentication account.

### Outside the app

A user who cannot access the app can email [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com) with **Account deletion request — LifeFresh QuickNote Pro** in the subject. The request must be sent from the email address associated with the account. The support process must verify the requester before deletion. Never send a password, OTP, API key or authentication secret by email.

The detailed outside-app flow, deletion behavior and limitations are documented in:

- [Account Deletion](account-deletion.md)
- [Data Deletion](data-deletion.md)

Deleting the account is distinct from clearing local CRM data and distinct from deleting cloud backup data.

## 15. Children’s privacy

LifeFresh QuickNote Pro is intended for professional business and productivity use. It is not designed for children to independently create accounts, submit information or manage customer records. It is not directed to children under 13.

The developer does not knowingly solicit personal information from children under 13 through the CRM workflow. If the developer learns that information from a child under 13 was collected without appropriate authorization, the owner must investigate and delete it where required by applicable law. Age gates or Families policies would be a separate product decision and are not claimed here.

## 16. User rights and responsibilities

Depending on applicable law and the user’s role, users may have rights to:

- access their account and app data;
- correct inaccurate information;
- export their data;
- delete their account or delete certain data;
- object to or restrict certain processing;
- withdraw consent where consent is the basis for processing;
- complain to a regulatory authority;
- request deletion through the public support process.

The app provides in-app access, correction and export mechanisms through the CRM interface, backup/export tools and account settings. Privacy rights requests can be sent to [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com).

Users remain responsible for:

- lawful collection and storage of other people’s information;
- keeping credentials and devices secure;
- using accurate information and authorized access;
- reviewing exports before sharing them;
- maintaining their own copies of important backups;
- deciding whether to grant notification and exact-alarm permissions;
- deleting files they no longer want outside the app.

## 17. Policy updates and contact

This Privacy Policy may be updated to reflect application functionality, legal requirements, data practices, store requirements or service changes. Material changes will be indicated by an updated “Last updated” date and, where appropriate, an in-app notice or policy-entry update.

Questions, privacy requests or deletion requests:

- **Email:** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
- **Subject for privacy inquiries:** Privacy inquiry — LifeFresh QuickNote Pro
- **Subject for deletion requests:** Account deletion request — LifeFresh QuickNote Pro

The support email is shown in the app and public documentation. The developer must verify that the mailbox is monitored, access-controlled and capable of handling requests before publishing this policy as final.

---

*This policy is connected to the Terms of Use, Account Deletion page and Data Deletion page. It does not certify legal compliance, Google Play approval or the absence of defects.*
