import { readFile, writeFile } from 'node:fs/promises';

const gradlePath = 'android/app/build.gradle';
const versionCode = Number(process.env.MATCH_VERSION_CODE);
const versionName = process.env.MATCH_VERSION_NAME;

if (!Number.isSafeInteger(versionCode) || versionCode < 1 || !/^\d+\.\d+\.\d+$/.test(versionName || '')) {
  throw new Error('MATCH_VERSION_CODE and MATCH_VERSION_NAME must be valid release values.');
}

let gradle = await readFile(gradlePath, 'utf8');
if (!/versionCode\s+\d+/.test(gradle) || !/versionName\s+['"][^'"]+['"]/.test(gradle)) {
  throw new Error('Could not locate Android versionCode/versionName in generated app/build.gradle.');
}
gradle = gradle.replace(/versionCode\s+\d+/, `versionCode ${versionCode}`);
gradle = gradle.replace(/versionName\s+['"][^'"]+['"]/, `versionName "${versionName}"`);

const buildTypesIndex = gradle.indexOf('buildTypes {');
if (buildTypesIndex < 0) throw new Error('Could not locate buildTypes block in generated app/build.gradle.');
if (!gradle.includes('signingConfigs.release')) {
  const signingConfig = `
    signingConfigs {
        release {
            storeFile file(System.getenv("ANDROID_KEYSTORE_PATH"))
            storePassword System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias System.getenv("ANDROID_KEY_ALIAS")
            keyPassword System.getenv("ANDROID_KEY_PASSWORD")
        }
    }

`;
  gradle = gradle.slice(0, buildTypesIndex) + signingConfig + gradle.slice(buildTypesIndex);
}

const releaseMatch = /release\s*\{/g;
releaseMatch.lastIndex = gradle.indexOf('buildTypes {');
const match = releaseMatch.exec(gradle);
if (!match) throw new Error('Could not locate release build type.');
const openBrace = gradle.indexOf('{', match.index);
let depth = 0;
let closeBrace = -1;
for (let i = openBrace; i < gradle.length; i++) {
  if (gradle[i] === '{') depth++;
  if (gradle[i] === '}' && --depth === 0) { closeBrace = i; break; }
}
if (closeBrace < 0) throw new Error('Could not safely locate the end of the release build type.');
const block = gradle.slice(openBrace + 1, closeBrace);
if (!block.includes('signingConfig signingConfigs.release')) {
  gradle = gradle.slice(0, openBrace + 1) + '\n            signingConfig signingConfigs.release' + gradle.slice(openBrace + 1);
}
await writeFile(gradlePath, gradle);
console.log(`Configured signed Android release ${versionName} (versionCode ${versionCode}).`);
