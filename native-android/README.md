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
