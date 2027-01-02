package com.beyondthebinary.match

import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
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
import com.beyondthebinary.match.profile.SettingsScreen
import com.beyondthebinary.match.profile.CoinsPremiumScreen
import com.beyondthebinary.match.security.EncryptedSessionStore
import com.beyondthebinary.match.ui.MatchTheme
import com.beyondthebinary.match.ui.MatchColors
import com.beyondthebinary.match.notifications.NativeNotificationsScreen
import com.beyondthebinary.match.notifications.NotificationDestination
import com.beyondthebinary.match.notifications.NotificationRoute

internal data class PendingOAuthTokens(val accessToken: String, val refreshToken: String, val expiresIn: Long)
class MainActivity : ComponentActivity() {
    private var recoveryLinkHandler: ((String) -> Unit)? = null
    private var pendingRecoveryToken: String? = null
    private var oauthLinkHandler: ((PendingOAuthTokens) -> Unit)? = null
    private var pendingOAuthTokens: PendingOAuthTokens? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        com.beyondthebinary.match.notifications.NativePushManager.initialize(applicationContext)
        handleNotificationIntent(intent)
        val initialRecoveryToken = extractRecoveryAccessToken(intent?.data)
        val initialOAuthTokens = extractOAuthTokens(intent?.data)
        setContent {
            var recoveryToken by remember { mutableStateOf(initialRecoveryToken) }
            var oauthTokens by remember { mutableStateOf(initialOAuthTokens) }
            recoveryLinkHandler = { token -> recoveryToken = token }
            oauthLinkHandler = { tokens -> oauthTokens = tokens }
            pendingRecoveryToken?.let { token -> recoveryToken = token; pendingRecoveryToken = null }
            pendingOAuthTokens?.let { tokens -> oauthTokens = tokens; pendingOAuthTokens = null }
            MatchTheme {
                MatchNavigation(diagnosticsEnabled = false, recoveryToken = recoveryToken,
                    onRecoveryHandled = { recoveryToken = null }, oauthTokens = oauthTokens,
                    onOAuthHandled = { oauthTokens = null })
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
        extractOAuthTokens(intent.data)?.let { tokens ->
            val handler = oauthLinkHandler
            if (handler != null) handler(tokens) else pendingOAuthTokens = tokens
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

    private fun callbackParams(uri: Uri): Uri = Uri.parse("https://callback.invalid/?${uri.fragment.orEmpty()}")
    private fun extractRecoveryAccessToken(uri: Uri?): String? {
        if (uri == null || uri.scheme != "com.beyondthebinary.match" || uri.host != "auth" || uri.path != "/callback") return null
        val params=callbackParams(uri)
        val token=uri.getQueryParameter("access_token") ?: params.getQueryParameter("access_token")
        val type=uri.getQueryParameter("type") ?: params.getQueryParameter("type")
        return token?.takeIf { it.isNotBlank() && type=="recovery" }
    }
    private fun extractOAuthTokens(uri: Uri?): PendingOAuthTokens? {
        if (uri == null || uri.scheme != "com.beyondthebinary.match" || uri.host != "auth" || uri.path != "/callback") return null
        val params=callbackParams(uri)
        if ((uri.getQueryParameter("type") ?: params.getQueryParameter("type"))=="recovery") return null
        val access=uri.getQueryParameter("access_token") ?: params.getQueryParameter("access_token")
        val refresh=uri.getQueryParameter("refresh_token") ?: params.getQueryParameter("refresh_token")
        val expires=uri.getQueryParameter("expires_in") ?: params.getQueryParameter("expires_in")
        if(access.isNullOrBlank()||refresh.isNullOrBlank())return null
        return PendingOAuthTokens(access,refresh,expires?.toLongOrNull()?:3600L)
    }
}

@Composable
private fun MatchNavigation(
    diagnosticsEnabled: Boolean, recoveryToken: String?, onRecoveryHandled: () -> Unit,
    oauthTokens: PendingOAuthTokens?, onOAuthHandled: () -> Unit
) {
    val nav = rememberNavController()
    val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route
    val bottomBarRoutes = setOf("discover", "nearby", "matches", "conversation-inbox", "profile")
    val context = LocalContext.current
    var activeMatch by remember { mutableStateOf<MatchCelebrationData?>(null) }
    var activeChatId by remember { mutableStateOf("") }
    var activeChatName by remember { mutableStateOf("Conversation") }
    var activeRecoveryToken by remember { mutableStateOf<String?>(null) }
    var sessionReady by remember { mutableStateOf(false) }
    var oauthError by remember { mutableStateOf("") }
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
    LaunchedEffect(oauthTokens) {
        val tokens=oauthTokens ?: return@LaunchedEffect
        val repository=com.beyondthebinary.match.auth.SupabaseAuthRepository(context)
        val result=kotlinx.coroutines.withTimeoutOrNull(15_000L){repository.acceptOAuthTokens(tokens.accessToken,tokens.refreshToken,tokens.expiresIn)}
        onOAuthHandled()
        if(result?.success==true){
            oauthError=""; sessionReady=true
            com.beyondthebinary.match.notifications.NativePushManager.registerToken(context)
            nav.navigate("discover"){popUpTo("welcome"){inclusive=true}}
        }else{
            oauthError=result?.message?:"Google sign-in timed out. Please retry."
            nav.navigate("sign-in")
        }
    }
    var pendingConfirmationEmail by remember { mutableStateOf("") }
    var confirmationRequired by remember { mutableStateOf(true) }
    var pendingResetEmail by remember { mutableStateOf("") }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (currentRoute != null && currentRoute in bottomBarRoutes) {
                MatchBottomNavigation(currentRoute.orEmpty()) { route ->
                    nav.navigate(route) {
                        popUpTo("discover") { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }
    ) { contentPadding ->
    NavHost(
        navController = nav,
        startDestination = "entry-splash",
        modifier = Modifier.fillMaxSize().padding(contentPadding)
    ) {
        composable("entry-splash") {
            EntrySplashScreen(onDestination = { destination ->
                nav.navigate(destination) { popUpTo("entry-splash") { inclusive = true } }
            })
        }
        composable("onboarding") {
            EntryOnboardingScreen(
                onFinish = {
                    nav.navigate("welcome") { popUpTo("onboarding") { inclusive = true } }
                },
                onBack = {
                    nav.navigate("welcome") { popUpTo("onboarding") { inclusive = true } }
                }
            )
        }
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
        composable("sign-in") { EmailSignInScreen(onBack = { nav.popBackStack() }, onCreate = { nav.navigate("create-account") }, onForgot = { nav.navigate("forgot-password") }, onSuccess = { sessionReady = true; com.beyondthebinary.match.notifications.NativePushManager.registerToken(context); nav.navigate("discover") { popUpTo("welcome") { inclusive = true } } }, initialNotice = oauthError) }
        composable("create-account") {
            SignupFlow(onBack = { nav.popBackStack() }, initialEmail = pendingConfirmationEmail, onComplete = { email, needsConfirmation ->
                pendingConfirmationEmail = email
                confirmationRequired = needsConfirmation
                nav.navigate("email-confirmation")
            })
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
                onBackToSignIn = { nav.navigate("sign-in") { popUpTo("welcome") } },
                onChangeEmail = { nav.navigate("create-account") { popUpTo("email-confirmation") { inclusive = true } } }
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
            CoinsPremiumScreen(onBack = { nav.popBackStack() })
        }
        composable("profile") {
            ProfileHomeScreen(
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate("edit-profile") },
                onPhotos = { nav.navigate("my-photos") },
                onVerification = { nav.navigate("face-verification") },
                onPremium = { nav.navigate("membership-info") },
                onSettings = { nav.navigate("settings") }
            )
        }
        composable("edit-profile") { EditProfileScreen(onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() }) }
        composable("my-photos") { MyPhotosScreen(onBack = { nav.popBackStack() }) }
        composable("face-verification") { FaceVerificationScreen(onBack = { nav.popBackStack() }) }
        composable("settings") {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onAccount = { nav.navigate("edit-profile") },
                onCoins = { nav.navigate("membership-info") },
                onSignedOut = { sessionReady = false; nav.navigate("welcome") { popUpTo(0) { inclusive = true } } }
            )
        }
        composable("diagnostics") { DiagnosticsScreen { nav.popBackStack() } }
    }
    }
    BackHandler(enabled = nav.previousBackStackEntry != null) { nav.popBackStack() }
}

@Composable
internal fun MatchBottomNavigation(currentRoute: String, onSelect: (String) -> Unit) {
    val tabs = listOf(
        Triple("discover", "Discover", "discover"),
        Triple("nearby", "Nearby", "nearby"),
        Triple("matches", "Matches", "matches"),
        Triple("conversation-inbox", "Messages", "messages"),
        Triple("profile", "Profile", "profile")
    )
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF050304))
            .navigationBarsPadding().height(68.dp).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (route, label, icon) ->
            val selected = currentRoute == route
            val tint = if (selected) Color(0xFFFF2E93) else Color(0xFF7D777A)
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(route) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                MatchBottomNavIcon(icon, tint)
                Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MatchBottomNavIcon(name: String, color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val u = size.minDimension / 22f
        val stroke = Stroke(width = 1.9f * u)
        fun x(v: Float) = v * u
        fun y(v: Float) = v * u
        when (name) {
            "discover" -> {
                val p = Path().apply {
                    moveTo(x(11f), y(20f))
                    cubicTo(x(8f), y(18f), x(2f), y(13f), x(2f), y(8f))
                    cubicTo(x(2f), y(4f), x(7f), y(2f), x(11f), y(8f))
                    cubicTo(x(15f), y(2f), x(20f), y(4f), x(20f), y(8f))
                    cubicTo(x(20f), y(13f), x(14f), y(18f), x(11f), y(20f))
                    close()
                }
                drawPath(p, color, style = stroke)
            }
            "nearby" -> {
                val p = Path().apply {
                    moveTo(x(11f), y(21f))
                    cubicTo(x(8f), y(17f), x(4f), y(13f), x(4f), y(9f))
                    cubicTo(x(4f), y(4f), x(7f), y(2f), x(11f), y(2f))
                    cubicTo(x(15f), y(2f), x(18f), y(4f), x(18f), y(9f))
                    cubicTo(x(18f), y(13f), x(14f), y(17f), x(11f), y(21f))
                    close()
                }
                drawPath(p, color, style = stroke)
                drawCircle(color, 2.5f * u, androidx.compose.ui.geometry.Offset(x(11f), y(9f)), style = stroke)
            }
            "matches" -> {
                drawCircle(color, 6f * u, androidx.compose.ui.geometry.Offset(x(9f), y(12f)), style = stroke)
                drawCircle(color, 6f * u, androidx.compose.ui.geometry.Offset(x(15f), y(12f)), style = stroke)
            }
            "messages" -> {
                val p = Path().apply {
                    moveTo(x(21f), y(12f))
                    cubicTo(x(21f), y(7f), x(17f), y(4f), x(12f), y(4f))
                    cubicTo(x(7f), y(4f), x(3f), y(7f), x(3f), y(12f))
                    cubicTo(x(3f), y(14f), x(4f), y(16f), x(6f), y(17f))
                    lineTo(x(5f), y(21f))
                    lineTo(x(10f), y(19f))
                    cubicTo(x(16f), y(21f), x(21f), y(17f), x(21f), y(12f))
                    close()
                }
                drawPath(p, color, style = stroke)
            }
            else -> {
                drawCircle(color, 4f * u, androidx.compose.ui.geometry.Offset(x(12f), y(7f)), style = stroke)
                val p = Path().apply {
                    moveTo(x(4f), y(21f))
                    cubicTo(x(4f), y(17f), x(7f), y(14f), x(12f), y(14f))
                    cubicTo(x(17f), y(14f), x(20f), y(17f), x(20f), y(21f))
                }
                drawPath(p, color, style = stroke)
            }
        }
    }
}

