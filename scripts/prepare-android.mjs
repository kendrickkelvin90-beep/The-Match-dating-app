import { copyFile, mkdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const source = path.join(root, 'native/android/res/drawable/splash.xml');
const destinationDir = path.join(root, 'android/app/src/main/res/drawable');

await mkdir(destinationDir, { recursive: true });
await copyFile(source, path.join(destinationDir, 'splash.xml'));
console.log('Installed The Match logo splash drawable into the generated Android project.');
