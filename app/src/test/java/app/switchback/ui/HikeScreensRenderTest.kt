package app.switchback.ui

import android.content.Context
import android.graphics.Bitmap
import android.location.Location
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.SwitchbackApp
import app.switchback.data.NewHike
import app.switchback.engine.track.Track
import app.switchback.settings.Sharing
import app.switchback.engine.trailnet.TrailNetwork
import app.switchback.map.AheadCard
import app.switchback.map.HikeViewModel
import app.switchback.map.IdlePanel
import app.switchback.map.Live
import app.switchback.map.PlannerSheet
import app.switchback.map.RecordingPanel
import app.switchback.map.Review
import app.switchback.map.ReviewSheet
import app.switchback.map.Route
import app.switchback.profile.ProfileScreen
import app.switchback.ui.theme.LocalPalette
import app.switchback.ui.theme.SwitchbackTheme
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Records simulated hikes through the real recorder and repository, then renders the screens built on
 * them. Screenshots land in app/build/screenshots.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class HikeScreensRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<SwitchbackApp>()

    @Before fun clear() {
        app.getSharedPreferences("switchback", Context.MODE_PRIVATE).edit().clear().commit()
        java.util.concurrent.Executors.newSingleThreadExecutor().submit { app.database.clearAllTables() }.get()
    }

    private fun snap(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.activity.window.decorView.drawToBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Walk a path through (east m, north m) waypoints at 1.2 m/s, climbing [climbPerM] metres per metre. */
    private fun record(t0: Long, vararg wps: Pair<Double, Double>, climbPerM: Double = 0.05) = runBlocking {
        val r = app.recorder
        r.start()
        var t = 0
        var walked = 0.0
        val mPerLon = Math.cos(Math.toRadians(45.0)) * 111320
        for (k in 1 until wps.size) {
            val (ax, ay) = wps[k - 1]
            val (bx, by) = wps[k]
            val len = Math.hypot(bx - ax, by - ay)
            val steps = (len / 1.2).toInt()
            for (s in 0 until steps) {
                val f = s / steps.toDouble()
                r.onFix(Location("gps").apply {
                    latitude = 45.0 + (ay + (by - ay) * f) / 110540
                    longitude = -122.0 + (ax + (bx - ax) * f) / mPerLon
                    accuracy = 4f
                    altitude = 300 + (walked + f * len) * climbPerM
                    time = t0 + t++ * 1000L
                })
            }
            walked += len
        }
        assertTrue(r.stop())
        val s = r.state.value
        app.repository.save(
            NewHike("", "", s.t0!!, s.hasAlt, s.points, 0, s.points.size - 1, emptyList(), emptyList()),
        )
        r.saved()
        r.flush()
    }

    @Test fun profileAfterTwoHikes() {
        val day = 86_400_000L
        val start = System.currentTimeMillis() - 3 * day
        record(start, 0.0 to 0.0, 800.0 to 0.0, 800.0 to 600.0)
        record(start + day, 0.0 to 0.0, 400.0 to 0.0, 400.0 to -500.0)
        val trail = runBlocking { withTimeout(10_000) { app.repository.state.first { it.hikes.size == 2 && it.net.edges.isNotEmpty() } } }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SwitchbackTheme(false) {
                Box(Modifier.fillMaxSize().background(LocalPalette.current.bg)) { ProfileScreen(trail, onOpenHike = {}, onGoToMap = {}) }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("miles hiked").assertIsDisplayed()
        rule.onNodeWithText("2 hikes since", substring = true).assertIsDisplayed()
        snap("profile")
    }

    @Test fun panelsAndSheets() {
        val day = 86_400_000L
        val start = System.currentTimeMillis() - 2 * day
        record(start, 0.0 to 0.0, 800.0 to 0.0)
        record(start + day, 0.0 to 0.0, 400.0 to 0.0, 400.0 to -500.0)
        val trail = runBlocking { withTimeout(10_000) { app.repository.state.first { it.hikes.size == 2 && it.net.nodes.any { n -> it.net.degree(n) >= 3 } } } }
        val net = trail.net
        val junction = net.nodes.first { net.degree(it) >= 3 }
        val pts = trail.xy(trail.hikes.last().id)!!.pts
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SwitchbackTheme(false) {
                val p = LocalPalette.current
                Box(Modifier.fillMaxSize().background(p.mapBg)) {
                    Column(Modifier.align(Alignment.TopCenter)) {
                        AheadCard(net, junction, 0.0, 400.dp, {}, {}, Modifier)
                        RecordingPanel(Live("1:02:03", "2.41", "2.6", "1,234"), bushwhack = true, {}, {}, {}, {})
                        IdlePanel {}
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Start hike").assertIsDisplayed()
        rule.onNodeWithText(net.nodeName(junction)).assertIsDisplayed()
        snap("panels")
    }

    @Test fun reviewAndPlanner() {
        val day = 86_400_000L
        val start = System.currentTimeMillis() - 2 * day
        record(start, 0.0 to 0.0, 800.0 to 0.0)
        record(start + day, 0.0 to 0.0, 400.0 to 0.0, 400.0 to -500.0)
        val trail = runBlocking { withTimeout(10_000) { app.repository.state.first { it.hikes.size == 2 && it.net.nodes.any { n -> it.net.degree(n) >= 3 } } } }
        val net = trail.net
        val junction = net.nodes.first { net.degree(it) >= 3 }
        val br = net.branches(junction).first()
        val route = Route(junction, emptyList()).plus(TrailNetwork.Leg(br.e, junction, br.to, br.up, br.down))
        val pts = trail.xy(trail.hikes.first().id)!!.pts
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SwitchbackTheme(false) {
                val p = LocalPalette.current
                Box(Modifier.fillMaxSize().background(p.mapBg)) {
                    Column(Modifier.align(Alignment.BottomCenter)) {
                        PlannerSheet(net, route, null, null, trail.hikes, 330.dp, {}, {}, {}, {})
                        ReviewSheet(
                            pts, Review(0, pts.size - 1, Track.detectDrive(pts)), System.currentTimeMillis(), 1, 0, true, 420.dp,
                            elevStep = 4.0, sharing = Sharing.Ask,
                            onTrim = { _, _ -> }, onTrimDrive = {}, onDiscard = {}, onSave = { _, _, _, _ -> },
                        )
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Your route").assertIsDisplayed()
        rule.onNodeWithText("Hike finished").assertIsDisplayed()
        snap("review-planner")
    }
}
