package com.beyondthebinary.match

import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.beyondthebinary.match.diagnostics.RequestDiagnostics
import com.beyondthebinary.match.discover.NativeDiscoverScreen
import com.beyondthebinary.match.events.EventsScreen
import com.beyondthebinary.match.nearby.NearbyScreen
import com.beyondthebinary.match.social.MatchesScreen
import com.beyondthebinary.match.social.LikesScreen
import com.beyondthebinary.match.social.MatchCelebrationScreen
import com.beyondthebinary.match.social.MatchCelebrationData
import com.beyondthebinary.match.social.ConversationScreen
import com.beyondthebinary.match.social.ConversationInboxScreen
import com.beyondthebinary.match.profile.ProfileHomeScreen
import com.beyondthebinary.match.profile.EditProfileScreen
import com.beyondthebinary.match.profile.MyPhotosScreen
import com.beyondthebinary.match.profile.FaceVerificationScreen
import com.beyondthebinary.match.security.EncryptedSessionStore
import com.beyondthebinary.match.ui.MatchTheme
import com.beyondthebinary.match.notifications.NativeNotificationsScreen
import com.beyondthebinary.match.notifications.NotificationDestination
import com.beyondthebinary.match.notifications.NotificationRoute

class MainActivity : ComponentActivity() {
    private var recoveryLinkHandler: ((String) -> Unit)? = null
    private var pendingRecoveryToken: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        com.beyondthebinary.match.notifications.NativePushManager.initialize(applicationContext)
        handleNotificationIntent(intent)
        val initialRecoveryToken = extractRecoveryAccessToken(intent?.data)
        setContent {
            var recoveryToken by remember { mutableStateOf(initialRecoveryToken) }
            recoveryLinkHandler = { token -> recoveryToken = token }
            pendingRecoveryToken?.let { token ->
                recoveryToken = token
                pendingRecoveryToken = null
            }
            MatchTheme {
                MatchNavigation(
                    diagnosticsEnabled = BuildConfig.DEBUG,
                    recoveryToken = recoveryToken,
                    onRecoveryHandled = { recoveryToken = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
        extractRecoveryAccessToken(intent.data)?.let { token ->
            val handler = recoveryLinkHandler
            if (handler != null) handler(token) else pendingRecoveryToken = token
        }
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val source = intent ?: return
        val type = source.getStringExtra("notification_type") ?: source.getStringExtra("type") ?: return
        val related = source.getStringExtra("notification_related_user_id") ?: source.getStringExtra("related_user_id").orEmpty()
        val action = source.getStringExtra("notification_action_url") ?: source.getStringExtra("action_url").orEmpty()
        val title = source.getStringExtra("title").orEmpty()
        val route = when {
            type == "message" && related.isNotBlank() -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.CHAT, related, title)
            type == "message" -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.INBOX)
            type == "match" -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.MATCHES)
            type == "like" -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.LIKES)
            type == "event_published" || action.contains("events", true) -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.EVENTS)
            type == "story_uploaded" || action.contains("stories", true) -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.DISCOVER)
            type == "profile_viewed" || action.contains("profile", true) -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.PROFILE)
            else -> com.beyondthebinary.match.notifications.NotificationDestination(com.beyondthebinary.match.notifications.NotificationRoute.DISCOVER)
        }
        com.beyondthebinary.match.notifications.PushNavigationBus.open(route)
        source.removeExtra("notification_type")
        source.removeExtra("type")
    }

    private fun extractRecoveryAccessToken(uri: Uri?): String? {
        if (uri == null || uri.scheme != "com.beyondthebinary.match" || uri.host != "auth" || uri.path != "/callback") return null
        val fragment = uri.fragment ?: ""
        val fragmentParams = Uri.parse("https://callback.invalid/?$fragment")
        val token = uri.getQueryParameter("access_token") ?: fragmentParams.getQueryParameter("access_token")
        val type = uri.getQueryParameter("type") ?: fragmentParams.getQueryParameter("type")
        return token?.takeIf { it.isNotBlank() && type == "recovery" }
    }
}

