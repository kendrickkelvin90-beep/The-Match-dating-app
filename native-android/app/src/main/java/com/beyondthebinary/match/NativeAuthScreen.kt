package com.beyondthebinary.match

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.beyondthebinary.match.auth.RegistrationAnswers

private val NativeMatchGold = Color(0xFFD5B36A)
private val NativeMatchCream = Color(0xFFF5F0E8)
private val NativeMatchMuted = Color(0xFFAAA2A8)

@Composable
internal fun NativeAuthScreen(
    status: String?,
    statusIsError: Boolean,
    busy: Boolean,
    onSubmit: (String, String, Boolean, RegistrationAnswers) -> Unit,
    onForgotPassword: () -> Unit,
    onBack: () -> Unit
) {
    var isSignup by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmation by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf(false) }
    var safety by rememberSaveable { mutableStateOf(false) }
    var terms by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var sensitive by rememberSaveable { mutableStateOf(false) }
    var gender by rememberSaveable { mutableStateOf("") }
    var interestedIn by rememberSaveable { mutableStateOf("") }
    var orientation by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var recoveryEmail by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val answers = RegistrationAnswers(
        ageConfirmed = if (age) "yes" else "no",
        safetyCommitment = if (safety) "yes" else "no",
        termsAccepted = if (terms) "yes" else "no",
        privacyAcknowledged = if (privacy) "yes" else "no",
        sensitiveDataConsent = if (sensitive) "yes" else "no",
        genderIdentity = gender,
        interestedIn = interestedIn,
        sexualOrientation = orientation,
        relationshipGoal = goal,
        phoneNumber = phone,
        recoveryEmail = recoveryEmail
    )

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("THE MATCH", color = NativeMatchGold, fontWeight = FontWeight.Bold)
        Text(
            if (isSignup) "Create your account" else "Welcome back",
            color = NativeMatchCream,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            if (isSignup) "Create your account and complete the required private setup." else "Sign in with the email address and password for your account.",
            color = NativeMatchMuted
        )
        OutlinedTextField(
            value = email, onValueChange = { email = it; localError = null },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Email address") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it; localError = null },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Password (at least 8 characters)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation()
        )
        if (isSignup) {
            OutlinedTextField(
                value = confirmation, onValueChange = { confirmation = it; localError = null },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Confirm password") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation()
            )
            Text("Quick account setup", color = NativeMatchGold, fontWeight = FontWeight.SemiBold)
            ConsentRow("I confirm that I am 18 years old or older.", age) { age = it }
            ConsentRow("I agree to respect consent, boundaries, privacy and other members.", safety) { safety = it }
            ConsentRow("I agree to the Terms of Service and Community Guidelines.", terms) { terms = it }
            ConsentRow("I have read and understood the Privacy Policy.", privacy) { privacy = it }
            ConsentRow("I explicitly consent to the use of sensitive information I choose to provide, including sexual orientation, as explained in the Privacy Policy.", sensitive) { sensitive = it }

            OptionPicker("Gender identity", gender, RegistrationAnswers.GENDER_IDENTITIES.toList()) { gender = it }
            OptionPicker("Who are you interested in dating?", interestedIn, RegistrationAnswers.DATING_INTERESTS.toList()) { interestedIn = it }
            OptionPicker("Sexual orientation (private)", orientation, RegistrationAnswers.SEXUAL_ORIENTATIONS.toList()) { orientation = it }
            OptionPicker("What kind of connection are you looking for?", goal, RegistrationAnswers.RELATIONSHIP_GOALS.toList()) { goal = it }
            OutlinedTextField(
                value = phone, onValueChange = { phone = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Phone number with country code (e.g. +234...)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
            )
            OutlinedTextField(
                value = recoveryEmail, onValueChange = { recoveryEmail = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Recovery email (optional)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            Text(
                "Your orientation is private and is not inferred from your gender or dating preferences.",
                color = NativeMatchMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        val validationMessage = localError ?: if (isSignup) answers.validationError() else null
        if (!validationMessage.isNullOrBlank()) {
            Text(validationMessage, color = MaterialTheme.colorScheme.error)
        }
        if (!status.isNullOrBlank()) {
            Text(status, color = if (statusIsError) MaterialTheme.colorScheme.error else NativeMatchGold)
        }
        Button(
            onClick = {
                localError = when {
                    !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "Enter a valid email address."
                    password.length < 8 -> "Your password must contain at least 8 characters."
                    isSignup && password != confirmation -> "Your passwords do not match."
                    isSignup -> answers.validationError()
                    else -> null
                }
                if (localError == null) onSubmit(email.trim(), password, isSignup, answers)
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Please wait…" else if (isSignup) "Create account" else "Log in")
        }
        if (!isSignup) {
            TextButton(onClick = onForgotPassword, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Forgot password?", color = NativeMatchGold)
            }
        }
        TextButton(
            onClick = { isSignup = !isSignup; localError = null },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(if (isSignup) "Already registered? Log in" else "New here? Create an account", color = NativeMatchCream)
        }
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Back", color = NativeMatchMuted)
        }
    }
}

@Composable
private fun ConsentRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, color = NativeMatchCream, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OptionPicker(
    label: String,
    selected: String,
    options: List<String>,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, color = NativeMatchMuted, style = MaterialTheme.typography.labelMedium)
        androidx.compose.foundation.layout.Box {
            OutlinedTextField(
                value = selected,
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Choose one") },
                trailingIcon = {
                    TextButton(onClick = { expanded = true }) { Text("Select") }
                }
            )
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.fillMaxWidth().height(58.dp)
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) {
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        options.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = { onSelected(option); expanded = false }
                            )
                        }
                    }
                }
            }
        }
    }
}
