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
const appVersion = process.env.MATCH_VERSION_NAME || '0.0.0';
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

let htmlChanged = false;
const versionBootstrap = `<script>window.__THE_MATCH_APP_VERSION__ = ${JSON.stringify(appVersion)};</script>`;
if (!html.includes('__THE_MATCH_APP_VERSION__')) {
  html = html.replace(/<head([^>]*)>/i, `<head$1>${versionBootstrap}`);
  htmlChanged = true;
}

if (!html.includes('/capacitor-native.js')) {
  html = html.replace(/<\/body>/i, '<script defer src="/capacitor-native.js"></script>\n</body>');
  htmlChanged = true;
}
if (htmlChanged) await writeFile(indexPath, html);

console.log('Built Capacitor web assets in www/; root PWA files were not modified.');
