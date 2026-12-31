# Native-v2 Android push setup

The native-v2 app uses the existing Firebase project `the-match-c362c` and the existing Supabase Edge Function `register-push-token`. It does not create new tables, change RLS, or deploy functions.

## One-time Android app config

1. In Firebase Console, open project `the-match-c362c`.
2. Register an Android app with package name `com.beyondthebinary.match` if one is not already registered.
3. Download that Android app's `google-services.json`.
4. In GitHub repository Settings → Secrets and variables → Actions, create a repository secret named `GOOGLE_SERVICES_JSON` and paste the complete file contents.
5. Run the native-v2 preview workflow again. The workflow writes the secret into the Android app module only during the build; the JSON is not committed.

Do not paste the file into a chat or commit it to the repository.

## Existing server configuration

The existing `register-push-token` and `send-notification` Supabase Edge Functions use the existing `FIREBASE_SERVICE_ACCOUNT_JSON` secret to register and deliver FCM tokens through the Firestore `pushTokens` collection. No new Edge Function or paid provider is required. If the registration function responds that push is not configured, the existing server secret needs to be checked in Supabase; do not create or rotate it without approval.

## Android behavior

- The native app requests Android 13+ notification permission from the Notifications screen.
- After sign-in or session restoration, the FCM token is registered against the existing authenticated member using the existing function.
- FCM notification taps route to the relevant native screen.
- Notification channels use the backend's existing IDs: `messages`, `matches_likes`, and `general`.
- Messages use the existing wooden tick sound; matches/likes use the existing Match Spark sound; general alerts are silent.
- The monochrome white M vector is used as the small notification icon.
- Android channel sound is controlled by Android once the channel has been created. Members can change it under Settings → Apps → The Match → Notifications.
- Like notifications are rendered with generic wording and never route to an individual liker.

Actual delivery must be tested on a physical Android device after the Firebase JSON secret is present and notification permission is granted. The compile-only APK is not a release-signed installable build.
