package com.beyondthebinary.match

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.util.Base64
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.beyondthebinary.match.auth.AuthSession
import com.beyondthebinary.match.auth.AuthSessionStore
import com.beyondthebinary.match.auth.RegistrationAnswers
import com.beyondthebinary.match.auth.MemberRestrictedException
import com.beyondthebinary.match.auth.SignUpResult
import com.beyondthebinary.match.auth.SupabaseAuth
import java.security.MessageDigest
import java.security.SecureRandom

private val MatchBlack = Color(0xFF09070A)
private val MatchGold = Color(0xFFD5B36A)
private val MatchCream = Color(0xFFF5F0E8)
private val MatchMuted = Color(0xFFAAA2A8)

class MainActivity : ComponentActivity() {
    private val resetStatus = mutableStateOf<String?>(null)
    private val resetStatusIsError = mutableStateOf(false)
    private val authStatus = mutableStateOf<String?>(null)
    private val authStatusIsError = mutableStateOf(false)
    private val authBusy = mutableStateOf(false)
    private val authSession = mutableStateOf<AuthSession?>(null)
    private val startOnRecovery = mutableStateOf(false)
    private val startOnSignup = mutableStateOf(false)
    private val lightTheme = mutableStateOf(true)

    private lateinit var supabaseAuth: SupabaseAuth
    private lateinit var sessionStore: AuthSessionStore
    private val passwordRecoveryToken = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        supabaseAuth = SupabaseAuth()
        sessionStore = AuthSessionStore(this)
        lightTheme.value = getSharedPreferences("match_ui_preferences", MODE_PRIVATE)
            .getBoolean("light_theme", true)
        applySystemBarTheme(lightTheme.value)

        handlePasswordRecoveryLink(intent)
        handleGoogleOAuthLink(intent)
        restoreSession()

