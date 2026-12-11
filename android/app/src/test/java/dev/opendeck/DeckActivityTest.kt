package dev.opendeck

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class DeckActivityTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<DeckActivity>()

    @Test
    fun verifyDeckActivityRendersStatusAndButtons() {
        composeTestRule.onNodeWithText("Open Settings to pair").assertIsDisplayed()
        composeTestRule.onNodeWithText("METRICS", ignoreCase = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("SETTINGS", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun verifyMetricsDialogOpensOnClick() {
        composeTestRule.onNodeWithText("METRICS", ignoreCase = true).performClick()
        val latestDialog = ShadowAlertDialog.getLatestDialog()
        assertNotNull("Metrics dialog should be displayed", latestDialog)
    }

    @Test
    fun verifySettingsDialogOpensOnClick() {
        composeTestRule.onNodeWithText("SETTINGS", ignoreCase = true).performClick()
        composeTestRule.onNodeWithText("Certificate SHA-256 (hex)").assertIsDisplayed()
    }
}
