package com.beyondthebinary.match.auth

/**
 * Native representation of the registration_answers metadata currently submitted
 * by the existing web signup flow. Keep keys and accepted values in sync with
 * index.html's onboardingQuestions; do not infer or preselect sensitive answers.
 */
data class RegistrationAnswers(
    val ageConfirmed: String = "",
    val safetyCommitment: String = "",
    val termsAccepted: String = "",
    val privacyAcknowledged: String = "",
    val sensitiveDataConsent: String = "",
    val genderIdentity: String = "",
    val interestedIn: String = "",
    val sexualOrientation: String = "",
    val relationshipGoal: String = "",
    val phoneNumber: String = "",
    val recoveryEmail: String = ""
) {
    fun validationError(): String? {
        if (ageConfirmed != "yes") return "The Match is only available to adults aged 18 and above."
        if (safetyCommitment != "yes") return "You must agree to respect consent, boundaries and other members."
        if (termsAccepted != "yes" || privacyAcknowledged != "yes" || sensitiveDataConsent != "yes") {
            return "Please review and accept each required Terms and Privacy consent."
        }
        if (genderIdentity !in GENDER_IDENTITIES) return "Please complete your gender identity selection."
        if (interestedIn !in DATING_INTERESTS) return "Please choose who you are interested in dating."
        if (sexualOrientation !in SEXUAL_ORIENTATIONS) return "Please complete your private orientation selection."
        if (relationshipGoal !in RELATIONSHIP_GOALS) return "Please choose the kind of connection you are looking for."
        if (!PHONE_REGEX.matches(phoneNumber.trim())) return "Enter a valid phone number with your country code."
        if (recoveryEmail.isNotBlank() && !EMAIL_REGEX.matches(recoveryEmail.trim())) {
            return "Enter a valid recovery email address or leave it blank."
        }
        return null
    }

    /** Exact metadata keys expected by the current Supabase signup contract. */
    fun toMetadata(): Map<String, String> = buildMap {
        put("age_confirmed", ageConfirmed)
        put("safety_commitment", safetyCommitment)
        put("terms_accepted", termsAccepted)
        put("privacy_acknowledged", privacyAcknowledged)
        put("sensitive_data_consent", sensitiveDataConsent)
        put("gender_identity", genderIdentity)
        put("interested_in", interestedIn)
        put("sexual_orientation", sexualOrientation)
        put("relationship_goal", relationshipGoal)
        put("phone_number", phoneNumber.trim())
        if (recoveryEmail.isNotBlank()) put("recovery_email", recoveryEmail.trim())
    }

    companion object {
        val GENDER_IDENTITIES = setOf(
            "Man", "Woman", "Non-binary", "Trans man", "Trans woman",
            "Genderqueer", "Prefer to self-describe", "Prefer not to say"
        )
        val DATING_INTERESTS = setOf(
            "Men", "Women", "Men and women", "All genders",
            "Non-binary people", "Not sure yet"
        )
        val SEXUAL_ORIENTATIONS = setOf(
            "Straight / heterosexual", "Gay", "Lesbian", "Bisexual",
            "Pansexual", "Queer", "Asexual", "Questioning",
            "Another orientation", "Prefer not to say"
        )
        val RELATIONSHIP_GOALS = setOf(
            "A relationship", "Dating", "Friendship",
            "Something casual", "Still figuring it out"
        )
        private val PHONE_REGEX = Regex("^\\+[1-9][0-9]{7,14}$")
        private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
