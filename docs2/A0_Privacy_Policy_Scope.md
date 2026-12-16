# A0 — Privacy Policy Scope (owner-approved draft)

- **Date:** 16 December 2026
- **Status:** Documentation-only owner scope; **not a published/public privacy policy, legal certification or runtime implementation**.
- **Canonical source:** [Master Fix Plan — owner-approved product and AI scope](../LifeFresh_QuickNote_Pro_Master_Fix_Plan.md#owner-approved-product-and-ai-scope-a0)
- **Baseline / decisions:** [A0 baseline report](A0_Baseline_Report.md)

## 1. Product aur data scope

LifeFresh QuickNote Pro strictly **business CRM (Customer Relationship Management) and productivity application** hai. Primary purpose: lead management, customer record management, follow-up scheduling, reminders, call history, notes aur AI-assisted CRM operations. Yeh wellness, medical, healthcare, diagnosis ya treatment application nahi hai.

Existing health-condition information sirf **customer-provided information for CRM recordkeeping** ke liye record hoti hai. Yeh sensitive personal information hai; appropriate privacy, affirmative consent jahan applicable ho, security aur access controls required hain. Is data ki presence se app medical/wellness product nahi ban jata, aur user ko third-party customer data store/share karne ka lawful authority hona chahiye.

## 2. AI, credentials aur sharing

- AI release mode: **BYOK-only**. Embedded developer keys empty rahenge; developer-paid provider fallback nahi hoga.
- Credentials **per-account** honge; account switch/logout par doosre user ki key reuse nahi hogi.
- Generic AI chat ko zero CRM snapshot/context milna chahiye. Explicit CRM intent aur authorization ke saath sirf minimum required fields consider honge; mobile/IDs mask honge aur health fields default mein exclude rahenge.
- CRM data web-search query extraction/Tavily, voice ya provider fallback ke through leak nahi hona chahiye. Provider processing/retention/training terms verify aur disclose hone chahiye; “no sharing”, “anonymous” ya “no model training” claim bina evidence nahi.
- Voice recognition/TTS, optional cloud sync, exports aur AI reports ke actual data flows disclose karne honge. Local CRM encryption-at-rest, sandbox/HTTPS ya provider assurances ke basis par claim nahi karni; implementation aur verification alag required hai.

## 3. Drafts aur existing cloud data

- Drafts **local-only** hain; explicit local backup mein include honge, kabhi upload nahi.
- Existing cloud drafts preserve/review honge; automatic erase/delete nahi. Cloud draft handling ya deletion ke liye separate owner approval chahiye.
- Tombstone/conflict retention policy abhi pending hai; koi unapproved production data manipulation nahi.

## 4. AI non-medical boundaries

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
| AI content reporting endpoint | Pending implementation and verification. |
| Support contact | `lifefresh101@gmail.com`; operational verification pending. |
| Free-tier/provider terms | Pending verification; user key does not imply unlimited provider requests. |
| Tombstone/conflict retention | Pending owner decision. |
| Developer identity/public URLs | Pending verification. |

Koi invented grace period, deletion SLA, retention guarantee, public URL, reporting success ya provider guarantee claim nahi karni.

## 6. A5 publication / in-app alignment requirements

- Public, active, accessible, non-geofenced HTTPS privacy page owner-hosted aur verified honi chahiye; public URL abhi supplied/verified nahi.
- In-app privacy policy/terms aur public version match hone chahiye; English, Hindi, Tamil aur Urdu mein accurate localization, date/version aur accessible links required hain.
- Sensitive sharing se pehle prominent disclosure aur affirmative consent; revocation/denial par local CRM usable rahe. Provider data flows, retention/deletion, security, user controls aur external export risk truthful hone chahiye.
- Data Safety aur Health apps declaration actual shipped data/features ke basis par complete karni hai. Na blindly “no health data” claim, na app ko health/medical product market karna. Applicable Play requirements owner/console evidence se verify honge.
- A1/A5 runtime aur public/in-app policy implementation abhi pending hai; yeh A0 draft unko replace ya complete mark nahi karta.
