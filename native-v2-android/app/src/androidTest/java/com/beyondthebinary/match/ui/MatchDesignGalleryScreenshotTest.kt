package com.beyondthebinary.match.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class MatchDesignGalleryScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun captureDarkAndLightGalleryAt360dpAndLargeText() {
        val dark = mutableStateOf(true)
        compose.setContent { MatchTheme(darkTheme = dark.value) { MatchComponentGallery() } }
        compose.waitForIdle()
        save("dark-gallery.png")
        dark.value = false
        compose.waitForIdle()
        save("light-gallery.png")
    }

    @Test fun captureDarkAndLightDialog() {
        val dark = mutableStateOf(true)
        compose.setContent {
            MatchTheme(darkTheme = dark.value) {
                MatchDialog("Discard changes?", "Your unsaved changes will be lost.", "Discard", {}, {})
            }
        }
        compose.waitForIdle()
        save("dark-dialog.png")
        dark.value = false
        compose.waitForIdle()
        save("light-dialog.png")
    }

    @Test fun captureDarkAndLightBottomSheet() {
        val dark = mutableStateOf(true)
        compose.setContent {
            MatchTheme(darkTheme = dark.value) {
                MatchBottomSheet(onDismiss = {}) {
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.fillMaxWidth().padding(24.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                    ) {
                        SectionHeader("A little more detail", "This is the native bottom-sheet treatment.")
                        PrimaryButton("Done", {})
                    }
                }
            }
        }
        compose.waitForIdle()
        save("dark-bottom-sheet.png")
        dark.value = false
        compose.waitForIdle()
        save("light-bottom-sheet.png")
    }

    private fun save(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.getExternalFilesDir(null), "design-gallery")
        output.mkdirs()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(output, name)).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
