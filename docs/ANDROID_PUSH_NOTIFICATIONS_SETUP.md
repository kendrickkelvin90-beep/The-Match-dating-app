# Native Android push setup

The Android app uses Capacitor Push Notifications with Firebase Cloud Messaging (FCM). The existing browser push path remains available to Chrome/PWA members. Native Android FCM tokens are saved through the existing `register-push-token` Edge Function into the existing Firestore `pushTokens` collection; no new SQL table or database schema is introduced.

## Required GitHub Actions secrets

- `MATCH_GOOGLE_SERVICES_JSON`: Firebase Android client configuration for project `the-match-c362c`. It is written to the generated Android project only during the workflow and is never committed.
- `MATCH_KEYSTORE_BASE64`: base64-encoded Android release keystore.
- `MATCH_KEYSTORE_PASSWORD`: release keystore password.
- `MATCH_KEYSTORE_ALIAS`: key alias.
- `MATCH_KEY_PASSWORD`: key password (may be set to the same value as `MATCH_KEYSTORE_PASSWORD` if that is how the keystore was created).

The workflow reports whether each secret is present without printing its value. The keystore file is decoded only inside the runner and removed after signing. Never upload service-account JSON or private keys to GitHub.

The existing server-side `FIREBASE_SERVICE_ACCOUNT_JSON` remains a Supabase Edge Function secret; this branch does not change or deploy it.

## Permission and registration

The app registers the native FCM token only after a member has signed in and granted Android notification permission. The token is saved with platform `android`, a stable per-install device ID, and the native origin. On logout, the current token is removed using the same signed-in account's cached access token. Re-registering a rotated token removes older token documents for the same account and device ID only.

## Privacy and message behavior

Message notifications use the sender's display name as the title. The body is capped at approximately 100 characters and follows the saved `show_message_text` preference. When that preference is off, the body is `New message`. View Once media previews remain generic through the existing message-notification trigger; no View Once media content is sent in the notification payload. Messages are tagged/grouped by sender. Taps route to the corresponding chat, matches, likes, or notification page.

## Existing installs and channel changes

On the first launch after updating, the app creates the new HIGH-importance channels `messages`, `matches_likes`, and `general`. Existing installs do not need to uninstall. Android locks a channel's sound and importance when that channel is first created; a later change to those defaults requires a new channel ID, while members can change channel settings in Android settings.

## Test

Sign in on your own Android device, enable notifications in Settings, then use the existing **Send test notification** action. Native Android sends the registered token in the test request so the test targets only that one token belonging to the signed-in account.
