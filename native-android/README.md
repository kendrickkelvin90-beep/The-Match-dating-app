# The Match native Android foundation

This is an independent Kotlin + Jetpack Compose Android application. It is deliberately separate from the existing Capacitor website package.

## Current scope

- Native Android activity and Compose UI.
- Native navigation between a welcome screen and a clearly labelled foundation-preview screen.
- Existing Android application ID and version identity retained.
- A typed native registration-answer model that mirrors the existing signup metadata keys and option values.
- Validation for adult eligibility, safety commitment, all three legal/privacy consents, required onboarding answers, and phone/recovery-email formatting.
- Native email/password sign-in and account creation using the existing Supabase Auth project.
- A native quick-setup form that preserves the existing registration-answer keys and member-selected values, including separate age, safety, Terms, Privacy, and sensitive-data consents.
- External-browser Turnstile handoff for signup and password recovery, with random request state, five-minute expiry, one-time callback consumption, and server-side Supabase CAPTCHA validation.
- Encrypted session persistence using an AES-GCM key protected by Android Keystore, startup refresh when a session is near expiry, and local sign-out.
- Post-auth bootstrap that saves pending registration answers and private contact details to the existing member tables, creates the member's empty profile row when missing, and checks active account moderation restrictions.
- A native Forgot Password request screen.
- A signed-in native member home with a Discover feed backed by the existing `discover_profiles_secure` RPC.
- Native Like and Pass actions that submit through the existing authenticated `likes` and `profile_passes` tables, leaving lane, reciprocal-preference, block, and moderation enforcement on the server.
- A native profile editor for display name, bio, and city, reading and updating only the signed-in member's profile row through the authenticated Supabase REST API.
- Native profile-photo selection and upload through the existing authenticated `b2-media` Edge Function, with image moderation, private B2 object paths, signed photo reads, up to seven photos, and owner-scoped RPC for choosing the main photo.
- A basic native account tab that keeps the private dating-lane assignment hidden.
- Unit tests for registration validation, session expiry, and CAPTCHA callback validation.

## Not yet implemented

This remains an implementation preview, **not a replacement APK and not ready for member distribution**. Email/password sign-in and signup, CAPTCHA handoff, session storage, member bootstrap, and the first server-backed Discover/Like/Pass flow are implemented in this branch. They still require real-device and live-account verification. Google sign-in, native password-reset completion, safe profile-photo deletion, Nearby, chat, notifications, and full one-account/device enforcement still need native implementation or explicit server-side verification. Profile editing and photo add/view/main-photo selection are implemented in code but still require CI, authenticated live-account/RLS checks, storage moderation verification, and real-device testing. Profile text editing is implemented but still requires authenticated live-account/RLS verification and real-device testing. Do not describe the app as complete until those modules and release tests are finished.

The existing website remains unchanged. The native project is kept on its own branch and does not replace the existing Capacitor package or release workflow.

## Supabase connection

Native sign-in and signup call the existing project's Auth endpoints over HTTPS. Signup sends the member's answers under the existing `registration_answers` metadata object and submits the Turnstile token. Password recovery sends the member's email and one-time CAPTCHA token. Requests use the project's public publishable key; **no service-role key or CAPTCHA secret is included in the APK**.

Access and refresh tokens are encrypted at rest with AES-GCM using an Android Keystore-managed key. Passwords are not persisted. A refresh is attempted on startup when the stored access token is near expiry; a transient refresh failure does not erase the encrypted refresh token.

The reset email currently uses the existing Supabase project's configured default redirect. Completing the password change inside the native app still requires a separate verified recovery-link/App Link flow and must be implemented before the native app replaces the website.

## Build and test

Requires JDK 17+ and Gradle 8.9, Android SDK platform 35, and Android build tools. From this directory:

```sh
gradle testDebugUnitTest
gradle assembleDebug
```

The separate GitHub Actions workflow runs the unit tests before assembling the preview APK. The current Capacitor APK workflow is intentionally not changed, so this work cannot alter the website or existing Android release pipeline.

## CAPTCHA handoff

The dedicated browser page was merged in PR #549 at `/native-captcha/`. Debug builds open the already-tested Cloudflare Pages preview alias; release builds use the production custom domain. The app opens that page using Android's external browser intent; it does not embed a WebView. The browser returns the one-time token to `thematch://captcha-callback`. The app checks the expected random state, token format, and five-minute age, consumes the pending state before sending the request, and lets Supabase Auth validate the token using the secret already configured in Supabase.

The custom URI scheme is a development handoff. Before public release, replace or supplement it with a verified Android App Link using the final release signing certificate fingerprint. Do not treat a callback as verified merely because the browser opened the app.
