import { build } from "esbuild";
import fs from "node:fs";

if (!fs.existsSync("www/index.html")) {
  throw new Error("www/index.html is missing; run the web bundle step first.");
}
await build({
  entryPoints: ["src/native-secure-storage.js"],
  bundle: true,
  platform: "browser",
  format: "iife",
  target: ["es2020"],
  outfile: "www/native-secure-storage.js",
  minify: true
});
await build({
  entryPoints: ["src/native-auth.js"],
  bundle: true,
  platform: "browser",
  format: "iife",
  target: ["es2020"],
  outfile: "www/native-auth.js",
  minify: true
});
await build({
  entryPoints: ["src/native-photo-picker.js"],
  bundle: true,
  platform: "browser",
  format: "iife",
  target: ["es2020"],
  outfile: "www/native-photo-picker.js",
  minify: true
});
await build({
  entryPoints: ["src/native-push.js"],
  bundle: true,
  platform: "browser",
  format: "iife",
  target: ["es2020"],
  outfile: "www/native-push.js",
  minify: true
});
const htmlPath = "www/index.html";
let html = fs.readFileSync(htmlPath, "utf8");
if (!html.includes('src="/native-secure-storage.js"')) {
  const head = html.match(/<head\b[^>]*>/i);
  if (!head) throw new Error("The web bundle has no head element for secure auth storage.");
  html = html.replace(head[0], head[0] + '\n<script src="/native-secure-storage.js"></script>');
}
if (!html.includes('src="/native-auth.js"')) {
  const head = html.match(/<head\b[^>]*>/i);
  if (!head) throw new Error("The web bundle has no head element for native auth.");
  html = html.replace(head[0], head[0] + '\n<script src="/native-auth.js"></script>');
}
if (!html.includes('src="/native-photo-picker.js"')) {
  const head = html.match(/<head\b[^>]*>/i);
  if (!head) throw new Error("The web bundle has no head element for native photo picker.");
  html = html.replace(head[0], head[0] + '\n<script src="/native-photo-picker.js"></script>');
}
if (!html.includes('src="/native-push.js"')) {
  html = html.replace(/<\/body>/i, '<script src="/native-push.js" defer></script>\n</body>');
}
fs.writeFileSync(htmlPath, html);
console.log("Built Android secure auth storage, native auth, photo picker and FCM bridge.");
