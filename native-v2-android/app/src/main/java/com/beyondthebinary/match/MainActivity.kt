package com.beyondthebinary.match

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.beyondthebinary.match.diagnostics.RequestDiagnostics
import com.beyondthebinary.match.security.EncryptedSessionStore
import com.beyondthebinary.match.ui.MatchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val hasRestorableSession = runCatching {
            EncryptedSessionStore(applicationContext).load() != null
        }.getOrDefault(false)
        setContent {
            MatchTheme {
                MatchNavigation(
                    hasRestorableSession = hasRestorableSession,
                    diagnosticsEnabled = BuildConfig.DEBUG
                )
            }
        }
    }
}

@Composable
private fun MatchNavigation(hasRestorableSession: Boolean, diagnosticsEnabled: Boolean) {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = if (hasRestorableSession) "discover" else "welcome",
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        composable("welcome") {
            WelcomeScreen(diagnosticsEnabled) { nav.navigate("diagnostics") }
        }
        composable("discover") {
            PlaceholderScreen("Discover", "Your native Match experience starts here.")
        }
        composable("diagnostics") {
            DiagnosticsScreen { nav.popBackStack() }
        }
    }
    BackHandler(enabled = nav.previousBackStackEntry != null) { nav.popBackStack() }
}

@Composable
private fun WelcomeScreen(diagnosticsEnabled: Boolean, onDiagnostics: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.the_match_logo),
            contentDescription = "The Match",
            modifier = Modifier.size(156.dp).then(
                if (diagnosticsEnabled) Modifier.pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onDiagnostics() })
                } else Modifier
            )
        )
        Spacer(Modifier.height(24.dp))
        Text("The Match", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text("Meaningful connections begin here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
