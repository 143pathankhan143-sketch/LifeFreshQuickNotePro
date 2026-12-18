# Terms of Use — LifeFresh QuickNote Pro

**Application:** LifeFresh QuickNote Pro (Android)
**Application ID:** `com.lifefreshcrm.pro`
**Developer:** LifeFresh Pro (as shown in the inspected in-app About screen; some public project documentation uses “LifeFresh”). The exact legal entity is not verified in the inspected source
**Support contact (displayed by the app):** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
**Current release:** versionName `1.0.1`, versionCode `4`
**Effective date:** December 16, 2026
**Last updated:** December 16, 2026
**Source verification reference:** `2594b16ec99a5263fd7183a86eca4b06a3eec161`

> These Terms of Use govern access to and use of LifeFresh QuickNote Pro. They are user-facing documentation, not legal advice. A qualified lawyer must review jurisdiction-specific wording and any public-store publication before release.

## 1. Introduction

LifeFresh QuickNote Pro is an Android application for customer relationship management and productivity. It supports lead records, contact details, notes, follow-up reminders, call-history notes, local backups, PDF exports, optional cloud synchronization and account management.

By installing, opening, signing in to, creating an account in, using a guest session or otherwise accessing the application, you agree to these Terms and to the [Privacy Policy](privacy-policy.md).

## 2. Acceptance of these terms

You accept these Terms by affirmatively using the application. If you do not agree to these Terms or the Privacy Policy, do not use the application, do not create or maintain an account, and delete any data you no longer wish to use.

Configuration changes, permissions, deletion flows, exports and cloud actions may require clear, affirmative user action. A prompt, toggle or destructive action in the app is your choice and confirmation.

## 3. Application purpose

The app is designed to help users:

- manage leads and customer records;
- organize contact details, statuses and notes;
- create and receive follow-up reminders;
- tap a customer’s mobile number to initiate an outbound call;
- record manual call outcomes and notes;
- generate local PDF reports;
- create and import local JSON backups;
- optionally synchronize eligible lead data through Google Cloud Firestore;
- maintain separate workspaces for signed-in and guest users on the device.

The app is not a medical, clinical, diagnostic, therapeutic, prescription, emergency-response or professional advice service.

## 4. Eligibility and intended audience

The application is intended for professionals, small businesses, field teams and adults responsible for handling customer information. It is not a children’s product and is not designed to collect information from children on their own behalf.

You must be legally competent to enter an agreement in your jurisdiction, or act under a valid organizational authorization. You must not use the app to create unlawful, deceptive or harassing customer records.

## 5. Account security

Accounts are supported through Firebase Authentication for email/password and Google Sign-In, with anonymous Firebase Authentication used for guest sessions.

You are responsible for:

- choosing a strong password that you do not reuse;
- protecting your device, screen lock and email mailbox;
- keeping your Google account available and secure;
- not sharing passwords, one-time codes, API keys or authentication secrets;
- notifying the support contact if you suspect unauthorized account access;
- signing out of shared devices;
- reviewing whether guest workspaces contain data you wish to keep before deleting them or clearing app storage.

The developer cannot reverse or independently verify actions taken with your authenticated credentials. Deleting or resetting an account can permanently remove access and data.

## 6. Guest-mode limitations

Guest sessions:

- use local storage scoped to a guest workspace;
- do not include cloud backup, cloud restore or automatic synchronization;
- can be lost when app data is cleared, the app is uninstalled, the device is reset or local data is deleted;
- do not provide a cloud-account deletion operation;
- may be moved into an authenticated account through the in-app migration flow;
- do not transfer call history or other data automatically until the user completes the migration flow.

Guest use is not anonymous anonymization. Firebase Authentication still processes anonymous session credentials as described in the Privacy Policy.

## 7. Responsibilities for customer data

You are responsible for the accuracy, lawfulness and authorization of the data you enter, import, synchronize, export or share. This includes customer names, mobile numbers, emails, health-condition or issue fields, notes and call outcomes.

You should:

- collect information only where you have a valid legal basis or permission;
- give required notices or obtain required consents where applicable;
- store only data needed for your legitimate business purpose;
- avoid entering secrets, payment card information or unnecessary medical records;
- honor deletion and access requests from your own customers where required;
- protect exports and files you save or share;
- avoid sharing customer data without a valid reason and lawful basis.

