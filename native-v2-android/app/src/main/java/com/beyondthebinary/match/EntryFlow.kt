package com.beyondthebinary.match

import com.beyondthebinary.match.ui.MatchColors

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.PathMeasure
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val MatchBlack = MatchColors.DarkBackground
private val MatchRed = MatchColors.BrandRed
private val MatchPink = MatchColors.BrandPink
private val MatchWhite = MatchColors.DarkText
private val OnboardingPrefs = "the_match_entry"
private const val OnboardingSeenKey = "onboarding_seen"

@Composable
internal fun EntrySplashScreen(onDestination: (String) -> Unit) {
    val context = LocalContext.current
    val repository = remember { com.beyondthebinary.match.auth.SupabaseAuthRepository(context) }
    val progress = remember { Animatable(0f) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(attempt) {
        busy = true
        notice = ""
        progress.snapTo(0f)
        val started = SystemClock.elapsedRealtime()
        val progressAnimation = launch {
            progress.animateTo(0.9f, tween(4_500, easing = FastOutSlowInEasing))
        }
        val result = withTimeoutOrNull(15_000L) { repository.restoreSession() }
        val elapsed = SystemClock.elapsedRealtime() - started
        if (elapsed < 4_500L) delay(4_500L - elapsed)
        progressAnimation.join()
        if (result == null) {
            busy = false
            notice = "We couldn't restore your session. Check your connection and retry."
            progress.animateTo(0.9f, tween(220))
        } else when (result.state) {
            com.beyondthebinary.match.auth.SessionRestoreResult.State.RESTORED -> {
                progress.animateTo(1f, tween(250))
                com.beyondthebinary.match.notifications.NativePushManager.registerToken(context)
                onDestination("discover")
            }
            com.beyondthebinary.match.auth.SessionRestoreResult.State.SIGN_IN_REQUIRED -> {
                progress.animateTo(1f, tween(250))
                val seen = context.getSharedPreferences(OnboardingPrefs, Context.MODE_PRIVATE)
                    .getBoolean(OnboardingSeenKey, false)
                onDestination(if (seen) "welcome" else "onboarding")
            }
            com.beyondthebinary.match.auth.SessionRestoreResult.State.RETRY -> {
                busy = false
                notice = "We couldn't restore your session. Check your connection and retry."
                progress.animateTo(0.9f, tween(220))
            }
        }
    }

    val reduceMotion = remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    Box(Modifier.fillMaxSize().background(MatchBlack), contentAlignment = Alignment.Center) {
        SplashBrandMotion(reduceMotion)
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 38.dp, end = 38.dp, bottom = 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.fillMaxWidth().height(2.dp).clip(CircleShape).background(MatchWhite.copy(alpha = 0.12f))) {
                Box(
                    Modifier.fillMaxWidth(progress.value).height(2.dp)
                        .background(Brush.horizontalGradient(listOf(MatchRed, MatchPink)))
                )
            }
            if (!busy && notice.isNotBlank()) {
                Spacer(Modifier.height(18.dp))
                Text(notice, color = MatchWhite, fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                EntryGradientButton("Retry", { attempt++ })
                Spacer(Modifier.height(8.dp))
                Text("Continue to sign in", color = MatchPink, fontSize = 14.sp, modifier = Modifier.height(48.dp).clickable { onDestination("welcome") }.padding(12.dp))
            }
        }
    }
}

