package app.switchback

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.switchback.settings.SettingsScreen
import app.switchback.settings.Sharing
import app.switchback.settings.WelcomeScreen
import kotlinx.coroutines.launch
import app.switchback.online.Sync
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.compass.CompassScreen
import app.switchback.map.HikeViewModel
import app.switchback.map.MapScreen
import app.switchback.profile.ProfileScreen
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import app.switchback.ui.SbIcons
import app.switchback.ui.ToastHost
import app.switchback.ui.ToastState
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette
import app.switchback.ui.theme.SwitchbackTheme
import app.switchback.ui.theme.ThemeMode
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        setContent {
            var mode by remember { mutableStateOf(ThemeMode.from(prefs.theme)) }
            // Auto re-checks the clock every minute, like the prototype.
            var tick by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
            val dark = remember(mode, tick) { mode.isDark() }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            SwitchbackTheme(dark) {
                AppScaffold(mode, dark, onThemeChange = { mode = it; prefs.theme = it.key })
            }
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Compass("Compass", SbIcons.TabCompass),
    Map("Map", SbIcons.TabMap),
    Profile("Profile", SbIcons.TabProfile),
}

@Composable
internal fun AppScaffold(mode: ThemeMode, dark: Boolean, onThemeChange: (ThemeMode) -> Unit) {
    val p = LocalPalette.current
    val toast = remember { ToastState() }
    var tab by rememberSaveable { mutableStateOf(Tab.Compass) }
    val hv: HikeViewModel = viewModel()
    val restored by hv.restored.collectAsState()
    // A hike left recording or unsaved when the app was killed picks up where it was.
    LaunchedEffect(restored) {
        if (!restored) return@LaunchedEffect
        hv.resumeIfRecording()
        if (hv.rec.value.exists) tab = Tab.Map
    }

    val app = LocalContext.current.applicationContext as SwitchbackApp
    val privacy by app.privacy.state.collectAsState()
    val trail by hv.trail.collectAsState()
    val scope = rememberCoroutineScope()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    fun chooseSharing(s: Sharing) {
        app.privacy.setSharing(s)
        scope.launch {
            when (s) {
                Sharing.All -> hv.repo.setAllShared(true)
                Sharing.None -> hv.repo.setAllShared(false)
                else -> Unit
            }
            Sync.request(app)
        }
    }
    fun chooseResearch(on: Boolean) {
        app.privacy.setResearch(on)
        Sync.request(app) // uploads while on; deletes research uploads after opting out
    }
    fun chooseUsage(on: Boolean) {
        app.privacy.setUsageStats(on)
        if (!on) app.usage.clear()
    }

    // First launch: choose sharing and research before anything else.
    if (privacy.sharing == Sharing.Unset) {
        WelcomeScreen { sharing, research, usage ->
            chooseResearch(research)
            chooseUsage(usage)
            chooseSharing(sharing)
        }
        return
    }

    BackHandler(enabled = showSettings) { showSettings = false }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(p.bg)) {
        // Header
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(SbIcons.Brand, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
            Text(
                "Switchback",
                Modifier.padding(start = 8.dp).weight(1f),
                style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 23.sp, color = p.ink),
            )
            Box(
                Modifier.padding(end = 8.dp).size(36.dp).clip(CircleShape).border(1.dp, p.line, CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Settings") { showSettings = true },
                contentAlignment = Alignment.Center,
            ) { Icon(SbIcons.Gear, contentDescription = "Settings", tint = p.ink, modifier = Modifier.size(18.dp)) }
            ThemeChip(mode, dark) {
                val next = mode.next()
                onThemeChange(next)
                toast.show(
                    when (next) {
                        ThemeMode.Auto -> "Auto: light in daylight, dark after sunset"
                        ThemeMode.Light -> "Light, easier to read in sun"
                        ThemeMode.Dark -> "Dark, easier on eyes and battery at night"
                    },
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                Tab.Compass -> CompassScreen(toast)
                Tab.Map -> MapScreen(toast)
                Tab.Profile -> ProfileScreen(hv.trail.collectAsState().value, onOpenHike = { id -> tab = Tab.Map; hv.openHike(id) }, onGoToMap = { tab = Tab.Map })
            }
            ToastHost(toast)
        }

        // Bottom tabs
        Row(
            Modifier.fillMaxWidth().background(p.surface).border(0.dp, p.line).navigationBarsPadding(),
        ) {
            Tab.entries.forEach { t ->
                val on = t == tab
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(role = Role.Tab) { tab = t }
                        .semantics { selected = on }
                        .padding(top = 7.dp, bottom = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(t.icon, contentDescription = null, tint = if (on) p.accent else p.ink2, modifier = Modifier.size(24.dp))
                    Text(
                        t.label,
                        style = TextStyle(
                            fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            letterSpacing = 0.28.sp, color = if (on) p.accent else p.ink2,
                        ),
                    )
                }
            }
        }
    }
    if (showSettings) {
        Box(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding()) {
            SettingsScreen(
                privacy, trail.hikes.count { it.shared },
                onSharing = ::chooseSharing,
                onResearch = ::chooseResearch,
                onUsage = ::chooseUsage,
                onClose = { showSettings = false },
                online = app.supabase.configured,
                onDeleteOnline = {
                    scope.launch {
                        val ok = runCatching { app.sync.deleteEverything() }.isSuccess
                        app.privacy.setSharing(Sharing.None)
                        app.privacy.setResearch(false)
                        toast.show(if (ok) "Your online data is deleted" else "Couldn’t reach the server. Try again when you’re online.")
                    }
                },
            )
        }
    }
    }
}

@Composable
private fun ThemeChip(mode: ThemeMode, dark: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(shape)
            .background(p.surface)
            .border(1.dp, p.line, shape)
            .clickable(role = Role.Button, onClickLabel = "Change light or dark theme", onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(if (dark) SbIcons.Moon else SbIcons.Sun, contentDescription = null, tint = p.ink, modifier = Modifier.size(16.dp))
        Text(
            when (mode) { ThemeMode.Auto -> "Auto"; ThemeMode.Light -> "Light"; ThemeMode.Dark -> "Dark" },
            style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = p.ink),
        )
    }
}
