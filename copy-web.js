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
const copied = [];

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
    fs.mkdirSync(path.dirname(target), { recursive: true });
    fs.copyFileSync(source, target);
    copied.push(path.relative(output, target).split(path.sep).join('/'));
  }
}

function isExternalReference(value) {
  return !value || /^(?:[a-z][a-z0-9+.-]*:|\/\/|#)/i.test(value.trim());
}

function localPathFromReference(value, baseDirectory) {
  const clean = value.trim().split(/[?#]/, 1)[0];
  if (!clean || isExternalReference(value)) return null;
  let decoded;
  try {
    decoded = decodeURIComponent(clean);
  } catch {
    throw new Error(`Invalid URL encoding in local reference: ${value}`);
  }
  const relative = decoded.startsWith('/')
    ? decoded.replace(/^\/+/, '')
    : path.relative(output, path.resolve(baseDirectory, decoded));
  const resolved = path.resolve(output, relative);
  if (resolved !== output && !resolved.startsWith(output + path.sep)) {
    throw new Error(`Local reference escapes www/: ${value}`);
  }
  return resolved;
}

function validateReference(value, baseDirectory, sourceLabel, missing) {
  if (isExternalReference(value)) return;
  const resolved = localPathFromReference(value, baseDirectory);
  if (resolved && !fs.existsSync(resolved)) {
    missing.push(`${sourceLabel} -> ${value} (expected ${path.relative(output, resolved)})`);
  }
}

function validateHtmlReferences(html, missing) {
  const attributePattern = /\b(?:src|href|poster|data|xlink:href)\s*=\s*(["'])(.*?)\1/gi;
  for (const match of html.matchAll(attributePattern)) {
    validateReference(match[2], output, 'www/index.html', missing);
  }

  const srcsetPattern = /\bsrcset\s*=\s*(["'])(.*?)\1/gi;
  for (const match of html.matchAll(srcsetPattern)) {
    for (const candidate of match[2].split(',')) {
      validateReference(candidate.trim().split(/\s+/)[0], output, 'www/index.html srcset', missing);
    }
  }

  const inlineCssPattern = /\burl\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*))\s*\)/gi;
  for (const match of html.matchAll(inlineCssPattern)) {
    validateReference(match[1] || match[2] || match[3], output, 'www/index.html inline CSS', missing);
  }
}

function validateCssReferences(missing) {
  const walk = (directory) => {
    for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
      const file = path.join(directory, entry.name);
      if (entry.isDirectory()) walk(file);
      if (!entry.isFile() || path.extname(entry.name).toLowerCase() !== '.css') continue;
      const css = fs.readFileSync(file, 'utf8');
      const urlPattern = /url\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*))\s*\)/gi;
      for (const match of css.matchAll(urlPattern)) {
        validateReference(match[1] || match[2] || match[3], path.dirname(file), path.relative(output, file), missing);
      }
      const importPattern = /@import\s+(?:url\(\s*)?(?:"([^"]+)"|'([^']+)'|([^\s;)]+))/gi;
      for (const match of css.matchAll(importPattern)) {
        validateReference(match[1] || match[2] || match[3], path.dirname(file), path.relative(output, file), missing);
      }
    }
  };
  walk(output);
}

const entryHtml = path.join(root, 'index.html');
if (!fs.existsSync(entryHtml)) {
  throw new Error('Root index.html is missing; refusing to create an empty web bundle.');
}

fs.rmSync(output, { recursive: true, force: true });
fs.mkdirSync(output, { recursive: true });
fs.copyFileSync(entryHtml, path.join(output, 'index.html'));
copied.push('index.html');
copyStaticTree(root, output, true);

// Add the Capacitor-only service-worker guard to the generated bundle, not the
// source index.html. It runs before the app's inline scripts.
const bundleHtmlPath = path.join(output, 'index.html');
let bundleHtml = fs.readFileSync(bundleHtmlPath, 'utf8');
const headMatch = bundleHtml.match(/<head\b[^>]*>/i);
if (!headMatch) throw new Error('Root index.html has no <head>; cannot install the Capacitor guard.');
bundleHtml = bundleHtml.replace(headMatch[0], `${headMatch[0]}\n<script src="/capacitor-no-sw.js"></script>`);
fs.writeFileSync(bundleHtmlPath, bundleHtml);
if (!bundleHtml.includes('<title>The Match | Official Website</title>')) {
  throw new Error('www/index.html does not contain the real The Match application page.');
}
if (!bundleHtml.includes('src="/capacitor-no-sw.js"')) {
  throw new Error('Capacitor service-worker guard was not injected into www/index.html.');
}

const missing = [];
validateHtmlReferences(bundleHtml, missing);
validateCssReferences(missing);

console.log('Files copied into www/:');
for (const file of copied.sort()) console.log(`  COPY ${file}`);
console.log('  INJECT www/capacitor-no-sw.js (Capacitor-only service-worker guard)');
console.log('Verified www/index.html is the real The Match page (source HTML preserved; one generated script tag added).');

if (missing.length) {
  console.error('Missing local files referenced by the bundled HTML/CSS:');
  for (const item of missing) console.error(`  MISSING ${item}`);
  process.exitCode = 1;
} else {
  console.log('All local CSS, JS, HTML, icon, image and CSS URL references checked by the bundler exist in www/.');
}