        setContent {
            MatchNativeTheme(lightTheme = lightTheme.value) {
                MatchNativeApp(
                    session = authSession.value,
                    startOnRecovery = startOnRecovery.value,
                    startOnSignup = startOnSignup.value,
                    passwordRecoveryToken = passwordRecoveryToken.value,
                    resetMessage = resetStatus.value,
                    resetMessageIsError = resetStatusIsError.value,
                    authMessage = authStatus.value,
                    authMessageIsError = authStatusIsError.value,
                    authBusy = authBusy.value,
                    onLogin = ::startLogin,
                    onSignup = ::startSignup,
                    onGoogleSignIn = ::startGoogleSignIn,
                    onStartPasswordReset = ::startPasswordReset,
                    onWebsiteSignOut = ::handleWebsiteSignOut,
                    onSessionUpdated = ::persistWebsiteSession,
                    onUpdatePassword = ::updatePassword,
                    isLightTheme = lightTheme.value,
                    onToggleTheme = { setLightTheme(!lightTheme.value) },
                    onThemeUpdated = ::setLightTheme
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        OneSignalManager.attachActivity(this)
    }

    override fun onPause() {
        OneSignalManager.detachActivity(this)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePasswordRecoveryLink(intent)
        handleGoogleOAuthLink(intent)
    }

    override fun onDestroy() {
        if (::supabaseAuth.isInitialized) supabaseAuth.close()
        super.onDestroy()
    }

    private fun setLightTheme(enabled: Boolean) {
        lightTheme.value = enabled
        getSharedPreferences("match_ui_preferences", MODE_PRIVATE).edit()
            .putBoolean("light_theme", enabled)
            .apply()
        applySystemBarTheme(enabled)
    }

    private fun applySystemBarTheme(light: Boolean) {
        val barColor = if (light) android.graphics.Color.rgb(247, 243, 236)
            else android.graphics.Color.rgb(9, 7, 10)
        window.statusBarColor = barColor
        window.navigationBarColor = barColor
        window.decorView.systemUiVisibility = if (light) {
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        } else 0
    }

    private fun restoreSession() {
        val saved = sessionStore.load() ?: return
        if (!saved.isExpired()) {
            completeMemberBootstrap(saved, "Welcome back.")
            return
        }
        supabaseAuth.refreshSession(saved.refreshToken, saved.registrationAnswers) { result ->
            result.onSuccess { refreshed ->
                completeMemberBootstrap(refreshed, "Welcome back.")
            }.onFailure {
                // Keep the encrypted refresh token so a temporary network failure
                // does not silently sign the member out. Retry on the next launch.
                authSession.value = null
                showAuthStatus("We couldn't refresh your session. Check your connection and sign in again.", true)
            }
        }
    }

    private fun completeMemberBootstrap(session: AuthSession, successMessage: String?) {
        authBusy.value = true
        runCatching { sessionStore.save(session) }
            .onFailure {
                authBusy.value = false
                showAuthStatus("We couldn't securely save your session. Please sign in again.", true)
                return
            }

        supabaseAuth.bootstrapMember(session) { result ->
            authBusy.value = false
            result.onSuccess { readySession ->
                runCatching { sessionStore.save(readySession) }
                    .onSuccess {
                        authSession.value = readySession
                        showAuthStatus(successMessage)
                    }
                    .onFailure {
                        sessionStore.clear()
                        authSession.value = null
                        showAuthStatus("We couldn't securely save your session. Please sign in again.", true)
                    }
            }.onFailure { error ->
                authSession.value = null
                if (error is MemberRestrictedException) {
                    sessionStore.clear()
                    supabaseAuth.signOut(session.accessToken) {}
                    showAuthStatus(error.message ?: "This account cannot access The Match.", true)
                } else {
                    // Keep the encrypted session so profile/onboarding setup can retry.
                    showAuthStatus(
                        "Your account is signed in, but setup could not finish. Check your connection and sign in again.",
                        true
                    )
                }
            }
        }
    }

    private fun startLogin(emailInput: String, password: String) {
        startOnRecovery.value = false
        startOnSignup.value = false
        val email = emailInput.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches() || password.isBlank()) {
            showAuthStatus("Enter your email address and password.", true)
            return
        }
        authBusy.value = true
        showAuthStatus(null)
        supabaseAuth.signIn(email, password) { result ->
            authBusy.value = false
            result.onSuccess { session ->
                completeMemberBootstrap(session, "Signed in successfully.")
            }.onFailure { error ->
                showAuthStatus(error.message ?: "We couldn't sign you in. Please try again.", true)
            }
        }
    }

    private fun startGoogleSignIn() {
        val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(
            verifierBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        getSharedPreferences("match_google_oauth", MODE_PRIVATE).edit()
            .putString("code_verifier", verifier)
            .putLong("created_at", System.currentTimeMillis())
            .apply()

        val authorizeUrl = Uri.parse(BuildConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/authorize")
            .buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", "thematch://oauth-callback")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "s256")
            .build()
        showAuthStatus("Opening Google sign-in…")
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, authorizeUrl)) }
            .onFailure { showAuthStatus("Couldn't open Google sign-in. Please try again.", true) }
    }

    private fun handleGoogleOAuthLink(callbackIntent: Intent?) {
        val data = callbackIntent?.data ?: return
        if (!data.scheme.equals("thematch", true) || !data.host.equals("oauth-callback", true)) return

        val preferences = getSharedPreferences("match_google_oauth", MODE_PRIVATE)
        val verifier = preferences.getString("code_verifier", null)
        val createdAt = preferences.getLong("created_at", 0L)
        preferences.edit().clear().apply()

        val providerError = data.getQueryParameter("error_description")
            ?: data.getQueryParameter("error")
        if (!providerError.isNullOrBlank()) {
            showAuthStatus("Google sign-in failed: " + providerError.take(180), true)
            return
        }
        val code = data.getQueryParameter("code")
        if (code.isNullOrBlank() || verifier.isNullOrBlank() ||
            createdAt <= 0L || System.currentTimeMillis() - createdAt > 5 * 60 * 1000L
        ) {
            showAuthStatus("This Google sign-in link expired. Please try again.", true)
            return
        }

        authBusy.value = true
        showAuthStatus("Finishing secure Google sign-in…")
        supabaseAuth.exchangeOAuthCode(code, verifier) { result ->
            authBusy.value = false
            result.onSuccess { session ->
                completeMemberBootstrap(session, "Signed in with Google.")
            }.onFailure { error ->
                showAuthStatus(error.message ?: "Google sign-in couldn't be completed. Please try again.", true)
            }
        }
    }

