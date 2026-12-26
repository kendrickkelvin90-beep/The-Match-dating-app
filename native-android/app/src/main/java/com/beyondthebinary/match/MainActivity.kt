package com.beyondthebinary.match

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

private val MatchBlack = Color(0xFF09070A)
private val MatchGold = Color(0xFFD5B36A)
private val MatchCream = Color(0xFFF5F0E8)
private val MatchMuted = Color(0xFFAAA2A8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 7, 10)
        window.navigationBarColor = android.graphics.Color.rgb(9, 7, 10)
        window.decorView.systemUiVisibility = 0
        setContent { MatchNativeTheme { MatchNativeApp() } }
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
private fun MatchNativeApp() {
    val nav = rememberNavController()
    Surface(modifier = Modifier.fillMaxSize(), color = MatchBlack) {
        NavHost(navController = nav, startDestination = "welcome") {
            composable("welcome") { WelcomeScreen(onContinue = { nav.navigate("foundation") }) }
            composable("foundation") { FoundationScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

@Composable
private fun WelcomeScreen(onContinue: () -> Unit) {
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
        Spacer(Modifier.height(12.dp))
        Text(
            "Native Android foundation preview",
            color = MatchMuted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun FoundationScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(MatchBlack).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("The Match", color = MatchCream, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "The native Android shell is running. Authentication and member features are not connected yet.",
            color = MatchMuted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onBack) { Text("Back") }
    }
}
