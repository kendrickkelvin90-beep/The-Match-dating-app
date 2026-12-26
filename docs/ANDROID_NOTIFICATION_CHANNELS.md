# The Match Android notification channels

The native Android app creates these channels in `OneSignalManager.initialize()` before initializing the OneSignal SDK:

| Channel ID | Purpose | Sound |
|---|---|---|
| `match_messages` | Incoming direct messages | Soft Wooden Tick |
| `match_messages_silent` | Direct messages when sound is disabled | Silent |
| `match_matches` | New matches and likes | The Match Spark |
| `match_matches_silent` | Matches and likes when sound is disabled | Silent |
| `match_general` | Other app updates | Silent |

The existing `send-notification` Edge Function already selects these channel IDs according to notification type and the member's saved `notification_sound` preference. Message notifications use `match_messages`; matches and likes use `match_matches`. Other notification types use the silent general channel.

## Original sound assets

- `native-android/app/src/main/res/raw/match_spark.wav` is the three-note Spark: 523.25, 659.25, and 783.99 Hz, shifted down two semitones, staggered 85 ms apart, with a 420 ms decay.
- `native-android/app/src/main/res/raw/match_message_tick.wav` is the short 73 ms wooden-style tick: filtered noise centered at 920 Hz shifted down two semitones, plus a descending triangle tone from 310 Hz to 165 Hz, also shifted down two semitones.

Both are synthesized audio assets made for The Match; no recordings or third-party music are included. The foreground website uses the matching Web Audio sound design. Android notification channels provide the sound when the app is backgrounded or closed.

## Important Android behavior

Android locks a channel's sound and importance after the channel is created. These channel IDs are new to the native app branch. If a future release needs a different sound, create new channel IDs rather than attempting to overwrite the existing channels. Members can also change channel settings in Android Settings → Apps → The Match → Notifications.

## Firebase and OneSignal

Native push delivery still depends on the existing Firebase FCM configuration in OneSignal and the app's Firebase build configuration. Do not commit service-account credentials or `google-services.json` to the repository.