    private fun startSignup(emailInput: String, password: String, answers: RegistrationAnswers) {
        startOnRecovery.value = false
        startOnSignup.value = false
        val email = emailInput.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showAuthStatus("Enter a valid email address.", true)
            return
        }
        val validationError = answers.validationError()
        if (validationError != null) {
            showAuthStatus(validationError, true)
            return
        }

        authBusy.value = true
        showAuthStatus(null)
        supabaseAuth.signUp(email, password, answers.toMetadata()) { result ->
            authBusy.value = false
            result.onSuccess(::handleSignupResult).onFailure { error ->
                showAuthStatus(error.message ?: "We couldn't create your account. Please try again.", true)
            }
        }
    }

    private fun startPasswordReset(emailInput: String) {
        val email = emailInput.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showResetStatus("Enter a valid email address.", isError = true)
            return
        }

        authBusy.value = true
        showResetStatus("Sending your password-reset link…")
        supabaseAuth.requestPasswordReset(email, "thematch://password-recovery") { result ->
            authBusy.value = false
            result.onSuccess {
                showResetStatus("If the account exists, a reset email has been sent. Check your inbox and spam.")
            }.onFailure { error ->
                showResetStatus(error.message ?: "We couldn't send the reset request. Please try again.", true)
            }
        }
    }

    private fun handlePasswordRecoveryLink(recoveryIntent: Intent?) {
        val data = recoveryIntent?.data ?: return
        if (!data.scheme.equals("thematch", true) || !data.host.equals("password-recovery", true)) return
        val fragment = data.encodedFragment ?: ""
        val values = fragment.split("&").mapNotNull { part ->
            val index = part.indexOf("=")
            if (index <= 0) null else Uri.decode(part.substring(0, index)) to Uri.decode(part.substring(index + 1))
        }.toMap()
        val accessToken = values["access_token"]
        if (values["type"] == "recovery" && !accessToken.isNullOrBlank()) {
            passwordRecoveryToken.value = accessToken
            startOnRecovery.value = false
            startOnSignup.value = false
            showResetStatus(null)
        } else {
            showResetStatus("This password-reset link is invalid or expired. Request a new one.", true)
        }
    }

    private fun updatePassword(password: String, confirm: String, onSuccess: () -> Unit) {
        if (password.length < 8) {
            showResetStatus("Your password must be at least 8 characters.", true)
            return
        }
        if (password != confirm) {
            showResetStatus("Your passwords do not match.", true)
            return
        }
        val recoveryToken = passwordRecoveryToken.value
        if (recoveryToken.isNullOrBlank()) {
            showResetStatus("Your password-reset session is missing or expired. Request a new link.", true)
            return
        }
        authBusy.value = true
        supabaseAuth.updatePassword(recoveryToken, password) { result ->
            authBusy.value = false
            result.onSuccess {
                passwordRecoveryToken.value = null
                showResetStatus("Your password has been updated. Sign in with your new password.")
                onSuccess()
            }.onFailure { error ->
                showResetStatus(error.message ?: "We couldn't update your password.", true)
            }
        }
    }

    private fun handleSignupResult(result: SignUpResult) {
        val session = result.session
        if (session == null) {
            showAuthStatus(
                "Your account has been created. Check your inbox and spam folder for the confirmation email, then sign in.",
                false
            )
            return
        }
        completeMemberBootstrap(session, "Your account is ready.")
    }

    private fun signOut() {
        val session = authSession.value
        sessionStore.clear()
        authSession.value = null
        if (session == null) return
        supabaseAuth.signOut(session.accessToken) {
            // Local credentials are cleared even if the network is unavailable.
        }
    }

    private fun handleWebsiteSignOut() {
        runOnUiThread {
            sessionStore.clear()
            authSession.value = null
        }
    }

    private fun persistWebsiteSession(session: AuthSession) {
        runOnUiThread {
            runCatching { sessionStore.save(session) }
                .onSuccess { authSession.value = session }
                .onFailure {
                    showAuthStatus("Your session could not be securely refreshed. Please sign in again.", true)
                }
        }
    }

    private fun showResetStatus(message: String?, isError: Boolean = false) {
        resetStatusIsError.value = isError
        resetStatus.value = message
    }

    private fun showAuthStatus(message: String?, isError: Boolean = false) {
        authStatusIsError.value = isError
        authStatus.value = message
    }
}

