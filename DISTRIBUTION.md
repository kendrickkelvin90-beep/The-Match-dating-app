# The Match — direct app distribution

The website and installable PWA remain available. This guide adds an optional
signed Android APK route; it does not replace the website or iPhone Home Screen
installation.

## Release in five steps

1. **Create the permanent Android signing key.** On a computer with a JDK, or
   in Termux after installing Java, run:

   ```bash
   keytool -genkeypair -v -keystore thematch-release.jks -alias thematch-release -keyalg RSA -keysize 4096 -validity 10000
   ```

   Use a strong unique password and keep the alias `thematch-release`.
   Never commit the `.jks` file or its password to Git.

2. **Back up the key before publishing.** Keep two encrypted backups in
   separate safe places (for example, an encrypted cloud vault and an offline
   USB/secure storage). Keep the passwords in a password manager. Losing this
   key can prevent future APK updates from installing over the existing app.

3. **Add four GitHub Actions repository secrets.** In the repository, open
   **Settings → Secrets and variables → Actions → New repository secret**.
   Convert the keystore to one base64 line with
   `base64 -w 0 thematch-release.jks`, then add:

   | Secret name | Value |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | One-line base64 output of the JKS file |
   | `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
   | `ANDROID_KEY_ALIAS` | `thematch-release` |
   | `ANDROID_KEY_PASSWORD` | Key password |

   Do not paste these values into chat, source files, commits, or pull requests.
   In Termux, the same `base64 -w 0` command can be used after Java is installed.

4. **Create and push a version tag** after the release workflow is on the
   approved branch, for example `v1.0.0`. A tag must match
   `vMAJOR.MINOR.PATCH`. GitHub Actions builds the signed release APK and
   publishes `TheMatch-v1.0.0.apk` on the matching GitHub Release. Android
   versionCode is calculated from the tag and versionName is the tag without
   the leading `v`.

5. **Install and verify on real phones.** Download only from The Match's
   official GitHub Release, install on Android, then confirm the app opens,
   login/signup and Google sign-in work, profile/photos and chat load, and
   notifications behave as expected. Test an upgrade over the previous APK;
   do not uninstall first. Keep the PWA install path available as a fallback.

## Build and signing safeguards

- The PR workflow continues to build a **debug APK** for testing.
- The release workflow runs only when a semantic-version tag is pushed.
- The signing key is decoded only into the temporary GitHub Actions runner
  directory and is not uploaded as an artifact or committed.
- The APK is signed with the same configured release key on every release.
- Before publishing, Android `apksigner` verifies the APK signature and prints the signing certificate details.
- No Supabase settings, Auth redirect URLs, login/signup code, CAPTCHA,
  messaging, payment or push configuration are changed by this release setup.
- Android signing secrets are not needed for pull-request debug builds.

## Important dependency

The signed-release workflow uses the Capacitor Android foundation in the
separate **Add Android Capacitor shell without replacing PWA** pull request.
Review and approve that foundation before merging this release workflow.