@Composable
private fun WelcomeScreen(
    diagnosticsEnabled: Boolean,
    onDiagnostics: () -> Unit,
    onSignIn: () -> Unit,
    onCreate: () -> Unit
) {
    EntryWelcomeScreen(
        diagnosticsEnabled = diagnosticsEnabled,
        onDiagnostics = onDiagnostics,
        onSignIn = onSignIn,
        onCreate = onCreate
    )
}

@Composable
internal fun EmailSignInScreen(onBack: () -> Unit, onCreate: () -> Unit, onForgot: () -> Unit, onSuccess: () -> Unit, initialNotice: String = "") {
 val context=LocalContext.current; val scope=rememberCoroutineScope()
 val repository=remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
 var email by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }
 var show by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var notice by remember { mutableStateOf(initialNotice) }
 val valid=android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
 Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically) { Text("←",Modifier.size(48.dp).clickable(onClick=onBack),fontSize=28.sp,color=MaterialTheme.colorScheme.onBackground); Image(painterResource(R.drawable.the_match_logo),"The Match",Modifier.size(42.dp)) }
  Text("Welcome back.",style=MaterialTheme.typography.headlineLarge,color=MaterialTheme.colorScheme.onBackground)
  OutlinedTextField(email,{email=it;notice=""},label={Text("Email address")},modifier=Modifier.fillMaxWidth().height(64.dp),singleLine=true,shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
  OutlinedTextField(password,{password=it;notice=""},label={Text("Password")},modifier=Modifier.fillMaxWidth().height(64.dp),singleLine=true,visualTransformation=if(show) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),trailingIcon={Text(if(show)"Hide" else "Show",Modifier.clickable{show=!show}.padding(8.dp),fontSize=14.sp,color=MaterialTheme.colorScheme.primary)},shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
  Text("Forgot password?",Modifier.fillMaxWidth().clickable(onClick=onForgot).padding(8.dp),color=MaterialTheme.colorScheme.primary,textAlign=androidx.compose.ui.text.style.TextAlign.End,fontSize=14.sp)
  if(notice.isNotBlank())Text(notice,color=MaterialTheme.colorScheme.error,fontSize=14.sp)
  Button(onClick={busy=true;notice="";scope.launch{val r=kotlinx.coroutines.withTimeoutOrNull(15_000L){repository.signIn(email.trim(),password)};busy=false;if(r?.success==true)onSuccess()else notice=r?.message?:"That took too long. Please retry."}},enabled=!busy&&valid&&password.isNotBlank(),modifier=Modifier.fillMaxWidth().height(56.dp)){Text(if(busy)"Signing in…" else "Log in",fontSize=16.sp)}
  Text("or",Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontSize=14.sp)
  OutlinedButton(onClick={val url=repository.googleOAuthUrl();if(url.isNullOrBlank())notice="Google sign-in is not configured yet. Please use email sign-in." else runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.onFailure{notice="Couldn't open Google sign-in. Please retry."}},enabled=!busy,modifier=Modifier.fillMaxWidth().height(56.dp)){Text("G   Continue with Google",fontSize=15.sp)}
  Text("New here? Create an account",Modifier.fillMaxWidth().clickable(onClick=onCreate).padding(10.dp),color=MaterialTheme.colorScheme.primary,textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontSize=14.sp)
 }
}

