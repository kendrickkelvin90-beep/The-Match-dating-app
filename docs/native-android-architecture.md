# The Match — Native Android Architecture Decision

Date: 2026-12-26
Branch: `native-android-foundation`
Status: proposed implementation architecture; no production integration yet.

## Decision

Build a dedicated Android client with Kotlin and Jetpack Compose. Keep the existing website and its HTML/JavaScript implementation as a separate product surface. The native APK must not load the member application from a remote website or package the existing member HTML as its primary UI.

The current Capacitor project is not the native UI foundation: its build copies `index.html` and web assets into `www/`, and `capacitor.config.ts` points Capacitor at that directory. The existing Android release workflow also checks out `android-push` explicitly. Do not repurpose that workflow or branch for native migration.

## Target architecture

- **Presentation:** Kotlin + Jetpack Compose, Material 3 components themed to The Match. Native navigation and Android back handling.
- **Application/domain:** screen state holders and use cases, with explicit loading, empty, error, offline, and retry states.
- **Data:** Android repositories using HTTPS APIs against the existing Supabase project. Keep the current Supabase project, database, Auth, Edge Functions, and storage; do not introduce a second backend or schema changes.
- **Session:** encrypted Android-backed session storage; refresh and sign-out lifecycle; no session/token values in logs.
- **Realtime:** native WebSocket/realtime adapter with reconnect and lifecycle handling. Chat delivery/read semantics must match the existing client before cutover.
- **Media:** Android Photo Picker, camera intents/CameraX where required, runtime permissions, upload signing and existing storage policy. Never expose exact member location.
- **Push:** preserve the existing FCM registration and notification contracts, then replace web-page navigation targets with typed native navigation destinations.
- **Website:** remains on its current hosting/deployment path and is not modified by Android UI work.

## Mandatory authentication and abuse-prevention gate

The existing member entry document loads Supabase JS and Cloudflare Turnstile. A native client cannot simply remove Turnstile or silently bypass its challenge. Before authentication implementation, document and test the currently enforced server-side verification contract and choose a supported native-compatible anti-abuse flow with the owner. Google sign-in must use a native Android identity flow and the existing Supabase Google provider configuration; callback, SHA fingerprints, package identity, and token audience must be verified. Email/password, password reset, signup, quick setup, session refresh, and logout require parity tests.

No authentication screen may be switched over until all of these paths work against the existing project without weakening abuse controls.

## Migration order and acceptance gates

1. **Contract extraction (current):** map each existing screen to its current DOM ID, entry function, data reads/writes, Edge Function calls, realtime subscriptions, media permissions, and access checks. Record unknowns instead of assuming.
2. **Android shell:** create an independent Gradle Android app target and Compose navigation/theme foundation. Confirm a clean debug build and that the APK contains no remote-site entry URL or member-web bundle.
3. **Authentication:** implement and test signup, login, Google sign-in, CAPTCHA/anti-abuse, reset, session persistence, logout, and quick setup. Do not cut over until all pass.
4. **Core member journeys:** migrate profile, Discover/private lanes, Nearby, Matches, Likes, member profile, Messages/chat, and notifications in separately reviewable slices.
5. **Secondary journeys:** verification, Events, calls, Premium/payments, wallet/coins, referrals, settings/privacy, and admin-only flows.
6. **Release:** regression tests, Android device tests, security review, signed APK verification, and owner approval before any distribution.

Each slice must have a written scope and test evidence. Do not merge, deploy, send notifications, contact members, mutate production data, or change backend configuration as part of this architecture phase.

## Explicit non-goals

- No edits to the website, Render service, Supabase schema/configuration, storage buckets, DNS, or advertiser portal.
- No removal or bypass of CAPTCHA, account checks, lane privacy, location consent, moderation, payment checks, or other security controls.
- No WebView fallback presented as a completed native screen.
- No APK release, tester distribution, Play Store submission, or production cutover without separate approval.

## Known implementation constraints

- The existing member app is a large static HTML/JavaScript document with global functions and DOM-coupled logic, not an existing React Native/Flutter/Compose app.
- Capacitor plugins currently provide native shell capabilities, but the main member UI remains HTML.
- The current Android build workflow explicitly checks out `android-push`; a dedicated native workflow must be added only after the new Gradle project can build independently.
- Cloudflare Turnstile and browser-only SDK integrations require explicit native equivalents or a supported server-verified challenge design. They must not be removed as a shortcut.
- Supabase operations, Edge Function payloads, authorization rules, and realtime event contracts must be extracted from the existing code before implementing native repositories.
