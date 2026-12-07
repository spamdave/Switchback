package app.switchback.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.drawToBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.settings.PrivacyState
import app.switchback.settings.SettingsScreen
import app.switchback.settings.Sharing
import app.switchback.settings.WelcomeScreen
import app.switchback.ui.theme.SwitchbackTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class PrivacyScreensRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun snap(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.activity.window.decorView.drawToBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun welcomeNeedsASharingChoiceAndKeepsResearchOff() {
        var result: Triple<Sharing, Boolean, Boolean>? = null
        rule.setContent { SwitchbackTheme(false) { WelcomeScreen { s, r, u -> result = Triple(s, r, u) } } }
        rule.onNodeWithText("Choose how to share").assertIsNotEnabled()
        rule.onNodeWithText("Ask every time").performClick()
        rule.onNodeWithText("Continue").assertIsEnabled()
        snap("welcome")
        rule.onNodeWithText("Continue").performClick()
        assertEquals(Triple(Sharing.Ask, false, true), result)
    }

    @Test fun settingsShowsTheChoices() {
        rule.setContent {
            SwitchbackTheme(true) {
                SettingsScreen(PrivacyState(Sharing.All, research = true, usageStats = false), 3, {}, {}, {}, {})
            }
        }
        rule.onNodeWithText("All your hikes are shared", substring = true).assertIsDisplayed()
        snap("settings")
    }
}
