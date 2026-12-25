# Native Android push setup

The Android app uses Capacitor Push Notifications with Firebase Cloud Messaging (FCM). The existing browser push path remains available to Chrome/PWA members. Native Android FCM tokens are saved through the existing `register-push-token` Edge Function into the existing Firestore `pushTokens` collection; no new SQL table or database schema is introduced.

## Required GitHub Actions secrets

- `MATCH_GOOGLE_SERVICES_JSON`: Firebase Android client configuration for project `the-match-c362c`. It is written to the generated Android project only during the workflow and removed after the build; it is never committed.
- `MATCH_KEYSTORE_PASSWORD`: strong password for the one permanent Android release keystore. Use the same password for the keystore store and key, and keep a secure offline backup.

## Permanent release keystore

After adding `MATCH_KEYSTORE_PASSWORD`, manually run **Create permanent Android release keystore** from the `android-push` branch in GitHub Actions. This one-time workflow generates the `match` RSA-2048 release key, encrypts it with AES-256-CBC using PBKDF2 (600,000 iterations), and commits only `keystore/match-release.jks.enc` to `android-push`. It refuses to overwrite an existing encrypted key. The plaintext keystore is created only in the temporary runner and deleted before the encrypted file is committed.

The Android release workflow decrypts that same encrypted key only inside its temporary runner, signs the APK, and removes the temporary plaintext keystore. Do not create a second key, upload a plaintext keystore, or share the password in chat. Keep the password backed up securely; losing it means the encrypted release key cannot be recovered.

The existing server-side `FIREBASE_SERVICE_ACCOUNT_JSON` remains a Supabase Edge Function secret; this branch does not change or deploy it. Never use a service-account JSON as `MATCH_GOOGLE_SERVICES_JSON`.

## Permission and registration

The app registers the native FCM token only after a member has signed in and granted Android notification permission. The token is saved with platform `android`, a stable per-install device ID, and the native origin. On logout, the current token is removed using the same signed-in account's cached access token. Re-registering a rotated token removes older token documents for the same account and device ID only.

## Privacy and message behavior

Message notifications use the sender's display name as the title. The body is capped at approximately 100 characters and follows the saved `show_message_text` preference. When that preference is off, the body is `New message`. View Once media previews remain generic through the existing message-notification trigger; no View Once media content is sent in the notification payload. Messages are tagged/grouped by sender. Taps route to the corresponding chat, matches, likes, or notification page.

## Existing installs and channel changes

On the first launch after updating, the app creates the new HIGH-importance channels `messages`, `matches_likes`, and `general`. Existing installs do not need to uninstall. Android locks a channel's sound and importance when that channel is first created; a later change to those defaults requires a new channel ID, while members can change channel settings in Android settings.

## Test

Sign in on your own Android device, enable notifications in Settings, then use the existing **Send test notification** action. Native Android sends the registered token in the test request so the test targets only that one token belonging to the signed-in account.
