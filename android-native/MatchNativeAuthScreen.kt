package com.beyondthebinary.match

import android.annotation.SuppressLint
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.SslErrorHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import java.util.Calendar

class MatchNativeAuthState {
    var mode by mutableStateOf("welcome")
    var status by mutableStateOf("")
    var isError by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var email by mutableStateOf("")
    var diagnostics by mutableStateOf("No authentication attempts recorded.")
}

interface MatchNativeAuthCallbacks {
    fun onSubmit(payload: Bundle)
    fun onGoogle()
    fun onFacebook()
    fun onForgot()
    fun onCancel()
    fun onDiagnostics()
    fun onRetry()
}

private val MatchGold = Color(0xFFD8B56A)
private val MatchPink = Color(0xFFFF5C91)
private val MatchCream = Color(0xFFF7F3E9)
private val MatchDeepTeal = Color(0xFF123C3B)
private val MatchInk = Color(0xFF09090B)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MatchNativeAuthScreen(state: MatchNativeAuthState, callbacks: MatchNativeAuthCallbacks) {
    val context = LocalContext.current
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = MatchGold,
        secondary = MatchPink,
        background = MatchInk,
        surface = Color(0xFF171619),
        onPrimary = Color(0xFF17130A),
        onBackground = MatchCream,
        onSurface = MatchCream
    ) else lightColorScheme(
        primary = MatchGold,
        secondary = MatchDeepTeal,
        background = MatchCream,
        surface = Color.White,
        onPrimary = Color.White,
        onBackground = Color(0xFF201E19),
        onSurface = Color(0xFF201E19)
    )

    MaterialTheme(colorScheme = scheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            var page by remember(state.mode) {
                mutableStateOf(
                    when (state.mode) {
                        "login" -> "login"
                        "signup" -> "signup_age"
                        "google_setup" -> "signup_age"
                        "profile_photos" -> "profile_photos"
                        "email_confirmation" -> "email_confirmation"
                        "diagnostics" -> "diagnostics"
                        else -> "welcome"
                    }
                )
            }
            var email by remember(state.mode) { mutableStateOf(state.email) }
            var password by remember { mutableStateOf("") }
            var confirmPassword by remember { mutableStateOf("") }
            var displayName by remember { mutableStateOf("") }
            var birthDate by remember { mutableStateOf("") }
            var gender by remember { mutableStateOf("") }
            var interestedIn by remember { mutableStateOf("") }
            var orientation by remember { mutableStateOf("") }
            var relationshipGoal by remember { mutableStateOf("") }
            var datingIntention by remember { mutableStateOf("Still figuring it out") }
            var phoneNumber by remember { mutableStateOf("") }
            var recoveryEmail by remember { mutableStateOf("") }

            var pronouns by remember { mutableStateOf("") }
            var role by remember { mutableStateOf("") }
            var interests by remember { mutableStateOf(setOf<String>()) }
            var lgbtqLifestyle by remember { mutableStateOf(false) }
            var smoking by remember { mutableStateOf("Prefer not to say") }
            var drinking by remember { mutableStateOf("Prefer not to say") }
            var activity by remember { mutableStateOf("Prefer not to say") }
            var pets by remember { mutableStateOf("Prefer not to say") }
            var children by remember { mutableStateOf("Prefer not to say") }
            var shareInterests by remember { mutableStateOf(false) }
            var shareLifestyle by remember { mutableStateOf(false) }
            var partnerSmoking by remember { mutableStateOf("any") }
            var partnerDrinking by remember { mutableStateOf("any") }
            var partnerActivity by remember { mutableStateOf("any") }
            var partnerPets by remember { mutableStateOf("any") }
            var partnerChildren by remember { mutableStateOf("any") }
            var partnerIntention by remember { mutableStateOf("any") }
            var communication by remember { mutableStateOf("Prefer not to say") }
            var languages by remember { mutableStateOf("") }
            var education by remember { mutableStateOf("Prefer not to say") }
            var occupation by remember { mutableStateOf("") }
            var favoriteMusic by remember { mutableStateOf("") }
            var favoriteMovies by remember { mutableStateOf("") }
            var favoriteFood by remember { mutableStateOf("") }
            var shareExtras by remember { mutableStateOf(false) }
            var presentation by remember { mutableStateOf(setOf<String>()) }
            var city by remember { mutableStateOf("") }
            var bio by remember { mutableStateOf("") }
            var enableNearby by remember { mutableStateOf(false) }
            var ageConfirmed by remember { mutableStateOf(false) }
            var safetyAccepted by remember { mutableStateOf(false) }
            var termsAccepted by remember { mutableStateOf(false) }
            var privacyAcknowledged by remember { mutableStateOf(false) }
            var sensitiveConsent by remember { mutableStateOf(false) }
            var resendCooldown by remember { mutableStateOf(60) }
            LaunchedEffect(page) {
                if (page == "email_confirmation") {
                    resendCooldown = 60
                    while (resendCooldown > 0) {
                        delay(1000)
                        resendCooldown -= 1
                    }
                }
            }
            val googleSetup = remember(state.mode) { state.mode == "google_setup" }
            var showPassword by remember { mutableStateOf(false) }
            var editingEmail by remember { mutableStateOf(false) }

            val age = remember(birthDate) { ageFromBirthDate(birthDate) }
            val passwordScore = remember(password) {
                listOf(
                    password.length >= 8,
                    password.any { it.isLowerCase() } && password.any { it.isUpperCase() },
                    password.any { it.isDigit() },
                    password.length >= 12
                ).count { it }
            }
            val emailValid = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
            val passwordValid = password.length >= 8 && password == confirmPassword
            val focusManager = LocalFocusManager.current
            val density = androidx.compose.ui.platform.LocalDensity.current
            val imeVisible = WindowInsets.ime.getBottom(density) > 0
            val submitLogin = {
                if (emailValid && password.isNotEmpty() && !state.loading) {
                    state.status = ""
                    state.isError = false
                    state.loading = true
                    focusManager.clearFocus()
                    callbacks.onSubmit(Bundle().apply {
                        putString("mode", "login")
                        putString("email", email.trim())
                        putString("password", password)
                    })
                }
            }
            val onImeDone = {
                when (page) {
                    "login" -> submitLogin()
                    "email_confirmation" -> focusManager.clearFocus()

                    "signup_credentials" -> {
                        if (emailValid && passwordValid) { focusManager.clearFocus(); page = "profile_basics" } else focusManager.clearFocus()
                    }
                    "signup_contact" -> {
                        if (phoneNumber.length >= 7 && phoneNumber.length <= 20 && (recoveryEmail.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(recoveryEmail).matches())) {
                            focusManager.clearFocus(); page = "signup_credentials"
                        } else focusManager.clearFocus()
                    }
                    "legacy_signup_preferences" -> {
                        if (orientation.isNotBlank() && relationshipGoal.isNotBlank() && (phoneNumber.isBlank() || phoneNumber.matches(Regex("^\\+?[0-9\\s()-]{7,20}$"))) && (recoveryEmail.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(recoveryEmail).matches())) {
                            focusManager.clearFocus(); page = "signup_finish"
                        } else focusManager.clearFocus()
                    }
                    "profile_basics" -> {
                        if (displayName.trim().isNotEmpty() && displayName.any { it.isLetter() }) { focusManager.clearFocus(); page = "profile_interests" } else focusManager.clearFocus()
                    }
                    "profile_details" -> {
                        if (city.isNotBlank() && bio.isNotBlank() && languages.split(",").filter { it.isNotBlank() }.size <= 8) {
                            focusManager.clearFocus(); page = "signup_finish"
                        } else focusManager.clearFocus()
                    }
                    else -> focusManager.clearFocus()
                }
            }
            val matchFieldKeyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                onDone = { onImeDone() }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (imeVisible) {
                    // Keep the form compact while the keyboard is open.
                    Spacer(Modifier.height(2.dp))
                } else {
                    Spacer(Modifier.height(24.dp))
                    Image(
                        painter = painterResource(R.drawable.match_auth_logo),
                        contentDescription = "The Match logo",
                        modifier = Modifier.size(88.dp).combinedClickable(
                            onClick = {},
                            onLongClick = { callbacks.onDiagnostics() }
                        )
                    )
                    Spacer(Modifier.height(16.dp))
                }
                if (page != "welcome") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            page = if (page == "login") "welcome" else when (page) {
                                "signup_safety" -> "signup_age"
                                "signup_identity" -> "signup_safety"
                                "signup_orientation" -> "signup_identity"
                                "signup_contact" -> "signup_orientation"
                                "signup_credentials" -> "signup_contact"
                                "profile_basics" -> "signup_credentials"
                                "profile_interests" -> "profile_basics"
                                "profile_lifestyle" -> "profile_interests"
                                "profile_preferences" -> "profile_lifestyle"
                                "profile_details" -> "profile_preferences"
                                "signup_finish" -> "profile_details"
                                "profile_photos" -> "profile_details"
                                "signup_preferences" -> "signup_identity"
                                else -> "welcome"
                            }
                        }) { Text("←", fontSize = 24.sp) }
                        Spacer(Modifier.weight(1f))
                        Text(if (page == "login") "Sign in" else "Create your profile", style = MaterialTheme.typography.labelMedium)
                    }
                    if (page != "login") {
                        val progress = when (page) {
                            "signup_age" -> 0.08f
                            "signup_safety" -> 0.16f
                            "signup_identity" -> 0.24f
                            "signup_orientation" -> 0.32f
                            "signup_contact" -> 0.40f
                            "signup_credentials" -> 0.48f
                            "profile_basics" -> 0.58f
                            "profile_interests" -> 0.68f
                            "profile_lifestyle" -> 0.78f
                            "profile_preferences" -> 0.88f
                            "profile_details" -> 0.94f
                            "signup_finish" -> 1f
                            "profile_photos" -> 1f
                            else -> 1f
                        }
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = MatchGold)
                        Spacer(Modifier.height(12.dp))
                    }
                }

                when (page) {
                    "diagnostics" -> {
                        ScreenTitle("Diagnostics", "Preview build · Recent authentication request details")
                        Text(state.diagnostics, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction("Copy details", onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("The Match diagnostics", state.diagnostics))
                            state.status = "Diagnostics copied."
                            state.isError = false
                        })
                        SecondaryAction("Back", onClick = { page = "welcome"; state.status = ""; state.isError = false })
                    }
                    "welcome" -> {
                        Text("One world. Every connection.", modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text("Closer to people. Closer to possibility.", modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(22.dp))
                        Text("Meet adults who are ready for meaningful connections.", modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(26.dp))
                        PrimaryAction("Create an account", onClick = {
                            state.status = ""; state.isError = false; page = "signup_age"
                        })
                        Spacer(Modifier.height(10.dp))
                        SecondaryAction("Sign in", onClick = {
                            state.status = ""; state.isError = false; page = "login"
                        })
                        Spacer(Modifier.height(18.dp))
                        Text("Adults 18+ only.", color = MatchPink, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(18.dp))
                        LegalLinks()
                    }

                    "email_confirmation" -> {
                        ScreenTitle("We sent a link to your email", "Open the confirmation email to verify your address and continue setting up your profile.")
                        Text(email, modifier = Modifier.fillMaxWidth(), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        PrimaryAction(if (resendCooldown > 0) "Resend in ${resendCooldown}s" else "Resend", enabled = resendCooldown == 0 && !state.loading) {
                            resendCooldown = 60
                            callbacks.onSubmit(Bundle().apply {
                                putString("mode", "resend_confirmation")
                                putString("email", email.trim())
                            })
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryAction("Change email", onClick = {
                            editingEmail = true
                            page = "signup_credentials"
                        })
                    }

                    "forgot_password" -> {
                        ScreenTitle("Reset your password", "Enter your account email and we’ll send you a secure reset link.")
                        OutlinedTextField(email, { email = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Email address") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction("Send reset link", enabled = emailValid && !state.loading) {
                            state.status = ""
                            state.isError = false
                            state.loading = true
                            focusManager.clearFocus()
                            callbacks.onSubmit(Bundle().apply {
                                putString("mode", "forgot_password")
                                putString("email", email.trim())
                            })
                        }
                        TextButton(onClick = { page = "login"; state.status = ""; state.isError = false }) { Text("Back to sign in") }
                    }

                    "login" -> {
                        ScreenTitle("Welcome back", "Sign in to continue to The Match.")
                        OutlinedTextField(email, { email = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Email address") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(password, { password = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "Hide" else "Show") } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction("Log in", enabled = emailValid && password.isNotEmpty() && !state.loading) {
                            submitLogin()
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryAction("Continue with Google", onClick = callbacks::onGoogle)
                        TextButton(onClick = { page = "forgot_password"; state.status = ""; state.isError = false }) { Text("Forgot password?") }
                        TextButton(onClick = { page = "signup_age"; state.status = ""; state.isError = false }) { Text("New here? Create an account") }
                    }

                    "signup_credentials" -> {
                        ScreenTitle("Create your account", "Start with your account details.")
                        StepLabel("STEP 6 OF 11 · ACCOUNT")
                        OutlinedTextField(email, { email = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Email address") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(password, { password = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Password · at least 8 characters") }, singleLine = true, visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "Hide" else "Show") } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { passwordScore / 4f }, modifier = Modifier.fillMaxWidth(), color = when { passwordScore >= 4 -> MatchDeepTeal; passwordScore >= 2 -> MatchGold; else -> MatchPink })
                        Text(when { password.length < 8 -> "Use at least 8 characters"; password != confirmPassword -> "Passwords must match"; else -> "Password meets the minimum requirement" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(confirmPassword, { confirmPassword = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Confirm password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(10.dp))
                        Spacer(Modifier.height(18.dp))
                        PrimaryAction("Continue", enabled = emailValid && passwordValid) { page = if (editingEmail) "signup_finish" else "profile_basics"; state.status = ""; state.isError = false }
                        TextButton(onClick = { page = "login" }) { Text("Already registered? Sign in") }
                    }

                    "legacy_signup_profile" -> {
                        ScreenTitle("A little about you", "These details help us keep The Match safe and relevant.")
                        StepLabel("STEP 2 OF 5 · PROFILE BASICS")
                        OutlinedButton(onClick = {
                            val today = Calendar.getInstance()
                            val picker = DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    birthDate = "%04d-%02d-%02d".format(year, month + 1, day)
                                    ageConfirmed = false
                                },
                                today.get(Calendar.YEAR) - 18,
                                today.get(Calendar.MONTH),
                                today.get(Calendar.DAY_OF_MONTH)
                            )
                            picker.datePicker.maxDate = System.currentTimeMillis()
                            picker.show()
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (birthDate.isBlank()) "Choose your date of birth" else "Date of birth · $birthDate")
                        }
                        if (birthDate.isNotBlank()) {
                            Text(if ((age ?: 0) >= 18) "Age: $age · eligible to continue" else "The Match is for adults aged 18 and above.", color = if ((age ?: 0) >= 18) MaterialTheme.colorScheme.primary else MatchPink)
                        }
                        Spacer(Modifier.height(12.dp))
                        ChoiceField("I am", gender, listOf("Man", "Woman", "Non-binary", "Trans man", "Trans woman", "Genderqueer", "Prefer to self-describe", "Prefer not to say")) { gender = it }
                        Spacer(Modifier.height(10.dp))
                        ChoiceField("Interested in", interestedIn, listOf("Men", "Women", "Men and women", "All genders", "Non-binary people", "Not sure yet")) { interestedIn = it }
                        Spacer(Modifier.height(18.dp))
                        PrimaryAction("Continue", enabled = (age ?: 0) >= 18 && gender.isNotBlank() && interestedIn.isNotBlank()) { page = "signup_safety"; state.status = ""; state.isError = false }
                    }

                    "legacy_signup_safety" -> {
                        ScreenTitle("Safety comes first", "Please confirm each requirement before creating your account.")
                        StepLabel("STEP 3 OF 5 · AGE & CONSENT")
                        ConsentRow(ageConfirmed, { ageConfirmed = it }, "I confirm that I am 18 years old or older.")
                        ConsentRow(safetyAccepted, { safetyAccepted = it }, "I will respect consent, boundaries, privacy and other members.")
                        ConsentRow(termsAccepted, { termsAccepted = it }, "I agree to the Terms of Service and Community Guidelines.")
                        TextButton(onClick = { openLegal(context, "terms") }) { Text("Read Terms and Community Guidelines") }
                        ConsentRow(privacyAcknowledged, { privacyAcknowledged = it }, "I have read and understood the Privacy Policy.")
                        TextButton(onClick = { openLegal(context, "privacy") }) { Text("Read Privacy Policy") }
                        ConsentRow(sensitiveConsent, { sensitiveConsent = it }, "I explicitly consent to the use of sensitive information I choose to provide, including sexual orientation, for the dating and safety features explained in the Privacy Policy.")
                        Spacer(Modifier.height(18.dp))
                        PrimaryAction("Continue", enabled = (age ?: 0) >= 18 && ageConfirmed && safetyAccepted && termsAccepted && privacyAcknowledged && sensitiveConsent) { page = "signup_preferences"; state.status = ""; state.isError = false }
                    }

                    "legacy_signup_preferences" -> {
                        ScreenTitle("Your dating preferences", "Your orientation is private and is used to support appropriate discovery.")
                        StepLabel("STEP 4 OF 5 · PREFERENCES")
                        ChoiceField("Sexual orientation", orientation, listOf("Straight / heterosexual", "Gay", "Lesbian", "Bisexual", "Pansexual", "Queer", "Asexual", "Questioning", "Another orientation", "Prefer not to say")) { orientation = it }
                        Spacer(Modifier.height(10.dp))
                        ChoiceField("What kind of connection are you looking for?", relationshipGoal, listOf("A relationship", "Dating", "Friendship", "Something casual", "Still figuring it out")) { relationshipGoal = it }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(phoneNumber, { phoneNumber = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Phone number · optional") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        OutlinedTextField(recoveryEmail, { recoveryEmail = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Recovery email · optional") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        Spacer(Modifier.height(18.dp))
                        PrimaryAction("Continue", enabled = orientation.isNotBlank() && relationshipGoal.isNotBlank() && (phoneNumber.isBlank() || phoneNumber.matches(Regex("^\\+?[0-9\\s()-]{7,20}$"))) && (recoveryEmail.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(recoveryEmail).matches())) { page = "signup_finish"; state.status = ""; state.isError = false }
                    }


                    "profile_photos" -> {
                        ScreenTitle("Add your profile photos", "Choose at least two photos so members can see who you are.")
                        StepLabel("PROFILE PHOTOS")
                        Text("JPG, PNG or WebP · maximum 5 MB each · up to 7 photos", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f))
                        Spacer(Modifier.height(18.dp))
                        PrimaryAction(if (state.loading) "Opening photos…" else "Choose photos") {
                            state.loading = true
                            callbacks.onSubmit(Bundle().apply { putString("mode", "profile_photos") })
                        }
                        Text("You can add more photos later from your profile.", style = MaterialTheme.typography.bodySmall)
                    }
                    "signup_age" -> {
                        ScreenTitle("Your date of birth", "The Match is exclusively for adults aged 18 and over.")
                        StepLabel("STEP 1 OF 11")
                        OutlinedButton(onClick = {
                            val today = Calendar.getInstance()
                            val picker = DatePickerDialog(context, { _, year, month, day ->
                                birthDate = "%04d-%02d-%02d".format(year, month + 1, day)
                            }, today.get(Calendar.YEAR) - 25, today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH))
                            picker.datePicker.maxDate = System.currentTimeMillis()
                            picker.show()
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (birthDate.isBlank()) "Choose date of birth" else birthDate) }
                        Text(if ((age ?: 0) >= 18) "You meet the minimum age requirement." else "You must be at least 18 to join.", color = if ((age ?: 0) >= 18) MaterialTheme.colorScheme.primary else MatchPink)
                        PrimaryAction("Continue", enabled = (age ?: 0) >= 18) { page = "signup_safety" }
                    }
                    "signup_safety" -> {
                        ScreenTitle("Safety and consent", "Please confirm each item before continuing.")
                        StepLabel("STEP 2 OF 11")
                        ConsentRow(safetyAccepted, { safetyAccepted = it }, "I will respect consent, boundaries, privacy and other members.")
                        ConsentRow(termsAccepted, { termsAccepted = it }, "I agree to the Terms of Service and Community Guidelines.")
                        TextButton(onClick = { openLegal(context, "terms") }) { Text("Read Terms and Community Guidelines") }
                        ConsentRow(privacyAcknowledged, { privacyAcknowledged = it }, "I have read and understood the Privacy Policy.")
                        TextButton(onClick = { openLegal(context, "privacy") }) { Text("Read Privacy Policy") }
                        ConsentRow(sensitiveConsent, { sensitiveConsent = it }, "I explicitly consent to the use of sensitive information I choose to provide, including sexual orientation, for the dating and safety features explained in the Privacy Policy.")
                        PrimaryAction("Continue", enabled = safetyAccepted && termsAccepted && privacyAcknowledged && sensitiveConsent) { ageConfirmed = true; page = "signup_identity" }
                    }
                    "signup_identity" -> {
                        ScreenTitle("How do you describe yourself?", "Your identity is self-described.")
                        StepLabel("STEP 3 OF 11")
                        ChoiceField("Gender identity", gender, listOf("Man","Woman","Non-binary","Trans man","Trans woman","Genderqueer","Prefer to self-describe","Prefer not to say")) { gender = it }
                        ChoiceField("Who are you interested in dating?", interestedIn, listOf("Men","Women","Men and women","All genders","Non-binary people","Not sure yet")) { interestedIn = it }
                        PrimaryAction("Continue", enabled = gender.isNotBlank() && interestedIn.isNotBlank()) { page = "signup_orientation" }
                    }
                    "signup_orientation" -> {
                        ScreenTitle("Your dating preferences", "Your orientation is private and supports appropriate discovery.")
                        StepLabel("STEP 4 OF 11")
                        ChoiceField("Sexual orientation", orientation, listOf("Straight / heterosexual","Gay","Lesbian","Bisexual","Pansexual","Queer","Asexual","Questioning","Another orientation","Prefer not to say")) { orientation = it }
                        ChoiceField("What kind of connection are you looking for?", relationshipGoal, listOf("A relationship","Dating","Friendship","Something casual","Still figuring it out")) { relationshipGoal = it }
                        PrimaryAction("Continue", enabled = orientation.isNotBlank() && relationshipGoal.isNotBlank()) { page = "signup_contact" }
                    }
                    "signup_contact" -> {
                        ScreenTitle("Contact details", "Your phone number stays private. Recovery email is optional.")
                        StepLabel("STEP 5 OF 11")
                        OutlinedTextField(phoneNumber, { phoneNumber = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Phone number · include country code") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        OutlinedTextField(recoveryEmail, { recoveryEmail = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Recovery email · optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        PrimaryAction("Continue", enabled = phoneNumber.length >= 7 && phoneNumber.length <= 20 && (recoveryEmail.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(recoveryEmail).matches())) { page = "signup_credentials" }
                    }
                    "profile_basics" -> {
                        ScreenTitle("About you", "These details help members understand who you are.")
                        StepLabel("PROFILE · ABOUT YOU")
                        OutlinedTextField(displayName, { displayName = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Display name") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        ChoiceField("Pronouns", pronouns, listOf("Don't show pronouns","She/her","He/him","They/them","She/they","He/they","Any pronouns","Use my name")) { pronouns = it }
                        ChoiceField("Role preferences · optional", role, listOf("Top","Bottom","Versatile","Vers Top","Vers Bottom","Side","Dominant Top","Dominant Bottom","Submissive Top","Submissive Bottom","Switch","Exploring / Not sure","Prefer not to say")) { role = it }
                        PrimaryAction("Continue", enabled = displayName.trim().isNotEmpty() && displayName.any { it.isLetter() }) { page = "profile_interests" }
                    }
                    "profile_interests" -> {
                        ScreenTitle("Lifestyle and interests", "Choose up to 10 interests. Lifestyle answers are optional.")
                        StepLabel("PROFILE · INTERESTS")
                        val choices = listOf("Music","Movies & TV","Travel","Food & cooking","Fitness","Gym","Football","Basketball","Gaming","Reading","Art & design","Photography","Fashion","Nature & hiking","Dancing","Nightlife","Volunteering","Technology","Business","Spirituality","Pets","Beach & outdoors","Comedy","Podcasts","Cars","Board games","Live events","Gardening","Running","Swimming","Cycling","Yoga","Volleyball","Tennis","Badminton","Boxing & martial arts","Cooking & baking","Street food","Cafés","Concerts & festivals","Anime & manga","Writing & poetry","Languages","Camping","Road trips","Fashion & beauty","Home decor","DIY & crafts","History & museums","Startups & entrepreneurship")
                        Text("Choose up to 10 interests")
                        FilterChip(selected = lgbtqLifestyle, onClick = { lgbtqLifestyle = !lgbtqLifestyle }, label = { Text("LGBTQ+ lifestyle") })
                        choices.forEach { item -> FilterChip(selected = interests.contains(item), onClick = { interests = if (interests.contains(item)) interests - item else if (interests.size < 10) interests + item else interests }, label = { Text(item) }) }
                        PrimaryAction("Continue") { page = "profile_lifestyle" }
                    }
                    "profile_lifestyle" -> {
                        ScreenTitle("Your lifestyle", "These details are private unless you choose to share them.")
                        StepLabel("PROFILE · LIFESTYLE")
                        ChoiceField("Smoking", smoking, listOf("Prefer not to say","Never","Occasionally","Socially","Regularly")) { smoking = it }
                        ChoiceField("Drinking", drinking, listOf("Prefer not to say","Never","Occasionally","Socially","Regularly")) { drinking = it }
                        ChoiceField("Activity level", activity, listOf("Prefer not to say","Very active","Moderately active","Not very active")) { activity = it }
                        ChoiceField("Pets", pets, listOf("Prefer not to say","Have pets","Love pets","Want pets","Not for me")) { pets = it }
                        ChoiceField("Children", children, listOf("Prefer not to say","Have children","Want children","Do not want children","Not sure")) { children = it }
                        ConsentRow(shareInterests, { shareInterests = it }, "Show my interests on my profile")
                        ConsentRow(shareLifestyle, { shareLifestyle = it }, "Show my lifestyle details on my profile")
                        PrimaryAction("Continue") { page = "profile_preferences" }
                    }
                    "profile_preferences" -> {
                        ScreenTitle("Your ideal connection", "Optional preferences. These remain private.")
                        StepLabel("PROFILE · MATCH PREFERENCES")
                        ChoiceField("Partner smoking", partnerSmoking, listOf("any","Never","Occasionally","Socially","Regularly","Prefer not to say")) { partnerSmoking = it }
                        ChoiceField("Partner drinking", partnerDrinking, listOf("any","Never","Occasionally","Socially","Regularly","Prefer not to say")) { partnerDrinking = it }
                        ChoiceField("Partner activity", partnerActivity, listOf("any","Very active","Moderately active","Not very active","Prefer not to say")) { partnerActivity = it }
                        ChoiceField("Partner pets", partnerPets, listOf("any","Have pets","Love pets","Want pets","Not for me","Prefer not to say")) { partnerPets = it }
                        ChoiceField("Partner children", partnerChildren, listOf("any","Have children","Want children","Do not want children","Not sure","Prefer not to say")) { partnerChildren = it }
                        ChoiceField("Partner relationship intention", partnerIntention, listOf("any","Long-term relationship","Dating","Friendship","Casual dating","Still figuring it out","Prefer not to say")) { partnerIntention = it }
                        PrimaryAction("Continue") { page = "profile_details" }
                    }
                    "profile_details" -> {
                        ScreenTitle("More about your dating style", "Optional details that help people understand you.")
                        StepLabel("PROFILE · ABOUT YOUR STYLE")
                        ChoiceField("What are you looking for?", datingIntention, listOf("Still figuring it out","Long-term relationship","Dating","Friendship","Casual dating","Prefer not to say")) { datingIntention = it }
                        ChoiceField("Communication style", communication, listOf("Prefer not to say","Deep conversations","Humour and playful","Quality time","Acts of service","Texting","Phone or video calls")) { communication = it }
                        OutlinedTextField(languages, { languages = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Languages · up to 8, comma separated") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        ChoiceField("Education", education, listOf("Prefer not to say","Secondary school","Trade or professional training","Undergraduate","Graduate","Postgraduate")) { education = it }
                        OutlinedTextField(occupation, { occupation = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Occupation · optional") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        OutlinedTextField(favoriteMusic, { favoriteMusic = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Music you enjoy") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        OutlinedTextField(favoriteMovies, { favoriteMovies = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Movies and shows you enjoy") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        OutlinedTextField(favoriteFood, { favoriteFood = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("Favourite food") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        ConsentRow(shareExtras, { shareExtras = it }, "Show these dating details on my profile")
                        Text("Presentation")
                        listOf("Stud","Femme","Stem","Masc","Androgynous","Chapstick","Butch","Other","Prefer not to say").forEach { item -> FilterChip(selected = presentation.contains(item), onClick = { presentation = if (presentation.contains(item)) presentation - item else presentation + item }, label = { Text(item) }) }
                        OutlinedTextField(city, { city = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("City") }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = matchFieldKeyboardActions)
                        OutlinedTextField(bio, { bio = it }, modifier = rememberMatchBringIntoViewModifier().fillMaxWidth(), label = { Text("About you") }, minLines = 3, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = matchFieldKeyboardActions)
                        ConsentRow(enableNearby, { enableNearby = it }, "Enable nearby discovery using my device location (optional)")
                        PrimaryAction("Continue to account security", enabled = city.isNotBlank() && bio.isNotBlank() && languages.split(",").filter { it.isNotBlank() }.size <= 8) { page = "signup_finish" }
                    }

                    "signup_finish" -> {
                        ScreenTitle("Create your account", "Review your details and finish setting up your account.")
                        StepLabel("STEP 12 · CREATE ACCOUNT")
                        Text("Your profile details are saved after email confirmation. You will add profile photos when you sign in.", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f))
                        Spacer(Modifier.height(14.dp))
                        PrimaryAction(if (googleSetup) "Finish account setup" else "Create account", enabled = (googleSetup || (emailValid && passwordValid)) && !state.loading) {
                            state.status = ""; state.loading = true
                            val answers = Bundle().apply {
                                putString("display_name", displayName.trim())
                                putInt("age", age ?: 0)
                                putString("date_of_birth", birthDate)
                                putString("age_confirmed", "yes")
                                putString("safety_commitment", "yes")
                                putString("respect_boundaries", "yes")
                                putString("community_safety", "yes")
                                putString("terms_accepted", "yes")
                                putString("privacy_acknowledged", "yes")
                                putString("sensitive_data_consent", "yes")
                                putString("gender_identity", gender)
                                putString("interested_in", interestedIn)
                                putString("sexual_orientation", orientation)
                                putString("relationship_goal", relationshipGoal)
                                putString("dating_relationship_intention", datingIntention)
                                putString("phone_number", phoneNumber.trim())
                                putString("recovery_email", recoveryEmail.trim())
                                putString("pronouns", pronouns)
                                putString("sexual_role", role)
                                putStringArrayList("interests", ArrayList(interests))
                                putBoolean("lgbtq_lifestyle", lgbtqLifestyle)
                                putString("smoking", smoking)
                                putString("drinking", drinking)
                                putString("activity_level", activity)
                                putString("pets", pets)
                                putString("children", children)
                                putBoolean("share_interests", shareInterests)
                                putBoolean("share_lifestyle", shareLifestyle)
                                putString("partner_smoking", partnerSmoking)
                                putString("partner_drinking", partnerDrinking)
                                putString("partner_activity_level", partnerActivity)
                                putString("partner_pets", partnerPets)
                                putString("partner_children", partnerChildren)
                                putString("partner_relationship_intention", partnerIntention)
                                putString("communication_style", communication)
                                putString("languages", languages)
                                putString("education_level", education)
                                putString("occupation", occupation)
                                putString("favorite_music", favoriteMusic)
                                putString("favorite_movies", favoriteMovies)
                                putString("favorite_food", favoriteFood)
                                putBoolean("share_profile_extras", shareExtras)
                                putStringArrayList("gender_presentation", ArrayList(presentation))
                                putString("city", city)
                                putString("bio", bio)
                                putBoolean("enable_nearby_discovery", enableNearby)
                            }
                            callbacks.onSubmit(Bundle().apply {
                                putString("mode", if (googleSetup) "google_setup" else "signup")
                                if (!googleSetup) {
                                    putString("email", email.trim())
                                    putString("password", password)
                                    putString("confirmPassword", confirmPassword)
                                }
                                putString("displayName", displayName.trim())
                                putString("birthDate", birthDate)
                                putInt("age", age ?: 0)
                                putString("genderIdentity", gender)
                                putString("interestedIn", interestedIn)
                                putBundle("registrationAnswers", answers)
                            })
                        }
                    }
                }

                if (state.status.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        state.status,
                        color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (state.isError && page != "diagnostics") {
                        Spacer(Modifier.height(8.dp))
                        PrimaryAction("Retry", enabled = !state.loading, onClick = { callbacks.onRetry() })
                        SecondaryAction("Copy details", onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("The Match auth error", state.status))
                            state.status = "Error details copied."
                            state.isError = false
                        })
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (page != "welcome") {
                }
            }
        }
    }
}

@Composable
private fun ScreenTitle(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f))
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun StepLabel(text: String) {
    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun PrimaryAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SecondaryAction(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))) {
        Text(label)
    }
}

@Composable
private fun ChoiceField(label: String, selected: String, options: List<String>, onSelected: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelected(option) },
                    label = { Text(option) }
                )
            }
        }
    }
}