@Composable
private fun SplashBrandMotion(reduceMotion: Boolean) {
    val transition = rememberInfiniteTransition(label = "brand-breath")
    val breath by transition.animateFloat(
        initialValue = 1f, targetValue = if (reduceMotion) 1f else 1.06f,
        animationSpec = infiniteRepeatable(tween(if (reduceMotion) 1 else 2_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    val rippleOne by transition.animateFloat(
        initialValue = 0f, targetValue = if (reduceMotion) 0f else 1f,
        animationSpec = infiniteRepeatable(tween(if (reduceMotion) 1 else 2_400), RepeatMode.Restart),
        label = "ripple-one"
    )
    val rippleTwo by transition.animateFloat(
        initialValue = 0f, targetValue = if (reduceMotion) 0f else 1f,
        animationSpec = infiniteRepeatable(tween(if (reduceMotion) 1 else 2_400), RepeatMode.Restart, initialStartOffset = StartOffset(1_000, StartOffsetType.Delay)),
        label = "ripple-two"
    )
    val strokeProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    var dotVisible by remember { mutableStateOf(reduceMotion) }
    var textVisible by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) {
            delay(400)
            launch { strokeProgress.animateTo(1f, tween(1_700, easing = CubicBezierEasing(0.6f, 0f, 0.2f, 1f))) }
            delay(1_600)
            dotVisible = true
            delay(150)
            textVisible = true
        }
    }
    val dotScale = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dotVisible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMedium),
        label = "dot-pop"
    )
    val wordAlpha = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (textVisible) 1f else 0f,
        animationSpec = tween(650),
        label = "wordmark-fade"
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(width = 250.dp, height = 200.dp).graphicsLayer {
        scaleX = if (reduceMotion) 1f else breath
        scaleY = if (reduceMotion) 1f else breath
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val scaleX = size.width / 200f
                val scaleY = size.height / 160f
                drawContext.transform.scale(scaleX, scaleY, Offset.Zero)
                val glow = if (reduceMotion) 0.12f else 0.18f + 0.12f * ((breath - 1f) / 0.06f)
                drawCircle(Brush.radialGradient(listOf(MatchPink.copy(alpha = glow), MatchRed.copy(alpha = glow * 0.35f), Color.Transparent), center = Offset(100f, 82f), radius = 105f), radius = 105f, center = Offset(100f, 82f))
                if (!reduceMotion) {
                    listOf(rippleOne, rippleTwo).forEach { r ->
                        drawCircle(MatchPink.copy(alpha = (1f - r) * 0.28f), radius = 68f + r * 48f, center = Offset(100f, 82f), style = Stroke(width = 1.1f))
                    }
                }
                val mark = Path().apply {
                    moveTo(34f, 138f)
                    lineTo(34f, 34f)
                    lineTo(100f, 110f)
                    lineTo(166f, 34f)
                    lineTo(166f, 138f)
                }
                val measure = PathMeasure().apply { setPath(mark, false) }
                val segment = Path()
                measure.getSegment(0f, measure.length * strokeProgress.value, segment, true)
                drawPath(
                    segment,
                    MatchWhite,
                    style = Stroke(width = 26f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(MatchPink, radius = 10f * dotScale.value, center = Offset(188f, 16f))
                drawContext.transform.scale(1f / scaleX, 1f / scaleY, Offset.Zero)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "THE MATCH",
            color = MatchWhite,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 7.sp,
            modifier = Modifier.graphicsLayer { alpha = wordAlpha.value }
        )
        Spacer(Modifier.height(9.dp))
        Text(
            buildAnnotatedString {
                append("One world. Every ")
                pushStyle(SpanStyle(color = MatchPink))
                append("connection.")
                pop()
            },
            color = MatchWhite,
            fontSize = 14.sp,
            letterSpacing = 0.2.sp,
            modifier = Modifier.graphicsLayer { alpha = wordAlpha.value }
        )
    }
}

