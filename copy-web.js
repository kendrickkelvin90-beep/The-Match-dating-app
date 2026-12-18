const fs = require('node:fs');
const path = require('node:path');

const root = __dirname;
const output = path.join(root, 'www');
const staticDirectories = new Set([
  'assets', 'icons', 'images', 'fonts', 'media', 'uploads', 'public', '.well-known'
]);
const staticExtensions = new Set([
  '.html', '.htm', '.css', '.js', '.mjs', '.cjs', '.json',
  '.webmanifest', '.xml', '.txt', '.svg', '.png', '.jpg',
  '.jpeg', '.gif', '.webp', '.ico', '.avif', '.woff',
  '.woff2', '.ttf', '.otf', '.mp3', '.mp4', '.webm',
  '.pdf', '.map'
]);

function copyStaticTree(sourceDirectory, targetDirectory, isRoot = false) {
  fs.mkdirSync(targetDirectory, { recursive: true });

  for (const entry of fs.readdirSync(sourceDirectory, { withFileTypes: true })) {
    if (entry.isSymbolicLink()) continue;
    const source = path.join(sourceDirectory, entry.name);
    const target = path.join(targetDirectory, entry.name);

    if (entry.isDirectory()) {
      if (isRoot && !staticDirectories.has(entry.name)) continue;
      copyStaticTree(source, target);
      continue;
    }

    if (!entry.isFile()) continue;
    if (isRoot && entry.name === 'index.html') continue;
    if (!staticExtensions.has(path.extname(entry.name).toLowerCase())) continue;
    fs.copyFileSync(source, target);
  }
}

const entryHtml = path.join(root, 'index.html');
if (!fs.existsSync(entryHtml)) {
  throw new Error('Root index.html is missing; refusing to create an empty web bundle.');
}

fs.rmSync(output, { recursive: true, force: true });
fs.mkdirSync(output, { recursive: true });
fs.copyFileSync(entryHtml, path.join(output, 'index.html'));
copyStaticTree(root, output, true);

console.log('Bundled index.html and root/static asset files into www/.');
