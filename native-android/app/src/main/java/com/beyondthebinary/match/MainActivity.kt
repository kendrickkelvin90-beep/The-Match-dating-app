package com.beyondthebinary.match

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.beyondthebinary.match.auth.AuthSession
import com.beyondthebinary.match.auth.AuthSessionStore
import com.beyondthebinary.match.auth.CaptchaHandoff
import com.beyondthebinary.match.auth.RegistrationAnswers
import com.beyondthebinary.match.auth.MemberRestrictedException
import com.beyondthebinary.match.auth.SignUpResult
import com.beyondthebinary.match.auth.SupabaseAuth

private val MatchBlack = Color(0xFF09070A)
private val MatchGold = Color(0xFFD5B36A)
private val MatchCream = Color(0xFFF5F0E8)
private val MatchMuted = Color(0xFFAAA2A8)

private data class PendingSignup(
    val email: String,
    val password: String,
    val answers: RegistrationAnswers
)
private data class PendingLogin(val email: String, val password: String)

class MainActivity : ComponentActivity() {
    private val resetStatus = mutableStateOf<String?>(null)
    private val resetStatusIsError = mutableStateOf(false)
    private val authStatus = mutableStateOf<String?>(null)
    private val authStatusIsError = mutableStateOf(false)
    private val authBusy = mutableStateOf(false)
    private val authSession = mutableStateOf<AuthSession?>(null)
    private val startOnRecovery = mutableStateOf(false)
    private val startOnSignup = mutableStateOf(false)

    private lateinit var supabaseAuth: SupabaseAuth
    private lateinit var sessionStore: AuthSessionStore
    private var pendingSignup: PendingSignup? = null
    private var pendingLogin: PendingLogin? = null
    private val passwordRecoveryToken = mutableStateOf<String?>(null)

