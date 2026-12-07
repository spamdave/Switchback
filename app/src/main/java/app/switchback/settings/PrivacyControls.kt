package app.switchback.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette

/** The three sharing choices as radio cards. */
@Composable
fun SharingChoices(selected: Sharing, onSelect: (Sharing) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceCard("Share nothing", "Your hikes stay on this phone.", selected == Sharing.None) { onSelect(Sharing.None) }
        ChoiceCard("Share all hikes", "Every hike you save joins the community trail map.", selected == Sharing.All) { onSelect(Sharing.All) }
        ChoiceCard("Ask every time", "Choose for each hike when you save it.", selected == Sharing.Ask) { onSelect(Sharing.Ask) }
    }
}

@Composable
private fun ChoiceCard(title: String, body: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.surface)
            .border(if (on) 2.dp else 1.dp, if (on) p.accent else p.line, shape)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(20.dp).border(2.dp, if (on) p.accent else p.ink2, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(10.dp).background(p.accent, CircleShape))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = p.ink))
            Text(body, style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2))
        }
    }
}

/** A labelled on/off switch with an explanation underneath. */
@Composable
fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = p.ink))
            Text(body, style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2))
        }
        Switch(
            checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.accentInk, checkedTrackColor = p.accent,
                uncheckedThumbColor = p.ink2, uncheckedTrackColor = p.surface2, uncheckedBorderColor = p.line,
            ),
        )
    }
}

const val RESEARCH_TITLE = "Development research"
const val RESEARCH_BODY =
    "Send your full hikes (routes, times and stats) so the developer can review them to improve Switchback. Off unless you turn it on."
const val USAGE_TITLE = "Anonymous usage counts"
const val USAGE_BODY =
    "How many hikes and miles, and which features get used. No locations and nothing tied to you. On unless you turn it off."
const val COMMUNITY_EXPLAINER =
    "Shared hikes join a public community trail map, so everyone can find and follow trails. Your name isn't shown on it."
