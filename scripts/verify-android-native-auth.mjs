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
const nativeAuthPreparation = read("scripts/prepare-android-native-auth.mjs");
const manifest = read("android/app/src/main/AndroidManifest.xml");
const adaptiveSplash = read("android/app/src/main/res/mipmap-anydpi-v26/match_splash_icon.xml");
const activity = read("android/app/src/main/java/com/beyondthebinary/match/MainActivity.java");

requireMatch(html, /storage:\s*matchAuthStorage/, "Supabase is not configured to use the Android secure storage adapter.");
requireMatch(html, /function matchAuthDiagnosticFetch\(input, init = \{\}\)[\s\S]*?return window\.fetch\(input, \{ \.\.\.init, signal: controller\.signal \}\)\.then/, "Android auth diagnostics must dispatch the Supabase fetch immediately without awaiting a cloned Request body.");
if (html.includes("input.clone().text()") || html.includes("await input.clone().text()")) throw new Error("Android auth diagnostics must not consume or await a cloned Request body before dispatch.");
requireMatch(html, /persistSession:\s*true/, "Supabase session persistence is disabled.");
requireMatch(secureBridge, /registerPlugin\(["']MatchSecureStorage["']\)/, "Android Keystore storage plugin is not registered.");
requireMatch(secureBridge, /plugin\.set\(\{\s*key:\s*storageKey,\s*value:\s*legacyValue\s*\}\)/, "Legacy WebView sessions are not migrated into encrypted storage.");
if (!html.includes('window.MATCHNativeAuthCaptchaToken = ""')) throw new Error("Native auth must clear any stale CAPTCHA token before submitting.");
requireMatch(html, /emailRedirectTo:\s*window\.MATCHNativeAuth\?\.isAvailable\?\.\(\)\s*\?\s*NATIVE_EMAIL_CONFIRM_REDIRECT\s*:\s*SITE_URL/, "Native email confirmation does not redirect to the Android app callback.");
requireMatch(html, /signInWithIdToken\(\{\s*provider:\s*"google",\s*token:\s*idToken\s*\}\)/, "Google Credential Manager tokens are not exchanged with Supabase.");
requireMatch(html, /if\s*\(window\.MATCHNativeAuth\?\.isAvailable\?\.\(\)\)[\s\S]*?prepareNativeAuthListeners\(\)\.catch[\s\S]*?function openAuth\(isLogin\)/, "Native auth listeners must be registered before the native Welcome screen can emit sign-in events.");

if (!html.includes("let matchNativeAuthListenersPromise = null;") || !html.includes("if (matchNativeAuthListenersPromise) return matchNativeAuthListenersPromise;") || !html.includes("matchNativeAuthListenersReady = true;")) throw new Error("Native auth presentation must wait for asynchronous event listener registration to finish.");
requireMatch(html, /from\(["\']profiles["\']\)[\s\S]*?select\(["\']id["\']\)\s*\.eq\(["\']id["\'],\s*user\.id\)\s*\.maybeSingle\(\)[\s\S]*?mode:\s*["\']google_setup["\']/, "New Google identities must complete profile onboarding instead of attempting an empty profile insert.");
requireMatch(html, /if\s*\(!loginMode\s*&&\s*!result\.data\.session\)[\s\S]*?mode:\s*"email_confirmation"/, "Native signup does not open the dedicated email-confirmation screen.");
if (!html.includes('db.auth.resend({') || !html.includes('emailRedirectTo: NATIVE_EMAIL_CONFIRM_REDIRECT')) throw new Error("Native confirmation resend must use the app redirect without a CAPTCHA token.");
if (!html.includes('if (mode === "forgot_password")') || !html.includes('db.auth.resetPasswordForEmail')) throw new Error("Native forgot-password must submit through the password recovery API.");
requireMatch(html, /if \(mode === "google_setup"\)[\s\S]*?db\.auth\.updateUser\([\s\S]*?registration_answers:[\s\S]*?showProfile\(updateData\.user, false\)/, "Google-created accounts must save native onboarding answers before entering the app.");
requireMatch(html, /isPasswordRecovery[\s\S]*?newPasswordForm[\s\S]*?NATIVE_EMAIL_CONFIRM_REDIRECT/, "Native password recovery must return to the app and open the new-password form.");
requireMatch(html, /handleMatchEmailConfirmationCallback[\s\S]*?exchangeCodeForSession[\s\S]*?setSession[\s\S]*?mode:\s*"profile_photos"/, "Native email confirmation must restore the session and continue to profile photos.");
requireMatch(html, /display_name:\s*displayName/, "Native display name is not persisted to profiles.display_name.");
requireMatch(html, /age:\s*profileAge/, "Native age is not persisted to profiles.age.");
requireMatch(html, /const answers = \{ \.\.\.pending \}[\s\S]*?answers,\s*safety_accepted:/, "Registration answers are not persisted to the member onboarding record.");
requireMatch(html, /window\.Capacitor\?\.isNativePlatform\?\.\(\)[\s\S]*?return false;/, "Native moderation checks do not fail closed when the moderation lookup fails.");
requireMatch(html, /status\s*===\s*"banned"[\s\S]*?status\s*===\s*"suspended"/, "Banned and active suspension checks are missing.");
requireMatch(html, /matchResumeProfileStep/, "Incomplete profiles do not resume through the existing missing-step flow.");
const chatLoaderMarker = "async function loadChatMessages(options = {})";
const chatLoaderIndex = html.indexOf(chatLoaderMarker);
if (chatLoaderIndex < 0) throw new Error("Could not locate the chat loader boundary for startup-route verification.");
const startupSection = html.slice(Math.max(0, chatLoaderIndex - 1200), chatLoaderIndex);
if (/^\s*show\(["']messages["']\);\s*$/m.test(startupSection)) throw new Error("A boot-time Messages page selection can flash before the authenticated route is ready.");
requireMatch(html, /const savedProfileIsReady\s*=\s*hasRequiredProfilePhotos\s*&&\s*savedProfileDetailsAreComplete\s*&&\s*!restoredProfileDraft[\s\S]*?if\s*\(savedProfileIsReady\)[\s\S]*?show\(["\']discover["\'],\s*false\)[\s\S]*?else\s*\{[\s\S]*?show\(["\']profile["\'],\s*false\)[\s\S]*?matchResumeProfileStep/, "Native sign-in must route complete profiles to Discover and incomplete profiles to their saved missing step.");
requireMatch(activity, /launchWebView\.setVisibility\(View\.INVISIBLE\)/, "The website must remain preloaded but hidden behind native sign-in until its destination is ready.");
requireMatch(nativeScreen, /putString\("display_name",\s*displayName\.trim\(\)\)/, "Native sign-up does not send the member name.");
requireMatch(nativeScreen, /putString\("date_of_birth",\s*birthDate\)/, "Native sign-up does not send the member's date of birth.");
requireMatch(nativeScreen, /putInt\("age",\s*age\s*\?\:\s*0\)/, "Native sign-up does not send the computed age.");
if (/biometric|BiometricPrompt|biometric_unlock_enabled/i.test(nativeScreen + nativePlugin)) throw new Error("Biometric sign-in code or preferences must not remain in the native auth flow.");
requireMatch(nativeAuthPreparation, /android:windowSoftInputMode="adjustResize"/, "Native auth activity must use adjustResize for the soft keyboard.");
requireMatch(nativeAuthPreparation, /enableMatchEdgeToEdge\(this\)/, "MainActivity must enable edge-to-edge before rendering native auth.");
requireMatch(nativeScreen, /\.imePadding\(\)/, "Native auth layout must apply IME padding.");
requireMatch(nativeScreen, /\.verticalScroll\(rememberScrollState\(\)\)/, "Native auth form must remain vertically scrollable.");
requireMatch(nativeScreen, /WindowInsets\.ime\.getBottom\(density\)\s*>\s*0/, "Native auth must detect the open keyboard to compact the logo.");
requireMatch(nativeScreen, /if \(imeVisible\)[\s\S]*?Spacer\(Modifier\.height\(2\.dp\)\)[\s\S]*?Modifier\.size\(88\.dp\)/, "The large logo must collapse while the keyboard is open.");
requireMatch(nativeScreen, /private fun rememberMatchBringIntoViewModifier\(\): Modifier[\s\S]*?return Modifier/, "Native fields must rely on the TextField built-in focus scrolling without a duplicate bring-into-view requester.");
const textFieldLines = nativeScreen.split("\n").filter(line => line.includes("OutlinedTextField("));
if (textFieldLines.length === 0 || textFieldLines.some(line => !line.includes("rememberMatchBringIntoViewModifier()"))) {
  throw new Error("Every native OutlinedTextField, including sign-in, account creation, contact and profile details, must request bring-into-view on focus.");
}
requireMatch(nativeScreen, /onNext = \{ focusManager\.moveFocus\(FocusDirection\.Down\) \}/, "IME Next must move focus to the next native field.");
requireMatch(nativeScreen, /onDone = \{ onImeDone\(\) \}/, "IME Done must invoke the current screen's submit/continue handler.");
requireMatch(nativeScreen, /"email_confirmation" -> "email_confirmation"/, "Native email-confirmation route is missing.");
if (!nativeScreen.includes('"forgot_password" ->') || !nativeScreen.includes('PrimaryAction("Send reset link"')) throw new Error("Native forgot-password screen is missing.");
if (!nativeScreen.includes('PrimaryAction("Log in", enabled = emailValid && password.isNotEmpty() && !state.loading)')) throw new Error("Native login must enable as soon as its fields are valid.");
if (!nativeScreen.includes('else "Create account", enabled = (googleSetup || (emailValid && passwordValid)) && !state.loading)')) throw new Error("Native account creation must enable when its email and password fields are valid.");
requireMatch(nativeScreen, /val passwordValid = password.length >= 8 &&[\s\S]*?password.any \{ it.isLowerCase\(\) \} &&[\s\S]*?password.any \{ it.isUpperCase\(\) \} &&[\s\S]*?password.any \{ it.isDigit\(\) \} &&[\s\S]*?password == confirmPassword/, "Native signup must enforce Supabase minimum length, lowercase, uppercase, digit and confirmation requirements.");
if (!html.includes(String.raw`if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(resetEmail))`)) throw new Error("Native forgot-password email validation must accept ordinary email addresses.");
if (nativeScreen.includes("Turnstile") || nativeScreen.toLowerCase().includes("captcha") || nativeScreen.includes("Continue with Facebook")) throw new Error("The Android native auth UI still contains a CAPTCHA or Facebook control.");
requireMatch(nativeScreen, /We sent a link to your email/, "The confirmation screen must clearly tell members that an email link was sent.");
requireMatch(nativeScreen, /PrimaryAction\(if \(resendCooldown > 0\) "Resend in \$\{resendCooldown\}s" else "Resend"/, "The confirmation screen must include a resend action.");
requireMatch(nativeScreen, /SecondaryAction\("Change email"/, "The confirmation screen must include a change-email action.");
requireMatch(nativeScreen, /Resend in \$\{resendCooldown\}s[\s\S]*?resendCooldown == 0/, "Resend must respect Supabase's one-minute confirmation cooldown.");
requireMatch(nativePlugin, /showOverlay\(requestedMode, initialEmail\)/, "Native confirmation screen cannot receive the signup email address.");
requireMatch(manifest, /android:scheme="com\.beyondthebinary\.match" android:host="auth" android:path="\/callback"/, "Android manifest does not register the Supabase email-confirmation deep link.");
if (!nativeScreen.includes(".safeDrawingPadding()")) throw new Error("Native auth screens do not apply safe drawing insets.");
if (!nativeScreen.includes(".imePadding()") || !nativeScreen.includes(".verticalScroll(rememberScrollState())")) throw new Error("Native auth forms must resize for the keyboard and remain vertically scrollable.");
if (!nativeScreen.includes("rememberMatchBringIntoViewModifier")) throw new Error("Native form fields do not automatically scroll into view.");
if (nativeScreen.split("OutlinedTextField(").length - 1 !== nativeScreen.split("modifier = rememberMatchBringIntoViewModifier()").length - 1) throw new Error("Every native text field must use bring-into-view focus handling.");
if (!nativeScreen.includes("R.drawable.match_auth_logo") || !nativeScreen.includes("size(88.dp)")) throw new Error("The native auth header does not use the supplied 88dp Match logo.");
if (!nativeScreen.includes("TextAlign.Center")) throw new Error("The Welcome copy is not centered beneath the logo.");
if (!nativeScreen.includes("ImeAction.Next") || !nativeScreen.includes("ImeAction.Done")) throw new Error("Native form fields do not expose both Next and Done keyboard actions.");
if (!nativeScreen.includes("onNext = { focusManager.moveFocus(FocusDirection.Down) }") || !nativeScreen.includes("onDone = { onImeDone() }")) throw new Error("Native keyboard Next/Done actions are not wired.");
if (!nativeScreen.includes("fun enableMatchEdgeToEdge(activity: ComponentActivity)")) throw new Error("Native Activity edge-to-edge helper is missing.");
if (!/super\.onCreate\(savedInstanceState\);\s*MatchNativeAuthScreenKt\.enableMatchEdgeToEdge\(this\)/.test(activity)) throw new Error("MainActivity must enable edge-to-edge immediately after super.onCreate.");
if (!manifest.includes('android:windowSoftInputMode="adjustResize"')) throw new Error("MainActivity does not use adjustResize for the keyboard.");
requireMatch(nativePlugin, /preserveMessage[\s\S]*?uiState\.setLoading\(loading\)/, "Native auth cannot release the loading state without clearing the result message.");
requireMatch(nativePlugin, /GetCredentialCancellationException/, "Google cancellation is not classified separately.");
requireMatch(nativePlugin, /GetCredentialProviderConfigurationException/, "Google provider configuration errors are not classified.");
requireMatch(nativePlugin, /NoCredentialException[\s\S]*?GetSignInWithGoogleOption[\s\S]*?requestGoogleCredential\([\s\S]*?true/, "Google sign-in must fall back to the explicit account chooser when the quiet credential query returns no credentials.");
requireMatch(nativePlugin, /notifyListeners\("submit", bundleToJson\(payload\), true\)/, "Native sign-in and signup events must be retained until the WebView listener consumes them.");
requireMatch(nativePlugin, /notifyListeners\("googleToken", token, true\)/, "Google ID-token events must be retained until the WebView listener consumes them.");
requireMatch(nativePlugin, /notifyListeners\("googleCredentialError", diagnostic, true\)/, "Google credential errors must be retained until diagnostics consume them.");
requireMatch(html, /MATCH_FACEBOOK_PENDING_KEY[\s\S]*?MATCH_FACEBOOK_PENDING_TTL_MS[\s\S]*?facebookStartedAt[\s\S]*?return false/, "Native Facebook callbacks must be accepted only after a recent Facebook sign-in attempt.");
requireMatch(html, /callback\.searchParams\.get\("flow"\) === "recovery"[\s\S]*?return false/, "Password-recovery deep links must not be consumed by the Facebook callback handler.");
requireMatch(nativePlugin, /No network connection/, "Google network failures do not have a clear user message.");
requireMatch(nativePlugin, /MatchGoogleSignIn/, "Native Google failures do not emit a diagnostic logcat tag.");
requireMatch(nativePlugin, /CLIENT_ID_REDACTED/, "Native Google diagnostic logging does not redact OAuth client identifiers.");
requireMatch(html, /The app's Web OAuth client ID must match the Web client authorised in Supabase/, "Supabase invalid-audience errors are not explained to the member.");
requireMatch(html, /show\("discover", false\);[\s\S]*?Welcome back\. Finding people for you/, "Successful native Google sign-in does not route directly to Discover.");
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

const nativeSignupRequirements = [
  '"signup" -> "signup_age"',
  'DatePickerDialog',
  'birthDate = "%04d-%02d-%02d".format',
  'FilterChip(',
  'selected = selected == option',
  'interests.size < 10',
  '"profile_photos" ->',
  'LinearProgressIndicator(progress = { progress }',
  'Text("←", fontSize = 24.sp)',
  'putStringArrayList("gender_presentation"',
  'putStringArrayList("interests"',
  'putString("date_of_birth", birthDate)',
  'putBoolean("enable_nearby_discovery", enableNearby)'
];
for (const marker of nativeSignupRequirements) {
  if (!nativeScreen.includes(marker)) throw new Error("Native onboarding is missing required implementation: " + marker);
}
const registrationPersistenceRequirements = [
  'const birthParts = String(answers.date_of_birth || "").split("-")',
  'Your date of birth could not be verified',
  'gender_presentation: presentation',
  'db.from("member_dating_details").upsert',
  'partner_preferences: partnerPreferences',
  'mode === "profile_photos"',
  'save_my_discovery_location'
];
for (const marker of registrationPersistenceRequirements) {
  if (!html.includes(marker)) throw new Error("Native registration persistence is missing required mapping: " + marker);
}


requireMatch(html, /global:\s*\{\s*fetch:\s*matchAuthDiagnosticFetch\s*\}/, "Supabase Auth requests are not routed through the timed diagnostic fetch wrapper.");
requireMatch(html, /matchAuthFormReady[\s\S]*?await matchWithAuthDeadline\(matchAuthFormReady, "Native authentication form initialization"\)/, "Native submit can race the existing web form initialization.");
requireMatch(html, /matchAuthFormReadyResolve\(\)/, "The native auth form readiness gate is never released after handler registration.");
requireMatch(html, /controller\.abort\(timeoutError\)[\s\S]*?15000/, "Supabase Auth requests do not have a 15-second network timeout.");
requireMatch(html, /matchWithAuthDeadline\([\s\S]*?15000/, "Post-auth profile restoration has no visible 15-second deadline.");
requireMatch(html, /NATIVE_PASSWORD_RECOVERY_REDIRECT\s*=\s*"com\.beyondthebinary\.match:\/\/auth\/callback\?flow=recovery"/, "Native password reset does not use the recovery-specific app redirect.");
requireMatch(html, /confirmNewPassword/, "Password reset does not require confirmation of the new password.");
requireMatch(html, /event === "PASSWORD_RECOVERY"/, "The website recovery event does not open the set-new-password form.");
requireMatch(html, /matchAuthErrorDetails\(error\)/, "Native auth failures do not display the underlying error detail.");
requireMatch(html, /const captchaRelevant =/, "Diagnostics do not identify which Auth requests are CAPTCHA-protected.");
requireMatch(html, /serverCaptchaRequired[\s\S]*?accepted without token/, "Diagnostics do not report whether Supabase accepted a protected request without a CAPTCHA token.");
requireMatch(nativeScreen, /combinedClickable\([\s\S]*?onLongClick = \{ callbacks\.onDiagnostics\(\) \}/, "The native logo does not open Diagnostics on long press.");
requireMatch(nativeScreen, /"diagnostics" -> \{[\s\S]*?state\.diagnostics[\s\S]*?PrimaryAction\("Copy details"/, "The native Diagnostics panel or Copy details action is missing.");
requireMatch(nativeScreen, /PrimaryAction\("Retry"[\s\S]*?callbacks\.onRetry\(\)/, "Native auth errors do not expose a Retry action.");
requireMatch(nativePlugin, /ApplicationInfo\.FLAG_DEBUGGABLE/, "Diagnostics must be limited to preview/debug builds.");
requireMatch(nativePlugin, /postDelayed\(timeout, 15000\)/, "Google Credential Manager does not have a 15-second timeout.");
requireMatch(nativePlugin, /NET_CAPABILITY_VALIDATED/, "Diagnostics do not check validated device internet connectivity.");
requireMatch(nativePlugin, /notifyListeners\("googleCredentialError"/, "Credential Manager failures are not forwarded into the native diagnostics history.");
requireMatch(html, /addListener\("googleCredentialError"[\s\S]*?matchFinishAuthAttempt\("google_sign_in", error\)/, "Credential Manager exceptions are not recorded with a timed Google sign-in attempt.");
requireMatch(authBridge, /setDiagnostics:[\s\S]*?getInternetStatus:/, "The JavaScript bridge does not expose the diagnostics and network status methods.");
requireMatch(html, /matchWithAuthDeadline\(db\.auth\.signInWithIdToken\([\s\S]*?Google token exchange/, "Google token exchange is missing its explicit 15-second UI deadline.");
requireMatch(html, /matchWithAuthDeadline\(db[\s\S]*?Google profile lookup/, "Google profile lookup can leave verification pending indefinitely.");
requireMatch(html, /setStatus\(\{ message: "Verifying your Google account\.\.\.", error: false, loading: true \}\)/, "Google token verification does not keep the native loading state active.");
requireMatch(html, /Password reset retry[\s\S]*?Confirmation email retry/, "Native retry operations are not protected by explicit deadlines.");
requireMatch(html, /Email link code exchange[\s\S]*?Email link session restoration[\s\S]*?Email link user verification/, "Native recovery callbacks do not bound each session-restoration request.");
requireMatch(html, /matchWithAuthDeadline\(\s*loginMode[\s\S]*?Email sign-in[\s\S]*?Account creation/, "Email login and account creation must each have an explicit end-to-end UI deadline.");
requireMatch(html, /message: loginMode \? "Signing in\.\.\." : "Creating your account\.\.\."[\s\S]*?loading: true/, "Native email authentication must show a specific progress state rather than an indefinite generic wait.");
requireMatch(html, /Password reset request[\s\S]*?Password update/, "Website password recovery operations are missing explicit deadlines.");
requireMatch(authBridge, /visibilityTimer[\s\S]*?block: "nearest"[\s\S]*?behavior: "auto"/, "Android focused fields must scroll only when clipped, without smooth centering.");
if (authBridge.includes('behavior: "smooth"') || authBridge.includes('block: "center"')) {
  throw new Error("Android keyboard handling still uses repeated smooth-centering that can make fields jump.");
}

console.log("Native auth and launch checks passed: encrypted sessions, splash-gated route decision, hidden preloaded WebView, native signed-out Welcome, signed-in route reveal, moderation, onboarding resume, and Gradle configuration.");
