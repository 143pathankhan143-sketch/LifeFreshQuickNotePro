# Data Deletion — LifeFresh QuickNote Pro

**Application:** LifeFresh QuickNote Pro (Android)
**Application ID:** `com.lifefreshcrm.pro`
**Developer:** LifeFresh Pro (as shown in the inspected in-app About screen; some public project documentation uses “LifeFresh”). The exact legal entity is not verified in the inspected source
**Support contact (displayed by the app):** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
**Current release:** versionName `1.0.1`, versionCode `4`
**Effective date:** December 16, 2026
**Last updated:** December 16, 2026
**Source verification reference:** `2594b16ec99a5263fd7183a86eca4b06a3eec161`

> This page describes deletion controls available in the inspected release. It is not legal advice and does not guarantee erasure from systems, devices or recipients outside the app.

## 1. Account deletion versus data deletion

**Account deletion** removes the signed-in Firebase/LifeFresh account and associated app data. It requires verification and is explained in [Account Deletion](account-deletion.md).

**Data deletion** is narrower. It can remove individual records, local workspaces or cloud CRM records without necessarily deleting the sign-in account, subject to the limits below.

| Action | Removes cloud access | Removes local CRM data | Deletes Firebase sign-in account | Typical use |
| --- | --- | --- | --- | --- |
| Delete an individual lead | Lead deletion tombstone, if sync is enabled and lead is eligible | Yes, local lead row | No | Remove one customer/lead record |
| Delete Local Data | No | Yes, local CRM workspace data | No | Remove device CRM/call/AI chat data without deleting account |
| Delete Cloud Backup | Cloud Firestore lead documents | No | No | Remove cloud CRM backup/sync records without deleting auth account |
| Clear imported/exported copy | No control from app | Outside app | No | User handles files they saved/shared |
| Delete Account | Attempts all eligible cloud, local and auth deletion | Yes | Yes | Permanently close the application account |

## 2. Delete an individual lead

### How to delete

1. Open LifeFresh QuickNote Pro.
2. Find the lead in the Leads list or open its profile.
3. Select **Delete**.
4. Confirm the confirmation dialog.

The app deletes the local lead record for the current owner and cancels reminders associated with that lead. If automatic sync is enabled and the lead is not a local draft, the deletion is recorded for sync and a deletion tombstone is sent to Firestore. Other devices may learn about the deletion when they synchronize.

Deleting a lead does not delete copies that were already exported to PDF/JSON or shared to another application.

## 3. Delete local CRM data

### How to delete local data

1. Open **Settings**.
2. Open **Account & Data** or the Cloud Backup area containing local cleanup.
3. Use **Delete Local Data** when it is available for the current account.
4. Confirm the warning when shown.

The current local reset flow:

- is blocked when unsynced outbox items, unresolved sync conflicts or pending sync metadata exist;
- removes local leads, manual call logs, AI chat sessions and AI chat messages for the active owner;
- cancels reminders after the records are deleted;
- preserves the Firebase Authentication account, profile attributes and cloud account access;
- does not delete custom app settings, alarm settings or separately account-scoped credential material;
- does not erase files the user exported outside the app.

This is a local-data reset, not an account-deletion substitute.

## 4. Delete cloud CRM data

### How to delete Cloud Backup data

1. Open **Settings**.
2. Open **Cloud Backup**.
3. Use the **Delete Cloud Backup** action.
4. Confirm the action and wait for the completion message.

The cloud deletion flow:

- requires a signed-in, non-anonymous account;
- reads Firestore `users/{uid}/leads` in server order;
- refuses to proceed if a document fails owner checks;
- deletes non-draft lead documents in batches;
- preserves legacy cloud drafts for owner review rather than deleting them automatically;
- clears normal sync outbox entries, conflicts and the `leads:{uid}` checkpoint;
- marks non-draft local leads as synced and preserves local drafts and their metadata;
- resets sync timestamps and last-error state.

Deleting Cloud Backup does **not** delete the Firebase Authentication account or local Room data. It does not delete legacy cloud drafts because those require deliberate review.

## 5. Delete local call history

Manual call history is stored on-device. The profile call-log display is capped to recent entries, while the application backup format protects up to 1,000 call-log entries per lead and 100,000 overall.

Available ways to remove call-history information include:

- deleting the lead, which removes local call-history rows linked to that lead in the application transaction path;
- using **Delete Local Data** to remove call logs for the active owner;
- using account deletion for the full account-scoped wipe;
- removing or overwriting exported reports/backups outside the app.

There is no verified separate “delete one call-log line” button in the inspected UI. If support needs to remove one entry, the owner must confirm the implemented support flow first.

## 6. Delete notes and reminders

Reminder and note information is stored on the lead record and in reminder settings for that lead. There is no dedicated standalone deletion screen for one reminder or one note field in the release.

You can:

