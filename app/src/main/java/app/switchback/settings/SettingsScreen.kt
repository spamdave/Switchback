package app.switchback.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.CloseButton
import app.switchback.ui.SbButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.switchback.ui.Note
import app.switchback.ui.SectionTitle
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette

/** Privacy and sharing settings. Account and data deletion join this screen with the server. */
@Composable
fun SettingsScreen(
    state: PrivacyState,
    sharedCount: Int,
    onSharing: (Sharing) -> Unit,
    onResearch: (Boolean) -> Unit,
    onUsage: (Boolean) -> Unit,
    onClose: () -> Unit,
    online: Boolean = false,
    onDeleteOnline: () -> Unit = {},
) {
    val p = LocalPalette.current
    var armed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", Modifier.weight(1f), style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = p.ink))
                CloseButton(onClose)
            }
            SectionTitle("Sharing", top = 16.dp)
            Text(COMMUNITY_EXPLAINER, Modifier.padding(bottom = 10.dp), style = TextStyle(fontFamily = Barlow, fontSize = 15.sp, color = p.ink2))
            SharingChoices(state.sharing, onSharing)
            Note(
                when (state.sharing) {
                    Sharing.All -> "All your hikes are shared, including ones saved before. $sharedCount shared now."
                    Sharing.None -> "None of your hikes are shared. Hikes you shared before are taken off the community map."
                    else -> "You choose when saving each hike, and can change it from the hike's details. $sharedCount shared now."
                },
                Modifier.padding(top = 8.dp),
            )
            SectionTitle("Help improve Switchback")
            ToggleRow(RESEARCH_TITLE, RESEARCH_BODY, state.research, onResearch)
            ToggleRow(USAGE_TITLE, USAGE_BODY, state.usageStats, onUsage)

            SectionTitle("Your online data")
            if (online) {
                Note(
                    "There's no sign-in: this phone gets an anonymous id the first time it shares or sends research. " +
                        "Deleting removes everything this phone has uploaded and turns sharing and research off. " +
                        "Your hikes on this phone aren't touched.",
                    Modifier.padding(bottom = 10.dp),
                )
                SbButton(
                    if (armed) "Tap again to delete everything online" else "Delete my online data",
                    { if (armed) { armed = false; onDeleteOnline() } else armed = true },
                    Modifier.fillMaxWidth(),
                )
            } else {
                Note("Online sharing isn't switched on in this version yet. Nothing leaves this phone.")
            }
        }
    }
}
