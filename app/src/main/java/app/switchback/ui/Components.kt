package app.switchback.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette

/** The prototype's `.btn` and `.btn.primary`. */
@Composable
fun SbButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    minHeight: Dp = 44.dp,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .defaultMinSize(minHeight = minHeight)
            .alpha(if (enabled) 1f else .45f)
            .clip(shape)
            .background(if (primary) p.accent else p.surface)
            .border(BorderStroke(1.5.dp, if (primary) p.accent else p.line), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                letterSpacing = 0.34.sp, // .02em
                color = if (primary) p.accentInk else p.ink,
            ),
        )
    }
}


/** The prototype's `.seg` segmented control. */
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.sp,
    minHeight: Dp = 34.dp,
    hPad: Dp = 12.dp,
) {
    val p = LocalPalette.current
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(10.dp))
            .padding(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .defaultMinSize(minHeight = minHeight)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (on) p.ink else p.surface)
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .semantics { this.selected = on }
                    .padding(horizontal = hPad),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = TextStyle(
                        fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = fontSize,
                        color = if (on) p.bg else p.ink2,
                    ),
                )
            }
        }
    }
}

/** The prototype's underlined `.link` button. */
@Composable
fun SbLink(text: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        style = TextStyle(
            fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = p.ink2,
            textDecoration = TextDecoration.Underline,
        ),
    )
}

/** Small square +/- button (`.step`). */
@Composable
fun StepButton(label: String, description: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .defaultMinSize(32.dp, 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.ink))
    }
}

@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