@Composable
private fun MatchNavigation(
    diagnosticsEnabled: Boolean,
    recoveryToken: String?,
    onRecoveryHandled: () -> Unit
) {
    val nav = rememberNavController()
    val context = LocalContext.current
    var activeMatch by remember { mutableStateOf<MatchCelebrationData?>(null) }
    var activeChatId by remember { mutableStateOf("") }
    var activeChatName by remember { mutableStateOf("Conversation") }
    var activeRecoveryToken by remember { mutableStateOf<String?>(null) }
    var sessionReady by remember { mutableStateOf(false) }
    var pendingPushDestination by remember { mutableStateOf<NotificationDestination?>(null) }
    LaunchedEffect(nav) {
        com.beyondthebinary.match.notifications.PushNavigationBus.events.collect { destination ->
            pendingPushDestination = destination
        }
    }
    LaunchedEffect(sessionReady, pendingPushDestination) {
        val destination = pendingPushDestination
        if (sessionReady && destination != null) {
            when (destination.route) {
                NotificationRoute.CHAT -> { activeChatId = destination.userId; activeChatName = destination.userName.ifBlank { "Conversation" }; nav.navigate("conversation") }
                NotificationRoute.INBOX -> nav.navigate("conversation-inbox")
                NotificationRoute.MATCHES -> nav.navigate("matches")
                NotificationRoute.LIKES -> nav.navigate("likes")
                NotificationRoute.EVENTS -> nav.navigate("events")
                NotificationRoute.DISCOVER -> nav.navigate("discover")
                NotificationRoute.PROFILE -> nav.navigate("profile")
            }
            pendingPushDestination = null
        }
    }
    LaunchedEffect(recoveryToken) {
        if (!recoveryToken.isNullOrBlank()) {
            activeRecoveryToken = recoveryToken
            if (nav.currentDestination?.route != "set-new-password") nav.navigate("set-new-password")
            onRecoveryHandled()
        }
    }
    var pendingConfirmationEmail by remember { mutableStateOf("") }
    var confirmationRequired by remember { mutableStateOf(true) }
    var pendingResetEmail by remember { mutableStateOf("") }
    NavHost(
        navController = nav,
        startDestination = "session-check",
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        composable("session-check") {
            SessionCheckScreen(
                onRestored = { sessionReady = true; nav.navigate("discover") { popUpTo("session-check") { inclusive = true } } },
                onSignInRequired = { nav.navigate("welcome") { popUpTo("session-check") { inclusive = true } } }
            )
        }
        composable("welcome") {
            WelcomeScreen(
                diagnosticsEnabled,
                onDiagnostics = { nav.navigate("diagnostics") },
                onSignIn = { nav.navigate("sign-in") },
                onCreate = { nav.navigate("create-account") }
            )
        }
        composable("sign-in") { EmailSignInScreen(onBack = { nav.popBackStack() }, onForgot = { nav.navigate("forgot-password") }, onSuccess = { sessionReady = true; com.beyondthebinary.match.notifications.NativePushManager.registerToken(context); nav.navigate("discover") { popUpTo("welcome") { inclusive = true } } }) }
        composable("create-account") {
            CreateAccountScreen(
                onBack = { nav.popBackStack() },
                onContinue = { email, needsConfirmation ->
                    pendingConfirmationEmail = email
                    confirmationRequired = needsConfirmation
                    nav.navigate("registration")
                }
            )
        }
        composable("registration") {
            SignupFlow(onBack = { nav.popBackStack() }, onComplete = { nav.navigate("email-confirmation") })
        }
        composable("forgot-password") {
            ForgotPasswordScreen(
                onBack = { nav.popBackStack() },
                onSent = { email ->
                    pendingResetEmail = email
                    nav.navigate("reset-email-sent")
                }
            )
        }
        composable("reset-email-sent") {
            MessageScreen(
                "Check your email",
                "If an account exists for $pendingResetEmail, a password reset link has been sent. Open the email to continue.",
                "Back to sign in"
            ) { nav.navigate("sign-in") { popUpTo("welcome") } }
        }
        composable("email-confirmation") {
            EmailConfirmationScreen(
                email = pendingConfirmationEmail,
                confirmationRequired = confirmationRequired,
                onBackToSignIn = { nav.navigate("sign-in") { popUpTo("welcome") } }
            )
        }
        composable("set-new-password") {
            SetNewPasswordScreen(
                accessToken = activeRecoveryToken.orEmpty(),
                onUpdated = {
                    activeRecoveryToken = null
                    nav.navigate("sign-in") { popUpTo("welcome") }
                },
                onBack = { nav.popBackStack() }
            )
        }
        composable("discover") {
            NativeDiscoverScreen(
                onProfile = { nav.navigate("profile") },
                onNearby = { nav.navigate("nearby") },
                onMatches = { nav.navigate("matches") },
                onLikes = { nav.navigate("likes") },
                onEvents = { nav.navigate("events") },
                onNotifications = { nav.navigate("notifications") },
                onMatch = { data -> activeMatch = data; nav.navigate("match-celebration") }
            )
        }
        composable("notifications") {
            NativeNotificationsScreen(
                onBack = { nav.popBackStack() },
                onOpen = { destination ->
                    when (destination.route) {
                        NotificationRoute.CHAT -> {
                            activeChatId = destination.userId
                            activeChatName = destination.userName.ifBlank { "Conversation" }
                            nav.navigate("conversation")
                        }
                        NotificationRoute.INBOX -> nav.navigate("conversation-inbox")
                        NotificationRoute.MATCHES -> nav.navigate("matches")
                        NotificationRoute.LIKES -> nav.navigate("likes")
                        NotificationRoute.EVENTS -> nav.navigate("events")
                        NotificationRoute.DISCOVER -> nav.navigate("discover")
                        NotificationRoute.PROFILE -> nav.navigate("profile")
                    }
                }
            )
        }
        composable("events") { EventsScreen(onBack = { nav.popBackStack() }) }
        composable("nearby") {
            NearbyScreen(
                onBack = { nav.popBackStack() },
                onUpgrade = { nav.navigate("membership-info") },
                onMatch = { data -> activeMatch = data; nav.navigate("match-celebration") }
            )
        }
        composable("matches") {
            MatchesScreen(
                onBack = { nav.popBackStack() },
                onChat = { id, name -> activeChatId = id; activeChatName = name; nav.navigate("conversation") },
                onInbox = { nav.navigate("conversation-inbox") }
            )
        }
        composable("likes") {
            LikesScreen(
                onBack = { nav.popBackStack() },
                onUpgrade = { nav.navigate("membership-info") },
                onChat = { id, name -> activeChatId = id; activeChatName = name; nav.navigate("conversation") },
                onMatch = { data -> activeMatch = data; nav.navigate("match-celebration") }
            )
        }
        composable("match-celebration") {
            val match = activeMatch
            if (match == null) MessageScreen("Match", "Your match details could not be loaded.", "Back") { nav.popBackStack() }
            else MatchCelebrationScreen(
                data = match,
                onSendMessage = { activeChatId = match.otherId; activeChatName = match.otherName; nav.navigate("conversation") },
                onContinue = { nav.popBackStack("discover", false) }
            )
        }
        composable("conversation-inbox") {
            ConversationInboxScreen(onBack = { nav.popBackStack() }, onChat = { id, name ->
                activeChatId = id; activeChatName = name; nav.navigate("conversation")
            })
        }
        composable("conversation") {
            ConversationScreen(userId = activeChatId, userName = activeChatName, onBack = { nav.popBackStack() })
        }
        composable("membership-info") {
            MessageScreen("Membership", "Membership plans and upgrades are managed through The Match website.", "Back") { nav.popBackStack() }
        }
        composable("profile") {
            ProfileHomeScreen(
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate("edit-profile") },
                onPhotos = { nav.navigate("my-photos") },
                onVerification = { nav.navigate("face-verification") }
            )
        }
        composable("edit-profile") { EditProfileScreen(onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() }) }
        composable("my-photos") { MyPhotosScreen(onBack = { nav.popBackStack() }) }
        composable("face-verification") { FaceVerificationScreen(onBack = { nav.popBackStack() }) }
        composable("diagnostics") { DiagnosticsScreen { nav.popBackStack() } }
    }
    BackHandler(enabled = nav.previousBackStackEntry != null) { nav.popBackStack() }
}

