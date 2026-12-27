# The Match Android notification channels

The native Android app creates these channels at first launch:

| Channel ID | Purpose | Importance | Sound |
|---|---|---|---|
| `messages` | Direct messages | High | Original Match tone |
| `matches_likes` | Matches and likes | High | Original Match tone |
| `general` | Other app updates | High | Silent |

All channels use the white-on-transparent `ic_stat_notification` small icon and notification accent `#C9A24B`.

## Original sound and licence

`match_notification.wav` is an original short three-note tone synthesized from sine waves by `scripts/prepare-android-notifications.mjs`. It contains no samples, recordings, third-party melody, or external audio. It is original project-created audio and may be used in The Match.

## Existing installs and channel changes

When an existing Android installation updates to this release and the member opens The Match, Android runs the updated app and creates any missing channels. The new IDs are `messages`, `matches_likes`, and `general`; any older channel IDs remain in Android settings and are not silently repurposed. Android fixes a channel's sound and importance when that channel is first created. Members can change its settings in Android Settings → Apps → The Match → Notifications. A future app release that changes the default sound/importance must use a new channel ID; it cannot overwrite an existing channel's settings.
