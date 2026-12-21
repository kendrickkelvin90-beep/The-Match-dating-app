const fs = require("node:fs");
const path = require("node:path");
const { spawnSync } = require("node:child_process");

const root = path.resolve(__dirname, "..");
const androidDirectory = path.join(root, "android");
const firebaseConfig = path.join(androidDirectory, "app", "google-services.json");
const stagedConfig = path.join(root, "google-services.android.tmp.json");

function run(command, args, cwd = root) {
  const result = spawnSync(command, args, { cwd, stdio: "inherit", shell: process.platform === "win32" });
  if (result.status !== 0) {
    throw new Error(command + " " + args.join(" ") + " failed with exit code " + result.status);
  }
}

if (!fs.existsSync(firebaseConfig)) {
  throw new Error("Missing android/app/google-services.json. Add the Firebase Android config before generating Android.");
}

fs.copyFileSync(firebaseConfig, stagedConfig);
fs.rmSync(androidDirectory, { recursive: true, force: true });

try {
  run("npx", ["cap", "add", "android"]);
  fs.mkdirSync(path.join(androidDirectory, "app"), { recursive: true });
  fs.copyFileSync(stagedConfig, firebaseConfig);
  run("npx", ["cap", "sync", "android"]);

  const variablesFile = path.join(androidDirectory, "variables.gradle");
  if (!fs.existsSync(variablesFile)) {
    throw new Error("Capacitor did not generate android/variables.gradle; cannot verify the Android minimum version.");
  }
  let variables = fs.readFileSync(variablesFile, "utf8");
  const minSdkPattern = /(minSdkVersion\\s*=\\s*)\\d+/;
  if (!minSdkPattern.test(variables)) {
    throw new Error("Could not find minSdkVersion in android/variables.gradle; no guessed Gradle edit was made.");
  }
  variables = variables.replace(minSdkPattern, "$1" + "26");
  fs.writeFileSync(variablesFile, variables);
  console.log("Android project generated with minSdkVersion 26 and the Firebase configuration restored.");
} finally {
  fs.rmSync(stagedConfig, { force: true });
}
