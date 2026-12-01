import { readFile, writeFile } from 'node:fs/promises';

const file = 'app-version.json';
const metadata = JSON.parse(await readFile(file, 'utf8'));
const version = process.env.RELEASE_VERSION;
const apkUrl = process.env.RELEASE_APK_URL;
const sizeBytes = Number(process.env.RELEASE_APK_SIZE_BYTES);
const releaseNotes = process.env.RELEASE_NOTES || '';

if (!/^\d+\.\d+\.\d+$/.test(version || '')) throw new Error('RELEASE_VERSION must be MAJOR.MINOR.PATCH.');
if (!/^https:\/\//.test(apkUrl || '')) throw new Error('RELEASE_APK_URL must be an HTTPS URL.');
if (!Number.isSafeInteger(sizeBytes) || sizeBytes < 1) throw new Error('RELEASE_APK_SIZE_BYTES must be a positive integer.');

metadata.latestVersion = version;
metadata.apkUrl = apkUrl;
metadata.releasePageUrl = `https://github.com/kendrickkelvin90-beep/The-Match-dating-app/releases/tag/v${version}`;
metadata.apkSizeBytes = sizeBytes;
metadata.apkSizeLabel = `${(sizeBytes / 1024 / 1024).toFixed(1)} MB`;
metadata.releaseNotes = releaseNotes.slice(0, 12000);

const minimum = process.env.MINIMUM_SUPPORTED_VERSION;
if (minimum) {
  if (!/^\d+\.\d+\.\d+$/.test(minimum)) throw new Error('MINIMUM_SUPPORTED_VERSION must be MAJOR.MINOR.PATCH.');
  metadata.minimumSupportedVersion = minimum;
} else {
  metadata.minimumSupportedVersion ||= '0.0.0';
}
const compare = (left, right) => {
  const a = String(left).split('.').map(Number);
  const b = String(right).split('.').map(Number);
  for (let i = 0; i < 3; i++) {
    if ((a[i] || 0) !== (b[i] || 0)) return (a[i] || 0) - (b[i] || 0);
  }
  return 0;
};
if (compare(metadata.minimumSupportedVersion, metadata.latestVersion) > 0) {
  throw new Error('Minimum supported version cannot be newer than the latest APK release.');
}

await writeFile(file, JSON.stringify(metadata, null, 2) + '\n');
console.log(`Updated app-version.json: latest=${metadata.latestVersion}, minimum=${metadata.minimumSupportedVersion}, size=${metadata.apkSizeLabel}.`);