@Composable
internal fun EntryOnboardingScreen(onFinish: () -> Unit, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var page by remember { mutableIntStateOf(0) }
    var dragTotal by remember { mutableFloatStateOf(0f) }
    val pageCount = 3
    fun finish() {
        context.getSharedPreferences(OnboardingPrefs, Context.MODE_PRIVATE)
            .edit().putBoolean(OnboardingSeenKey, true).apply()
        onFinish()
    }
    Box(
        Modifier.fillMaxSize().background(MatchBlack)
            .pointerInput(page) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, amount -> dragTotal += amount },
                    onDragEnd = {
                        if (dragTotal < -55f && page < pageCount - 1) page++
                        if (dragTotal > 55f && page > 0) page--
                        dragTotal = 0f
                    }
                )
            }
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = MatchWhite, fontSize = 34.sp, modifier = Modifier.size(48.dp).clickable { if (page > 0) page-- else onBack() })
            Spacer(Modifier.weight(1f))
            Text("Skip", color = MatchPink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(8.dp).size(width = 52.dp, height = 48.dp).clickable { page = pageCount - 1 })
        }
        Column(
            Modifier.fillMaxSize().padding(top = 64.dp, bottom = 92.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            when (page) {
                0 -> OnboardingOne()
                1 -> OnboardingTwo()
                2 -> OnboardingThree()
                else -> OnboardingThree()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(pageCount) { index ->
                    Box(Modifier.size(if (index == page) 22.dp else 7.dp, 7.dp).clip(CircleShape)
                        .background(if (index == page) MatchPink else MatchWhite.copy(alpha = 0.42f)))
                }
            }
        }
        EntryGradientButton(
            if (page == pageCount - 1) "Get started" else "Continue",
            { if (page < pageCount - 1) page++ else finish() },
            Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun OnboardingOne() {
    val transition = rememberInfiniteTransition(label = "onboarding-logo")
    val breath by transition.animateFloat(1f, 1.06f, infiniteRepeatable(tween(2_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "logo-breath")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(Modifier.size(width = 220.dp, height = 190.dp).graphicsLayer { scaleX = breath; scaleY = breath }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { drawCircle(Brush.radialGradient(listOf(MatchPink.copy(alpha = .24f), Color.Transparent)), radius = size.minDimension * .48f) }
            MatchBrandMark(Modifier.size(width = 178.dp, height = 142.dp))
        }
        Text("Meet. Connect. Belong.", color = MatchWhite, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Meaningful connections begin with being yourself.", color = MatchWhite.copy(alpha = .82f), fontSize = 15.sp, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            FeatureMark("♡", "Meet"); FeatureMark("↗", "Connect"); FeatureMark("✦", "Discover"); FeatureMark("✓", "Belong")
        }
    }
}
@Composable
private fun OnboardingTwo() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Canvas(Modifier.fillMaxWidth().height(330.dp)) {
            val heart = Path().apply {
                moveTo(size.width * .5f, size.height * .79f)
                cubicTo(size.width * .36f, size.height * .67f, size.width * .12f, size.height * .48f, size.width * .18f, size.height * .28f)
                cubicTo(size.width * .25f, size.height * .07f, size.width * .43f, size.height * .13f, size.width * .5f, size.height * .3f)
                cubicTo(size.width * .57f, size.height * .13f, size.width * .75f, size.height * .07f, size.width * .82f, size.height * .28f)
                cubicTo(size.width * .88f, size.height * .48f, size.width * .64f, size.height * .67f, size.width * .5f, size.height * .79f)
            }
            drawPath(heart, MatchPink, style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (i in 0..10) {
                val y = size.height * (.22f + i * .045f)
                drawLine(MatchWhite.copy(alpha = .5f), Offset(size.width * .28f, y), Offset(size.width * .36f, y + 9.dp.toPx()), 1.dp.toPx())
                drawLine(MatchWhite.copy(alpha = .5f), Offset(size.width * .64f, y + 9.dp.toPx()), Offset(size.width * .72f, y), 1.dp.toPx())
            }
        }
        Text("Real Love. Your Pace.", color = MatchWhite, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Take your time. Build trust. Let every connection grow naturally.", color = MatchWhite.copy(alpha = .82f), fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun OnboardingThree() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Column(Modifier.fillMaxWidth().height(330.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            listOf("✓" to "Verified profiles", "♡" to "Respectful connections", "⌑" to "Your privacy matters").forEach { (glyph, label) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(18.dp))
                    .background(MatchRed.copy(alpha = 0.12f)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(glyph, color = MatchPink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(label, color = MatchWhite, fontSize = 16.sp, modifier = Modifier.padding(start = 18.dp))
                }
            }
        }
        Text("Safe. Verified. Yours.", color = MatchWhite, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Your comfort comes first, with tools that help you stay in control.", color = MatchWhite.copy(alpha = .82f), fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StartYourStory() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Spacer(Modifier.height(28.dp))
        MatchBrandMark(Modifier.size(width = 210.dp, height = 168.dp))
        Text("Your story starts here.", color = MatchWhite, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Be open to possibility. Your next connection could change everything.", color = MatchWhite.copy(alpha = .82f), fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FeatureMark(glyph: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(MatchRed.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text(glyph, color = MatchPink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, color = MatchWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun MatchBrandMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 200f
        val sy = size.height / 160f
        val m = Path().apply {
            moveTo(34f * sx, 138f * sy)
            lineTo(34f * sx, 34f * sy)
            lineTo(100f * sx, 110f * sy)
            lineTo(166f * sx, 34f * sy)
            lineTo(166f * sx, 138f * sy)
        }
        drawPath(m, MatchWhite, style = Stroke(width = 26f * ((sx + sy) / 2f), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(MatchPink, radius = 10f * ((sx + sy) / 2f), center = Offset(188f * sx, 16f * sy))
    }
}

@Composable
internal fun EntryWelcomeScreen(
    diagnosticsEnabled: Boolean,
    onDiagnostics: () -> Unit,
    onSignIn: () -> Unit,
    onCreate: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(MatchBlack).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MatchBrandMark(Modifier.size(width = 210.dp, height = 168.dp).then(
            if (diagnosticsEnabled) Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onDiagnostics() }) } else Modifier
        ))
        Spacer(Modifier.height(24.dp))
        Text("Start Your Story.", color = MatchWhite, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
        Spacer(Modifier.height(10.dp))
        Text("Sign in or create an account to begin.", color = MatchWhite, fontSize = 15.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(34.dp))
        EntryGradientButton("Create account", onCreate)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(50)) { Text("Sign in", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(8.dp))
        Text("or", color = MatchWhite.copy(alpha = .7f), fontSize = 14.sp)
        OutlinedButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(50)) { Text("G   Continue with Google", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(22.dp))
        Text(
            "Adults 18+ only. By continuing, you agree to our Terms & Privacy Policy.",
            color = MatchWhite.copy(alpha = 0.72f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun EntryGradientButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(modifier.fillMaxWidth().height(56.dp).graphicsLayer { alpha = if (enabled) 1f else .3f }.clip(RoundedCornerShape(50))
        .background(Brush.horizontalGradient(listOf(MatchRed, MatchPink)))) {
        Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxSize(),
            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = MatchWhite),
            shape = RoundedCornerShape(50), elevation = ButtonDefaults.buttonElevation(0.dp)) {
            Text("$label  →", color = MatchWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}
