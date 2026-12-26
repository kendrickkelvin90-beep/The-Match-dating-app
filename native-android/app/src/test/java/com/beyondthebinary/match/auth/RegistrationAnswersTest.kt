package com.beyondthebinary.match.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistrationAnswersTest {
    private fun validAnswers() = RegistrationAnswers(
        ageConfirmed = "yes",
        safetyCommitment = "yes",
        termsAccepted = "yes",
        privacyAcknowledged = "yes",
        sensitiveDataConsent = "yes",
        genderIdentity = "Man",
        interestedIn = "Women",
        sexualOrientation = "Straight / heterosexual",
        relationshipGoal = "A relationship",
        phoneNumber = "+2348012345678"
    )

    @Test
    fun validRequiredAnswersPassAndRecoveryEmailMayBeBlank() {
        assertNull(validAnswers().validationError())
    }

    @Test
    fun underageRegistrationIsRejected() {
        assertTrue(validAnswers().copy(ageConfirmed = "no").validationError()!!.contains("18"))
    }

    @Test
    fun eachLegalConsentIsRequired() {
        assertTrue(validAnswers().copy(sensitiveDataConsent = "no").validationError()!!.contains("consent"))
    }

    @Test
    fun orientationIsRequiredButPreferNotToSayIsAllowed() {
        assertTrue(validAnswers().copy(sexualOrientation = "").validationError() != null)
        assertNull(validAnswers().copy(sexualOrientation = "Prefer not to say").validationError())
    }

    @Test
    fun signupMetadataUsesExistingWebKeys() {
        val metadata = validAnswers().toMetadata()
        assertEquals(
            setOf(
                "age_confirmed", "safety_commitment", "terms_accepted",
                "privacy_acknowledged", "sensitive_data_consent", "gender_identity",
                "interested_in", "sexual_orientation", "relationship_goal",
                "phone_number", "recovery_email"
            ),
            metadata.keys
        )
        assertEquals("Man", metadata["gender_identity"])
        assertEquals("Women", metadata["interested_in"])
    }
}
