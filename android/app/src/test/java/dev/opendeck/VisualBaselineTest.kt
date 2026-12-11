package dev.opendeck

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class VisualBaselineTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<DeckActivity>()

    private fun saveScreenshot(bitmap: Bitmap, fileName: String) {
        val localDir = File("build/outputs/screenshots/${this::class.java.simpleName}")
        if (!localDir.exists()) {
            localDir.mkdirs()
        }
        val file = File(localDir, "$fileName.png")
        try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            println("SCREENSHOT_SAVED: ${file.absolutePath}")
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    private fun captureView(view: android.view.View): Bitmap {
        val width = if (view.width > 0) view.width else 1080
        val height = if (view.height > 0) view.height else 2400
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLACK)
        view.draw(canvas)
        return bitmap
    }

    @Test
    fun testDeckActivity_01_initial() {
        ShadowLooper.idleMainLooper()
        val root = composeTestRule.activity.window.decorView.rootView
        saveScreenshot(captureView(root), "testDeckActivity_01_initial")
    }

    @Test
    fun testDeckActivity_02_metricsDialog() {
        composeTestRule.onNodeWithText("METRICS", ignoreCase = true).performClick()
        ShadowLooper.idleMainLooper()
        val root = composeTestRule.activity.window.decorView.rootView
        saveScreenshot(captureView(root), "testDeckActivity_02_metricsDialog")
    }

    @Test
    fun testDeckActivity_03_settingsDialog() {
        composeTestRule.onNodeWithText("SETTINGS", ignoreCase = true).performClick()
        ShadowLooper.idleMainLooper()
        val root = composeTestRule.activity.window.decorView.rootView
        saveScreenshot(captureView(root), "testDeckActivity_03_settingsDialog")
    }
}
