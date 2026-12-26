import fs from "node:fs";

const gradlePath = "android/app/build.gradle";
if (!fs.existsSync(gradlePath)) {
  throw new Error("Android app/build.gradle is missing; run Capacitor sync before setting the release version.");
}
let gradle = fs.readFileSync(gradlePath, "utf8");
const codeMatches = gradle.match(/versionCode\s+\d+/g) ?? [];
const nameMatches = gradle.match(/versionName\s+["'][^"']+["']/g) ?? [];
if (codeMatches.length !== 1 || nameMatches.length !== 1) {
  throw new Error(`Expected exactly one Android versionCode and versionName; found ${codeMatches.length} and ${nameMatches.length}.`);
}
gradle = gradle.replace(/versionCode\s+\d+/, "versionCode 2");
gradle = gradle.replace(/versionName\s+["'][^"']+["']/, 'versionName "1.0.1"');
fs.writeFileSync(gradlePath, gradle);
if (!/versionCode\s+2\b/.test(gradle) || !/versionName\s+"1\.0\.1"/.test(gradle)) {
  throw new Error("Android version update verification failed.");
}
console.log("Verified The Match Android versionName 1.0.1 and versionCode 2.");
