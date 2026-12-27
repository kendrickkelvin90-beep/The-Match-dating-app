import fs from "node:fs";

function read(path) {
  if (!fs.existsSync(path)) throw new Error("Missing required file: " + path);
  return fs.readFileSync(path, "utf8");
}
function requireMatch(source, pattern, message) {
  if (!pattern.test(source)) throw new Error(message);
}

const html = read("index.html");
const secureBridge = read("src/native-secure-storage.js");
const authBridge = read("src/native-auth.js");
const nativeScreen = read("android-native/MatchNativeAuthScreen.kt");
const nativePlugin = read("android-native/MatchNativeAuthPlugin.java");
const gradle = read("android/app/build.gradle");
const rootGradle = read("android/build.gradle");
const styles = read("android/app/src/main/res/values/styles.xml");
const launcherScript = read("scripts/prepare-android-launcher.mjs");
const manifest = read("android/app/src/main/AndroidManifest.xml");
const adaptiveSplash = read("android/app/src/main/res/mipmap-anydpi-v26/match_splash_icon.xml");
const activity = read("android/app/src/main/java/com/beyondthebinary/match/MainActivity.java");

requireMatch(html, /storage:\s*matchAuthStorage/, "Supabase is not configured to use the Android secure storage adapter.");
requireMatch(html, /persistSession:\s*true/, "Supabase session persistence is disabled.");
requireMatch(secureBridge, /registerPlugin\(["']MatchSecureStorage["']\)/, "Android Keystore storage plugin is not registered.");
requireMatch(secureBridge, /plugin\.set\(\{\s*key:\s*storageKey,\s*value:\s*legacyValue\s*\}\)/, "Legacy WebView sessions are not migrated into encrypted storage.");
requireMatch(html, /captchaToken:\s*nativeCaptchaToken/, "The existing Supabase auth flow does not receive the native CAPTCHA token.");
requireMatch(html, /emailRedirectTo:\s*window\.MATCHNativeAuth\?\.isAvailable\?\.\(\)\s*\?\s*"https:\/\/match\.beyondthebinarymedia\.online"\s*:\s*SITE_URL/, "Native email confirmation does not redirect to the canonical Match website.");
requireMatch(html, /signInWithIdToken\(\{\s*provider:\s*"google",\s*token:\s*idToken\s*\}\)/, "Google Credential Manager tokens are not exchanged with Supabase.");
requireMatch(html, /if\s*\(!loginMode\s*&&\s*!result\.data\.session\)[\s\S]*?MATCHNativeAuth\.setStatus/, "Native email-confirmation instructions are not shown in the Compose screen.");
requireMatch(html, /profilePatch\.display_name\s*=\s*displayName/, "Native display name is not persisted to profiles.display_name.");
requireMatch(html, /profilePatch\.age\s*=\s*profileAge/, "Native age is not persisted to profiles.age.");
requireMatch(html, /const answers = \{ \.\.\.pending \}[\s\S]*?answers,\s*safety_accepted:/, "Registration answers are not persisted to the member onboarding record.");
requireMatch(html, /window\.Capacitor\?\.isNativePlatform\?\.\(\)[\s\S]*?return false;/, "Native moderation checks do not fail closed when the moderation lookup fails.");
requireMatch(html, /status\s*===\s*"banned"[\s\S]*?status\s*===\s*"suspended"/, "Banned and active suspension checks are missing.");
requireMatch(html, /matchResumeProfileStep/, "Incomplete profiles do not resume through the existing missing-step flow.");
requireMatch(nativeScreen, /putString\("display_name",\s*displayName\.trim\(\)\)/, "Native sign-up does not send the member name.");
requireMatch(nativeScreen, /putString\("date_of_birth",\s*birthDate\)/, "Native sign-up does not send the member's date of birth.");
requireMatch(nativeScreen, /putInt\("age",\s*age\s*\?\:\s*0\)/, "Native sign-up does not send the computed age.");
requireMatch(authBridge, /registerPlugin\("MatchNativeAuth"\)/, "The native authentication bridge is not registered.");
requireMatch(activity, /registerPlugin\(MatchSecureStoragePlugin\.class\)/, "MainActivity does not register encrypted session storage.");
requireMatch(activity, /registerPlugin\(MatchNativeAuthPlugin\.class\)/, "MainActivity does not register native authentication.");
requireMatch(activity, /SplashScreen\.installSplashScreen\(this\)/, "Android system splash screen is not installed.");
requireMatch(styles, /parent="Theme\.SplashScreen"/, "The launch theme is not based on AndroidX Theme.SplashScreen.");
requireMatch(styles, /windowSplashScreenBackground">#090207<\/item>/, "The Android system splash background does not match the logo.");
requireMatch(styles, /windowSplashScreenAnimatedIcon">@mipmap\/match_splash_icon<\/item>/, "Android 12+ is not using the adaptive Match splash icon.");
requireMatch(styles, /postSplashScreenTheme">@style\/AppTheme\.NoActionBar<\/item>/, "The splash does not restore the normal app theme.");
requireMatch(activity, /WebSettings\.LOAD_DEFAULT/, "The existing WebView HTTP cache is not enabled.");
requireMatch(authBridge, /session_restore_start[\s\S]*session_restore_complete/, "Session restore timing instrumentation is missing.");
requireMatch(authBridge, /page_load[\s\S]*route_decision/, "Page-load and route-decision timing instrumentation is missing.");
requireMatch(activity, /webview_created_ms=/, "Native WebView creation timing is missing.");
requireMatch(activity, /activity_create_ms=/, "Native process-to-activity timing is missing.");
requireMatch(activity, /process_start_elapsed_realtime_ms=/, "Android process start timing is missing.");
requireMatch(activity, /first_screen_ready_ms=/, "First rendered screen timing is missing.");
requireMatch(launcherScript, /file_00000000194481f48390cd96271ae5c9\.png/, "The launcher icon is not generated from the approved Match logo.");
requireMatch(manifest, /android:theme="@style\/AppTheme\.NoActionBarLaunch"/, "The Android activity is not using the branded splash theme.");
if (!/background android:drawable="@color\/match_launcher_background"/.test(adaptiveSplash) || !/foreground android:drawable="@drawable\/ic_launcher_foreground"/.test(adaptiveSplash)) throw new Error("The Android splash icon is not an adaptive Match foreground/background pair.");
if (!fs.existsSync("android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png")) throw new Error("The approved Match launcher icon was not generated.");
for (const stale of ["android/app/src/main/res/drawable/splash_logo.xml", "android/app/src/main/res/drawable-night/splash_logo.xml", "android/app/src/main/res/drawable/splash_logo_light.xml", "android/app/src/main/res/drawable/splash_logo_dark.xml", "android/app/src/main/res/drawable/match_splash_logo_light.xml", "android/app/src/main/res/drawable/match_splash_logo_dark.xml"]) if (fs.existsSync(stale)) throw new Error("Obsolete placeholder splash drawable remains: " + stale);
if (/applySavedLaunchTheme|MatchSplashLight|MatchSplashDark/.test(activity)) throw new Error("Obsolete alternate splash theme logic remains in MainActivity.");
requireMatch(activity, /setKeepOnScreenCondition\(\(\) -> !matchNativeBootReady\)/, "Android splash is not held until the native launch decision completes.");
requireMatch(activity, /postDelayed\(\(\) -> \{[\s\S]*?if \(!matchNativeBootReady\)/, "Android splash has no bounded fallback if the web session bridge never responds.");
requireMatch(activity, /launchWebView\.setVisibility\(View\.INVISIBLE\)/, "The website WebView is not hidden during session restoration.");
requireMatch(activity, /completeNativeBoot\(boolean signedIn\)/, "MainActivity cannot release the splash after session routing.");
requireMatch(nativePlugin, /public void completeBoot\(PluginCall call\)/, "Native auth plugin does not receive the completed session decision.");
requireMatch(nativePlugin, /showOverlay\("welcome"\)/, "Signed-out launch does not open native Welcome.");
requireMatch(nativePlugin, /public void load\(\)[\s\S]*?storedKey\.endsWith\("-auth-token"\)[\s\S]*?showOverlay\("welcome"\)/, "Signed-out users do not receive native Welcome before the web page loads.");
requireMatch(nativePlugin, /revealWebView\(\)/, "Signed-in launch does not reveal the preloaded website after routing.");
requireMatch(html, /completeBoot\(\{ signedIn: !!currentUser \}\)/, "Session restoration does not report its route decision to Android.");
requireMatch(gradle, /core-splashscreen:1\.0\.1/, "AndroidX SplashScreen dependency is missing.");
requireMatch(activity, /registerPlugin\(MatchNativePhotoPickerPlugin\.class\)/, "MainActivity does not register the existing native photo picker.");
requireMatch(rootGradle, /compose-compiler-gradle-plugin:2\.5\.0/, "Compose compiler plugin is not aligned with the AGP 9 built-in Kotlin version.");
requireMatch(nativePlugin, /private JSObject bundleToJson\(Bundle bundle\)[\s\S]*?json\.put\(key,\s*value\);[\s\S]*?return json;/, "Native auth payload serialization is incomplete.");
if (/catch\s*\(JSONException/.test(nativePlugin)) throw new Error("Native auth payload serialization contains an unreachable JSONException catch that breaks Java compilation.");

const kotlinAndroidApplications = (gradle.match(/(?:apply\s+plugin\s*:\s*['"]org\.jetbrains\.kotlin\.android['"]|id\s*\(?\s*['"]org\.jetbrains\.kotlin\.android['"])/g) || []).length;
const composeApplications = (gradle.match(/(?:apply\s+plugin\s*:\s*['"]org\.jetbrains\.kotlin\.plugin\.compose['"]|id\s*\(?\s*['"]org\.jetbrains\.kotlin\.plugin\.compose['"])/g) || []).length;
const compileSdkDeclarations = (gradle.match(/^\s*compileSdk\s+37\s*$/gm) || []).length;
if (kotlinAndroidApplications !== 0) throw new Error("AGP 9 built-in Kotlin support must not be combined with the legacy Kotlin Android plugin; found " + kotlinAndroidApplications + " application(s).");
if (composeApplications !== 1) throw new Error("Expected exactly one Kotlin Compose compiler plugin application; found " + composeApplications + ".");
if (compileSdkDeclarations !== 1 || !/kotlin\s*\{[\s\S]*?compilerOptions\s*\{[\s\S]*?jvmTarget\s*=\s*org\.jetbrains\.kotlin\.gradle\.dsl\.JvmTarget\.JVM_21/.test(gradle) || /kotlinOptions\s*\{/.test(gradle)) {
  throw new Error("Expected exactly one compileSdkVersion 35 declaration.");
}

requireMatch(nativeScreen, /"signup" -> "signup_age"/, "Native account creation does not begin with date of birth.");
requireMatch(nativeScreen, /DatePickerDialog[\\s\\S]*?birthDate = "%04d-%02d-%02d"/, "Native signup does not collect a calendar date of birth.");
requireMatch(nativeScreen, /FilterChip\\([\\s\\S]*?selected = selected == option/, "Native single-choice fields are not rendered as native choice chips.");
requireMatch(nativeScreen, /profile_interests[\\s\\S]*?interests\\.size < 10/, "Native interests do not enforce the website's ten-interest limit.");
requireMatch(nativeScreen, /"profile_photos" ->[\\s\\S]*?Choose photos/, "Native onboarding does not include the profile-photo step.");
requireMatch(nativeScreen, /LinearProgressIndicator\\(progress = \\{ progress \}/, "Native onboarding has no progress indicator.");
requireMatch(nativeScreen, /Text\\("←", fontSize = 24\\.sp\\)/, "Native onboarding has no back-arrow navigation.");
requireMatch(nativeScreen, /putStringArrayList\\("gender_presentation"/, "Native onboarding does not send presentation choices.");
requireMatch(nativeScreen, /putStringArrayList\\("interests"/, "Native onboarding does not send selected interests.");
requireMatch(nativeScreen, /putString\\("date_of_birth", birthDate\\)/, "Native onboarding does not send the exact birthday.");
requireMatch(nativeScreen, /putBoolean\\("enable_nearby_discovery", enableNearby\\)/, "Native onboarding does not collect optional nearby-discovery consent.");
requireMatch(html, /const birthParts = String\\(answers\\.date_of_birth \\|\\| ""\\)\\.split\\("-"\\)/, "Registration persistence does not validate the submitted birthday.");
requireMatch(html, /Your date of birth could not be verified/, "The birthday-derived age is not cross-checked against the submitted age.");
requireMatch(html, /gender_presentation: presentation[\\s\\S]*?city: String\\(answers\\.city/, "Native profile answers are not mapped into the existing profiles fields.");
requireMatch(html, /db\\.from\\("member_dating_details"\\)\\.upsert/, "Native lifestyle and dating preferences are not persisted to the website's existing dating-details table.");
requireMatch(html, /partner_preferences: partnerPreferences/, "Native match preferences are not mapped to the existing partner_preferences field.");
requireMatch(html, /mode === "profile_photos"[\\s\\S]*?openMatchNativePhotoPicker/, "The native photo step is not connected to the existing secure photo uploader.");
requireMatch(html, /save_my_discovery_location/, "Optional native nearby-discovery consent is not connected to the existing location RPC.");

console.log("Native auth and launch checks passed: encrypted sessions, splash-gated route decision, hidden preloaded WebView, native signed-out Welcome, signed-in route reveal, moderation, onboarding resume, and Gradle configuration.");
