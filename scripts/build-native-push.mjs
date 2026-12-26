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
if (!html.includes('src="/native-push.js"')) {
  html = html.replace(/<\/body>/i, '<script src="/native-push.js" defer></script>\n</body>');
  fs.writeFileSync(htmlPath, html);
}
console.log("Built native-only OneSignal bridge. It exits without initializing on PWA/web.");
