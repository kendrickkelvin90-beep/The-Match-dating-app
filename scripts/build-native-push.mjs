import { build } from "esbuild";
import fs from "node:fs";

if (!fs.existsSync("www/index.html")) {
  throw new Error("www/index.html is missing; run the web bundle step first.");
}

const entries = [
  ["src/native-secure-storage.js", "www/native-secure-storage.js"],
  ["src/native-auth.js", "www/native-auth.js"],
  ["src/native-photo-picker.js", "www/native-photo-picker.js"],
  ["src/native-push.js", "www/native-push.js"],
  ["src/native-live-update.js", "www/native-live-update.js"],
];

for (const [entryPoint, outfile] of entries) {
  if (!fs.existsSync(entryPoint)) {
    throw new Error(`Required Android bridge source is missing: ${entryPoint}`);
  }
  await build({
    entryPoints: [entryPoint],
    bundle: true,
    platform: "browser",
    format: "iife",
    target: ["es2020"],
    outfile,
    minify: true,
  });
}

const htmlPath = "www/index.html";
let html = fs.readFileSync(htmlPath, "utf8");
const head = html.match(/<head\b[^>]*>/i);
if (!head) throw new Error("The web bundle has no head element for Android bridges.");

const headScripts = [
  "native-secure-storage.js",
  "native-auth.js",
  "native-photo-picker.js",
  "native-live-update.js",
];
for (const script of headScripts) {
  const tag = `<script src="/${script}"></script>`;
  if (!html.includes(tag)) html = html.replace(head[0], head[0] + "\n" + tag);
}
// Map libraries are only needed after a member opens Nearby; keep them off first paint.
html = html
  .replace('<script src="https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js">', '<script defer src="https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js">')
  .replace('<script src="https://cdn.jsdelivr.net/npm/leaflet.markercluster@1.5.3/dist/leaflet.markercluster.js">', '<script defer src="https://cdn.jsdelivr.net/npm/leaflet.markercluster@1.5.3/dist/leaflet.markercluster.js">');
if (!html.includes('src="/native-push.js"')) {
  html = html.replace(/<\/body>/i, '<script src="/native-push.js" defer></script>\n</body>');
}
fs.writeFileSync(htmlPath, html);
console.log("Built the existing Android bridges and the signed live-update manager.");
