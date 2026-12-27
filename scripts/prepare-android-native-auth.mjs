import fs from "node:fs";
import path from "node:path";

const javaRoot = "android/app/src/main/java/com/beyondthebinary/match";
fs.mkdirSync(javaRoot, { recursive: true });

for (const [source, destination] of [
  ["android-native/MatchNativeAuthPlugin.java", path.join(javaRoot, "MatchNativeAuthPlugin.java")],
  ["android-native/MatchNativeAuthScreen.kt", path.join(javaRoot, "MatchNativeAuthScreen.kt")]
]) {
  if (!fs.existsSync(source)) throw new Error("Required native authentication source is missing: " + source);
  fs.copyFileSync(source, destination);
}

const rootGradlePath = "android/build.gradle";
const appGradlePath = "android/app/build.gradle";
if (!fs.existsSync(rootGradlePath) || !fs.existsSync(appGradlePath)) {
  throw new Error("Capacitor Android Gradle files are missing. Run cap sync android first.");
}

let rootGradle = fs.readFileSync(rootGradlePath, "utf8");
const kotlinClasspath = [
  // AGP 9.4.1 provides built-in Kotlin support; the Compose compiler plugin
  // pins the compatible Kotlin Gradle plugin line to 2.5.0.
  "classpath 'org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.5.0'"
];
if (rootGradle.includes("dependencies {")) {
  for (const dependency of kotlinClasspath) {
    if (!rootGradle.includes(dependency)) {
      rootGradle = rootGradle.replace(/dependencies\s*\{/, match => match + "\n        " + dependency);
    }
  }
} else {
  rootGradle = "buildscript {\n    repositories { google(); mavenCentral() }\n    dependencies {\n        " +
    kotlinClasspath.join("\n        ") + "\n    }\n}\n\n" + rootGradle;
}
fs.writeFileSync(rootGradlePath, rootGradle);

let appGradle = fs.readFileSync(appGradlePath, "utf8");
// Capacitor's generated Groovy file can put plugin declarations on the same
// line as the plugins block. Remove the legacy Kotlin Android plugin (AGP 9
// already supplies it) and duplicate Compose compiler plugin declarations.
appGradle = appGradle
  .replace(/(?:apply\s+plugin\s*:\s*['"](?:org\.jetbrains\.kotlin\.android|kotlin-android|org\.jetbrains\.kotlin\.plugin\.compose)['"])/g, "")
  .replace(/(?:id\s*\(?\s*['"](?:org\.jetbrains\.kotlin\.android|kotlin-android|org\.jetbrains\.kotlin\.plugin\.compose)['"]\)?(?:\s+version\s+['"][^'"]+['"])?(?:\s+apply\s+(?:false|true))?)/g, "")
  .replace(/(?:alias\s*\(\s*libs\.plugins\.(?:kotlinAndroid|kotlinCompose)\s*\))/g, "");
const androidBlock = appGradle.search(/\bandroid\s*\{/);
if (androidBlock < 0) throw new Error("Generated Android app Gradle file has no android configuration block.");
// Replace any generated compileSdk spelling/expression, then use AGP 9's
// current compileSdk assignment syntax directly inside the Android block.
appGradle = appGradle.replace(/^\s*compileSdk(?:Version)?\s*(?:=.*|[^\n]*)$/gm, "");
const androidOpen = appGradle.search(/\bandroid\s*\{/);
const openEnd = appGradle.indexOf("{", androidOpen) + 1;
appGradle = appGradle.slice(0, openEnd) +
  "\n    compileSdk 37\n" + appGradle.slice(openEnd);
// AGP 9.4.1 supplies Kotlin support itself. Applying the legacy
// org.jetbrains.kotlin.android plugin registers a second Kotlin extension.
// Apply only the Compose compiler plugin on top of AGP's built-in Kotlin.
appGradle = appGradle.slice(0, androidOpen) +
  "apply plugin: 'org.jetbrains.kotlin.plugin.compose'\n\n" +
  appGradle.slice(androidOpen);
if (!appGradle.includes("compose true")) {
  appGradle = appGradle.replace(/\bandroid\s*\{/, match => match + "\n    buildFeatures { compose true }");
}
// AGP 9's built-in Kotlin extension uses compilerOptions, not the removed
// android.kotlinOptions DSL. Strip any generated legacy form and set JVM 21
// through the top-level Kotlin compiler options block.
appGradle = appGradle.replace(/^\s*kotlinOptions\s*\{[^\n]*\}\s*$/gm, "");
if (!appGradle.includes("jvmTarget")) {
  appGradle += "\nkotlin {\n    compilerOptions {\n        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21\n    }\n}\n";
}
const composeDependencies = [
  "implementation platform('androidx.compose:compose-bom:2025.02.00')",
  "implementation 'androidx.activity:activity-compose:1.10.1'",
  "implementation 'androidx.compose.ui:ui'",
  "implementation 'androidx.compose.ui:ui-tooling-preview'",
  "implementation 'androidx.compose.foundation:foundation'",
  "implementation 'androidx.compose.material3:material3'",
  "implementation 'androidx.credentials:credentials:1.5.0'",
  "implementation 'androidx.credentials:credentials-play-services-auth:1.5.0'",
  "implementation 'com.google.android.libraries.identity.googleid:googleid:1.1.1'",
  "implementation 'androidx.biometric:biometric:1.2.0-alpha05'",
  "implementation 'androidx.core:core-ktx:1.15.0'"
];
for (const dependency of composeDependencies) {
  if (!appGradle.includes(dependency)) {
    const matches = [...appGradle.matchAll(/dependencies\s*\{/g)];
    if (!matches.length) throw new Error("The generated Android app has no dependencies block.");
    const last = matches[matches.length - 1];
    const insertAt = last.index + last[0].length;
    appGradle = appGradle.slice(0, insertAt) + "\n    " + dependency + appGradle.slice(insertAt);
  }
}
fs.writeFileSync(appGradlePath, appGradle);
console.log("Generated android/app/build.gradle after native-auth normalization:\\n" + appGradle);
console.log("Generated android/build.gradle after native-auth normalization:\\n" + rootGradle);

const activityPath = path.join(javaRoot, "MainActivity.java");
if (!fs.existsSync(activityPath)) throw new Error("MainActivity.java was not generated by Capacitor.");
let activity = fs.readFileSync(activityPath, "utf8");
if (!activity.includes("MatchNativeAuthPlugin")) {
  activity = activity.replace(
    "import com.getcapacitor.BridgeActivity;",
    "import com.getcapacitor.BridgeActivity;\nimport com.beyondthebinary.match.MatchNativeAuthPlugin;"
  );
  const marker = "super.onCreate(savedInstanceState);";
  if (!activity.includes(marker)) throw new Error("MainActivity onCreate marker not found.");
  activity = activity.replace(marker, "registerPlugin(MatchNativeAuthPlugin.class);\n        " + marker);
}

const biometricImports = [
  "import android.view.View;",
  "import android.webkit.WebView;",
  "import androidx.biometric.BiometricManager;",
  "import androidx.biometric.BiometricPrompt;",
  "import androidx.core.content.ContextCompat;"
];
for (const item of biometricImports) {
  if (!activity.includes(item)) activity = activity.replace(/package com\.beyondthebinary\.match;\s*/, match => match + "\n" + item);
}
if (!activity.includes("matchBiometricPromptShown")) {
  const biometricCode = `
    private boolean matchBiometricPromptShown = false;

    @Override
    protected void onResume() {
        super.onResume();
        if (matchBiometricPromptShown) return;
        boolean enabled = getSharedPreferences("match_app_preferences", MODE_PRIVATE)
            .getBoolean("biometric_unlock_enabled", false);
        if (!enabled) return;
        matchBiometricPromptShown = true;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::requestMatchBiometricUnlock, 500);
    }

    private void requestMatchBiometricUnlock() {
        if (getBridge() == null || getBridge().getWebView() == null) {
            matchBiometricPromptShown = false;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::requestMatchBiometricUnlock, 500);
            return;
        }
        WebView webView = getBridge().getWebView();
        webView.setVisibility(View.INVISIBLE);
        int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
            | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            getSharedPreferences("match_app_preferences", MODE_PRIVATE).edit()
                .putBoolean("biometric_unlock_enabled", false).apply();
            webView.setVisibility(View.VISIBLE);
            return;
        }
        BiometricPrompt prompt = new BiometricPrompt(this,
            ContextCompat.getMainExecutor(this),
            new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    webView.setVisibility(View.VISIBLE);
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    getSharedPreferences("match_app_preferences", MODE_PRIVATE).edit()
                        .putBoolean("biometric_unlock_enabled", false).apply();
                    webView.setVisibility(View.VISIBLE);
                }
            });
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock The Match")
            .setSubtitle("Confirm it's you to continue")
            .setAllowedAuthenticators(authenticators)
            .build();
        prompt.authenticate(info);
    }
`;
  activity = activity.replace(/\n\s*}\s*$/, "\n" + biometricCode + "\n}\n");
}
fs.writeFileSync(activityPath, activity);
console.log("Prepared The Match Compose authentication, Google Credential Manager, CAPTCHA, Keystore session bridge and optional biometric unlock.");
