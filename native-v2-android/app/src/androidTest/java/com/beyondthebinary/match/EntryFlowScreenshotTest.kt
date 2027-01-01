package com.beyondthebinary.match

import com.beyondthebinary.match.ui.MatchTheme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class EntryFlowScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun captureAllOnboardingPagesAt360dpAndFontScale130() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1.3f)) {
                MatchTheme {
                    Box(Modifier.width(360.dp).height(800.dp).testTag("entry-frame")) {
                        EntryOnboardingScreen(onFinish = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        save("entry-onboarding-1-360dp-font130.png")
        compose.onNodeWithText("Continue", substring = true).performClick()
        compose.waitForIdle()
        save("entry-onboarding-2-360dp-font130.png")
        compose.onNodeWithText("Continue", substring = true).performClick()
        compose.waitForIdle()
        save("entry-onboarding-3-360dp-font130.png")
        compose.onNodeWithText("Continue", substring = true).performClick()
        compose.waitForIdle()
        save("entry-start-story-360dp-font130.png")
    }

    private fun save(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.getExternalFilesDir(null), "entry-flow-tests")
        output.mkdirs()
        val bitmap = compose.onNodeWithTag("entry-frame").captureToImage().asAndroidBitmap()
        FileOutputStream(File(output, name)).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
