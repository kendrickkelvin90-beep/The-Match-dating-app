# The Match native Android foundation

This is an independent Kotlin + Jetpack Compose Android application. It is deliberately separate from the existing Capacitor website package.

## Current scope

- Native Android activity and Compose UI.
- Native navigation between a welcome screen and a clearly labelled foundation-preview screen.
- Existing Android application ID and version identity retained.
- A typed native registration-answer model that mirrors the existing signup metadata keys and option values.
- Validation for adult eligibility, safety commitment, all three legal/privacy consents, required onboarding answers, and phone/recovery-email formatting.
- Unit tests for the registration contract.

## Not yet implemented

This preview does **not** authenticate, connect to Supabase, load member profiles, show Discover, send chat messages, request camera/location permissions, or register push notifications. It is not a replacement APK and must not be distributed to members.

The registration model is not a claim that signup is connected. Native auth still needs secure session handling, email confirmation, password reset, Google callback verification, and post-auth profile completion. The existing website remains unchanged.

## Build and test

Requires JDK 17+ and Gradle 8.9, Android SDK platform 35, and Android build tools. From this directory:

```sh
gradle testDebugUnitTest
gradle assembleDebug
```

The separate GitHub Actions workflow runs the unit tests before assembling the preview APK. The current Capacitor APK workflow is intentionally not changed, so this work cannot alter the website or existing Android release pipeline.

## CAPTCHA handoff foundation

The native branch now contains a small, unit-tested callback validator for the external-browser Turnstile flow. It creates a random state value, builds the dedicated challenge URL, and accepts a callback token only when the scheme, callback host, state, token length, and token format match the pending request. The five-minute lifetime is checked by the caller.

This is **not yet wired into a Forgot Password screen or Supabase Auth request**. The separate web bridge is proposed in PR #549 at `/native-captcha/`. When the native flow is connected, the app must pass the returned token to Supabase Auth's `resetPasswordForEmail(..., captchaToken = token)`; the app must never contain the Turnstile secret or try to validate the token itself.

The `thematch://captcha-callback` scheme is a development handoff. Before public release, replace or supplement it with a verified Android App Link using the final release signing certificate fingerprint. Do not treat a callback as verified merely because the browser opened the app.
