package app.switchback.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette

/** The prototype's bottom `.sheet`: rounded top, scrolls, at most [maxHeight] tall. */
@Composable
fun BottomSheet(maxHeight: Dp, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .shadow(12.dp, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(p.surface, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 18.dp),
        content = content,
    )
}

/** Title row with an optional close button (`.sh-head`). */
@Composable
fun SheetHead(title: String, onClose: (() -> Unit)?) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            title, Modifier.weight(1f),
            style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 27.sp, color = p.ink),
        )
        if (onClose != null) CloseButton(onClose)
    }
}

@Composable
fun CloseButton(onClose: () -> Unit, size: Dp = 36.dp) {
    val p = LocalPalette.current
    Box(
        Modifier.size(size).clip(CircleShape).border(1.dp, p.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" },
        contentAlignment = Alignment.Center,
    ) { Text("✕", style = TextStyle(fontSize = 16.sp, color = p.ink)) }
}

@Composable
fun Sub(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(text, modifier.padding(top = 4.dp, bottom = 12.dp), style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2))
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(text, modifier, style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2))
}

@Composable
fun SectionTitle(text: String, size: Int = 23, top: Dp = 24.dp, color: Color? = null) {
    val p = LocalPalette.current
    Text(
        text, Modifier.padding(top = top, bottom = 8.dp),
        style = TextStyle(fontFamily = BarlowCondensed, fontWeight = if (size >= 20) FontWeight.Bold else FontWeight.SemiBold, fontSize = size.sp, color = color ?: p.ink),
    )
}

/** Two- or three-column label/value grid with a rule on the left (`.stats`). */
@Composable
fun StatsGrid(items: List<Pair<String, String>>, columns: Int = 2, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { (k, v) ->
                    Row(Modifier.weight(1f)) {
                        Box(Modifier.width(3.dp).height(44.dp).background(p.line))
                        Column(Modifier.padding(start = 9.dp)) {
                            Text(k, style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(v, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = p.ink, fontFeatureSettings = "tnum"))
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Colored dot and label (`.pill`). */
@Composable
fun Pill(color: Color, label: String) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(label, style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.ink2), maxLines = 1)
    }
}

/** Labelled single- or multi-line text input (`.fld`). */
@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, placeholder: String, maxLength: Int, lines: Int = 1) {
    val p = LocalPalette.current
    Column(Modifier.padding(bottom = 10.dp)) {
        Text(label, style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
        BasicTextField(
            value, { if (it.length <= maxLength) onChange(if (lines == 1) it.replace("\n", "") else it) },
            Modifier.padding(top = 4.dp).fillMaxWidth()
                .background(p.bg, RoundedCornerShape(10.dp)).border(1.5.dp, p.line, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            textStyle = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = p.ink),
            singleLine = lines == 1,
            minLines = lines,
            cursorBrush = SolidColor(p.accent),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2.copy(alpha = .7f)))
                    inner()
                }
            },
        )
    }
}

/** Direction arrow pointing [deg] clockwise from up (`arrowSvg`). */
@Composable
fun DirectionArrow(deg: Double, color: Color) {
    Icon(SbIcons.Arrow, null, tint = color, modifier = Modifier.size(26.dp).rotate(deg.toFloat()))
}

/** A row in the junction card or planner (`.br`). */
@Composable
fun BranchRowView(
    arrowDeg: Double,
    title: String,
    detail: String,
    right: String,
    pill: (@Composable () -> Unit)?,
    lead: Boolean = false,
    onClick: (() -> Unit)?,
) {
    val p = LocalPalette.current
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        Row(
            Modifier.fillMaxWidth()
                .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
                .padding(horizontal = 4.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DirectionArrow(arrowDeg, if (lead) app.switchback.ui.theme.Palette.Unexplored else p.accent)
            Column(Modifier.weight(1f)) {
                Text(title, style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = if (lead) p.ink2 else p.ink))
                Text(detail, style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(right, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = p.ink, fontFeatureSettings = "tnum"))
                pill?.invoke()
            }
        }
    }
}
