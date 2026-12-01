import { copyFile, mkdir, readdir, unlink } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const resources = path.join(root, 'android/app/src/main/res');
const source = path.join(root, 'native/android/res/drawable/splash.xml');
const destinationDir = path.join(resources, 'drawable');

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
console.log("Installed The Match's black-background vector splash logo.");
