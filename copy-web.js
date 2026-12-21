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
const skipped = [];
const warned = [];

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

function skipReason(value) {
  const reference = String(value ?? '').trim();
  if (!reference) return 'empty reference';
  if (/\$\{|[{}()+]/.test(reference) || reference.includes(String.fromCharCode(96))) return 'template or concatenated/dynamic expression';
  if (/^(?:https?:|data:|blob:|mailto:|tel:|#|\/\/)/i.test(reference)) return 'non-local URL or fragment';
  if (/^[a-z][a-z0-9+.-]*:/i.test(reference)) return 'non-local URL scheme';
  if (/[{}]/.test(reference)) return 'template or expression syntax';
  return null;
}

function localPathFromReference(value, baseDirectory) {
  const clean = value.trim().split(/[?#]/, 1)[0];
  let decoded;
  try {
    decoded = decodeURIComponent(clean);
  } catch {
    return null;
  }
  const relative = decoded.startsWith('/')
    ? decoded.replace(/^\/+/, '')
    : path.relative(output, path.resolve(baseDirectory, decoded));
  const resolved = path.resolve(output, relative);
  if (resolved !== output && !resolved.startsWith(output + path.sep)) return null;
  return resolved;
}

function validateReference(value, baseDirectory, sourceLabel) {
  const reference = String(value ?? '').trim();
  const reason = skipReason(reference);
  if (reason) {
    skipped.push(sourceLabel + ' -> ' + (reference || '(empty)') + ' [' + reason + ']');
    return;
  }
  const resolved = localPathFromReference(reference, baseDirectory);
  if (!resolved) {
    skipped.push(sourceLabel + ' -> ' + reference + ' [not a safe local path]');
    return;
  }
  if (!fs.existsSync(resolved)) {
    const missingName = path.relative(output, resolved).split(path.sep).join('/');
    warned.push(sourceLabel + ' -> ' + reference + ' [missing ' + missingName + ']');
    console.warn('WARNING: missing static file ' + missingName + ' (referenced by ' + sourceLabel + ')');
  }
}

function validateHtmlReferences(html) {
  // Script contents are dynamic application code, not static markup.
  const markup = html.replace(/<script\b[^>]*>[\s\S]*?<\/script\s*>/gi, '');
  const attributePattern = /\b(?:src|href)\s*=\s*(["'])(.*?)\1/gi;
  for (const match of markup.matchAll(attributePattern)) {
    validateReference(match[2], output, 'www/index.html');
  }
  const inlineCssPattern = /\burl\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*))\s*\)/gi;
  for (const match of markup.matchAll(inlineCssPattern)) {
    validateReference(match[1] ?? match[2] ?? match[3], output, 'www/index.html inline CSS');
  }
}

function validateCssReferences() {
  const walk = (directory) => {
    for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
      const file = path.join(directory, entry.name);
      if (entry.isDirectory()) walk(file);
      if (!entry.isFile() || path.extname(entry.name).toLowerCase() !== '.css') continue;
      const css = fs.readFileSync(file, 'utf8');
      const urlPattern = /\burl\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*))\s*\)/gi;
      for (const match of css.matchAll(urlPattern)) {
        validateReference(match[1] ?? match[2] ?? match[3], path.dirname(file), path.relative(output, file));
      }
    }
  };
  walk(output);
}

fs.rmSync(output, { recursive: true, force: true });
fs.mkdirSync(output, { recursive: true });
const entryHtml = path.join(root, 'index.html');
if (fs.existsSync(entryHtml)) {
  fs.copyFileSync(entryHtml, path.join(output, 'index.html'));
  copied.push('index.html');
  copyStaticTree(root, output, true);
}

const bundleHtmlPath = path.join(output, 'index.html');
if (!fs.existsSync(bundleHtmlPath)) {
  console.error('ERROR: www/index.html is missing; cannot build the web bundle.');
  process.exit(1);
}

// Inject the Capacitor-only guard into the generated bundle, never source index.html.
let bundleHtml = fs.readFileSync(bundleHtmlPath, 'utf8');
const headMatch = bundleHtml.match(/<head\b[^>]*>/i);
if (headMatch) {
  bundleHtml = bundleHtml.replace(headMatch[0], headMatch[0] + '\n<script src="/capacitor-no-sw.js"></script>');
  fs.writeFileSync(bundleHtmlPath, bundleHtml);
} else {
  skipped.push('Capacitor service-worker guard [no <head> element in www/index.html]');
}
if (!bundleHtml.includes('<title>The Match | Official Website</title>')) {
  skipped.push('The Match page identity check [expected title was not present]');
}
if (!bundleHtml.includes('src="/capacitor-no-sw.js"')) {
  skipped.push('Capacitor service-worker guard verification [guard could not be injected]');
}

validateHtmlReferences(bundleHtml);
validateCssReferences();

// Bundle-only native FCM bridge: injected into www/, never the live website source.
bundleHtml = fs.readFileSync(bundleHtmlPath, 'utf8');
if (!bundleHtml.includes('src="/firebase-native-push.js"')) {
  bundleHtml = bundleHtml.replace('</head>', '<script src="/firebase-native-push.js" defer></script>\n</head>');
  fs.writeFileSync(bundleHtmlPath, bundleHtml);
}

console.log('\nFull list of files copied into www/:');
for (const file of copied.sort()) console.log('  COPY ' + file);
console.log('\nSkipped references:');
if (skipped.length) {
  for (const item of skipped) console.log('  SKIP ' + item);
} else {
  console.log('  (none)');
}
console.log('\nWarned references:');
if (warned.length) {
  for (const item of warned) console.log('  WARNING ' + item);
} else {
  console.log('  (none)');
}
console.log('\nBundle check complete. Missing static references are warnings only.');