@Composable
private fun MatchNativeTheme(lightTheme: Boolean, content: @Composable () -> Unit) {
    val colors = if (lightTheme) {
        lightColorScheme(
            primary = Color(0xFF9B742E),
            onPrimary = Color(0xFFFFFFFF),
            background = Color(0xFFF7F3EC),
            onBackground = Color(0xFF211B16),
            surface = Color(0xFFFFFEFC),
            onSurface = Color(0xFF211B16),
            surfaceVariant = Color(0xFFECE5D9),
            onSurfaceVariant = Color(0xFF71685D),
            error = Color(0xFFB3261E)
        )
    } else {
        darkColorScheme(
            primary = MatchGold,
            onPrimary = MatchBlack,
            background = MatchBlack,
            onBackground = MatchCream,
            surface = Color(0xFF171218),
            onSurface = MatchCream,
            surfaceVariant = Color(0xFF241B24),
            onSurfaceVariant = MatchMuted
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun MatchNativeApp(
    session: AuthSession?,
    startOnRecovery: Boolean,
    startOnSignup: Boolean,
    passwordRecoveryToken: String?,
    resetMessage: String?,
    resetMessageIsError: Boolean,
    authMessage: String?,
    authMessageIsError: Boolean,
    authBusy: Boolean,
    onLogin: (String, String) -> Unit,
    onSignup: (String, String, RegistrationAnswers) -> Unit,
    onGoogleSignIn: () -> Unit,
    onStartPasswordReset: (String) -> Unit,
    onWebsiteSignOut: () -> Unit,
    onSessionUpdated: (AuthSession) -> Unit,
    onUpdatePassword: (String, String, () -> Unit) -> Unit,
    isLightTheme: Boolean,
    onToggleTheme: () -> Unit,
    onThemeUpdated: (Boolean) -> Unit
) {
    val nav = rememberNavController()
    val initialRoute = when {
        passwordRecoveryToken != null -> "password-update"
        startOnRecovery -> "forgot-password"
        startOnSignup -> "signup"
        session != null -> "signed-in"
        else -> "welcome"
    }

    LaunchedEffect(session?.userId) {
        if (session != null && !startOnRecovery && !startOnSignup && nav.currentDestination?.route != "signed-in") {
            nav.navigate("signed-in") {
                popUpTo("welcome") { inclusive = true }
                launchSingleTop = true
            }
        } else if (session == null && nav.currentDestination?.route == "signed-in") {
            nav.navigate("welcome") {
                popUpTo("signed-in") { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(passwordRecoveryToken) {
        if (passwordRecoveryToken != null && nav.currentDestination?.route != "password-update") {
            nav.navigate("password-update") { launchSingleTop = true }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        NavHost(navController = nav, modifier = Modifier.fillMaxSize().padding(top = if (session == null) 52.dp else 0.dp), startDestination = initialRoute) {
            composable("welcome") {
                WelcomeScreen(
                    onSignIn = { nav.navigate("login") },
                    onCreateAccount = { nav.navigate("signup") },
                    message = authMessage,
                    messageIsError = authMessageIsError
                )
            }
            composable("login") {
                NativeLoginScreen(
                    onBack = { nav.popBackStack() },
                    onForgotPassword = { nav.navigate("forgot-password") },
                    onSubmit = onLogin,
                    message = authMessage,
                    isError = authMessageIsError,
                    busy = authBusy,
                    onGoogleSignIn = onGoogleSignIn
                )
            }
            composable("signup") {
                NativeSignupScreen(
                    onBack = { nav.popBackStack() },
                    onSubmit = onSignup,
                    message = authMessage,
                    isError = authMessageIsError,
                    busy = authBusy,
                    onGoogleSignIn = onGoogleSignIn
                )
            }
            composable("forgot-password") {
                ForgotPasswordScreen(
                    onBack = { nav.popBackStack() },
                    onSubmit = onStartPasswordReset,
                    message = resetMessage,
                    messageIsError = resetMessageIsError
                )
            }
            composable("password-update") {
                PasswordUpdateScreen(
                    onSubmit = { password, confirm ->
                        onUpdatePassword(password, confirm) {
                            nav.navigate("login") {
                                popUpTo("welcome") { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    },
                    busy = authBusy,
                    message = resetMessage,
                    messageIsError = resetMessageIsError
                )
            }
            composable("signed-in") {
                session?.let { memberSession ->
                    MatchWebsiteScreen(
                        session = memberSession,
                        lightTheme = isLightTheme,
                        onWebsiteSignOut = onWebsiteSignOut,
                        onSessionUpdated = onSessionUpdated,
                        onThemeUpdated = { onThemeUpdated(it) }
                    )
                }
            }
        }
        if (session == null) {
            TextButton(
                onClick = onToggleTheme,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 16.dp)
            ) {
                Text(if (isLightTheme) "Dark theme" else "Light theme", color = MaterialTheme.colorScheme.primary)
            }
        }
        }
    }
}

@Composable
private fun WelcomeScreen(
    onSignIn: () -> Unit,
    onCreateAccount: () -> Unit,
    message: String?,
    messageIsError: Boolean
) {
    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 28.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 270.dp)
        Spacer(Modifier.height(12.dp))
        Text("Meaningful connections begin here.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                message,
                color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSignIn,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        ) { Text("Sign in", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onCreateAccount,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
        ) { Text("Create account", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.weight(1f))
        Text("Native Android app preview", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    }
}

@Composable
private fun ForgotPasswordScreen(
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
    message: String?,
    messageIsError: Boolean
) {
    var email by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 150.dp)
        Spacer(Modifier.height(18.dp))
        Text("Reset your password", color = MaterialTheme.colorScheme.onBackground, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(
            "Enter the email address connected to your account. We'll help you request a secure reset link.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Email address") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onSubmit(email) },
            enabled = email.trim().contains("@"),
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        ) { Text("Send reset link", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(12.dp))
        Text("We’ll send a secure password-reset link to your email.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(18.dp))
            Text(message, color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(18.dp))
        TextButton(onClick = onBack) { Text("Back", color = MaterialTheme.colorScheme.onBackground) }
    }
}

@Composable
private fun PasswordUpdateScreen(
    onSubmit: (String, String) -> Unit,
    busy: Boolean,
    message: String?,
    messageIsError: Boolean
) {
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmVisible by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), verticalArrangement = Arrangement.Center) {
        MatchLogo(Modifier.fillMaxWidth(), 130.dp)
        Text("Choose a new password", color = MaterialTheme.colorScheme.onBackground, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("New password") }, visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (passwordVisible) "Hide password" else "Show password") } })
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Confirm new password") }, visualTransformation = if (confirmVisible) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { IconButton(onClick = { confirmVisible = !confirmVisible }) { Icon(if (confirmVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (confirmVisible) "Hide password" else "Show password") } })
        if (!message.isNullOrBlank()) Text(message, color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(18.dp))
        Button(onClick = { onSubmit(password, confirm) }, enabled = !busy && password.isNotBlank() && confirm.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) {
            Text(if (busy) "Updating…" else "Save new password")
        }
    }
}

