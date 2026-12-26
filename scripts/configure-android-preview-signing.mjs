import fs from "node:fs";

const gradlePath = "android/app/build.gradle";
if (!fs.existsSync(gradlePath)) {
  throw new Error("Android app/build.gradle is missing; run Capacitor sync first.");
}
let gradle = fs.readFileSync(gradlePath, "utf8");

const signingConfig = `
    signingConfigs {
        preview {
            storeFile file("match-release.keystore")
            storeType "JKS"
            storePassword System.getenv("MATCH_KEYSTORE_PASSWORD")
            keyAlias "match"
            keyPassword System.getenv("MATCH_KEYSTORE_PASSWORD")
        }
    }
`;

if (!gradle.includes("signingConfigs.preview")) {
  const androidMatch = gradle.match(/\bandroid\s*\{/);
  if (!androidMatch) throw new Error("Could not find the Android Gradle configuration block.");
  const androidOpen = androidMatch.index + androidMatch[0].length;
  gradle = gradle.slice(0, androidOpen) + signingConfig + gradle.slice(androidOpen);
}

const buildTypesMatch = gradle.match(/buildTypes\\s*\\{/);
if (!buildTypesMatch) {
  throw new Error("Could not find Android buildTypes configuration.");
}
const debugMatch = gradle.match(/buildTypes\\s*\\{\\s*debug\\s*\\{/);
if (debugMatch) {
  const insertAt = debugMatch.index + debugMatch[0].length;
  const debugBody = gradle.slice(insertAt);
  if (!/^\\s*signingConfig\\s+signingConfigs\\.preview\\b/.test(debugBody)) {
    gradle = gradle.slice(0, insertAt) +
      `\\n            signingConfig signingConfigs.preview` +
      gradle.slice(insertAt);
  }
} else {
  const insertAt = buildTypesMatch.index + buildTypesMatch[0].length;
  gradle = gradle.slice(0, insertAt) + `
        debug {
            signingConfig signingConfigs.preview
        }
` + gradle.slice(insertAt);
}

if (!gradle.includes('keyAlias "match"') ||
    !gradle.includes('storeFile file("match-release.keystore")') ||
    !/debug\s*\{[^}]*signingConfig\s+signingConfigs\.preview/s.test(gradle)) {
  throw new Error("Permanent preview signing configuration verification failed.");
}
fs.writeFileSync(gradlePath, gradle);
console.log("Verified Android debug preview uses the permanent Match signing key.");
