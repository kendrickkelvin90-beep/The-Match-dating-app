# Native authentication contract — source findings

Date: 2026-12-26
Branch: `native-android-foundation`

## Source of truth inspected

The current `index.html` in this repository is the source of truth for the existing member signup contract. The native client must preserve the following behavior and metadata.

## Signup and login

- Email/password login calls Supabase Auth `signInWithPassword`.
- Signup calls Supabase Auth `signUp`.
- Signup metadata includes `referral_code` (when supplied) and `registration_answers`.
- When email confirmation is enabled and signup returns no session, the member is told to confirm their email and then log in.
- Password reset uses `resetPasswordForEmail`; the password update path uses `updateUser`.
- Existing Google sign-in calls Supabase OAuth provider `google` and redirects to the website origin. A native app must use a verified Android callback/deep-link design; it must not open or depend on the website UI as its screen.
- Current source enforces a minimum password length through the existing Supabase Auth project policy; the native UI must match the active project setting rather than hard-code a different value.

## Quick account setup fields

The current onboarding writes these exact keys under `registration_answers`:

1. `age_confirmed` — must be `yes`.
2. `safety_commitment` — must be `yes`.
3. `terms_accepted` — must be `yes`.
4. `privacy_acknowledged` — must be `yes`.
5. `sensitive_data_consent` — must be `yes`.
6. `gender_identity` — member-selected value from the existing option list.
7. `interested_in` — member-selected dating interest.
8. `sexual_orientation` — private member-selected value; never inferred from gender identity.
9. `relationship_goal` — member-selected value.
10. `phone_number` — required, with country code.
11. `recovery_email` — optional.

The native model in `RegistrationAnswers.kt` preserves these keys and the source option values. It validates required consent and adult eligibility before a signup request can be built. It does not preselect or infer sensitive answers.

## CAPTCHA / anti-abuse finding

The current `index.html` still includes a Cloudflare Turnstile script tag in its document head, but the inspected auth code explicitly states: `CAPTCHA widget integration removed from client auth forms.` The current email/password signup and login handlers do not obtain or submit a Turnstile token. Therefore the native migration must not claim that the web auth currently performs a Turnstile challenge, and must not silently invent or bypass a server-side check. Before release, the owner must verify the active Supabase/edge/server-side anti-abuse controls and decide whether a native-compatible challenge is required.

## Migration safety gates

- Do not change Supabase project settings, schema, auth providers, redirect allowlists, or edge functions as part of this client work.
- Do not weaken adult eligibility, legal consent, account moderation, private orientation handling, or lane eligibility.
- Do not implement Google sign-in until the Android package SHA fingerprints and callback URI are verified against the existing provider configuration.
- Do not persist access or refresh tokens in plaintext or write them to logs.
- A native auth screen is not complete until signup, confirmation, login, password reset, Google sign-in, session restoration, logout, and post-auth profile completion have been tested against the existing project.
