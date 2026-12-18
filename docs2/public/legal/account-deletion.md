# Account Deletion — LifeFresh QuickNote Pro

**Application:** LifeFresh QuickNote Pro (Android)
**Application ID:** `com.lifefreshcrm.pro`
**Developer:** LifeFresh Pro (as shown in the inspected in-app About screen; some public project documentation uses “LifeFresh”). The exact legal entity is not verified in the inspected source
**Support / privacy contact (displayed by the app):** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
**Current release:** versionName `1.0.1`, versionCode `4`
**Effective date:** December 16, 2026
**Last updated:** December 16, 2026
**Source verification reference:** `2594b16ec99a5263fd7183a86eca4b06a3eec161`

> This page explains how to request and complete account deletion for the production Android application. It is documentation, not legal advice and not a guarantee that a request has been completed until the support process confirms it.

## 1. App and developer information

This page applies to **LifeFresh QuickNote Pro**, the Android customer relationship and productivity app distributed with application ID `com.lifefreshcrm.pro`.

The in-app About screen in the inspected source shows “LifeFresh Pro” as the developer label; some public project documentation uses “LifeFresh”. The exact legal entity, postal address and tax/registration identity are **not verified** in the inspected source and must be confirmed by the owner before public publication if store listings or applicable law require them. The displayed public contact used by the app and documentation is [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com); delivery and monitoring are not independently verified in this review.

This page covers registered in-app accounts, not provider-managed Google accounts outside this app. Deleting your LifeFresh QuickNote Pro account does not delete your Google account or email mailbox.

## 2. Delete the account in the app

### Before you continue

Account deletion is permanent for data controlled by the app and requires identity verification. Make a JSON backup or PDF export first if you need a copy. Exported files and copies shared with other applications are your responsibility.

### In-app steps

1. Sign in to LifeFresh QuickNote Pro.
2. Open **Settings**.
3. Open **Account & Data**.
4. In the Danger Zone, select **Delete Account**.
5. Read the confirmation dialog. It states that cloud CRM records, local CRM database, AI chats, sync history, reminders and the Firebase sign-in account will be permanently removed.
6. For an email/password account, enter your current password and select **Delete Permanently**.
7. For a Google account, select **Verify & Delete** and repeat the Google sign-in verification flow.
8. Keep the app open and connected until the flow reports completion or a failure.
9. If the app reports that cloud and local data were deleted but the Firebase sign-in account could not be removed, sign in again and retry the deletion flow as directed by the app.

### Guest sessions

Guest sessions do not have a cloud account and cannot be deleted with this operation. To clear guest records on the device, use **Delete Local Data** in the Cloud Backup area or request help through the support email. Deleting local app storage or uninstalling the app may also remove local guest data, subject to Android behavior.

## 3. Ask for help outside the app

If you cannot access the app, cannot sign in, or need assistance, send an email from the address associated with your account to:

[lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)

Use this subject line exactly:

`Account deletion request — LifeFresh QuickNote Pro`

Include:

- the email address associated with the account;
- whether you used email/password, Google Sign-In or a guest session;
- the app version if you know it;
- a brief description of the request.

Do **not** include your password, one-time password, API key, Google authentication code, full payment details or other secrets. A legitimate deletion process does not need a plain-text password.

### How the developer may verify you

The developer may ask you to confirm control of the account email, provide non-secret account identifiers, or complete the in-app or email verification flow. The support process must not ask for a password or OTP in chat or email.

## 4. What happens after the request

The app is designed to delete in this order:

1. verify the expected account;
2. stop or cancel reminders and pending alarm work;
3. prepare deletion instructions and verify account ownership;
4. delete eligible cloud CRM records in Firestore;
5. delete associated local CRM, call history, AI sessions/messages, sync metadata and credentials;
6. clear the active-workspace marker;
7. delete the Firebase Authentication sign-in account.

The operation is multi-stage, not a single atomic database transaction. Network loss, Firebase authorization failure, an account change, Firestore failure or an unsuccessful final Auth deletion can leave part of the process incomplete. The app should report the stage when a step fails rather than claim success.

### Completion time and SLA

The in-app flow completes only after the final Auth deletion succeeds. There is no verified seven-day grace period and no hidden automatic deletion timer in this release. For requests submitted by email, the owner must confirm the actual handling time and any regulatory deadline before publishing a public SLA. This page therefore does not invent a guaranteed response time or a fixed completion window.

If you need urgent action, state the reason and the deadline in the email subject or body, while still avoiding secrets.

## 5. Data that is deleted or covered

For a registered account, the in-app deletion flow attempts to remove:

- the Firebase Authentication account used by the app;
- the Firestore user document for the account;
- the `users/{uid}/leads` cloud CRM records, after owner checks;
- local Room CRM records and lead rows;
- manual call-history rows linked to the account;
- AI chat sessions and messages stored locally;
- sync outbox items, sync conflicts, checkpoints, deletion metadata and lead sync state for the account;
- account-scoped AI credential data and related encrypted entries where applicable;
- account/sync/deletion shared-preference keys used for the active and affected account;
- the active account/workspace marker used by the app.

The flow cancels reminders and alarms first where possible. Local call history, reminders and notes are removed by deleting the associated records or the local workspace; there is no separate “delete notes only” switch in this build.

## 6. Data that may not be deleted or may remain

The following cannot be erased by the app and may remain:

- JSON backups, PDF reports and copies shared to other apps;
- files saved to Downloads, MediaStore, cloud drives or external storage;
- emails already sent to support;
- information already retained by Google as part of Firebase/Firestore operations under Google’s terms and provider systems;
- records disclosed as required by a court, law enforcement or another verified legal process;
- copies on other devices or installations that were manually synchronized, imported or restored by you;
- export files generated before the account was deleted.

The inspected app requests deletion of eligible cloud records and clears local account-scoped data. It cannot verify deletion from every copy an Android system backup, another device, a recipient’s mailbox or a third-party drive may hold.

If you are told that the sign-in account was deleted but files remain elsewhere, those files are outside the app’s deletion boundary.

## 7. Deletion cannot be undone

There is no in-app restore point for a completed account deletion. Once the Firebase Authentication account is deleted and recovery is not possible through the app, the removed data cannot be recovered through normal app use.

General data behavior can still be preserved if you exported before deleting. Before confirming deletion:

- export the CRM data you need, recognizing it may contain sensitive information;
- delete copies you do not need;
- keep credentials and devices secure;
- disconnect or erase copies on shared devices where applicable.

If deletion partially fails, the app tells you which stage did not complete. Report the exact message—but never your password or OTP—to support.

## 8. Support, privacy policy and related help

- **Privacy Policy:** [Privacy Policy](privacy-policy.md)
- **Data Deletion:** [Data Deletion](data-deletion.md)
- **Terms of Use:** [Terms of Use](terms-of-use.md)
- **Support / privacy contact:** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
- **Deletion request subject:** Account deletion request — LifeFresh QuickNote Pro

If you need to delete individual data instead of the entire account, read [Data Deletion](data-deletion.md). If the app deletes the account but support receives an external report, the support process must not use the request for unrelated profiling or marketing.