@Composable
internal fun ForgotPasswordScreen(onBack: () -> Unit, onSent: (String) -> Unit) {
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
                    val result = kotlinx.coroutines.withTimeoutOrNull(15_000L) { repository.sendPasswordReset(email.trim()) } ?: com.beyondthebinary.match.auth.AuthResult(false, "That took too long. Please retry.")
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
internal fun EmailConfirmationScreen(
    email: String,
    confirmationRequired: Boolean,
    onBackToSignIn: () -> Unit,
    onChangeEmail: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().background(MatchColors.DarkBackground)
            .imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MatchBrandMark(Modifier.size(width = 150.dp, height = 120.dp))
        Spacer(Modifier.height(28.dp))
        Text(
            if (confirmationRequired) "Check your email" else "Your account is ready",
            style = MaterialTheme.typography.headlineLarge,
            color = MatchColors.DarkText,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))
        Text(
            if (confirmationRequired) "We sent a confirmation link to" else "Your account does not require email confirmation.",
            color = MatchColors.DarkText,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (confirmationRequired) {
            Spacer(Modifier.height(8.dp))
            Text(email, color = MatchColors.BrandPink, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("Open the message and confirm your email address before signing in.",
                color = MatchColors.DarkText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (notice.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(notice, color = if (failed) MatchColors.Danger else MatchColors.BrandPink,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Spacer(Modifier.height(28.dp))
        if (confirmationRequired) {
            EntryGradientButton(
                if (busy) "Resending…" else "Resend confirmation email",
                onClick = {
                    if (!busy) {
                        busy = true
                        notice = ""
                        failed = false
                        scope.launch {
                            val result = kotlinx.coroutines.withTimeoutOrNull(15_000L) {
                                repository.resendSignupConfirmation(email)
                            } ?: com.beyondthebinary.match.auth.AuthResult(false, "That took too long. Please retry.")
                            busy = false
                            notice = result.message
                            failed = !result.success
                        }
                    }
                },
                enabled = !busy && email.isNotBlank()
            )
            Spacer(Modifier.height(12.dp))
            Text("Wrong email address? Change email", color = MatchColors.BrandPink,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(enabled = !busy, onClick = onChangeEmail).padding(12.dp))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onBackToSignIn, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("Back to sign in", color = MatchColors.DarkText)
        }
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
internal fun SignupFlow(
    onBack: () -> Unit,
    onComplete: (String, Boolean) -> Unit,
    initialEmail: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    var step by remember { mutableIntStateOf(0) }
    var birthday by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var interested by remember { mutableStateOf("") }
    var orientation by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(initialEmail) }
    var password by remember { mutableStateOf("") }
    var safetyConsent by remember { mutableStateOf(false) }
    var termsConsent by remember { mutableStateOf(false) }
    var privacyConsent by remember { mutableStateOf(false) }
    var sensitiveConsent by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    val adult = runCatching {
        java.time.Period.between(java.time.LocalDate.parse(birthday), java.time.LocalDate.now()).years >= 18
    }.getOrDefault(false)
    val valid = when (step) {
        0 -> adult
        1 -> gender.isNotBlank() && interested.isNotBlank() && orientation.isNotBlank()
        2 -> name.trim().length >= 2 && city.trim().isNotBlank()
        3 -> android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && password.length >= 8
        else -> safetyConsent && termsConsent && privacyConsent && sensitiveConsent
    }
    val genders = listOf("Man", "Woman", "Non-binary", "Trans man", "Trans woman", "Genderqueer", "Prefer to self-describe", "Prefer not to say")
    val interests = listOf("Men", "Women", "Men and women", "All genders", "Non-binary people", "Not sure yet")
    val orientations = listOf("Straight / heterosexual", "Gay", "Lesbian", "Bisexual", "Pansexual", "Queer", "Asexual", "Questioning", "Another orientation", "Prefer not to say")

    Column(
        Modifier.fillMaxSize().background(MatchColors.DarkBackground)
            .imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", Modifier.size(48.dp).clickable {
                if (step > 0) { step--; notice = "" } else onBack()
            }, fontSize = 34.sp, color = MatchColors.DarkText)
            Column {
                Text("Create your account", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MatchColors.DarkText)
                Text("Step ${step + 1} of 5", fontSize = 14.sp, color = MatchColors.DarkText)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(5) { index ->
                Box(
                    Modifier.weight(1f).height(5.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (index <= step) MatchColors.BrandPink else MatchColors.FieldBorder.copy(alpha = 0.35f))
                )
            }
        }

        when (step) {
            0 -> {
                Text("When is your birthday?", style = MaterialTheme.typography.headlineLarge, color = MatchColors.DarkText)
                Text("The Match is for adults 18 and over.", fontSize = 15.sp, color = MatchColors.DarkText)
                OutlinedTextField(
                    birthday, { birthday = it; notice = "" },
                    label = { Text("Birthday (YYYY-MM-DD)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    colors = com.beyondthebinary.match.ui.MatchOutlinedTextFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                )
                if (birthday.isNotBlank() && !adult) {
                    Text("You must be at least 18 to create an account.", color = MatchColors.Danger, fontSize = 13.sp)
                }
            }
            1 -> {
                Text("Your identity and preferences", style = MaterialTheme.typography.headlineLarge, color = MatchColors.DarkText)
                Text("I am", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MatchColors.DarkText)
                genders.forEach { value ->
                    SignupChoice(value, gender == value) { gender = value; notice = "" }
                }
                Text("Interested in", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MatchColors.DarkText)
                Text("Choose who you want to meet.", fontSize = 13.sp, color = MatchColors.DarkText)
                interests.forEach { value ->
                    SignupChoice(value, interested == value) { interested = value; notice = "" }
                }
                Text("Sexual orientation (private)", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MatchColors.DarkText)
                Text("This is private and is used for dating-lane matching. It is not shown as a public profile field.",
                    fontSize = 13.sp, color = MatchColors.DarkText)
                orientations.forEach { value ->
                    SignupChoice(value, orientation == value) { orientation = value; notice = "" }
                }
            }
            2 -> {
                Text("Make it yours", style = MaterialTheme.typography.headlineLarge, color = MatchColors.DarkText)
                Text("Choose the name people will see and the city you call home.", fontSize = 14.sp, color = MatchColors.DarkText)
                OutlinedTextField(name, { name = it; notice = "" }, label = { Text("Display name") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    colors = com.beyondthebinary.match.ui.MatchOutlinedTextFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                OutlinedTextField(city, { city = it; notice = "" }, label = { Text("City") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    colors = com.beyondthebinary.match.ui.MatchOutlinedTextFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            }
            3 -> {
                Text("Your sign-in details", style = MaterialTheme.typography.headlineLarge, color = MatchColors.DarkText)
                Text("Use an email address you can access and a password of at least 8 characters.",
                    fontSize = 14.sp, color = MatchColors.DarkText)
                OutlinedTextField(email, { email = it; notice = "" }, label = { Text("Email address") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    colors = com.beyondthebinary.match.ui.MatchOutlinedTextFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                OutlinedTextField(password, { password = it; notice = "" }, label = { Text("Password (8+ characters)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Text(if (showPassword) "Hide" else "Show",
                            Modifier.clickable { showPassword = !showPassword }.padding(8.dp),
                            fontSize = 14.sp, color = MatchColors.BrandPink)
                    },
                    colors = com.beyondthebinary.match.ui.MatchOutlinedTextFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            }
            else -> {
                Text("A safer community starts with you", style = MaterialTheme.typography.headlineLarge, color = MatchColors.DarkText)
                Text("Please review and accept each agreement separately. All four are required to create your account.",
                    fontSize = 14.sp, color = MatchColors.DarkText)
                SignupConsentRow(safetyConsent, { safetyConsent = it }, "I will respect consent, boundaries, privacy and other members. Harassment, threats, impersonation, scams and sharing private information without permission are not allowed.")
                SignupConsentRow(termsConsent, { termsConsent = it }, "I agree to the Terms of Service and Community Guidelines.")
                SignupConsentRow(privacyConsent, { privacyConsent = it }, "I have read and understood the Privacy Policy.")
                SignupConsentRow(sensitiveConsent, { sensitiveConsent = it }, "I explicitly consent to the use of sensitive information I choose to provide, including information about sexual orientation, for the dating and safety features explained in the Privacy Policy.")
            }
        }

        if (notice.isNotBlank()) Text(notice, color = MatchColors.Danger, fontSize = 14.sp)
        EntryGradientButton(
            if (busy) "Creating account…" else if (step == 4) "Create account" else "Continue",
            onClick = {
                notice = ""
                if (step < 4) {
                    step++
                } else if (!busy) {
                    val answers = org.json.JSONObject()
                        .put("age_confirmed", "yes")
                        .put("birthday", birthday.trim())
                        .put("gender_identity", gender)
                        .put("interested_in", interested)
                        .put("sexual_orientation", orientation)
                        .put("display_name", name.trim())
                        .put("city", city.trim())
                        .put("safety_commitment", "yes")
                        .put("respect_boundaries", "yes")
                        .put("community_safety", "yes")
                        .put("terms_accepted", "yes")
                        .put("privacy_acknowledged", "yes")
                        .put("sensitive_data_consent", "yes")
                    busy = true
                    scope.launch {
                        val result = kotlinx.coroutines.withTimeoutOrNull(15_000L) {
                            repo.signUp(email.trim(), password, answers)
                        }
                        busy = false
                        if (result?.success == true) onComplete(email.trim(), result.needsEmailConfirmation)
                        else notice = result?.message ?: "That took too long. Please retry."
                    }
                }
            },
            enabled = valid && !busy
        )
    }
}

@Composable
private fun SignupChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) MatchColors.BrandPink else MatchColors.BrandRed),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MatchColors.DarkText),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    ) {
        Text(label, color = MatchColors.DarkText, fontSize = 14.sp)
        if (selected) {
            Spacer(Modifier.weight(1f))
            Text("✓", color = MatchColors.BrandPink, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SignupConsentRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Checkbox(checked, onCheckedChange)
        Text(label, Modifier.weight(1f).padding(top = 12.dp),
            fontSize = 14.sp, color = MatchColors.DarkText)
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
