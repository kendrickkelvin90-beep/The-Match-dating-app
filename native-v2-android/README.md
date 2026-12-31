# The Match — native-v2 Android foundation

This is a clean native Android foundation on the `native-v2` Git branch. It is deliberately separate from the archived legacy implementation in `native-android/`; no legacy files are deleted or rewritten.

## Foundation

- Kotlin + Jetpack Compose + Material 3.
- Gold brand accent `#C9A24B`, following the device dark/light theme.
- Native Android splash screen using the Match logo mark.
- Native navigation with signed-out routing to Welcome and an existing encrypted-session placeholder routing to Discover.
- AES-GCM session storage backed by Android Keystore.
- Preview-only Diagnostics, opened by long-pressing the Welcome logo.
- A shared 15-second coroutine timeout policy for network work.
- Supabase project URL is pinned to the existing project. The publishable key is intentionally left unset in this foundation commit; it will be injected through a GitHub Actions secret when the native Supabase client is implemented.

## Safety boundaries

- Package ID remains `com.beyondthebinary.match`.
- Version code is incremented to 3; version name is 1.0.2.
- No website, production, database, RLS, auth rules, Edge Functions, DNS, or secrets are changed.
- No WebView is included.
- The legacy `native-android/` project remains untouched.

## Build

The branch workflow compiles and runs unit tests, then creates a debug-signed compile-check APK. That artifact is **not an install/update candidate** because the existing preview signing key has not yet been connected to this new build. Do not install it over the existing app. A properly signed preview APK requires the existing signing configuration to be verified and injected through GitHub Actions secrets.
