# The Match native Android foundation

This is an independent Kotlin + Jetpack Compose Android application. It is deliberately separate from the existing Capacitor website package.

## Current scope

- Native Android activity and Compose UI.
- Native navigation between a welcome screen and a clearly labelled foundation-preview screen.
- Existing Android application ID and version identity retained.
- A typed native registration-answer model that mirrors the existing signup metadata keys and option values.
- Validation for adult eligibility, safety commitment, all three legal/privacy consents, required onboarding answers, and phone/recovery-email formatting.
- A native Forgot Password screen connected to the existing Supabase Auth project.
- External-browser Turnstile handoff with a random request state, five-minute expiry, one-time callback consumption, and Supabase Auth CAPTCHA token submission.
- Unit tests for the registration contract and CAPTCHA callback validation.

## Not yet implemented

This remains a foundation preview, **not a replacement APK and not ready for member distribution**. Native sign-in, signup, secure session storage/refresh, email confirmation, Google sign-in, native password-reset completion, member profiles, Discover, chat, permissions, and push notifications are not yet connected.

The registration model is not a claim that signup is connected. The existing website remains unchanged.

## Supabase connection

The native password-recovery screen calls the existing project's Auth recovery endpoint over HTTPS. It sends only the member's email and the one-time Turnstile token, authenticated with the project's public publishable key. The publishable key is expected to be present in a client application; **no service-role key or CAPTCHA secret is included in the APK**.

The reset email currently uses the existing Supabase project's configured default redirect. Completing the password change inside the native app still requires a separate verified recovery-link/App Link flow and must be implemented before the native app replaces the website.

## Build and test

Requires JDK 17+ and Gradle 8.9, Android SDK platform 35, and Android build tools. From this directory:

```sh
gradle testDebugUnitTest
gradle assembleDebug
```

The separate GitHub Actions workflow runs the unit tests before assembling the preview APK. The current Capacitor APK workflow is intentionally not changed, so this work cannot alter the website or existing Android release pipeline.

## CAPTCHA handoff

The dedicated browser page is proposed in PR #549 at `/native-captcha/`. Debug builds open the already-tested Cloudflare Pages preview alias; release builds use the production custom domain after PR #549 is deployed. The app opens that page using Android's external browser intent; it does not embed a WebView. The browser returns the one-time token to `thematch://captcha-callback`. The app checks the expected random state, token format, and five-minute age, consumes the pending state before sending the request, and lets Supabase Auth validate the token using the secret already configured in Supabase.

The custom URI scheme is a development handoff. Before public release, replace or supplement it with a verified Android App Link using the final release signing certificate fingerprint. Do not treat a callback as verified merely because the browser opened the app.