    private val handoffPreferences by lazy {
        getSharedPreferences("native_captcha_handoff", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supabaseAuth = SupabaseAuth()
        sessionStore = AuthSessionStore(this)
        window.statusBarColor = android.graphics.Color.rgb(9, 7, 10)
        window.navigationBarColor = android.graphics.Color.rgb(9, 7, 10)
        window.decorView.systemUiVisibility = 0

        val isCallback = isCaptchaCallback(intent)
        val callbackAction = handoffPreferences.getString("action", "recovery")
        startOnRecovery.value = isCallback && callbackAction == "recovery"
        startOnSignup.value = isCallback && callbackAction == "signup"
        handleCaptchaCallback(intent)
        handlePasswordRecoveryLink(intent)
        restoreSession()

        setContent {
            MatchNativeTheme {
                MatchNativeApp(
                    session = authSession.value,
                    auth = supabaseAuth,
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
                    onStartPasswordReset = ::startPasswordReset,
                    onSignOut = ::signOut,
                    onUpdatePassword = ::updatePassword
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCaptchaCallback(intent)
        handlePasswordRecoveryLink(intent)
    }

    override fun onDestroy() {
        if (::supabaseAuth.isInitialized) supabaseAuth.close()
        super.onDestroy()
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
        val email = emailInput.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches() || password.isBlank()) {
            showAuthStatus("Enter your email address and password.", true)
            return
        }
        pendingLogin = PendingLogin(email, password)
        val state = CaptchaHandoff.createState()
        handoffPreferences.edit().putString("state", state)
            .putLong("created_at", System.currentTimeMillis()).putString("email", email)
            .putString("action", "login").apply()
        authBusy.value = true
        showAuthStatus("Complete the security check in your browser, then return to The Match.")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CaptchaHandoff.challengeUrl(state, usePreview = BuildConfig.DEBUG))))
        } catch (_: ActivityNotFoundException) {
            pendingLogin = null
            handoffPreferences.edit().clear().apply()
            authBusy.value = false
            showAuthStatus("No browser is available to complete the security check.", true)
        }
    }

    private fun signIn(emailInput: String, password: String, captchaToken: String) {
        startOnRecovery.value = false
        startOnSignup.value = false
        val email = emailInput.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches() || password.isBlank()) {
            showAuthStatus("Enter your email address and password.", isError = true)
            return
        }
        authBusy.value = true
        showAuthStatus(null)
        supabaseAuth.signIn(email, password, captchaToken) { result ->
            authBusy.value = false
            result.onSuccess { session ->
                completeMemberBootstrap(session, "Signed in successfully.")
            }.onFailure { error ->
                showAuthStatus(error.message ?: "We couldn't sign you in. Please try again.", true)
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

        pendingSignup = PendingSignup(email, password, answers)
        val state = CaptchaHandoff.createState()
        handoffPreferences.edit()
            .putString("state", state)
            .putLong("created_at", System.currentTimeMillis())
            .putString("email", email)
            .putString("action", "signup")
            .apply()
        authBusy.value = true
        showAuthStatus("Complete the security check in your browser, then return to The Match.")
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(CaptchaHandoff.challengeUrl(state, usePreview = BuildConfig.DEBUG)))
            )
        } catch (_: ActivityNotFoundException) {
            pendingSignup = null
            handoffPreferences.edit().clear().apply()
            authBusy.value = false
            showAuthStatus("No browser is available to complete the security check.", true)
        }
    }

    private fun startPasswordReset(emailInput: String) {
        val email = emailInput.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showResetStatus("Enter a valid email address.", isError = true)
            return
        }

        val state = CaptchaHandoff.createState()
        handoffPreferences.edit()
            .putString("state", state)
            .putLong("created_at", System.currentTimeMillis())
            .putString("email", email)
            .putString("action", "recovery")
            .apply()

        showResetStatus("Complete the security check in your browser, then return to The Match.")
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(CaptchaHandoff.challengeUrl(state, usePreview = BuildConfig.DEBUG)))
            )
        } catch (_: ActivityNotFoundException) {
            handoffPreferences.edit().clear().apply()
            showResetStatus("No browser is available to complete the security check.", isError = true)
        }
    }

    private fun isCaptchaCallback(callbackIntent: Intent?): Boolean {
        val data = callbackIntent?.data ?: return false
        return data.scheme.equals(CaptchaHandoff.CALLBACK_SCHEME, ignoreCase = true) &&
            data.host.equals(CaptchaHandoff.CALLBACK_HOST, ignoreCase = true)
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

    private fun handleCaptchaCallback(callbackIntent: Intent?) {
        val callback = callbackIntent?.data ?: return
        if (!callback.scheme.equals(CaptchaHandoff.CALLBACK_SCHEME, ignoreCase = true) ||
            !callback.host.equals(CaptchaHandoff.CALLBACK_HOST, ignoreCase = true)
        ) return

        val expectedState = handoffPreferences.getString("state", null)
        val createdAt = handoffPreferences.getLong("created_at", 0L)
        val email = handoffPreferences.getString("email", null)
        val action = handoffPreferences.getString("action", "recovery")
        val token = expectedState?.let { CaptchaHandoff.readToken(callback.toString(), it) }

        if (expectedState == null || email.isNullOrBlank() || token == null ||
            !CaptchaHandoff.isFresh(createdAt, System.currentTimeMillis())
        ) {
            handoffPreferences.edit().clear().apply()
            pendingSignup = null
            authBusy.value = false
            showResetStatus("That security check expired or could not be verified. Please start again.", true)
            showAuthStatus("That security check expired or could not be verified. Please start again.", true)
            return
        }

        // Consume the request state before any network call; callback tokens cannot be replayed.
        handoffPreferences.edit().clear().apply()
        if (action == "login") {
            val login = pendingLogin
            pendingLogin = null
            if (login == null || !login.email.equals(email, ignoreCase = true)) {
                authBusy.value = false
                showAuthStatus("Your sign-in attempt expired. Please enter your details and try again.", true)
                return
            }
            showAuthStatus("Security check complete. Signing you in…")
            signIn(login.email, login.password, token)
            return
        }

        if (action == "signup") {
            val signup = pendingSignup
            pendingSignup = null
            if (signup == null || !signup.email.equals(email, ignoreCase = true)) {
                authBusy.value = false
                showAuthStatus("Your signup session expired. Please start creating your account again.", true)
                return
            }
            showAuthStatus("Security check complete. Creating your account…")
            supabaseAuth.signUp(signup.email, signup.password, signup.answers.toMetadata(), token) { result ->
                authBusy.value = false
                result.onSuccess(::handleSignupResult).onFailure { error ->
                    showAuthStatus(error.message ?: "We couldn't create your account. Please try again.", true)
                }
            }
            return
        }

        showResetStatus("Security check complete. Sending your reset request…")
        supabaseAuth.requestPasswordReset(email, token, "thematch://password-recovery") { result ->
            result.onSuccess {
                showResetStatus("If the account exists, a reset email has been sent. Check your inbox and spam.")
            }.onFailure { error ->
                showResetStatus(error.message ?: "We couldn't send the reset request. Please try again.", true)
            }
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
private fun MatchNativeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = MatchGold,
            onPrimary = MatchBlack,
            background = MatchBlack,
            surface = Color(0xFF171218),
            onSurface = MatchCream
        ),
        content = content
    )
}

