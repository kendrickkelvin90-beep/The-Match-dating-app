package com.beyondthebinary.match

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beyondthebinary.match.auth.RegistrationAnswers


@Composable
fun MatchLogo(modifier: Modifier = Modifier, height: Dp = 150.dp) {
    Image(
        painter = painterResource(id = R.drawable.the_match_logo),
        contentDescription = "The Match",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height)
    )
}

@Composable
fun NativeLoginScreen(
    onBack: () -> Unit,
    onForgotPassword: () -> Unit,
    onSubmit: (String, String) -> Unit,
    message: String?,
    isError: Boolean,
    busy: Boolean,
    onGoogleSignIn: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 132.dp)
        Spacer(Modifier.height(18.dp))
        Text("Welcome back", color = MaterialTheme.colorScheme.onBackground, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Sign in securely to continue.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it.trim() }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Email address") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Password") },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (passwordVisible) "Hide password" else "Show password") } }
        )
        TextButton(onClick = onForgotPassword, modifier = Modifier.align(Alignment.End)) {
            Text("Forgot password?", color = MaterialTheme.colorScheme.primary)
        }
        AuthMessage(message, isError)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onSubmit(email, password) },
            enabled = !busy && email.contains("@") && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        ) { Text(if (busy) "Signing in…" else "Sign in", fontWeight = FontWeight.SemiBold) }
        Text("OR", modifier = Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        OutlinedButton(onClick = onGoogleSignIn, enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Continue with Google")
        }
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Back", color = MaterialTheme.colorScheme.onBackground)
        }
    }
}

@Composable
fun NativeSignupScreen(
    onBack: () -> Unit,
    onSubmit: (String, String, RegistrationAnswers) -> Unit,
    message: String?,
    isError: Boolean,
    busy: Boolean,
    onGoogleSignIn: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmPasswordVisible by rememberSaveable { mutableStateOf(false) }
    var phone by rememberSaveable { mutableStateOf("") }
    var recoveryEmail by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf(false) }
    var safety by rememberSaveable { mutableStateOf(false) }
    var terms by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var sensitive by rememberSaveable { mutableStateOf(false) }
    var gender by rememberSaveable { mutableStateOf("") }
    var interestedIn by rememberSaveable { mutableStateOf("") }
    var orientation by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val answers = RegistrationAnswers(
        ageConfirmed = if (age) "yes" else "",
        safetyCommitment = if (safety) "yes" else "",
        termsAccepted = if (terms) "yes" else "",
        privacyAcknowledged = if (privacy) "yes" else "",
        sensitiveDataConsent = if (sensitive) "yes" else "",
        genderIdentity = gender,
        interestedIn = interestedIn,
        sexualOrientation = orientation,
        relationshipGoal = goal,
        phoneNumber = phone,
        recoveryEmail = recoveryEmail
    )

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 120.dp)
        Text("Create your account", color = MaterialTheme.colorScheme.onBackground, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Quick account setup. Your orientation answer stays private and is never inferred from your gender.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        OutlinedTextField(email, { email = it.trim() }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Email address") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Password") }, visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (passwordVisible) "Hide password" else "Show password") } })
        OutlinedTextField(confirmPassword, { confirmPassword = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Confirm password") }, visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) { Icon(if (confirmPasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (confirmPasswordVisible) "Hide password" else "Show password") } })
        OutlinedTextField(phone, { phone = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Phone number (include country code, e.g. +234)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        OutlinedTextField(recoveryEmail, { recoveryEmail = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Recovery email (optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))

        ChoiceField("Gender identity", gender, RegistrationAnswers.GENDER_IDENTITIES.toList().sorted()) { gender = it }
        ChoiceField("Who are you interested in dating?", interestedIn, RegistrationAnswers.DATING_INTERESTS.toList()) { interestedIn = it }
        ChoiceField("Sexual orientation (private)", orientation, RegistrationAnswers.SEXUAL_ORIENTATIONS.toList()) { orientation = it }
        ChoiceField("What kind of connection are you looking for?", goal, RegistrationAnswers.RELATIONSHIP_GOALS.toList()) { goal = it }

        ConsentRow("I confirm that I am 18 years old or older.", age) { age = it }
        ConsentRow("I agree to respect consent, boundaries, privacy and other members.", safety) { safety = it }
        ConsentRow("I agree to the Terms of Service and Community Guidelines.", terms) { terms = it }
        ConsentRow("I have read and understood the Privacy Policy.", privacy) { privacy = it }
        ConsentRow("I explicitly consent to the use of sensitive information I choose to provide, including sexual orientation, as explained in the Privacy Policy.", sensitive) { sensitive = it }

        if (localError != null) AuthMessage(localError, true)
        AuthMessage(message, isError)
        Button(
            onClick = {
                val validationMessage = when {
                    !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Enter a valid email address."
                    password.length < 8 -> "Your password must be at least 8 characters."
                    password != confirmPassword -> "Your passwords do not match."
                    else -> answers.validationError()
                }
                localError = validationMessage
                if (validationMessage == null) onSubmit(email, password, answers)
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        ) { Text(if (busy) "Preparing secure signup…" else "Create account", fontWeight = FontWeight.SemiBold) }
        Text("OR", modifier = Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        OutlinedButton(onClick = onGoogleSignIn, enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Continue with Google")
        }
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Back", color = MaterialTheme.colorScheme.onBackground)
        }
    }
}

@Composable
private fun ChoiceField(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(value.ifBlank { "Choose an option" }, color = MaterialTheme.colorScheme.onBackground)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { onSelect(option); expanded = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConsentRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 12.sp)
    }
}

@Composable
private fun AuthMessage(message: String?, isError: Boolean) {
    if (!message.isNullOrBlank()) {
        Text(
            message,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            fontSize = 13.sp
        )
    }
}

@Composable
fun NativeSignedInScreen(email: String?, onSignOut: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MatchLogo(modifier = Modifier.fillMaxWidth(), height = 130.dp)
        Spacer(Modifier.height(16.dp))
        Text("You're signed in", color = MaterialTheme.colorScheme.onBackground, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(email.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        Text("Your secure account connection is active. Member discovery, profiles and chat are the next native modules.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onSignOut, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) {
            Text("Sign out")
        }
    }
}
