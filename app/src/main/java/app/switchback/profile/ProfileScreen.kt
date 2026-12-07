package app.switchback.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.data.Hike
import app.switchback.engine.Units
import app.switchback.data.TrailState
import app.switchback.map.fmtDate
import app.switchback.ui.SbButton
import app.switchback.ui.SectionTitle
import app.switchback.ui.StatsGrid
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val WEEK_MS = 7 * 86_400_000L

/** Totals, trail map, last 8 weeks, records and the hike list (`renderProfile`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(trail: TrailState, onOpenHike: (Long) -> Unit, onGoToMap: () -> Unit) {
    val p = LocalPalette.current
    val hikes = trail.hikes
    val net = trail.net
    val n = hikes.size
    val dist = hikes.sumOf { it.stats.dist }
    val moving = hikes.sumOf { it.stats.moving }
    val total = hikes.sumOf { it.stats.total }
    val gain = hikes.sumOf { it.stats.gain }
    val bw = hikes.sumOf { it.stats.bw }
    val marks = hikes.sumOf { it.marks.size }
    val stubs = hikes.sumOf { it.stubs.size }
    val now = Calendar.getInstance()
    val monthStart = (now.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1); startOfDay() }.timeInMillis
    val yearStart = (now.clone() as Calendar).apply { set(Calendar.DAY_OF_YEAR, 1); startOfDay() }.timeInMillis
    fun distSince(t: Long) = hikes.filter { it.date >= t }.sumOf { it.stats.dist }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp)) {
            // Hero
            Column(Modifier.padding(top = 4.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "%.1f".format(dist * Units.M2MI),
                        style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 80.sp, lineHeight = 76.sp, color = p.ink, fontFeatureSettings = "tnum"),
                    )
                    Text(
                        "miles hiked", Modifier.padding(bottom = 10.dp),
                        style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = p.ink2),
                    )
                }
                val first = hikes.minOfOrNull { it.date }
                Text(
                    if (first != null) "$n hike${if (n == 1) "" else "s"} since ${SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date(first))}"
                    else "Your totals start with your first recorded hike.",
                    Modifier.padding(top = 6.dp),
                    style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            Box(Modifier.height(16.dp))
            StatsGrid(
                listOf(
                    "Hikes" to "$n",
                    "Average distance" to if (n > 0) Units.distance(dist / n) else "—",
                    "Average time" to if (n > 0) Units.duration(total / n) else "—",
                    "Time moving" to Units.duration(moving),
                    "Elevation gained" to Units.feet(gain),
                    "Average climb" to if (n > 0) Units.feet(gain / n) else "—",
                    "Moving speed" to if (moving > 0) Units.mph(dist / moving) else "—",
                    "This month" to Units.distance(distSince(monthStart)),
                    "This year" to Units.distance(distSince(yearStart)),
                    "Bushwhacked" to Units.distance(bw),
                    "Intersections marked" to "$marks",
                    "Trails stubbed" to "$stubs",
                ),
            )

            // Only trails you've walked yourself count here, not community trails on the map.
            val own = net.edges.filter(trail::isMine)
            val ownNodes = net.nodes.filter { n -> own.any { it.a === n || it.b === n } || n.marked }
            SectionTitle("Trail map")
            StatsGrid(
                listOf(
                    "Trail mapped" to Units.distance(own.filter { it.kind != app.switchback.engine.trailnet.EdgeKind.Bushwhack }.sumOf { it.len }),
                    "Bushwhack paths" to Units.distance(own.filter { it.kind == app.switchback.engine.trailnet.EdgeKind.Bushwhack }.sumOf { it.len }),
                    "Trail sections" to "${own.size}",
                    "Junctions" to "${ownNodes.count { net.degree(it) >= 3 || it.marked }}",
                    "Unexplored leads" to "${net.stubs.count { it.node in ownNodes }}",
                    "Leads explored" to "${net.explored}",
                    "New this month" to Units.distance(own.filter { it.first >= monthStart }.sumOf { it.len }),
                ),
            )

            SectionTitle("Last 8 weeks")
            WeeksChart(hikes)

            val records = listOfNotNull(
                best(hikes, { it.stats.dist }) { true }?.let { Triple("Longest hike", it, Units.distance(it.stats.dist)) },
                best(hikes, { it.stats.gain }) { it.hasAlt && it.stats.gain > 0 }?.let { Triple("Most climbing", it, Units.feet(it.stats.gain)) },
                best(hikes, { it.stats.total }) { true }?.let { Triple("Longest time out", it, Units.duration(it.stats.total)) },
                best(hikes, { it.stats.high }) { it.hasAlt && it.stats.high > 0 }?.let { Triple("Highest point", it, Units.feet(it.stats.high)) },
                best(hikes, { it.stats.mov }) { it.stats.dist > 800 }?.let { Triple("Fastest moving speed", it, Units.mph(it.stats.mov)) },
            )
            if (records.isNotEmpty()) {
                SectionTitle("Personal records")
                records.forEach { (k, h, v) ->
                    Column(Modifier.clickable(role = Role.Button) { onOpenHike(h.id) }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(k, style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = p.ink))
                                Text(h.name, style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(v, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = p.ink, fontFeatureSettings = "tnum"))
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                    }
                }
            }

            SectionTitle("Your hikes")
            if (hikes.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().border(1.5.dp, p.line, RoundedCornerShape(12.dp)).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "No hikes yet. Open the map and tap Start hike when you set out.",
                        Modifier.padding(bottom = 10.dp),
                        style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink2),
                    )
                    SbButton("Go to the map", onGoToMap, primary = true)
                }
            }
            hikes.forEach { h ->
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp))
                        .background(p.surface).border(1.dp, p.line, RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { onOpenHike(h.id) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(h.name, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = p.ink))
                    Text(fmtDate(h.date), style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        val num = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.ink, fontFeatureSettings = "tnum")
                        Text(Units.distance(h.stats.dist), style = num)
                        Text(Units.duration(h.stats.total), style = num)
                        if (h.hasAlt) Text("${Units.feet(h.stats.gain)} up", style = num)
                        if (h.stats.bw > 0) Text("${Units.distance(h.stats.bw)} off trail", style = num)
                    }
                }
            }
        }
    }
}

private fun best(hikes: List<Hike>, f: (Hike) -> Double, ok: (Hike) -> Boolean): Hike? =
    hikes.filter(ok).maxByOrNull(f)

private fun Calendar.startOfDay() {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}

/** Miles per week for the last 8 weeks, Monday to Sunday (`.weeks`). */
@Composable
private fun WeeksChart(hikes: List<Hike>) {
    val p = LocalPalette.current
    val c = Calendar.getInstance().apply { startOfDay() }
    val day = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
    c.add(Calendar.DAY_OF_MONTH, -day)
    val wk0 = c.timeInMillis
    val weeks = (7 downTo 0).map { k ->
        val s = wk0 - k * WEEK_MS
        s to hikes.filter { it.date >= s && it.date < s + WEEK_MS }.sumOf { it.stats.dist }
    }
    val max = maxOf(weeks.maxOf { it.second }, 1.0)
    val fmt = SimpleDateFormat("M/d", Locale.getDefault())
    Row(
        Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = "Miles hiked per week for the last 8 weeks" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        weeks.forEach { (s, d) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
                Text(if (d > 0) "%.1f".format(d * Units.M2MI) else "", style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = p.ink))
                Box(
                    Modifier.fillMaxWidth().height(maxOf(2.0, d / max * 100).dp)
                        .background(if (d > 0) p.accent else p.line, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                )
                Text(fmt.format(Date(s)), style = TextStyle(fontFamily = Barlow, fontSize = 11.sp, color = p.ink2), maxLines = 1)
            }
        }
    }
}
