import { copyFile, mkdir, readFile, readdir, unlink, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const resources = path.join(root, 'android/app/src/main/res');
const source = path.join(root, 'native/android/res/drawable/splash.xml');
const destinationDir = path.join(resources, 'drawable');
const manifestPath = path.join(root, 'android/app/src/main/AndroidManifest.xml');

await mkdir(destinationDir, { recursive: true });

// The Capacitor template may include placeholder splash.png resources. Remove
// all placeholder density variants before installing our same-named vector,
// otherwise Android can report duplicate splash resources or show the template.
for (const entry of await readdir(resources, { withFileTypes: true })) {
  if (!entry.isDirectory() || !entry.name.startsWith('drawable')) continue;
  const placeholder = path.join(resources, entry.name, 'splash.png');
  await unlink(placeholder).catch((error) => {
    if (error.code !== 'ENOENT') throw error;
  });
}

await copyFile(source, path.join(destinationDir, 'splash.xml'));

// Register the app callback URL on Capacitor's generated MainActivity.
// This script runs after "cap add android" and before "cap sync android".
let manifest = await readFile(manifestPath, 'utf8');
const callbackFilter = `
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="online.beyondthebinarymedia.thematch"
                      android:host="login-callback"
                      android:path="/" />
            </intent-filter>`;

if (!manifest.includes('android:host="login-callback"')) {
  const activityPattern = /(<activity\\b[^>]*android:name="[^"]*MainActivity"[^>]*>[\\s\\S]*?)(\\s*<\\/activity>)/;
  if (!activityPattern.test(manifest)) {
    throw new Error('Could not find the generated Capacitor MainActivity in AndroidManifest.xml.');
  }
  manifest = manifest.replace(activityPattern, `$1${callbackFilter}$2`);
  await writeFile(manifestPath, manifest);
}

console.log("Installed The Match's splash resource and native authentication deep link.");
