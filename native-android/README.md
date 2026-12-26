# The Match Android website-parity preview

## Current app architecture

The Android app uses native Jetpack Compose screens for the welcome page, email/password sign-in, account creation, password recovery, and password update. After a successful native sign-in, it opens the existing The Match website bundle inside a secured Android WebView.

The website bundle is built from the repository's existing `index.html`, root-level static files, and the `assets`, `icons`, `images`, `fonts`, `media`, and other configured static directories by `copy-web.js`. Internal website pages therefore use the same website interface and feature code rather than a separate, reduced set of Android pages.

The website currently contains the main member and admin sections, including Discover, Nearby, Matches, Likes, Messages and chat, member profiles, calls, discovery preferences, settings, Premium, referrals, notifications, events, and admin tools. Availability of a page or control in the bundle does not by itself prove its live backend operation or device behavior; those still require testing.

## Native authentication and appearance

- Email/password sign-in and account creation use the existing Supabase Auth project.
- Signup keeps the existing registration-answer metadata and consent validation.
- Password recovery uses the app's registered `thematch://password-recovery` callback.
- Google sign-in uses Supabase OAuth with PKCE and the `thematch://oauth-callback` app callback.
- The Google OAuth redirect URL `thematch://oauth-callback` must be added to the Supabase Auth URL Configuration allow list. The Google provider must remain enabled and correctly configured in Supabase and Google Cloud before this flow can work end-to-end.
- Native welcome, sign-in, signup, and recovery screens support dark and light themes. The preference is saved on the device and synchronised with the website's `theMatchTheme` preference when the WebView starts or the website theme is changed.
- The native app does not add a CAPTCHA widget to its sign-in or signup screens.

## WebView security and device integration

- The website is bundled in the APK and served using AndroidX WebViewAssetLoader on the Match website origin.
- The native bridge accepts messages only from the bundled HTTPS origin and main frame.
- The native session is handed to the website at startup and refreshed session values are saved in encrypted native storage.
- Website logout clears the native session and OneSignal identity.
- File selection, camera/microphone permissions, and geolocation are mediated by Android permission prompts.
- External HTTP(S) destinations are opened outside the bundled app view.
- Browser service-worker push registration is disabled inside the native WebView to avoid conflict with native push.

## Known integration requirements and verification still outstanding

- Android push delivery is not ready until the Firebase Android app for package `com.beyondthebinary.match` is configured, its `google-services.json` is supplied securely to the build, and the OneSignal FCM v1 credentials are configured. Never commit private service-account keys.
- Google OAuth must be tested with the Supabase redirect allow list configured.
- Device testing is still required for sign-in, signup, Google sign-in, recovery, session refresh, logout, every main member/admin page, uploads, camera/microphone, Nearby location, Android Back behavior, and both themes.
- Automated CI can validate website bundle creation, JavaScript syntax, native unit tests, and APK assembly. It cannot prove that every live backend action or every Android device interaction works.
- The current work is on the `native-android-website-parity` development branch and draft PR #557. It is not merged or released, and the production website, member database, and existing release pipeline must remain untouched until separately approved.

## Build and validation

Requires JDK 21, Gradle 8.9, Android SDK platform 35, and Android build tools. From the `native-android` directory:

```sh
gradle testDebugUnitTest
gradle assembleDebug
```

The `.github/workflows/native-android-foundation.yml` workflow runs native unit tests before assembling and uploading the preview APK.