## 8. Recording other people’s information

The app can contain names, mobile numbers, notes, relationships, call outcomes and health-condition or other-issue fields for people other than the signed-in user.

You represent and agree that:

- you are authorized to collect and keep this information for your legitimate purpose;
- you will not use the app to stalk, impersonate, harass or expose people unlawfully;
- health-condition fields are used only as optional customer notes, not as a basis for diagnosis or treatment;
- you will inform recipients of exported files that they contain personal data when required;
- you will not upload, share or sell information you are not authorized to process.

## 9. No medical advice

LifeFresh QuickNote Pro does not provide medical advice, diagnosis, treatment, triage, prescribing or emergency response. A disease or other-issue field may be used by you as a CRM label only.

You must not rely on the app to determine what medication, dosage, procedure or treatment a person needs. Seek advice from a qualified healthcare professional. If there is an emergency, contact local emergency services immediately.

## 10. Appropriate use

You agree to use the application only for lawful, professional and customer-relationship purposes, including:

- creating and updating lead records;
- scheduling legitimate follow-ups;
- tracking customer status;
- creating manual call notes and outcomes;
- making backups you are authorized to restore;
- generating reports for authorized business use.

You must not interfere with the application, abuse provider systems or attempt to extract data you do not own or have permission to access.

## 11. Prohibited activities

You may not:

- violate privacy, consumer-protection, telecom, employment or anti-harassment laws;
- upload malicious files or executable content disguised as backups;
- bypass authentication, account isolation, deletion, export or security controls;
- access another user’s account, workspace or exports without authorization;
- scrape, reverse engineer or disrupt Google, Firebase, Cloud Firestore or app services;
- overload cloud services or submit intentionally malformed data to harm service reliability;
- use the app to impersonate another person or organization;
- misrepresent that CRM health fields are a clinical record or medical diagnosis;
- attempt to re-create or retrieve already deleted data through unsupported channels;
- use the app or exports to discriminate unlawfully against customers.

The developer may restrict or disable functionality that violates these Terms or applicable policies and may seek available remedies for unlawful conduct.

## 12. Firebase and cloud services

Authentication and optional cloud storage use Google Firebase Authentication and Google Cloud Firestore. By using those features you also interact with Google’s service terms, acceptable-use rules and privacy practices.

Cloud features:

- are optional and disabled by default for automatic synchronization;
- require a registered, non-anonymous account;
- may fail because of network conditions, account state, Firestore rules, service quotas or conflicts;
- can contain eligible lead data, not the app’s entire historical local state;
- do not upload call-history rows as a separate cloud collection;
- cannot guarantee instant delivery to every device;
- are not a replacement for a verified backup strategy.

Cloud Backup and Cloud Restore are explicit actions. Cloud Restore may require review and confirmation. Pending operations, deletion tombstones and sync conflicts may block or affect local reset or restore flows.

## 13. Backup and restore limitations

JSON backups provide a user-controlled export/import mechanism. They can fail because of size, structure, corruption, version incompatibility, permissions, insufficient storage, import conflicts or missing source files.

The app applies format and size validation, but no backup system can guarantee that every file is restorable on every device. You should:

- keep more than one secure backup;
- verify backup contents before deleting originals;
- protect backup files because they can contain personal and health-related data;
- ensure imported files come from a trusted source;
- review unresolved conflicts and warnings after import.

Local backup is distinct from Android system backup and from Cloud Backup. Android system backup excludes meaningful CRM data as described in the Privacy Policy.

## 14. Reminder reliability

Reminders depend on multiple device and operating-system conditions, including:

- the app’s execution state, which can be limited by Android background restrictions;
- boot completion, battery optimization and OEM power-management policies;
- whether the user denied notification or exact-alarm permissions;
- system time, timezone changes and day-light-saving behavior;
- AlarmManager behavior when exact alarms are denied;
- device storage, silence/DND settings and audio configuration;
- invalid or deleted lead records.

A reminder may be late, inaudible, missed or not delivered. Alarm text and repetition are user-controlled. The app cannot guarantee that every reminder will arrive at an exact second, particularly after device reboot, permission denial or force-stop.

## 15. Export, sharing and reporting responsibility

