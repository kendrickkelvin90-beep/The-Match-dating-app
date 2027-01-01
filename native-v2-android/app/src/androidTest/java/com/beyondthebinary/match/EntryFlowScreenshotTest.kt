package com.beyondthebinary.match

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import com.beyondthebinary.match.discover.DiscoverSnapshot
import com.beyondthebinary.match.discover.NativeDiscoverScreen
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class EntryFlowScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun captureWelcomeAt360dp() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                com.beyondthebinary.match.ui.MatchTheme {
                    Box(Modifier.width(360.dp).height(800.dp).testTag("frame")) {
                        EntryWelcomeScreen(false, {}, {}, {})
                    }
                }
            }
        }
        compose.waitForIdle()
        save("welcome-360dp.png")
    }

    @Test fun captureSignInAt360dp() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                com.beyondthebinary.match.ui.MatchTheme {
                    Box(Modifier.width(360.dp).height(800.dp).testTag("frame")) {
                        EmailSignInScreen({}, {}, {}, {})
                    }
                }
            }
        }
        compose.waitForIdle()
        save("sign-in-360dp.png")
    }

    @Test fun captureAllFiveSignupStepsAt360dp() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                com.beyondthebinary.match.ui.MatchTheme {
                    Box(Modifier.width(360.dp).height(800.dp).testTag("frame")) {
                        SignupFlow({}, { _, _ -> })
                    }
                }
            }
        }
        compose.waitForIdle()
        save("signup-step-1-birthday-360dp.png")
        compose.onNodeWithText("Birthday (YYYY-MM-DD)").performTextInput("2000-09-19")
        compose.onNodeWithText("Continue", substring = true).performClick()
        compose.waitForIdle()
        save("signup-step-2-interests-360dp.png")
        compose.onNodeWithText("Man").performClick()
        compose.onNodeWithText("Men").performClick()
        compose.onNodeWithText("Straight / heterosexual").performClick()
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("signup-step-3-name-city-360dp.png")
        compose.onNodeWithText("Display name").performTextInput("Kelvin")
        compose.onNodeWithText("City").performTextInput("Lagos")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("signup-step-4-email-password-360dp.png")
        compose.onNodeWithText("Email address").performTextInput("preview@example.com")
        compose.onNodeWithText("Password (8+ characters)").performTextInput("PreviewPass123")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("signup-step-5-safety-consent-360dp.png")
    }


    @Test fun captureGroupAAt360dpFontScale130() {
        fun setScreen(content: @androidx.compose.runtime.Composable () -> Unit) {
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                    com.beyondthebinary.match.ui.MatchTheme {
                        Box(Modifier.width(360.dp).height(800.dp).testTag("frame")) { content() }
                    }
                }
            }
            compose.waitForIdle()
        }
        setScreen { EntryWelcomeScreen(false, {}, {}, {}) }
        save("group-a-start-your-story-360dp-font-1.3x.png")
        setScreen { EntryOnboardingScreen({}, {}) }
        save("group-a-onboarding-360dp-font-1.3x.png")
        setScreen { EmailSignInScreen({}, {}, {}, {}) }
        save("group-a-sign-in-360dp-font-1.3x.png")
        setScreen { ForgotPasswordScreen({}, {}) }
        save("group-a-forgot-password-360dp-font-1.3x.png")
    }

    @Test fun captureGroupBAt360dpFontScale130() {
        fun setScreen(content: @androidx.compose.runtime.Composable () -> Unit) {
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                    com.beyondthebinary.match.ui.MatchTheme {
                        Box(Modifier.width(360.dp).height(800.dp).testTag("frame")) { content() }
                    }
                }
            }
            compose.waitForIdle()
        }
        setScreen { SignupFlow({}, { _, _ -> }) }
        save("group-b-step-1-birthday-360dp-font-1.3x.png")
        compose.onNodeWithText("Birthday (YYYY-MM-DD)").performTextInput("2000-09-19")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("group-b-step-2-identity-preferences-360dp-font-1.3x.png")
        compose.onNodeWithText("Man").performClick()
        compose.onNodeWithText("Men").performClick()
        compose.onNodeWithText("Straight / heterosexual").performClick()
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("group-b-step-3-name-city-360dp-font-1.3x.png")
        compose.onNodeWithText("Display name").performTextInput("Preview Member")
        compose.onNodeWithText("City").performTextInput("Lagos")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("group-b-step-4-email-password-360dp-font-1.3x.png")
        compose.onNodeWithText("Email address").performTextInput("preview@example.com")
        compose.onNodeWithText("Password (8+ characters)").performTextInput("PreviewPass123")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        save("group-b-step-5-four-consents-360dp-font-1.3x.png")
        setScreen { EmailConfirmationScreen("preview@example.com", true, {}, {}) }
        save("group-b-check-your-email-360dp-font-1.3x.png")
    }

    @Test fun captureGroupCDiscoverAndBottomNavigationAt360dpFontScale130() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                com.beyondthebinary.match.ui.MatchTheme {
                    Box(Modifier.width(360.dp).height(800.dp).testTag("frame")) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                NativeDiscoverScreen(
                                    onProfile = {},
                                    previewSnapshot = DiscoverSnapshot(
                                        people = emptyList(),
                                        stories = emptyList(),
                                        isPremium = false,
                                        canRewind = false,
                                        hasSuperLike = false,
                                        likesCount = 0,
                                        eventsCount = 0,
                                        distance = 50,
                                        minAge = 18,
                                        maxAge = 79,
                                        preferences = JSONObject()
                                    )
                                )
                            }
                            MatchBottomNavigation("discover") {}
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        save("group-c-discover-bottom-navigation-360dp-font-1.3x.png")
    }

    private fun save(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.getExternalFilesDir(null), "entry-flow-tests")
        output.mkdirs()
        val bitmap = compose.onNodeWithTag("frame").captureToImage().asAndroidBitmap()
        FileOutputStream(File(output, name)).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}