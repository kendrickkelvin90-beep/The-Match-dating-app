# The Match Android Native Migration — Initial Audit

Date: 2026-12-26
Branch: `native-android-foundation`
Repository: `kendrickkelvin90-beep/The-Match-dating-app`

## Scope and safety

This is an Android-client migration only. The production website, Render service, Supabase project/schema/auth, storage buckets, DNS, existing account data, and the advertiser portal are out of scope. No merge, deployment, database write, notification send, or member-facing test is authorised by this audit.

Preserve the existing user journeys and product rules: welcome/signup, quick setup, email/password and Google sign-in, Cloudflare Turnstile, profile completion/editing, Discover, private discovery lanes, Nearby/location consent, Matches, Likes, Messages/chat, notifications, Events, verification, Premium/payments, wallet/coins, referrals, settings/privacy, and admin-only tools. Preserve existing safety, privacy, and access checks.

## What the repository currently contains

- The current app entry point is a very large root `index.html` (about 1.39 MB / 30,484 lines at the audited branch head). Its UI, substantial application logic, and CSS are interleaved in one document with inline scripts.
- Navigation is currently a JavaScript `show(id)` function that toggles HTML panels by their IDs, maintains page history, and updates a fixed bottom navigation. `assets/back-navigation.js` adds browser-history handling for pages, overlays, profile edit steps, and the chat screen.
- The current Capacitor configuration uses app ID `com.beyondthebinary.match`, app name `The Match`, and `webDir: 'www'`. The build copies the website into `www`; Capacitor therefore displays the existing HTML interface in its Android WebView.
- Existing Capacitor plugins include App, Splash Screen, Status Bar, Push Notifications, and Local Notifications. These provide native capabilities, but do not make the existing HTML panels native Android screens.
- The entry document currently loads Supabase JS, Cloudflare Turnstile, Firebase messaging, OneSignal web SDK, Leaflet/map libraries, and numerous app scripts. Several third-party browser SDK dependencies must be inventoried and replaced or adapted deliberately, not removed blindly.
- Camera-based verification currently uses `navigator.mediaDevices.getUserMedia` from the web UI. Other media flows include profile photos, stories, chat attachments, view-once media, and event posters; each needs a native permission/picker/camera strategy and regression tests.
- The repository has a small `src/` directory containing the native push bridge, not a pre-existing React Native, Flutter, or native Compose application. The current source is a static HTML/JavaScript app, not a React/Vue SPA.

## Existing app screen inventory

These are the main screen/panel IDs found in the current entry document. Some are nested flows or admin-only pages, not separate bottom-navigation destinations.

### Account and onboarding
- `welcome`, `onboarding`, `auth`, `reset`
- `profile` (profile home, preview, photo gallery, and multi-step edit flow)
- `verificationPage` (including selfie camera and preview)

### Main member experience
- `discover` (stories, filters, profile cards, likes/events shortcuts)
- `nearbyPage` (map and card/list modes, location permission/consent)
- `matches`, `matchCelebrationPage`, `memberProfilePage`
- `likes`
- `messages`, `chatPage`, `callHistoryPage`, voice-call UI/history
- `notificationsPage`
- `eventsPage` (browse, details, create, my events, and admin/report panels)

### Account, preferences, and monetisation
- `discoveryPreferencesPage` (separate straight and queer preference controls)
- `settings`
- `premium`, `coinWalletPage`, `referralsPage`

### Restricted/admin flows
- `adminPanel` and its member, verification, payment, report, analytics, city-alias, and storage-migration tools
- Modal/sheet/viewer flows include logout confirmation, terms review, story viewer, event details/flyer viewer, chat media preview/full viewer, safety/report dialog, and chat action sheets.

## Migration implications

A full native UI cannot be achieved by merely adding more Capacitor plugins or hiding browser chrome. The current business logic and screens are tightly coupled to DOM elements, global functions, and browser APIs. Replacing the WebView wholesale without first extracting and reproducing those behaviours would put authentication, chat, discovery rules, media, and account safety at risk.

The safe target architecture is a native Android presentation layer and navigation system, backed by the existing production services and existing data model. The web client remains unchanged. During development, any legacy WebView bridge must be an explicitly temporary compatibility layer and must not be represented as a completed native screen. The final APK should not expose browser navigation, website tabs, browser address UI, or website-style install prompts.

## Proposed delivery sequence

1. **Architecture and contract inventory** — map each screen, entry point, permission, data operation, realtime subscription, and business rule to its current implementation. Identify reusable service/API boundaries and all browser-only dependencies.
2. **Native Android foundation** — establish app navigation, theme/design tokens, lifecycle/back handling, secure session handling, network/error states, and native permission/media abstractions without changing the website or backend.
3. **Authentication and onboarding parity** — implement and test signup, login, Google sign-in, CAPTCHA/anti-abuse integration, password reset, and quick setup before moving on.
4. **Core member journeys** — migrate profile, Discover, Nearby, Matches, Likes, member profiles, Messages/chat, and notifications in controlled slices.
5. **Media and secondary features** — migrate camera verification, profile/story/chat/event media, Events, calls, Premium/payments, wallet, referrals, and settings.
6. **Regression and release verification** — automated build/type/static checks plus Android emulator/device tests for every preserved journey, permissions, lifecycle, offline/reconnect, deep links, push open actions, and accessibility. Only then prepare a signed test APK for explicit approval.

Each slice must have a written scope, tests, and evidence. No slice should alter production data or backend configuration unless separately approved.

## Important decision to resolve before broad implementation

The requested end state is native Android screens rather than website screens inside a WebView. That requires a genuine client UI migration, not a cosmetic Capacitor wrapper change. The existing backend and website can remain in place, but the Android client must progressively replace the DOM-coupled presentation and browser-dependent flows. Do not claim the APK is fully native until the remaining member-facing screens have actually been migrated and verified.
