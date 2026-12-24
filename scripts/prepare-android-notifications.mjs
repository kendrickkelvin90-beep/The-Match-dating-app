import fs from "node:fs";
import path from "node:path";

const javaRoot = "android/app/src/main/java/com/beyondthebinary/match";
const rawRoot = "android/app/src/main/res/raw";
fs.mkdirSync(javaRoot, { recursive: true });
fs.mkdirSync(rawRoot, { recursive: true });

const mainActivity = `package com.beyondthebinary.match;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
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

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        Uri sound = Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.match_notification);

        createChannel(manager, "match_messages", "Messages", "Direct message alerts", NotificationManager.IMPORTANCE_HIGH, sound, audioAttributes);
        createChannel(manager, "match_messages_silent", "Messages (silent)", "Direct message alerts without sound", NotificationManager.IMPORTANCE_HIGH, null, audioAttributes);
        createChannel(manager, "match_matches", "Matches and likes", "New matches and likes", NotificationManager.IMPORTANCE_HIGH, sound, audioAttributes);
        createChannel(manager, "match_matches_silent", "Matches and likes (silent)", "Match and like alerts without sound", NotificationManager.IMPORTANCE_HIGH, null, audioAttributes);
        createChannel(manager, "match_general", "General", "Other account and app updates", NotificationManager.IMPORTANCE_DEFAULT, null, audioAttributes);
    }

    private void createChannel(NotificationManager manager, String id, String name, String description, int importance, Uri sound, AudioAttributes attributes) {
        NotificationChannel channel = new NotificationChannel(id, name, importance);
        channel.setDescription(description);
        channel.enableVibration(true);
        channel.setShowBadge(true);
        channel.setSound(sound, sound == null ? null : attributes);
        manager.createNotificationChannel(channel);
    }
}
`;
fs.writeFileSync(path.join(javaRoot, "MainActivity.java"), mainActivity);

// Original, short three-note notification sound. Generated as PCM here so no
// third-party recording or copyrighted sample is bundled.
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
    const fadeIn = Math.min(1, i / (sampleRate * 0.008));
    const fadeOut = Math.min(1, (count - i) / (sampleRate * 0.035));
    const envelope = fadeIn * fadeOut;
    const wave = Math.sin(2 * Math.PI * note.frequency * t);
    samples.push(Math.round(wave * envelope * 0.32 * 32767));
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

const license = "# The Match Android notification sound\n\n" +
  "`match_notification.wav` is an original short three-note tone generated from synthesized sine waves by `scripts/prepare-android-notifications.mjs`. It contains no samples, recordings, third-party melody, or external assets. The generated sound is original project artwork and may be used in The Match.\n\n" +
  "Android notification channels are created with stable IDs:\n- `match_messages`\n- `match_messages_silent`\n- `match_matches`\n- `match_matches_silent`\n- `match_general`\n\n" +
  "Android locks a channel's sound/importance after its first creation. If channel settings need to change after installation, members must change them in Android app notification settings or install a new channel ID in a future app release.\n";
fs.writeFileSync("docs/ANDROID_NOTIFICATION_CHANNELS.md", license);
console.log("Prepared Android notification channels and original Match sound.");
