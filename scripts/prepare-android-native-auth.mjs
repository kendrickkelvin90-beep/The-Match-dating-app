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
// Prefer Google's mirror of Maven Central to avoid transient HTTP 429 throttling
// from repo.maven.apache.org on hosted Android build runners. Keep Maven Central
// as a fallback for artifacts not yet synchronized to the mirror.
const centralMirror = "maven { url 'https://maven-central.storage-download.googleapis.com/maven2/' }";
rootGradle = rootGradle.replaceAll("mavenCentral()", centralMirror + "; mavenCentral()");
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
  "implementation 'androidx.core:core-ktx:1.15.0'",
  "implementation 'androidx.core:core-splashscreen:1.0.1'"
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
  "import android.webkit.WebSettings;",
  "import androidx.core.splashscreen.SplashScreen;",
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
    public void onResume() {
        super.onResume();
        if (matchBiometricPromptShown) return;
        boolean enabled = getSharedPreferences(\"match_app_preferences\", MODE_PRIVATE)
            .getBoolean(\"biometric_unlock_enabled\", false);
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
            // Fail closed: never reveal the authenticated WebView when an enabled
            // biometric/device-credential gate cannot be satisfied.
            finish();
            return;
        }
        BiometricPrompt prompt = new BiometricPrompt(this,
            ContextCompat.getMainExecutor(this),
            new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    matchBiometricUnlocked = true;\n                    if (matchNativeBootReady) webView.setVisibility(View.VISIBLE);
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    // Cancellation and lockout must not bypass the app lock.
                    finish();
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

if (!activity.includes("SplashScreen.installSplashScreen(this)")) {
  if (!activity.includes("private volatile boolean matchNativeBootReady")) {
    activity = activity.replace(
      /public class MainActivity[^{]*\{/,
      match => match + "\n    private volatile boolean matchNativeBootReady = false;\n    private volatile boolean matchBiometricUnlocked = false;\n"
    );
  }
  const onCreateMarker = "super.onCreate(savedInstanceState);";
  if (!activity.includes(onCreateMarker)) throw new Error("MainActivity onCreate marker not found for splash coordination.");
  activity = activity.replace(
    onCreateMarker,
    "SplashScreen splashScreen = SplashScreen.installSplashScreen(this);\n        splashScreen.setKeepOnScreenCondition(() -> !matchNativeBootReady);\n        " +
      onCreateMarker +
      "\n        android.util.Log.i(\"MatchLaunchTiming\", \"process_start_elapsed_realtime_ms=\" + android.os.Process.getStartElapsedRealtime());\n        android.util.Log.i(\"MatchLaunchTiming\", \"activity_create_ms=\" + (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()));\n        if (getBridge() != null && getBridge().getWebView() != null) {\n            WebView launchWebView = getBridge().getWebView();\n            WebSettings launchSettings = launchWebView.getSettings();\n            launchSettings.setCacheMode(WebSettings.LOAD_DEFAULT);\n            launchSettings.setDomStorageEnabled(true);\n            launchSettings.setDatabaseEnabled(true);\n            android.util.Log.i(\"MatchLaunchTiming\", \"webview_created_ms=\" + (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()));\n            launchWebView.setVisibility(View.INVISIBLE);\n        } else {\n            android.util.Log.w(\"MatchLaunchTiming\", \"webview_created=false\");\n        }\n        // Bound the splash wait if the web session bridge never reports readiness.\n        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {\n            if (!matchNativeBootReady) {\n                matchNativeBootReady = true;\n                if (getBridge() != null && getBridge().getWebView() != null) {\n                    getBridge().getWebView().setVisibility(View.VISIBLE);\n                }\n            }\n        }, 12000);"
  );
  activity = activity.replace(
    /\n\s*}\s*$/,
    "\n    public void completeNativeBoot(boolean signedIn) {\n        if (signedIn && (!getSharedPreferences(\"match_app_preferences\", MODE_PRIVATE).getBoolean(\"biometric_unlock_enabled\", false) || matchBiometricUnlocked) && getBridge() != null && getBridge().getWebView() != null) {\n            getBridge().getWebView().setVisibility(View.VISIBLE);\n        }\n        matchNativeBootReady = true;\n        getWindow().getDecorView().postOnAnimation(() -> android.util.Log.i(\"MatchLaunchTiming\", \"first_screen_ready_ms=\" + (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) + \" screen=native\"));\n    }\n\n    public void revealNativeWebContent() {\n        if ((!getSharedPreferences(\"match_app_preferences\", MODE_PRIVATE).getBoolean(\"biometric_unlock_enabled\", false) || matchBiometricUnlocked) && getBridge() != null && getBridge().getWebView() != null) {\n            getBridge().getWebView().setVisibility(View.VISIBLE);\n        }\n        matchNativeBootReady = true;\n        getWindow().getDecorView().postOnAnimation(() -> android.util.Log.i(\"MatchLaunchTiming\", \"first_screen_ready_ms=\" + (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) + \" screen=webview\"));\n    }\n}\n"
  );
}

// The splash is a single AndroidX SplashScreen theme using the exact approved logo.
const resRoot = "android/app/src/main/res";
const splashSource = "icons/file_00000000194481f48390cd96271ae5c9.png";
if (!fs.existsSync(splashSource)) throw new Error("Approved Match splash logo is missing: " + splashSource);
const authLogoDir = path.join(resRoot, "drawable-nodpi");
fs.mkdirSync(authLogoDir, { recursive: true });
fs.copyFileSync(splashSource, path.join(authLogoDir, "match_auth_logo.png"));
// Use a real adaptive icon resource for the Android 12+ system splash.
// Its foreground is generated from the approved Match mark and its background
// is the same near-black used by the supplied dark rounded-square logo.
const adaptiveSplashDir = path.join(resRoot, "mipmap-anydpi-v26");
fs.mkdirSync(adaptiveSplashDir, { recursive: true });
const adaptiveSplash = `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/match_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
`;
fs.writeFileSync(path.join(adaptiveSplashDir, "match_splash_icon.xml"), adaptiveSplash);

// Remove the previous placeholder vector splash resources generated by the secure-storage step.
for (const entry of fs.readdirSync(resRoot, { withFileTypes: true })) {
  if (!entry.isDirectory() || !entry.name.startsWith("drawable")) continue;
  const dir = path.join(resRoot, entry.name);
  for (const file of fs.readdirSync(dir)) {
    if (/^(?:splash(?:[_-].*)?|match_splash_logo.*)\.(?:xml|png|webp)$/i.test(file)) {
      fs.rmSync(path.join(dir, file), { force: true });
    }
  }
}
for (const relative of ["values/match_splash_colors.xml", "values-night/match_splash_colors.xml"]) {
  fs.rmSync(path.join(resRoot, relative), { force: true });
}

// Drop obsolete light/dark placeholder splash styles; the branded splash stays dark.
const stylesPath = path.join(resRoot, "values", "styles.xml");
if (!fs.existsSync(stylesPath)) throw new Error("Android styles.xml is missing.");
let styles = fs.readFileSync(stylesPath, "utf8");
styles = styles.replace(/\s*<style\s+name="(?:AppTheme\.NoActionBarLaunchLight|AppTheme\.NoActionBarLaunchDark|MatchSplashLight|MatchSplashDark)"[^>]*>[\s\S]*?<\/style>/g, "");
const launchStyle = /<style\s+name="AppTheme\.NoActionBarLaunch"[^>]*>[\s\S]*?<\/style>/;
const splashItems = `
        <item name="windowSplashScreenBackground">#090207</item>
        <item name="windowSplashScreenAnimatedIcon">@mipmap/match_splash_icon</item>
        <item name="windowSplashScreenIconBackgroundColor">#090207</item>
        <item name="windowSplashScreenAnimationDuration">0</item>
        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>`;
if (launchStyle.test(styles)) {
  styles = styles.replace(launchStyle, block => {
    const opening = block.match(/<style\s+name="AppTheme\.NoActionBarLaunch"[^>]*>/)[0]
      .replace(/parent="[^"]*"/, 'parent="Theme.SplashScreen"');
    const body = block.slice(block.indexOf(">") + 1, block.lastIndexOf("</style>"))
      .replace(/<item\s+name="(?:windowSplashScreenBackground|windowSplashScreenAnimatedIcon|windowSplashScreenIconBackgroundColor|windowSplashScreenAnimationDuration|postSplashScreenTheme)"[^>]*>[\s\S]*?<\/item>/g, "");
    return opening + splashItems + body + "</style>";
  });
} else {
  styles = styles.replace("</resources>", `    <style name="AppTheme.NoActionBarLaunch" parent="Theme.SplashScreen">${splashItems}
    </style>
</resources>`);
}
fs.writeFileSync(stylesPath, styles);

// Keep one splash implementation only. Remove the previous theme override from MainActivity.
activity = activity.replace(/\n\s*private void applySavedLaunchTheme\(\)\s*\{[\s\S]*?\n\s*\}\s*/m, "\n");
activity = activity.replace(/^\s*applySavedLaunchTheme\(\);\s*$/gm, "");
activity = activity.replace(/^\s*String savedTheme = getSharedPreferences\("match_app_preferences", MODE_PRIVATE\)[\s\S]*?setTheme\(lightTheme \? R\.style\.MatchSplashLight : R\.style\.MatchSplashDark\);\s*$/m, "");
if (!activity.includes("MatchNativeAuthScreenKt.enableMatchEdgeToEdge(this)")) {
  const marker = "super.onCreate(savedInstanceState);";
  if (!activity.includes(marker)) throw new Error("MainActivity onCreate marker not found for edge-to-edge setup.");
  activity = activity.replace(marker, marker + "\n        MatchNativeAuthScreenKt.enableMatchEdgeToEdge(this);");
}
fs.writeFileSync(activityPath, activity);

const manifestPath = "android/app/src/main/AndroidManifest.xml";
if (!fs.existsSync(manifestPath)) throw new Error("AndroidManifest.xml is missing.");
let manifest = fs.readFileSync(manifestPath, "utf8");
const mainActivityTag = /<activity\b(?=[^>]*android:name="[^"]*MainActivity")[^>]*>/s;
if (!mainActivityTag.test(manifest)) throw new Error("MainActivity manifest declaration was not found.");
manifest = manifest.replace(mainActivityTag, tag => {
  let updated = tag;
  if (/android:windowSoftInputMode="[^"]*"/.test(updated)) updated = updated.replace(/android:windowSoftInputMode="[^"]*"/, 'android:windowSoftInputMode="adjustResize"');
  else updated = updated.replace(/>$/, ' android:windowSoftInputMode="adjustResize">');
  if (!/android:launchMode=/.test(updated)) updated = updated.replace(/>$/, ' android:launchMode="singleTask">');
  return updated;
});
const facebookCallbackFilter = '\n            <intent-filter android:autoVerify="false">\n                <action android:name="android.intent.action.VIEW" />\n                <category android:name="android.intent.category.DEFAULT" />\n                <category android:name="android.intent.category.BROWSABLE" />\n                <data android:scheme="com.beyondthebinary.match" android:host="auth" android:path="/callback" />\n            </intent-filter>';
if (!manifest.includes('android:scheme="com.beyondthebinary.match"')) manifest = manifest.replace(mainActivityTag, tag => tag + facebookCallbackFilter);
fs.writeFileSync(manifestPath, manifest);

// The existing Capacitor BridgeActivity owns the one WebView; do not create a second WebView.
console.log("Prepared branded AndroidX splash, cached preloaded WebView, launch timing hooks, Compose auth and secure session bridge.");
