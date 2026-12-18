# Capacitor Android handoff

## Current implementation boundary

This branch adds the Capacitor 9 package/config foundation and a local fallback page. It deliberately does not edit the existing root `index.html`, application authentication, backend, database, or storage.

The repository is currently a static-site source: it had no root `package.json`, no Capacitor Android project, and no `icon.png` at the root or in `assets/`. The Android Gradle project, native Activity overrides, generated icon/splash bitmaps, and release APK therefore still require the steps below and the approved source icon.

## Required source icon

Add the approved square Match icon as `assets/icon.png` (PNG, minimum 1024 × 1024). Keep the master artwork backed up separately. Then prepare the Capacitor Assets input files according to the installed `@capacitor/assets` 4.x generator's `--help` output and run:

```sh
npm install
npx cap add android
npm run assets:generate:android
npx cap sync android
```

The icon is not synthesized from a guessed logo. No image was present in the repository to use as the source.

## Android-specific work still required

After `npx cap add android`, implement and verify the Android native Activity changes in the generated project:

- Set the main Activity to portrait in `android/app/src/main/AndroidManifest.xml`.
- Apply the app's dark header color (`#080808`) to the status bar and keep light status-bar icons.
- Handle the native back action by navigating the WebView history when possible; exit only when the current app route is the actual home route.
- Add a WebView load-error/offline view with the exact text “No internet, tap to retry” and a retry action that reloads the configured remote URL. The `www/index.html` fallback is a local startup page; Capacitor's configured remote `server.url` does not by itself guarantee automatic fallback to that page when the remote host is unreachable.
- Test the app with airplane mode enabled and after connectivity is restored.

These native changes are not represented as completed in this branch yet. They must be applied against the actual generated Capacitor Android template and tested on a device before calling the Android wrapper complete.

## Google sign-in compatibility

Google OAuth must not run inside the embedded Android WebView. Google blocks embedded user-agents for OAuth, commonly returning `disallowed_useragent`. Keep the existing web sign-in untouched for now. Before changing authentication, approve one of these approaches:

1. Use a native Google Sign-In plugin that returns an ID token, then exchange/verify it through the existing auth provider's supported native-token flow.
2. Use Firebase Authentication's native Google provider flow and bridge the resulting credential into the existing session system only after confirming compatibility with the current backend.

Do not add a plugin or modify the current auth code until that approach is approved and its client IDs, SHA-1/SHA-256 fingerprints, redirect/deep-link handling, and server-side token verification are planned.

## Create a signing keystore

Run this on a trusted computer with a JDK installed (Android Studio includes a compatible JDK). Choose a strong unique password and keep it private:

```sh
keytool -genkeypair -v -keystore match-upload-key.jks -alias match-upload -keyalg RSA -keysize 2048 -validity 10000
```

The command prompts for the keystore password, key password, and certificate identity. Do not put the passwords or keystore in Git, chat, or a shared build folder.

**Back up `match-upload-key.jks`** in at least two secure locations (for example, encrypted offline storage plus a secure password manager/file vault). Also preserve the alias and both passwords in a password manager. Losing the keystore or passwords can prevent future updates signed with the same upload key.

## Build a signed release APK in Android Studio

1. Install Android Studio and the Android SDK required by the generated Capacitor project.
2. Open the repository's `android/` folder in Android Studio and wait for Gradle sync to finish.
3. Select **Build → Generate Signed Bundle / APK**.
4. Choose **APK**, then **Next**.
5. For Key store path, select `match-upload-key.jks`; enter the keystore password, alias `match-upload`, and key password.
6. Select the **release** build variant and finish the wizard.
7. The signed APK is normally written under `android/app/build/outputs/apk/release/`. Verify the signature with Android SDK Build Tools' `apksigner verify --verbose --print-certs <apk-path>` before installing it.

For Google Play distribution, prefer an Android App Bundle and enroll in Play App Signing; retain the upload keystore because it signs future uploads. Add the relevant upload and Play app-signing certificate fingerprints to the appropriate Google OAuth/Firebase Android client configuration only after the sign-in approach is approved.

Official references:
- Google OAuth embedded-user-agent policy: https://developers.google.com/identity/protocols/oauth2/policies
- Android command-line signing: https://developer.android.com/build/building-cmdline
- Android app signing: https://developer.android.com/studio/publish/app-signing
