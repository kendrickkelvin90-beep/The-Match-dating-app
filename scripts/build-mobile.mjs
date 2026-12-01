import { cp, mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const out = path.join(root, 'www');
const excluded = new Set([
  '.git', '.github', 'node_modules', 'www', 'android', 'ios',
  'docs', 'tests', 'supabase', 'advertiser-backend', 'scripts', 'native'
]);
const excludedFiles = new Set([
  'package.json', 'package-lock.json', 'capacitor.config.ts',
  'README.md', '.gitignore'
]);

await rm(out, { recursive: true, force: true });
await mkdir(out, { recursive: true });

// The website is a static site served from the repository root. Copy its public
// files as-is, keeping the PWA manifest, service worker, OneSignal worker,
// routes, styles, images and scripts available in the native shell.
const entries = await readdir(root, { withFileTypes: true });
for (const entry of entries) {
  if (entry.isDirectory() && excluded.has(entry.name)) continue;
  if (entry.isFile() && excludedFiles.has(entry.name)) continue;
  if (entry.name.startsWith('.')) continue;
  await cp(path.join(root, entry.name), path.join(out, entry.name), { recursive: true });
}

const indexPath = path.join(out, 'index.html');
let html = await readFile(indexPath, 'utf8');

// Fail the native build early if the source page no longer exposes its existing
// Supabase client to the deferred Capacitor bridge. This validates only the
// copied mobile build; the website source is never rewritten.
if (!/Object\\.defineProperty\\(window\\s*,\\s*["']db["']/.test(html)) {
  throw new Error('The native bridge requires index.html to expose the Supabase client as window.db.');
}

// Keep the OAuth callback, Capacitor app ID, and Android intent filter aligned.
const authSource = await readFile(path.join(root, 'scripts/native-auth.js'), 'utf8');
const capacitorConfig = await readFile(path.join(root, 'capacitor.config.ts'), 'utf8');
const androidPreparation = await readFile(path.join(root, 'scripts/prepare-android.mjs'), 'utf8');
const callbackMatch = authSource.match(/CALLBACK_URL\\s*=\\s*['"]([^'"]+)['"]/);
const appIdMatch = capacitorConfig.match(/appId:\\s*['"]([^'"]+)['"]/);
if (!callbackMatch || !appIdMatch) {
  throw new Error('Could not validate the native OAuth callback configuration.');
}
const callbackUrl = new URL(callbackMatch[1]);
if (
  callbackUrl.protocol !== `${appIdMatch[1]}:` ||
  callbackUrl.hostname !== 'login-callback' ||
  callbackUrl.pathname !== '/' ||
  !androidPreparation.includes(`android:scheme="${appIdMatch[1]}"`) ||
  !androidPreparation.includes(`android:host="${callbackUrl.hostname}"`) ||
  !androidPreparation.includes(`android:path="${callbackUrl.pathname}"`)
) {
  throw new Error('The native OAuth callback URL does not match the Android app ID and intent filter.');
}
if (!/<head(?:\s|>)/i.test(html)) {
  throw new Error('The Match index.html must contain a <head> element for Capacitor.');
}
if (!/<body(?:\s|>)/i.test(html)) {
  throw new Error('The Match index.html must contain a <body> element.');
}

await build({
  entryPoints: [path.join(root, 'scripts/native-bridge.js')],
  outfile: path.join(out, 'capacitor-native.js'),
  bundle: true,
  platform: 'browser',
  format: 'iife',
  target: ['es2020'],
  minify: true
});

if (!html.includes('/capacitor-native.js')) {
  html = html.replace(/<\/body>/i, '<script defer src="/capacitor-native.js"></script>\n</body>');
  await writeFile(indexPath, html);
}

console.log('Built Capacitor web assets in www/; root PWA files were not modified.');
