import fs from "node:fs";
import path from "node:path";

const javaRoot = "android/app/src/main/java/com/beyondthebinary/match";
const rawRoot = "android/app/src/main/res/raw";
const drawableRoot = "android/app/src/main/res/drawable";
const valuesRoot = "android/app/src/main/res/values";
fs.mkdirSync(javaRoot, { recursive: true });
fs.mkdirSync(rawRoot, { recursive: true });
fs.mkdirSync(drawableRoot, { recursive: true });
fs.mkdirSync(valuesRoot, { recursive: true });

const mainActivity = `package com.beyondthebinary.match;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createMatchNotificationChannels();
    }

    private void createMatchNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        Uri sound = Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.match_notification);
        createChannel(manager, "messages", "Messages", "Direct message notifications", sound, attributes);
        createChannel(manager, "matches_likes", "Matches and likes", "New matches and likes", sound, attributes);
        createChannel(manager, "general", "General", "Other The Match notifications", null, attributes);
    }

    private void createChannel(NotificationManager manager, String id, String name, String description, Uri sound, AudioAttributes attributes) {
        NotificationChannel channel = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(description);
        channel.enableVibration(true);
        channel.setShowBadge(true);
        channel.setLightColor(Color.rgb(201, 162, 75));
        channel.setSound(sound, sound == null ? null : attributes);
        manager.createNotificationChannel(channel);
    }
}
`;
fs.writeFileSync(path.join(javaRoot, "MainActivity.java"), mainActivity);

const icon = `<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path android:fillColor="#FFFFFFFF"
        android:pathData="M3,20 L3,4 L12,14 L21,4 L21,20 L17,20 L17,12 L12,18 L7,12 L7,20 Z" />
</vector>
`;
fs.writeFileSync(path.join(drawableRoot, "ic_stat_notification.xml"), icon);
fs.writeFileSync(path.join(valuesRoot, "match_notification_colors.xml"),
  `<resources><color name="match_notification_gold">#C9A24B</color></resources>\n`);

const manifestPath = "android/app/src/main/AndroidManifest.xml";
let manifest = fs.readFileSync(manifestPath, "utf8");
const metadata = [
  '<meta-data android:name="com.google.firebase.messaging.default_notification_icon" android:resource="@drawable/ic_stat_notification" />',
  '<meta-data android:name="com.google.firebase.messaging.default_notification_color" android:resource="@color/match_notification_gold" />'
];
for (const entry of metadata) {
  const name = entry.match(/android:name="([^"]+)"/)[1];
  if (!manifest.includes(name)) manifest = manifest.replace("</application>", "        " + entry + "\n    </application>");
}
fs.writeFileSync(manifestPath, manifest);

// Original three-note tone synthesized from sine waves; no third-party recording.
const sampleRate = 44100;
const notes = [
  { frequency: 784, duration: 0.13 },
  { frequency: 988, duration: 0.13 },
  { frequency: 1175, duration: 0.20 }
];
const samples = [];
for (const note of notes) {
  const count = Math.floor(sampleRate * note.duration);
  for (let i = 0; i < count; i++) {
    const t = i / sampleRate;
    const envelope = Math.min(1, i / (sampleRate * 0.008)) *
      Math.min(1, (count - i) / (sampleRate * 0.035));
    samples.push(Math.round(Math.sin(2 * Math.PI * note.frequency * t) * envelope * 0.32 * 32767));
  }
  samples.push(...new Array(Math.floor(sampleRate * 0.035)).fill(0));
}
const dataSize = samples.length * 2;
const wav = Buffer.alloc(44 + dataSize);
wav.write("RIFF", 0); wav.writeUInt32LE(36 + dataSize, 4); wav.write("WAVE", 8);
wav.write("fmt ", 12); wav.writeUInt32LE(16, 16); wav.writeUInt16LE(1, 20);
wav.writeUInt16LE(1, 22); wav.writeUInt32LE(sampleRate, 24);
wav.writeUInt32LE(sampleRate * 2, 28); wav.writeUInt16LE(2, 32);
wav.writeUInt16LE(16, 34); wav.write("data", 36); wav.writeUInt32LE(dataSize, 40);
samples.forEach((sample, index) => wav.writeInt16LE(sample, 44 + index * 2));
fs.writeFileSync(path.join(rawRoot, "match_notification.wav"), wav);

fs.writeFileSync("docs/ANDROID_NOTIFICATION_CHANNELS.md", `# The Match Android notification channels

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
`);
console.log("Prepared HIGH-importance Android channels, the M status icon, and the original Match sound.");
