# LifeFresh QuickNote Pro — Legal & Data Deletion Documentation

LifeFresh QuickNote Pro is an Android customer relationship and productivity application for managing leads, contacts, notes, follow-ups, reminders, manual call outcomes, local backups, PDF reports and optional cloud synchronization.

**Developer:** LifeFresh Pro (as shown in the inspected in-app About screen; some public project documentation uses “LifeFresh”). The exact legal entity is not verified in the inspected source
**Application ID:** `com.lifefreshcrm.pro`
**Current release:** versionName `1.0.1`, versionCode `4`
**Support / privacy contact (displayed by the app):** [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com)
**Source verification reference:** `2594b16ec99a5263fd7183a86eca4b06a3eec161`
**Last updated:** December 16, 2026

> This directory is documentation for the owner to review, adapt and publish. It is not legal advice, does not certify Google Play approval and does not replace professional legal review.

## Documentation

- [Privacy Policy](privacy-policy.md) — information the app stores, processes and shares; permissions; cloud services; AI-disabled behavior; retention; security; rights and contact.
- [Terms of Use](terms-of-use.md) — rules and limitations for using the app, account responsibilities, backups, reminders, exports and disabled AI functionality.
- [Account Deletion](account-deletion.md) — in-app deletion steps, outside-app deletion-request process, scope, completion behavior and limits.
- [Data Deletion](data-deletion.md) — individual lead deletion, local data, call history, notes/reminders, drafts, cloud backup and account-versus-data deletion.

## About the release

The inspected release:

- targets Android API 36 and requires at least API 24;
- uses Firebase Authentication for email/password, Google Sign-In and anonymous guest sessions;
- uses Firestore only for optional, eligible CRM lead backup, restore, sync and account deletion;
- keeps drafts local-only;
- supports optional user-initiated JSON exports and user-initiated PDF report sharing;
- disables AI functionality at compile time;
- contains no advertising or third-party analytics SDK detected in the inspected dependency catalog;
- stores CRM health-condition fields as customer-provided CRM notes, not medical advice or diagnosis.

## GitHub Pages placement and backward compatibility

These files can be published from a folder such as `legal/` under a GitHub Pages source because all internal links are relative. They are not automatically the application’s existing root policy pages.

The repository already contains `docs2/public/privacy.html`, `delete-account.html` and `index.html`. This documentation does **not** overwrite or redirect those files. If the public Play listing or Data Safety form already points to a root-level Privacy Policy or deletion-request URL, keep that URL live and either:

1. update the root page to match this documentation, after owner review;
2. add a redirect from the root page to the published policy page; or
3. update Play Console links so the public URL and form point to the reviewed page.

Do not remove or replace an existing public policy URL until the new page is live and verified.

## Owner verification still required

Before publication, the owner must verify at least:

- the official developer legal entity and public contact mailbox;
- the deletion-request web URL used in Play Console;
- retention or legal-hold exceptions, if any;
- Cloud Save/system backup behavior for the supported Android versions;
- release permissions and Firebase rules from the actually signed artifact;
- the accuracy of the displayed app/developer name in the store listing;
- whether AI remains disabled in the shipped build;
- whether any health-apps declaration, target audience, sensitive-permission declaration or Data Safety response needs updating;
- that the published page has an active, non-editable, publicly accessible HTTPS URL.

## Support

Use [lifefresh101@gmail.com](mailto:lifefresh101@gmail.com). Do not send passwords, OTPs, API keys or authentication secrets by email.