PDF and JSON exports can expose sensitive names, mobile numbers, relationships, diseases, notes and reminders to any recipient of the file. You are responsible for:

- selecting the right recipient in the share chooser;
- verifying the recipient’s handling of the file;
- limiting retention by recipients;
- using passwords or secure channels where required by your policy;
- deleting copies you no longer need;
- avoiding exports to public URLs, public chats or unsecured drives.

The app can stage files in private application storage and use FileProvider for read-only sharing, but once a copy leaves app-controlled storage the developer cannot retrieve or delete it.

## 16. Disabled AI functionality

In this release, AI functionality is disabled at compile time. AI Chat, AI Agent Mode, voice AI, Tavily search, Gemini, Groq, OpenRouter and provider-configuration flows are not available through the release UI.

Do not rely on the app for AI-generated decisions, chatbot advice or autonomous actions. Existing AI data and encrypted credentials may be preserved locally without being accessible as AI functionality. Any future activation would require updated terms, notices and disclosures. These Terms do not authorize AI functionality in the inspected release.

## 17. Intellectual property

The application’s source code, UI design, assets, branding and documentation are protected by applicable intellectual-property laws and the project’s repository licensing terms.

You receive only the right to use the app under these Terms and applicable distribution licenses. You may not copy, modify, redistribute, sublicense, sell or create derivative stores of the application except as permitted by law or an express repository license.

You retain ownership of information you enter, subject to the limited rights needed for the app and providers to process it for your requested actions. You grant the developer no ownership claim over your CRM records by virtue of the app storing them.

## 18. Service availability and changes

The application and Google services may be unavailable because of maintenance, outage, network failure, billing, Firebase project configuration, policy enforcement, security response, forced updates or dependency failures.

The developer may add, remove or change features, versions, language support, store listing and availability. No minimum uptime, support-response time, cloud availability or reminder accuracy is guaranteed. “Response times may vary” is all that the current in-app support text promises.

## 19. Termination and deletion

You may stop using the application at any time. You can delete leads and other supported local records in the app, clear local app data through Android system settings, uninstall the application, or request account deletion.

Material or repeated violations of these Terms may lead the developer to suspend or disable access where technically possible. Account deletion does not affect data that you exported, copied or shared outside app-controlled storage.

The developer has not published a general termination notice period in this release. Termination of Google services, the store listing or the app itself may affect access independently of these Terms.

## 20. Limitation of liability

To the maximum extent permitted by applicable law and without excluding liability that cannot lawfully be excluded, the application is provided “as is” and “as available.”

The developer is not liable for:

- losses caused by unlawful or unauthorized entry of third-party data;
- lost, corrupt or incompatible backups;
- missed reminders, call outcomes or alarms;
- actions performed by recipients of exported files;
- device failure, malware, OS restrictions or account compromise;
- cloud-service outage, data-conflict resolution or restore results;
- decisions made using CRM records instead of professional advice.

You are responsible for validating data, maintaining backups, checking imports and using the app appropriately. Nothing in these Terms limits rights that mandatory law gives you as a consumer or privacy-law claimant.

## 21. Privacy Policy

The [Privacy Policy](privacy-policy.md) is incorporated by reference. It explains local storage, authentication, Firestore, permissions, exports, AI-disabled behavior, retention and deletion.

Use the account-deletion and data-deletion pages for destructive actions:

- [Account Deletion](account-deletion.md)
- [Data Deletion](data-deletion.md)

## 22. Support and contact

Support, privacy inquiries and deletion requests:

- **Email:** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
- **Subject:** Support request — LifeFresh QuickNote Pro

For deletion requests, use **Account deletion request — LifeFresh QuickNote Pro** as the subject and do not send secrets. The developer must verify requests before taking destructive action.

## 23. Changes to these Terms

The Terms may be updated for feature, legal, policy or store changes. The updated date will change, and material changes should be communicated through appropriate in-app or store notice mechanisms. Continued use after an effective update indicates acceptance of the updated Terms, subject to applicable law.

These Terms do not create a lawyer-client relationship, warranty, guarantee or jurisdiction-specific consumer promise that the developer has not expressly adopted. They are not a substitute for legal advice.

---

*Related documentation: [Privacy Policy](privacy-policy.md) · [Account Deletion](account-deletion.md) · [Data Deletion](data-deletion.md)*
