const fs = require("node:fs");
const path = require("node:path");

const gradleFile = path.resolve(__dirname, "../android/app/build.gradle");
if (!fs.existsSync(gradleFile)) {
  throw new Error("Generated android/app/build.gradle was not found.");
}

let gradle = fs.readFileSync(gradleFile, "utf8");
if (!gradle.includes("buildTypes")) {
  throw new Error("Could not locate buildTypes in generated app Gradle file; refusing to guess.");
}
if (gradle.includes("signingConfigs {")) {
  throw new Error("Generated Gradle file already has signingConfigs; refusing to overwrite an unknown signing setup.");
}

const signing = `
    signingConfigs {
        release {
            storeFile file(System.getenv("MATCH_KEYSTORE_FILE"))
            storePassword System.getenv("MATCH_KEYSTORE_PASSWORD")
            keyAlias System.getenv("MATCH_KEY_ALIAS")
            keyPassword System.getenv("MATCH_KEY_PASSWORD")
        }
    }

`;
gradle = gradle.replace(/(\\s*buildTypes\\s*\\{)/, signing + "$1");

const releaseBlock = /(release\\s*\\{)/;
if (!releaseBlock.test(gradle)) {
  throw new Error("Could not locate the release build type; refusing to produce an unsigned release.");
}
gradle = gradle.replace(releaseBlock, "$1\\n            signingConfig signingConfigs.release");
fs.writeFileSync(gradleFile, gradle);
console.log("Release signing configuration added to the generated Android project.");
