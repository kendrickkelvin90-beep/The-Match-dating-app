# The Match native Android foundation

This is an independent Kotlin + Jetpack Compose Android application. It is deliberately separate from the existing Capacitor website package.

## Current scope

- Native Android activity and Compose UI.
- Native navigation between a welcome screen and a clearly labelled foundation-preview screen.
- Existing Android application ID and version identity retained.

## Not yet implemented

This preview does **not** authenticate, connect to Supabase, load member profiles, show Discover, send chat messages, request camera/location permissions, or register push notifications. It is not a replacement APK and must not be distributed to members.

## Build

Requires JDK 17+ and Gradle 8.9, Android SDK platform 35, and Android build tools. From this directory:

```sh
gradle assembleDebug
```

The current Capacitor APK workflow is intentionally not changed. The native app gets a separate CI workflow so its build cannot alter the website or existing Android release pipeline.
