package com.beyondthebinary.match.ui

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
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.getExternalFilesDir(null), "design-gallery")
        output.mkdirs()

        compose.setContent { MatchTheme(darkTheme = true) { MatchComponentGallery() } }
        compose.waitForIdle()
        save(compose.onRoot().captureToImage().asAndroidBitmap(), File(output, "dark-gallery.png"))

        compose.setContent { MatchTheme(darkTheme = false) { MatchComponentGallery() } }
        compose.waitForIdle()
        save(compose.onRoot().captureToImage().asAndroidBitmap(), File(output, "light-gallery.png"))
    }

    private fun save(bitmap: android.graphics.Bitmap, file: File) {
        FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