@Composable
private fun WelcomeScreen(
    diagnosticsEnabled: Boolean,
    onDiagnostics: () -> Unit,
    onSignIn: () -> Unit,
    onCreate: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.the_match_logo),
            contentDescription = "The Match",
            modifier = Modifier.size(144.dp).then(
                if (diagnosticsEnabled) Modifier.pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onDiagnostics() })
                } else Modifier
            )
        )
        Spacer(Modifier.height(24.dp))
        Text("The Match", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("One world. Every connection.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
        Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text("Sign in") }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onCreate, modifier = Modifier.fillMaxWidth()) { Text("Create account") }
        Spacer(Modifier.height(12.dp))
        Text("Google sign-in will be enabled when the native OAuth client is configured.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AuthScreen(
    title: String,
    subtitle: String,
    action: String,
    onBack: () -> Unit,
    onForgot: (() -> Unit)?,
    confirmPassword: Boolean = false
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("Authentication connection is the next implementation step.") }
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (title != "Set new password") {
            OutlinedTextField(email, { email = it }, label = { Text("Email address") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        if (title == "Sign in" || confirmPassword) {
            OutlinedTextField(password, { password = it }, label = { Text(if (confirmPassword) "New password" else "Password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        if (confirmPassword) {
            OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Confirm password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        Button(
            onClick = { notice = "This screen is ready for the Supabase authentication connection; no request has been sent." },
            modifier = Modifier.fillMaxWidth(),
            enabled = if (confirmPassword) password.isNotBlank() && confirmation.isNotBlank() else email.contains("@") && (title != "Sign in" || password.isNotBlank())
        ) { Text(action) }
        if (onForgot != null) OutlinedButton(onClick = onForgot, modifier = Modifier.fillMaxWidth()) { Text("Forgot password?") }
        Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

private data class SignupStep(
    val title: String,
    val prompt: String,
    val options: List<String> = emptyList(),
    val fields: List<String> = emptyList(),
    val multi: Boolean = false
)

private val signupSteps = listOf(
    SignupStep("Age confirmation", "Are you 18 years old or older?", listOf("Yes", "No")),
    SignupStep("Safety commitment", "I will respect consent, boundaries, privacy and other members.", listOf("I agree", "I do not agree")),
    SignupStep("Legal consent", "Please review and confirm each item.", listOf("Terms of Service and Community Guidelines", "Privacy Policy", "Sensitive-data processing consent"), multi = true),
    SignupStep("Gender identity", "How do you describe your gender?", listOf("Man", "Woman", "Non-binary", "Trans man", "Trans woman", "Genderqueer", "Prefer to self-describe", "Prefer not to say")),
    SignupStep("Interested in", "Who would you like to meet?", listOf("Men", "Women", "Men and women", "All genders", "Non-binary people", "Not sure yet")),
    SignupStep("Sexual orientation", "How do you describe your orientation?", listOf("Straight / heterosexual", "Gay", "Lesbian", "Bisexual", "Pansexual", "Queer", "Asexual", "Questioning", "Another orientation", "Prefer not to say")),
    SignupStep("Relationship goal", "What are you looking for?", listOf("A relationship", "Dating", "Friendship", "Something casual", "Still figuring it out")),
    SignupStep("Phone number", "Your phone number is kept private.", fields = listOf("Phone number (include country code, e.g. +234)")),
    SignupStep("Recovery email", "Optional — helps you recover your account.", fields = listOf("Recovery email")),
    SignupStep("About you and lifestyle", "Add the details that help introduce you. Date of birth is not requested.", fields = listOf("Display name", "Age", "Pronouns (optional)", "City", "A short bio", "Interests and hobbies (up to 10)", "Smoking", "Drinking", "Activity level", "Pets", "Children")),
    SignupStep("Your ideal connection", "Choose the preferences that describe the people you hope to meet.", fields = listOf("Partner smoking preference", "Partner drinking preference", "Partner activity preference", "Partner pets preference", "Partner children preference", "Relationship intention", "Communication style", "Languages", "Education (optional)", "Occupation (optional)", "Favorite music, movies or food (optional)"))
)

@Composable
private fun EmailSignInScreen(onBack: () -> Unit, onForgot: () -> Unit, onSuccess: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val validEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Sign in", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Welcome back to The Match.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; notice = "" },
            label = { Text("Email address") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; notice = "" },
            label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = {
                busy = true
                notice = ""
                scope.launch {
                    val result = repository.signIn(email.trim(), password)
                    busy = false
                    if (result.success) onSuccess() else notice = result.message
                }
            },
            enabled = !busy && validEmail && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Signing in…" else "Sign in") }
        OutlinedButton(onClick = onForgot, modifier = Modifier.fillMaxWidth()) { Text("Forgot password?") }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
private fun CreateAccountScreen(onBack: () -> Unit, onContinue: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var busy by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    val validEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val validPassword = password.length >= 8
    val passwordsMatch = password == confirmation
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Create your account", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Start with your email and a secure password. You’ll then complete the 11 registration steps.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; notice = "" },
            label = { Text("Email address") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; notice = "" },
            label = { Text("Password (at least 8 characters)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = confirmation,
            onValueChange = { confirmation = it; notice = "" },
            label = { Text("Confirm password") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = {
                notice = when {
                    !validEmail -> "Enter a valid email address."
                    !validPassword -> "Your password must contain at least 8 characters."
                    !passwordsMatch -> "The passwords do not match."
                    else -> ""
                }
                if (notice.isBlank()) {
                    busy = true
                    scope.launch {
                        val result = repository.signUp(email.trim(), password)
                        busy = false
                        if (result.success) onContinue(email.trim(), result.needsEmailConfirmation) else notice = result.message
                    }
                }
            },
            enabled = !busy && validEmail && validPassword && passwordsMatch,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Creating account…" else "Continue") }
        Text(
            "Your details are sent securely to the existing Match Supabase project.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
private fun ForgotPasswordScreen(onBack: () -> Unit, onSent: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var email by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val validEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Forgot password", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Enter the email address on your account. We’ll send a secure password-reset link.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; notice = ""; failed = false },
            label = { Text("Email address") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        if (notice.isNotBlank()) {
            Text(notice, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
        Button(
            onClick = {
                busy = true
                notice = ""
                scope.launch {
                    val result = repository.sendPasswordReset(email.trim())
                    busy = false
                    if (result.success) onSent(email.trim()) else {
                        failed = true
                        notice = result.message
                    }
                }
            },
            enabled = !busy && validEmail,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Sending…" else "Send reset link") }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
private fun EmailConfirmationScreen(
    email: String,
    confirmationRequired: Boolean,
    onBackToSignIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.the_match_logo), "The Match", Modifier.size(104.dp))
        Spacer(Modifier.height(24.dp))
        Text(
            if (confirmationRequired) "Check your email" else "Your account is ready",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (confirmationRequired) "We sent a confirmation link to $email. Confirm your email address before signing in."
            else "Your account does not require email confirmation. You can sign in now.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (notice.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(notice, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(24.dp))
        if (confirmationRequired) {
            Button(
                onClick = {
                    busy = true
                    notice = ""
                    failed = false
                    scope.launch {
                        val result = repository.resendSignupConfirmation(email)
                        busy = false
                        notice = result.message
                        failed = !result.success
                    }
                },
                enabled = !busy && email.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Resending…" else "Resend confirmation email") }
            Spacer(Modifier.height(10.dp))
        }
        Button(onClick = onBackToSignIn, modifier = Modifier.fillMaxWidth()) { Text("Back to sign in") }
    }
}

@Composable
private fun SetNewPasswordScreen(accessToken: String, onUpdated: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val valid = password.length >= 8 && password == confirmation
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Set new password", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Choose a new password of at least 8 characters.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(password, { password = it; notice = "" }, label = { Text("New password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(confirmation, { confirmation = it; notice = "" }, label = { Text("Confirm new password") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        if (notice.isNotBlank()) Text(notice, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Button(
            onClick = {
                busy = true
                notice = ""
                failed = false
                scope.launch {
                    val result = repository.updatePassword(accessToken, password)
                    busy = false
                    if (result.success) onUpdated() else { failed = true; notice = result.message }
                }
            },
            enabled = !busy && valid && accessToken.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Updating…" else "Update password") }
        if (accessToken.isBlank()) Text("This recovery link is missing or expired. Request a new password-reset email.", color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
private fun SignupFlow(onBack: () -> Unit, onComplete: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val answers = remember { mutableStateMapOf<String, String>() }
    var notice by remember { mutableStateOf("") }
    val current = signupSteps[step]
    val key = "step_$step"
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Create your account", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Step ${step + 1} of 11", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Text(current.title, style = MaterialTheme.typography.headlineSmall)
        Text(current.prompt, color = MaterialTheme.colorScheme.onSurfaceVariant)
        current.options.forEach { option ->
            val selected = answers[key]?.split("|")?.contains(option) == true
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    answers[key] = if (current.multi) {
                        val set = answers[key]?.split("|")?.filter { it.isNotBlank() }?.toMutableSet() ?: mutableSetOf()
                        if (selected) set.remove(option) else set.add(option)
                        set.joinToString("|")
                    } else option
                }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = selected, onCheckedChange = { checked ->
                    answers[key] = if (current.multi) {
                        val set = answers[key]?.split("|")?.filter { it.isNotBlank() }?.toMutableSet() ?: mutableSetOf()
                        if (checked) set.add(option) else set.remove(option)
                        set.joinToString("|")
                    } else if (checked) option else ""
                })
                Text(option)
            }
        }
        current.fields.forEachIndexed { index, field ->
            val fieldKey = "${key}_field_$index"
            OutlinedTextField(
                value = answers[fieldKey].orEmpty(),
                onValueChange = { answers[fieldKey] = it },
                label = { Text(field) },
                modifier = Modifier.fillMaxWidth(),
                minLines = if (field.contains("bio", true) || field.contains("Interests", true) || field.contains("Favorite", true)) 2 else 1
            )
        }
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = {
                val value = answers[key].orEmpty()
                val fieldsFilled = current.fields.isEmpty() || current.fields.indices.any { !answers["${key}_field_$it"].isNullOrBlank() }
                val valid = if (step == 0) value == "Yes" else if (step == 1) value == "I agree" else if (step == 2) value.split("|").filter { it.isNotBlank() }.size == 3 else if (current.options.isNotEmpty()) value.isNotBlank() else fieldsFilled
                if (!valid) notice = if (step == 0 && value == "No") "The Match is for adults aged 18 and over." else "Please complete this step before continuing."
                else if (step == signupSteps.lastIndex) onComplete() else { notice = ""; step++ }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (step == signupSteps.lastIndex) "Continue to email confirmation" else "Continue") }
        OutlinedButton(
            onClick = { if (step > 0) { step--; notice = "" } else onBack() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Back") }
    }
}

@Composable
private fun MessageScreen(title: String, message: String, action: String, onAction: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.the_match_logo), "The Match", Modifier.size(104.dp))
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(10.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(action) }
    }
}


@Composable
private fun SessionCheckScreen(
    onRestored: () -> Unit,
    onSignInRequired: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(attempt) {
        busy = true
        notice = ""
        val result = repository.restoreSession()
        busy = false
        when (result.state) {
            com.beyondthebinary.match.auth.SessionRestoreResult.State.RESTORED -> { com.beyondthebinary.match.notifications.NativePushManager.registerToken(context); onRestored() }
            com.beyondthebinary.match.auth.SessionRestoreResult.State.SIGN_IN_REQUIRED -> onSignInRequired()
            com.beyondthebinary.match.auth.SessionRestoreResult.State.RETRY -> notice = result.message
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.the_match_logo), "The Match", Modifier.size(88.dp))
        Spacer(Modifier.height(22.dp))
        Text("Securely restoring your session", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Text(
            if (busy) "Checking your saved sign-in…" else notice,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!busy && notice.isNotBlank()) {
            Spacer(Modifier.height(18.dp))
            Button(onClick = { attempt++ }, modifier = Modifier.fillMaxWidth()) { Text("Retry") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onSignInRequired, modifier = Modifier.fillMaxWidth()) { Text("Sign in instead") }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.the_match_logo), "The Match", Modifier.size(88.dp))
        Spacer(Modifier.height(22.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DiagnosticsScreen(onBack: () -> Unit) {
    val failure = RequestDiagnostics.lastFailure
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Diagnostics", style = MaterialTheme.typography.headlineMedium)
        if (failure == null) {
            Text("No failed requests recorded in this session.")
        } else {
            Text("Host: " + failure.host)
            Text("Status: " + (failure.statusCode?.toString() ?: "Not available"))
            Text("Error: " + failure.message)
            Text("Duration: " + failure.durationMillis + " ms")
        }
        Button(onClick = onBack) { Text("Back") }
    }
}
