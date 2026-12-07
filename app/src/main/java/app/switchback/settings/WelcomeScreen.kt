package app.switchback.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.SbButton
import app.switchback.ui.SectionTitle
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette

/** First launch: how hikes are shared, and whether to help with research. */
@Composable
fun WelcomeScreen(onDone: (Sharing, research: Boolean, usage: Boolean) -> Unit) {
    val p = LocalPalette.current
    var sharing by rememberSaveable { mutableStateOf(Sharing.Unset) }
    var research by rememberSaveable { mutableStateOf(false) }
    var usage by rememberSaveable { mutableStateOf(true) }
    Column(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp)) {
            Text("Your hikes, your call", style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = p.ink))
            Text(COMMUNITY_EXPLAINER, Modifier.padding(top = 6.dp, bottom = 14.dp), style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2))
            SharingChoices(sharing) { sharing = it }
            SectionTitle("Help improve Switchback")
            ToggleRow(RESEARCH_TITLE, RESEARCH_BODY, research) { research = it }
            ToggleRow(USAGE_TITLE, USAGE_BODY, usage) { usage = it }
            Text(
                "You can change any of this later in Settings.",
                Modifier.padding(top = 10.dp, bottom = 16.dp),
                style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2),
            )
            SbButton(
                if (sharing == Sharing.Unset) "Choose how to share" else "Continue",
                { onDone(sharing, research, usage) },
                Modifier.fillMaxWidth(), primary = true, enabled = sharing != Sharing.Unset, minHeight = 54.dp,
            )
        }
    }
}
