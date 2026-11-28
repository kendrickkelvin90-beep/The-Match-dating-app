# The Match — Android and iOS app workspace

This folder is an isolated Capacitor workspace. The existing root website remains the source of truth and is not rewritten by mobile setup.

## Architecture

- Capacitor 8.6.x wraps a locally bundled copy of the existing The Match web client.
- `scripts/prepare-web.mjs` copies the main app and its same-origin script, stylesheet, icon, manifest, and legal-page dependencies into `www/`.
- Supabase remains the shared backend. No database migrations or production data changes are part of this workspace.
- The website's existing OneSignal browser worker is not a native push integration. Native push will be configured as a separate step after confirming the OneSignal app configuration and platform credentials.
- The app ID in `capacitor.config.json` is provisional for development and must be confirmed before store submission.

## Local commands

From this directory:

```sh
npm install
npm run prepare:web
npx cap add android
npx cap add ios
npx cap sync
```

Android builds require Android Studio and an Android SDK. iOS builds require macOS and Xcode. The GitHub Actions workflow provides unsigned CI builds so the project can be tested without a local computer.

## Important integration work before release

1. Verify every local route and static asset in the bundled app.
2. Integrate native OneSignal push and configure Android FCM and Apple APNs credentials securely.
3. Verify Supabase Google OAuth redirect/deep-link handling and Cloudflare Turnstile in WebView.
4. Add and test native camera/gallery, share, keyboard, status-bar and back-navigation behavior.
5. Test login, signup, CAPTCHA, profile/photo flows, discovery, chat, calls, coins, subscriptions and payments on real devices.
6. Configure release signing and store metadata only after the test builds pass.

Do not use a production `server.url` remote-WebView shortcut as the release architecture. The native app should load the bundled client.
