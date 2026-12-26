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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.beyondthebinary.match.auth.CaptchaHandoff
import com.beyondthebinary.match.auth.SupabaseAuth
import com.beyondthebinary.match.auth.RegistrationAnswers
import com.beyondthebinary.match.auth.SecureSessionStore

private val MatchBlack = Color(0xFF09070A)
private val MatchGold = Color(0xFFD5B36A)
private val MatchCream = Color(0xFFF5F0E8)
private val MatchMuted = Color(0xFFAAA2A8)

class MainActivity : ComponentActivity() {
    private val resetStatus = mutableStateOf<String?>(null)
    private val resetStatusIsError = mutableStateOf(false)
    private val startOnRecovery = mutableStateOf(false)
    private val authStatus = mutableStateOf<String?>(null)
    private val authStatusIsError = mutableStateOf(false)
    private val authBusy = mutableStateOf(false)
    private val signedInEmail = mutableStateOf<String?>(null)
    private lateinit var supabaseAuth: SupabaseAuth
    private lateinit var sessionStore: SecureSessionStore

    private val handoffPreferences by lazy {
        getSharedPreferences("native_captcha_handoff", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supabaseAuth = SupabaseAuth()
        sessionStore = SecureSessionStore(this)
        window.statusBarColor = android.graphics.Color.rgb(9, 7, 10)
        window.navigationBarColor = android.graphics.Color.rgb(9, 7, 10)
        window.decorView.systemUiVisibility = 0

        startOnRecovery.value = isCaptchaCallback(intent)
        handleCaptchaCallback(intent)
        restoreStoredSession()

        setContent {
            MatchNativeTheme {
                MatchNativeApp(
                    resetMessage = resetStatus.value,
                    resetMessageIsError = resetStatusIsError.value,
                    startOnRecovery = startOnRecovery.value,
                    onStartPasswordReset = ::startPasswordReset,
                    authStatus = authStatus.value,
                    authStatusIsError = authStatusIsError.value,
                    authBusy = authBusy.value,
                    signedInEmail = signedInEmail.value,
                    onSubmitAuth = ::submitNativeAuth
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isCaptchaCallback(intent)) startOnRecovery.value = true
        handleCaptchaCallback(intent)
    }

    override fun onDestroy() {
        if (::supabaseAuth.isInitialized) supabaseAuth.close()
        super.onDestroy()
    }

    private fun restoreStoredSession() {
        val stored = runCatching { sessionStore.load() }.getOrNull() ?: return
        if (stored.refreshToken.isBlank()) {
            sessionStore.clear()
            return
        }
        supabaseAuth.refreshSession(stored.refreshToken) { result ->
            result.onSuccess { refreshed ->
                val session = refreshed.session
                if (session == null) {
                    sessionStore.clear()
                } else {
                    runCatching { sessionStore.save(session) }.onSuccess {
                        signedInEmail.value = session.email.ifBlank { stored.email }
                    }.onFailure {
                        authStatusIsError.value = true
                        authStatus.value = "Your session could not be securely restored. Please log in again."
                    }
                }
            }.onFailure { error ->
                authStatusIsError.value = true
                authStatus.value = error.message ?: "Connect to the internet and log in again to restore your session."
            }
        }
    }

    private fun submitNativeAuth(
        email: String,
        password: String,
        isSignup: Boolean,
        answers: RegistrationAnswers
    ) {
        authBusy.value = true
        authStatus.value = null
        authStatusIsError.value = false
        val completion: (Result<com.beyondthebinary.match.auth.NativeAuthResult>) -> Unit = { result ->
            authBusy.value = false
            result.onSuccess { authResult ->
                val session = authResult.session
                if (session != null) {
                    runCatching { sessionStore.save(session) }.onFailure {
                        authStatusIsError.value = true
                        authStatus.value = "We could not securely save your session. Please try again."
                    }.onSuccess {
                        signedInEmail.value = session.email.ifBlank { email }
                    }
                } else if (isSignup && authResult.needsEmailConfirmation) {
                    authStatus.value = "Account created. Please check your inbox and confirm your email, then return to log in."
                } else {
                    authStatusIsError.value = true
                    authStatus.value = "Authentication did not return a valid session. Please try again."
                }
            }.onFailure { error ->
                authStatusIsError.value = true
                authStatus.value = error.message ?: "We could not complete your request. Please try again."
            }
        }
        if (isSignup) supabaseAuth.signUp(email, password, answers, completion)
        else supabaseAuth.signInWithPassword(email, password, completion)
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

    private fun handleCaptchaCallback(callbackIntent: Intent?) {
        val callback = callbackIntent?.data ?: return
        if (!callback.scheme.equals(CaptchaHandoff.CALLBACK_SCHEME, ignoreCase = true) ||
            !callback.host.equals(CaptchaHandoff.CALLBACK_HOST, ignoreCase = true)
        ) return

        val expectedState = handoffPreferences.getString("state", null)
        val createdAt = handoffPreferences.getLong("created_at", 0L)
        val email = handoffPreferences.getString("email", null)
        val token = expectedState?.let {
            CaptchaHandoff.readToken(callback.toString(), it)
        }

        if (expectedState == null || email.isNullOrBlank() || token == null ||
            !CaptchaHandoff.isFresh(createdAt, System.currentTimeMillis())
        ) {
            handoffPreferences.edit().clear().apply()
            showResetStatus(
                "That security check expired or could not be verified. Please start again.",
                isError = true
            )
            return
        }

        // Consume the pending state before making the request so the callback cannot be replayed.
        handoffPreferences.edit().clear().apply()
        showResetStatus("Security check complete. Sending your reset request…")
        supabaseAuth.requestPasswordReset(email, token) { result ->
            result.onSuccess {
                showResetStatus(
                    "If the account exists, a reset email has been sent. Check your inbox and spam."
                )
            }.onFailure { error ->
                showResetStatus(
                    error.message ?: "We couldn't send the reset request. Please try again.",
                    isError = true
                )
            }
        }
    }

    private fun showResetStatus(message: String, isError: Boolean = false) {
        resetStatusIsError.value = isError
        resetStatus.value = message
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
    resetMessage: String?,
    resetMessageIsError: Boolean,
    startOnRecovery: Boolean,
    onStartPasswordReset: (String) -> Unit,
    authStatus: String?,
    authStatusIsError: Boolean,
    authBusy: Boolean,
    signedInEmail: String?,
    onSubmitAuth: (String, String, Boolean, RegistrationAnswers) -> Unit
) {
    val nav = rememberNavController()
    LaunchedEffect(signedInEmail) {
        if (!signedInEmail.isNullOrBlank()) {
            nav.navigate("foundation") {
                popUpTo("welcome") { inclusive = false }
                launchSingleTop = true
            }
        }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MatchBlack) {
        NavHost(navController = nav, startDestination = if (startOnRecovery) "forgot-password" else "welcome") {
            composable("welcome") {
                WelcomeScreen(
                    onContinue = { nav.navigate("auth") },
                    onForgotPassword = {
                        nav.navigate("forgot-password") { launchSingleTop = true }
                    }
                )
            }
            composable("auth") {
                NativeAuthScreen(
                    status = authStatus,
                    statusIsError = authStatusIsError,
                    busy = authBusy,
                    onSubmit = onSubmitAuth,
                    onForgotPassword = { nav.navigate("forgot-password") },
                    onBack = { nav.popBackStack() }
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
            composable("foundation") {
                FoundationScreen(onBack = { nav.popBackStack() }, email = signedInEmail)
            }
        }
    }
}

@Composable
private fun WelcomeScreen(
    onContinue: () -> Unit,
    onForgotPassword: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(MatchBlack).padding(horizontal = 28.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Text("THE MATCH", color = MatchCream, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        Spacer(Modifier.height(14.dp))
        Text(
            "Meaningful connections begin here.",
            color = MatchMuted,
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MatchGold, contentColor = MatchBlack)
        ) {
            Text("Continue", fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = onForgotPassword) {
            Text("Forgot password?", color = MatchGold)
        }
        Text(
            "Native Android foundation preview",
            color = MatchMuted,
            fontSize = 11.sp
        )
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
        Text("THE MATCH", color = MatchGold, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Spacer(Modifier.height(22.dp))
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
        ) {
            Text("Continue to security check", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Only the CAPTCHA opens in your browser. You never enter your password there.",
            color = MatchMuted,
            fontSize = 12.sp
        )
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(18.dp))
            Text(
                message,
                color = if (messageIsError) MaterialTheme.colorScheme.error else MatchGold,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(18.dp))
        TextButton(onClick = onBack) {
            Text("Back", color = MatchCream)
        }
    }
}

@Composable
private fun FoundationScreen(onBack: () -> Unit, email: String?) {
    Column(
        modifier = Modifier.fillMaxSize().background(MatchBlack).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("The Match", color = MatchCream, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            if (email.isNullOrBlank()) "The native Android shell is running. Member features are still being connected." else "Signed in as $email. The next milestone connects your profile and member features.",
            color = MatchMuted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onBack) { Text("Back") }
    }
}