@Composable
private fun MatchNativeApp(
    session: AuthSession?,
    auth: SupabaseAuth,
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
    onStartPasswordReset: (String) -> Unit,
    onSignOut: () -> Unit,
    onUpdatePassword: (String, String, () -> Unit) -> Unit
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

    Surface(modifier = Modifier.fillMaxSize(), color = MatchBlack) {
        NavHost(navController = nav, startDestination = initialRoute) {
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
                    busy = authBusy
                )
            }
            composable("signup") {
                NativeSignupScreen(
                    onBack = { nav.popBackStack() },
                    onSubmit = onSignup,
                    message = authMessage,
                    isError = authMessageIsError,
                    busy = authBusy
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
                    NativeMemberHomeScreen(session = memberSession, auth = auth, onSignOut = onSignOut)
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
        modifier = Modifier.fillMaxSize().background(MatchBlack).padding(horizontal = 28.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 270.dp)
        Spacer(Modifier.height(12.dp))
        Text("Meaningful connections begin here.", color = MatchMuted, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                message,
                color = if (messageIsError) MaterialTheme.colorScheme.error else MatchGold,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSignIn,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MatchGold, contentColor = MatchBlack)
        ) { Text("Sign in", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onCreateAccount,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF241B24), contentColor = MatchCream)
        ) { Text("Create account", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.weight(1f))
        Text("Native Android app preview", color = MatchMuted, fontSize = 11.sp)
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
        modifier = Modifier.fillMaxSize().background(MatchBlack).padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 150.dp)
        Spacer(Modifier.height(18.dp))
        Text("Reset your password", color = MatchCream, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(
            "Enter the email address connected to your account. We'll help you request a secure reset link.",
            color = MatchMuted,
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
            colors = ButtonDefaults.buttonColors(containerColor = MatchGold, contentColor = MatchBlack)
        ) { Text("Continue to security check", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(12.dp))
        Text("Only the CAPTCHA opens in your browser. You never enter your password there.", color = MatchMuted, fontSize = 12.sp)
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(18.dp))
            Text(message, color = if (messageIsError) MaterialTheme.colorScheme.error else MatchGold, fontSize = 13.sp)
        }
        Spacer(Modifier.height(18.dp))
        TextButton(onClick = onBack) { Text("Back", color = MatchCream) }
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
    Column(Modifier.fillMaxSize().background(MatchBlack).padding(24.dp), verticalArrangement = Arrangement.Center) {
        MatchLogo(Modifier.fillMaxWidth(), 130.dp)
        Text("Choose a new password", color = MatchCream, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("New password") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Confirm new password") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (!message.isNullOrBlank()) Text(message, color = if (messageIsError) MaterialTheme.colorScheme.error else MatchGold)
        Spacer(Modifier.height(18.dp))
        Button(onClick = { onSubmit(password, confirm) }, enabled = !busy && password.isNotBlank() && confirm.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MatchGold, contentColor = MatchBlack)) {
            Text(if (busy) "Updating…" else "Save new password")
        }
    }
}

