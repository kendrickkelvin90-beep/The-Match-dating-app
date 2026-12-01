# The Match — Android / Capacitor setup

This is an additional Android app shell for the existing static website. It does
not replace the website or its installable PWA.

## What stays unchanged

- The root `manifest.webmanifest`, `service-worker.js`, OneSignal web worker,
  website install prompt, and existing PWA/offline behaviour remain in place.
- The build script copies the current public website into `www/` for Capacitor
  and injects the native bridge into that generated copy only. It does not edit
  the production website's `index.html` or service worker.
- No Supabase schema, Auth provider, login, signup, CAPTCHA, messaging, payment,
  or push-notification configuration is changed by this setup.
- The Android app bundles local website files; it does not use a remote
  `server.url` override.

## App identity

- App name: `The Match`
- Android application ID: `online.beyondthebinarymedia.thematch`
- Web asset directory: `www`
- Capacitor major: 8 (stable 8.x packages)

## Build on a computer

Install Node.js 22 LTS, Android Studio, and the Android SDK (API 26 or newer).
Then, from the repository root:

```bash
npm install
npm run build:mobile
npx cap add android
npm run prepare:android
npx cap sync android
npx cap open android
```

If `android/` already exists, do not run `npx cap add android` again; use
`npm run cap:sync` and then `npm run cap:open`. The preparation script installs
The Match's own black-background vector logo splash resource.

In Android Studio:
1. Wait for Gradle sync to finish.
2. Connect an Android phone with USB debugging enabled, or create an emulator.
3. Select the app configuration and press Run to install a debug build.
4. For an APK, choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. The usual debug APK location is
   `android/app/build/outputs/apk/debug/app-debug.apk`.

The debug APK is for testing only. A release APK/AAB needs a signing key and
release configuration before distribution.

## Native behaviour included

- Android hardware back uses web history first and exits only at the first page.
- Status bar is configured for a dark background with light icons.
- Splash screen background is black; the generated Android project receives The Match's own vector M logo on black.
- Clearly labelled Like and Pass controls receive light haptic feedback;
  the native bridge also exposes `window.TheMatchNative.haptic('match')`
  for the confirmed-match UI to call. The bridge never blocks or changes an
  existing action.
- `window.TheMatchNative.share({ title, text, url })` opens Android sharing.
  It is guarded and returns `false` on the ordinary website.

## Android permissions to add only when the corresponding native feature is wired

Do not request permissions at app launch. Add the manifest permission and
runtime prompt at the point the user starts the relevant feature:

- Camera: `android.permission.CAMERA`.
- Voice/video calls: `android.permission.RECORD_AUDIO`; add CAMERA for video.
- Location: `android.permission.ACCESS_COARSE_LOCATION` and, only when
  required, `android.permission.ACCESS_FINE_LOCATION`.
- Photos: prefer Android's system Photo Picker. Avoid broad
  `READ_MEDIA_IMAGES` / legacy storage access for ordinary photo selection.

This initial shell does not add camera, microphone, location, photo, or native
push plugins and does not prompt for any of these permissions.

## Supabase Auth redirect review — manual, not applied

Capacitor's default Android WebView origin is `https://localhost`. Before
testing sign-in or OAuth in the native shell, review the actual callback flow
and add the required exact callback URL(s) to Supabase Auth's URL allow list.
Do not remove the existing production site URL or its redirect URLs.

For a flow that intentionally returns to the WebView, the local origin may
need to be allow-listed as `https://localhost/**`. The Google OAuth provider's
authorized redirect URI to Supabase remains the Supabase callback endpoint
(`https://rxbdmgzmwhjnkcclyrcq.supabase.co/auth/v1/callback`); this is not the
same as the final app deep link. Google sign-in and password-reset return
handling must be tested before enabling native distribution. No Supabase or
Google console settings are changed by this PR.

## PWA and website installation

Keep installing from the live website exactly as before. The Capacitor build
uses a generated `www/` copy and does not replace or disable the PWA install
prompt, manifest, or service worker. The Android APK is a separate optional
installation route.