- edit or clear the relevant note or reminder fields when the editor permits;
- delete the lead and its associated reminder;
- archive the lead, which cancels reminders but does **not** delete the lead or note;
- delete local data or the account for broader removal.

Changing a reminder time is not deletion. Disabling a reminder is not deletion. Archiving is not deletion.

## 7. Delete drafts

Draft leads remain local-only and are not selected by Cloud Backup or Automatic Sync.

To remove a draft:

- open the draft through the normal CRM flow;
- delete it using the same lead-deletion confirmation;
- or use Delete Local Data / account deletion to remove it with the rest of the local workspace.

Legacy cloud drafts found in Firestore are intentionally preserved by Delete Cloud Backup for owner review. They are not automatically deleted and are not silently synchronized down as normal leads.

## 8. Delete cloud backup and synced records

Cloud sync can create deletion tombstones and propagate eligible deletes to other devices. Behavior depends on:

- whether Automatic Sync is enabled;
- whether the account is non-anonymous;
- whether pending operations or conflicts block a transition;
- whether another device is offline;
- whether a lead is a draft or a non-draft eligible record;
- whether local metadata marks an operation pending, deleted or in conflict.

Deleting cloud records can therefore take effect on another device only after that device reaches a consistent sync state. There is no guarantee that all devices observe a delete at the same time.

## 9. Local versus cloud deletion

Deleting locally does not necessarily mean cloud copies are already gone. Deleting cloud Backup does not automatically clean every file saved elsewhere. Account deletion attempts both but can still leave user-created exports or provider/device copies.

Use this rule:

- **Delete Lead**: one local lead and eligible sync tombstones.
- **Delete Local Data**: the active device workspace.
- **Delete Cloud Backup**: eligible Firestore lead documents only.
- **Delete Account**: the broad account-scoped wipe.

When in doubt, verify with support and keep your own records of what you deleted.

## 10. Deleted data during an active account

While your account remains active, you can delete a lead or local data without signing out. Deleting a record generally updates the active workspace and, for eligible non-draft leads with sync enabled, queues a cloud deletion operation.

However, deletion may be delayed or blocked when:

- the account changed during the operation;
- a local draft is involved;
- pending outbox work or conflicts exist;
- the network or Firestore service is unavailable;
- re-authentication is required for account-level changes;
- the record is outside the active owner’s scope.

## 11. Re-synchronization and re-uploading

Deleting local data while pending changes, conflicts or deletion metadata still exist can be blocked to prevent accidental resurrection. If a stale copy exists on another device or in a cloud workspace, a later sync can reintroduce data that was never successfully deleted everywhere or that the app interprets as a new eligible change.

Do not repeatedly reinstall or downgrade the app as a way to evade deletion safeguards. Ask support for help if a delete is blocked by sync state.

## 12. Your responsibility for exported copies

The developer cannot delete:

- PDF reports downloaded to the device;
- JSON backups in Downloads, MediaStore or a cloud drive;
- attachments emailed to other people;
- copies printed, screenshotted, copied into another CRM or uploaded to external services;
- recipient mailboxes and shared folders.

Before deleting an account, decide whether to export or erase these copies. Each copy must be deleted by its holder.

## 13. Ask for help outside the app

If the app is unavailable, email [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com) from the account email address.

Use subject:

`Data deletion request — LifeFresh QuickNote Pro`

For full account removal, use `Account deletion request — LifeFresh QuickNote Pro` instead. State whether you want a lead, local data, cloud data, or the entire account removed. Do not include passwords, OTPs, API keys or authentication secrets. The owner will require a verified request before deleting anything outside the normal in-app path.

## 14. Retention limits

The app does not provide a universal retention countdown. Data is retained until:

- you delete it in the app;
- account deletion completes;
- local app storage is cleared or uninstalled;
- the developer or provider is required by law to retain specific records;
- the relevant provider system handles residual backups or recovery processes.

No unsupported 7-day grace period is exposed or promised by this release. Exported copies are not governed by the app after sharing. Legal or regulatory retention obligations, if any, are not asserted because the owner has not verified them.

## 15. Contact

For data deletion questions or requests:

- **Email:** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
- **Subject:** Data deletion request — LifeFresh QuickNote Pro
- **Account deletion:** [Account deletion page](account-deletion.md)
- **Privacy Policy:** [Privacy Policy](privacy-policy.md)

Response times may vary. Support must verify the requester before taking deletion action and must not ask for secrets.

## 16. Related account deletion process

Full account closure is a larger operation than one of the narrow data deletions above. To remove all app-controlled CRM data and the Firebase sign-in account, read [Account Deletion](account-deletion.md). The in-app Danger Zone requires confirmation and re-authentication, cancels reminders before cleanup, and reports partial failure where a step fails.

Deletion is immediate after confirmation. Cancellation before confirmation keeps the account and data. After a successful deletion, account and data recovery through the app is not supported.
