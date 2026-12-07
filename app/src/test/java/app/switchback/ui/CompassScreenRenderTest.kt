package app.switchback.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import androidx.compose.ui.test.assertIsDisplayed
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.drawToBitmap
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.AppScaffold
import app.switchback.ui.theme.SwitchbackTheme
import app.switchback.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Smoke test for the compass screen: it composes in both themes, the main controls work, and a
 * screenshot lands in app/build/screenshots for eyeballing against the prototype.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class CompassScreenRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clearSettings() {
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("switchback", Context.MODE_PRIVATE).edit().clear().putString("sharing", "ask").commit()
    }

    private fun render(dark: Boolean) {
        // The compass animates every frame, so Compose never idles on its own: drive the clock by hand.
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SwitchbackTheme(dark) { AppScaffold(if (dark) ThemeMode.Dark else ThemeMode.Light, dark) {} }
        }
    }

    private fun snap(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            // captureToImage waits for idle, which never comes while the compass animates; draw the view directly.
            rule.activity.window.decorView.drawToBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun lightTheme() {
        render(dark = false)
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithContentDescription("Compass dial").assertIsDisplayed()
        rule.onNodeWithText("Turn left 150° to 210°").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(3000)
        snap("compass-light")
    }

    @Test fun darkThemeLockedWithTrueNorth() {
        render(dark = true)
        rule.onNodeWithText("Lock heading").performClick()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("Unlock").assertIsDisplayed()
        rule.onNodeWithText("True").performClick()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("0.0° E").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(3000)
        snap("compass-dark-locked")
        // Robolectric can keep SharedPreferences between tests in one JVM; put the settings back.
        rule.onNodeWithText("Unlock").performClick()
        rule.onNodeWithText("Magnetic").performClick()
        rule.mainClock.advanceTimeBy(100)
    }

    @Test fun calibrationOverlay() {
        render(dark = false)
        rule.onNodeWithText("Compass seems off? Calibrate").performClick()
        rule.mainClock.advanceTimeBy(1500)
        snap("calibrate")
        rule.onNodeWithText("Skip").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Calibration complete").assertIsDisplayed()
    }
}
