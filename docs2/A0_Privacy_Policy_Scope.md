# A0 — Privacy Policy Scope (owner-approved draft)

- **Date:** 16 December 2026
- **Status:** Documentation-only owner scope; **not a published/public privacy policy, legal certification or runtime implementation**.
- **Canonical source:** [Master Fix Plan — owner-approved product and AI scope](../LifeFresh_QuickNote_Pro_Master_Fix_Plan.md#owner-approved-product-and-ai-scope-a0)
- **Baseline / decisions:** [A0 baseline report](A0_Baseline_Report.md)

> **Superseding owner decision (16 December 2026):** first public release is a non-AI business CRM. The earlier BYOK-only decision is historical. All AI entry points are disabled; there are no AI requests or background AI processing. No public policy URL was supplied or verified. The current non-AI release disclosures are in [RELEASE_NON_AI_DISCLOSURES.md](RELEASE_NON_AI_DISCLOSURES.md).

## 1. Product aur data scope

LifeFresh QuickNote Pro strictly **business CRM (Customer Relationship Management) and productivity application** hai. Primary purpose: lead management, customer record management, follow-up scheduling, reminders, call history, notes aur PDF reports; AI features is release mein disabled hain. Yeh wellness, medical, healthcare, diagnosis ya treatment application nahi hai.

Existing health-condition information sirf **customer-provided information for CRM recordkeeping** ke liye record hoti hai. Yeh sensitive personal information hai; appropriate privacy, affirmative consent jahan applicable ho, security aur access controls required hain. Is data ki presence se app medical/wellness product nahi ban jata, aur user ko third-party customer data store/share karne ka lawful authority hona chahiye.

## 2. AI, credentials aur sharing

- AI release mode: **disabled** through one compile-time flag for all variants. No hidden/runtime switch; no AI network calls or background AI processing. Embedded developer keys empty hain. Existing AI source, Room chat data and encrypted per-account BYOK credentials preserved hain; this release does not use them.
- Credentials **per-account** honge; account switch/logout par doosre user ki key reuse nahi hogi.
- AI chat, Agent Mode, AI voice commands, speech recognition, AI TTS, Tavily search, API-key settings and provider validation are inaccessible. No AI data is transmitted in this release.
- No AI provider is used in this release. The following are dedicated post-launch AI readiness: minimization, action authorization, chat isolation protections where applicable, cascade behavior, AI HTTP/provider work, and reporting/medical safety. Stored-data protection remains applicable now.
- Cloud sync, exports and Firebase services are independent of disabled AI; their actual data flows must be disclosed. Local CRM encryption-at-rest cannot be claimed from sandbox/HTTPS alone.

## 3. Drafts aur existing cloud data

- Drafts **local-only** hain; explicit local backup mein include honge, kabhi upload nahi.
- Existing cloud drafts preserve/review honge; automatic erase/delete nahi. Cloud draft handling ya deletion ke liye separate owner approval chahiye.
- Tombstone/conflict retention policy abhi pending hai; koi unapproved production data manipulation nahi.

## 4. Post-launch AI non-medical boundaries (not active in this release)

AI must never:

- Diagnose any disease or medical condition.
- Prescribe or recommend medicines, tablets, injections, supplements or medical treatments.
- Recommend starting, stopping or changing prescribed medication.
- Provide personalized treatment plans.
- Claim that natural products, fruits, herbs or foods can cure or treat diseases.

General educational information about fruits, vegetables, balanced diets, nutrition, hydration aur healthy lifestyle habits permitted hai. Medical questions aur condition-specific dietary advice qualified healthcare professionals ko refer karne chahiye. Medical/treatment functionality explicit owner approval ke bina introduce nahi karni.

## 5. Operational status (owner supplied; not verified)

| Area | Status |
| --- | --- |
| Data retention policy | Pending finalization. |
| Account deletion | End-to-end verification pending. |
| Public deletion-request URL | Pending verification. |
| AI content reporting endpoint | Dedicated post-launch AI readiness; no AI reporting feature in this release. |
| Support contact | `lifefresh101@gmail.com`; operational verification pending. |
| AI provider terms | Not applicable to the disabled release; future readiness must re-evaluate. |
| Tombstone/conflict retention | Pending owner decision. |
| Developer identity/public URLs | Pending verification. |

Koi invented grace period, deletion SLA, retention guarantee, public URL, reporting success ya provider guarantee claim nahi karni.

## 6. A5 publication / in-app alignment requirements

- Public, active, accessible, non-geofenced HTTPS privacy page owner-hosted aur verified honi chahiye; public URL abhi supplied/verified nahi.
- In-app privacy policy/terms aur public version match hone chahiye; English, Hindi, Tamil aur Urdu mein accurate localization, date/version aur accessible links required hain.
- No AI provider disclosure/consent is needed for active AI sharing in this release because no AI feature is available. CRM data, Firebase optional cloud sync, export risks, retention/deletion, security and user controls must be truthful.
- Data Safety aur Health apps declaration actual shipped data/features ke basis par complete karni hai. Na blindly “no health data” claim, na app ko health/medical product market karna. Applicable Play requirements owner/console evidence se verify honge.
- This draft does not certify public publication, Play submission or Android runtime verification. AI-specific runtime work is dedicated post-launch readiness; stored-data protections remain applicable.
