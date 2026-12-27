# The Match Android live updates

## Architecture

The Android app uses `@capawesome/capacitor-live-update` 9.x with Capacitor 9. The plugin is MIT-licensed and supports self-hosted ZIP bundles. The web bundle and manifest are hosted as GitHub Release assets and a small manifest file on the `android-push` branch. No Render, DNS, Supabase, database or notification changes are part of this delivery path.

## Signing

- `keys/live-update-public.pem` is embedded in the APK and is not secret.
- The matching RSA private key is stored only as the GitHub Actions repository secret `MATCH_LIVE_UPDATE_PRIVATE_KEY`.
- The publisher signs the ZIP's SHA-256 digest with RSA/SHA-256.
- It also signs the canonical compatibility manifest with the same RSA key.
- The Android plugin verifies the ZIP checksum and signature; the app independently verifies the manifest signature before trusting the bundle URL or native version range.
- The publishing workflow checks that the secret's derived public key exactly matches the public key embedded in the APK.

Never commit the private key or place it in the app bundle.

## Native compatibility

Every manifest contains `minNativeVersionCode` and `maxNativeVersionCode`. The app reads its installed Android versionCode from the native plugin and refuses bundles outside that range. The default range for this APK is 5–5. If a future native APK changes plugins, permissions, Capacitor or native project files, it must be built and installed first; the live update cannot add native code.

## Runtime behaviour

1. On launch, the app confirms the current bundle with `LiveUpdate.ready()` before checking for an update.
2. It checks the manifest on launch and whenever Android returns the app to the foreground.
3. It downloads a compatible bundle asynchronously in the background.
4. The checksum, ZIP signature and manifest signature are verified before it is queued.
5. The new bundle is set as the next bundle and is activated on the next app launch, not in the middle of a session.
6. If the new bundle fails to report readiness within 30 seconds, the plugin resets the app to the APK's original bundled web assets and blocks that failed bundle.
7. If the network, manifest, download, checksum or signature check fails, the current bundle is left unchanged.

## Configure the publisher secret

In GitHub, open the repository Settings → Secrets and variables → Actions → New repository secret.

- Name: `MATCH_LIVE_UPDATE_PRIVATE_KEY`
- Value: the complete contents of the private PEM file supplied separately.

Do not add the private key to the repository. The APK build does not require this secret; publishing a signed OTA update does.

## Publish a web-only update

### Without merging this preview branch

GitHub only exposes the manual `workflow_dispatch` button for workflows present on the repository's default branch. We are keeping this preview unmerged, so the branch also supports a request-file trigger:

1. Open `live-updates/publish-request.json` on the `android-push` branch.
2. Change `operation` from `disabled` to `publish`.
3. Set `sourceBranch`, `minNativeVersionCode`, `maxNativeVersionCode`, and `releaseNotes`.
4. Commit that one file. The publish workflow runs automatically. It does not build an APK.

When this workflow is eventually available on the default branch, the Actions `Run workflow` button can be used instead.

The workflow builds only the web bundle, signs it, uploads a GitHub Release containing the ZIP and signed manifest, and updates `live-updates/latest.json`. The Android APK workflow ignores changes under `live-updates/**`, so this request and manifest do not create another APK.

## Roll back

1. Open the GitHub Releases page and copy the tag of the last known-good `match-web-update-...` release.
2. Edit `live-updates/publish-request.json` on `android-push`.
3. Set `operation` to `rollback`, put the copied tag in `rollbackReleaseTag`, and keep the native version range compatible with the installed APK.
4. Commit that file. The workflow verifies and re-signs the old manifest, then points it to that earlier signed bundle. Devices download it and activate it at their next app launch.

A bundle that fails its startup-ready check is automatically rolled back to the original APK-bundled web assets without waiting for a manual workflow.

## APK boundary

Install the 1.0.5 / versionCode 6 APK once to add the native updater and its public verification key. Future HTML, CSS, JavaScript and asset-only changes can use this OTA path. Any native plugin, Kotlin/Java, Android permission, Capacitor or native configuration change still requires a new APK.