@Composable
private fun ConsentRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, text: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(text, modifier = Modifier.weight(1f).padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LegalLinks() {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { openLegal(context, "terms") }) { Text("Terms") }
        TextButton(onClick = { openLegal(context, "privacy") }) { Text("Privacy") }
        TextButton(onClick = { openLegal(context, "safety") }) { Text("Safety") }
    }
}

private fun openLegal(context: android.content.Context, section: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://match.beyondthebinarymedia.online/legal.html#$section"))
    context.startActivity(intent)
}

private fun ageFromBirthDate(value: String): Int? {
    if (value.isBlank()) return null
    val parts = value.split("-")
    if (parts.size != 3) return null
    return try {
        val year = parts[0].toInt()
        val month = parts[1].toInt()
        val day = parts[2].toInt()
        val today = Calendar.getInstance()
        var age = today.get(Calendar.YEAR) - year
        val birthdayThisYear = Calendar.getInstance().apply {
            set(Calendar.YEAR, today.get(Calendar.YEAR))
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
        }
        if (today.before(birthdayThisYear)) age--
        age.takeIf { it in 0..120 }
    } catch (_: Exception) { null }
}

fun enableMatchEdgeToEdge(activity: ComponentActivity) {
    activity.enableEdgeToEdge()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberMatchBringIntoViewModifier(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Resolve the composable WindowInsets accessor while still in composition;
    // the inset object's snapshot-backed value can then be observed by the job.
    val imeInsets = WindowInsets.ime
    var bringIntoViewJob by remember { mutableStateOf<Job?>(null) }

    return Modifier
        .bringIntoViewRequester(requester)
        .onFocusChanged { focusState ->
            // A newly focused field replaces any pending scroll request from the
            // previous field, so fast Next/Done navigation cannot scroll stale content.
            bringIntoViewJob?.cancel()
            if (focusState.isFocused) {
                bringIntoViewJob = scope.launch {
                    // Do not guess how long the keyboard animation takes. Wait until
                    // Android reports a non-zero IME inset, then move the field into
                    // the resized, actually visible portion of the form.
                    snapshotFlow { imeInsets.getBottom(density) }
                        .first { imeBottom -> imeBottom > 0 }
                    delay(120)
                    requester.bringIntoView()
                }
            }
        }
}
object MatchNativeAuthComposeHost {
    @JvmStatic
    fun attach(view: ComposeView, state: MatchNativeAuthState, callbacks: MatchNativeAuthCallbacks) {
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        view.setContent { MatchNativeAuthScreen(state, callbacks) }
    }
}
