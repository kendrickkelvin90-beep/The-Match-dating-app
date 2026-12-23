import { cp, mkdir, readFile, rm, stat } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const mobileDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const repoDir = path.resolve(mobileDir, '..');
const outputDir = path.join(mobileDir, 'www');

await rm(outputDir, { recursive: true, force: true });
await mkdir(outputDir, { recursive: true });

const copied = new Set();

async function copyRepoFile(repoPath) {
  const cleanPath = decodeURIComponent(repoPath.split(/[?#]/, 1)[0]).replace(/^\/+/, '');
  if (!cleanPath || cleanPath.startsWith('..') || copied.has(cleanPath)) return;
  const source = path.resolve(repoDir, cleanPath);
  if (!source.startsWith(repoDir + path.sep)) return;

  try {
    const info = await stat(source);
    if (!info.isFile()) return;
    const destination = path.join(outputDir, cleanPath);
    await mkdir(path.dirname(destination), { recursive: true });
    await cp(source, destination);
    copied.add(cleanPath);
  } catch {
    throw new Error(`Required local web asset is missing: /${cleanPath}`);
  }
}

const htmlPath = path.join(repoDir, 'index.html');
const html = await readFile(htmlPath, 'utf8');
await copyRepoFile('index.html');

// Bundle same-origin script and stylesheet dependencies referenced by the live app.
const references = [
  ...[...html.matchAll(/<script\b[^>]*\bsrc=["']([^"']+)["'][^>]*>/gi)].map((match) => match[1]),
  ...[...html.matchAll(/<link\b[^>]*\bhref=["']([^"']+)["'][^>]*>/gi)].map((match) => match[1]),
  ...[...html.matchAll(/<(?:img|source)\b[^>]*\bsrc=["']([^"']+)["'][^>]*>/gi)].map((match) => match[1]),
];

for (const reference of references) {
  if (reference.startsWith('/') && !reference.startsWith('//')) {
    await copyRepoFile(reference);
  }
}

// Keep legal and account-management pages available inside the installed app.
for (const page of ['privacy.html', 'terms.html', 'legal.html', 'delete-account.html']) {
  await copyRepoFile(page);
}

// Copy the app's supplied icon set; native project generation uses these assets later.
await cp(path.join(repoDir, 'icons'), path.join(outputDir, 'icons'), { recursive: true });

console.log(`Prepared The Match mobile web bundle: ${copied.size} files in mobile/www`);
