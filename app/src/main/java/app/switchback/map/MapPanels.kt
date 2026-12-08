package app.switchback.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.switchback.data.Hike
import app.switchback.engine.Angles
import app.switchback.engine.Units
import app.switchback.engine.trailnet.Edge
import app.switchback.engine.trailnet.EdgeKind
import app.switchback.engine.trailnet.Node
import app.switchback.engine.trailnet.TrailNetwork
import app.switchback.engine.trailnet.XY
import app.switchback.engine.track.HikeStats
import app.switchback.engine.track.Track
import app.switchback.engine.track.TrackPoint
import app.switchback.ui.BottomSheet
import app.switchback.ui.BranchRowView
import app.switchback.ui.ButtonRow
import app.switchback.ui.CloseButton
import app.switchback.ui.Field
import app.switchback.ui.Note
import app.switchback.ui.Pill
import app.switchback.ui.SbButton
import app.switchback.ui.SbIcons
import app.switchback.ui.SectionTitle
import app.switchback.ui.SheetHead
import app.switchback.ui.StatsGrid
import app.switchback.ui.Sub
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette
import app.switchback.ui.theme.Palette
import app.switchback.settings.Sharing
import app.switchback.settings.ToggleRow
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.hypot

private val PanelShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)

@Composable
private fun Panel(content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxWidth().shadow(6.dp, PanelShape).background(p.surface, PanelShape)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
    ) { content() }
}

/** Before a hike: Start hike and the map legend (`#panelIdle`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IdlePanel(onStart: () -> Unit) {
    val p = LocalPalette.current
    Panel {
        Column {
            Row(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 54.dp).clip(RoundedCornerShape(10.dp))
                    .background(p.accent).clickable(role = Role.Button, onClick = onStart),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SbIcons.Record, null, tint = p.accentInk, modifier = Modifier.size(20.dp))
                Text(
                    "Start hike", Modifier.padding(start = 10.dp),
                    style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = p.accentInk),
                )
            }
            Text(
                "Every hike adds to your trail map. Colors show difficulty heading away from you. Tap a trail or junction to see your options and plan a route.",
                Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
                style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2),
            )
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill(p.difficulty(1), "Easy")
                Pill(p.difficulty(2), "Moderate")
                Pill(p.difficulty(3), "Hard")
                Pill(p.difficulty(4), "Very hard")
                Pill(Palette.Unexplored, "Unexplored")
                Pill(p.past, "Bushwhack")
            }
        }
    }
}

data class Live(val time: String, val miles: String, val mph: String, val elevFt: String)

/** While recording: time, distance, speed, elevation and the four tools (`#panelRec`). */
@Composable
fun RecordingPanel(live: Live, bushwhack: Boolean, onMark: () -> Unit, onStub: () -> Unit, onBushwhack: () -> Unit, onStop: () -> Unit) {
    val p = LocalPalette.current
    Panel {
        Column {
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(live.time to "Time", live.miles to "Miles", live.mph to "mph", live.elevFt to "Elev. ft").forEach { (v, k) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 23.sp, color = p.ink, fontFeatureSettings = "tnum"))
                        Text(k, style = TextStyle(fontFamily = Barlow, fontSize = 12.sp, color = p.ink2))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tool("Intersection", SbIcons.Diamond, Modifier.weight(1f), onClick = onMark)
                Tool("Stub", SbIcons.StubIcon, Modifier.weight(1f), onClick = onStub)
                Tool("Bushwhack", SbIcons.Tree, Modifier.weight(1f), on = bushwhack, onClick = onBushwhack)
                Tool("Stop", SbIcons.StopIcon, Modifier.weight(1f), stop = true, onClick = onStop)
            }
        }
    }
}

@Composable
private fun Tool(label: String, icon: ImageVector, modifier: Modifier, on: Boolean = false, stop: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val (bg, fg, border) = when {
        stop -> Triple(p.ink, p.bg, p.ink)
        on -> Triple(p.past, p.surface, p.past)
        else -> Triple(p.surface, p.ink, p.line)
    }
    Column(
        modifier.defaultMinSize(minHeight = 56.dp).clip(shape).background(bg).border(1.5.dp, border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (label == "Bushwhack") stateDescription = if (on) "On" else "Off" }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Text(label, style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = fg))
    }
}

/** "Moving at 40 mph" warning (`#driveBanner`). */
@Composable
fun DriveBanner(text: String, modifier: Modifier) {
    val p = LocalPalette.current
    Text(
        text,
        modifier.fillMaxWidth().background(p.warn, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color(0xFF1C1305)),
    )
}

// ---------------------------------------------------------------------------------------------- branches

/** "Left", "Right", "Straight" or "Back" for a bearing relative to where you face (`turnWord`). */
fun turnWord(rel: Double): String {
    val r = Angles.diff(0.0, rel)
    return if (abs(r) < 30) "Straight" else if (abs(r) > 150) "Back" else if (r > 0) "Right" else "Left"
}

@Composable
fun BranchRow(net: TrailNetwork, br: app.switchback.engine.trailnet.Branch, heading: Double?, onClick: (() -> Unit)?) {
    val p = LocalPalette.current
    val rel = if (heading == null) br.bearing else br.bearing - heading
    val word = if (heading == null) Angles.cardinal(br.bearing) else turnWord(rel)
    val elev = if (br.e.hasElev) ", ↑${Units.feet(br.up)} ↓${Units.feet(br.down)}" else ""
    BranchRowView(
        rel, "$word on ${net.edgeName(br.e)}", "to ${net.nodeName(br.to)}$elev", Units.distance(br.e.len),
        { Pill(p.difficulty(br.difficulty), TrailNetwork.DIFFICULTY[br.difficulty]) }, onClick = onClick,
    )
}

@Composable
fun StubRow(bearing: Double, heading: Double?) {
    val rel = if (heading == null) bearing else bearing - heading
    BranchRowView(
        rel, "${if (heading == null) Angles.cardinal(bearing) else turnWord(rel)}: unexplored trail",
        "Walk it to add it to your map", "?", null, lead = true, onClick = null,
    )
}

/** Card that pops up as you reach a junction (`renderAhead`). */
@Composable
fun AheadCard(net: TrailNetwork, n: Node, heading: Double?, maxHeight: Dp, onClose: () -> Unit, onPick: (app.switchback.engine.trailnet.Branch) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    val brs = net.branches(n)
    Column(
        modifier.fillMaxWidth().heightIn(max = maxHeight).shadow(8.dp, RoundedCornerShape(14.dp))
            .background(p.surface, RoundedCornerShape(14.dp)).border(2.dp, p.ink, RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(net.nodeName(n), style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = p.ink))
            Text("${brs.size} way${if (brs.size == 1) "" else "s"} mapped", Modifier.weight(1f), style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
            CloseButton(onClose, 32.dp)
        }
        brs.forEach { br -> BranchRow(net, br, heading) { onPick(br) } }
        net.stubsAt(n).forEach { StubRow(it.bearing, heading) }
    }
}

// ---------------------------------------------------------------------------------------------- sheets

/**
 * The stats grid. Paddles show the water instead of climbing: tide and waves once fetched ([conditions]),
 * since elevation on the water is just GPS and barometer noise.
 */
fun statsItems(
    s: HikeStats,
    marks: Int,
    stubs: Int,
    hasAlt: Boolean,
    paddle: Boolean = false,
    conditions: app.switchback.online.Conditions? = null,
): List<Pair<String, String>> = buildList {
    add("Distance" to Units.distance(s.dist))
    add("Total time" to Units.duration(s.total))
    add("Moving time" to Units.duration(s.moving))
    add("Breaks" to Units.duration(s.breaks))
    add("Average speed" to Units.mph(s.avg))
    add("Moving speed" to Units.mph(s.mov))
    if (paddle) {
        val tide = conditions?.tide
        add("Tide" to (tide?.describe() ?: if (conditions == null) "When online" else "No station nearby"))
        add("Waves, open water nearby" to (conditions?.wavesM?.let { "up to ${"%.1f".format(it * Units.M2FT)} ft" } ?: if (conditions == null) "When online" else "No data"))
    } else if (hasAlt) {
        add("Elevation gain" to Units.feet(s.gain))
        add("Elevation loss" to Units.feet(s.loss))
        add("High point" to Units.feet(s.high))
    }
    add("Top speed" to Units.mph(s.top))
    if (s.bw > 0) add("Bushwhacked" to Units.distance(s.bw))
    if (!paddle || marks > 0 || stubs > 0) {
        add("Intersections marked" to marks.toString())
        add("Trails stubbed" to stubs.toString())
    }
}

/** Hike or paddle. */
@Composable
fun ActivityChoice(activity: String, onChange: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.padding(top = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Activity", style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2))
        app.switchback.ui.Segmented(listOf("hike" to "Hike", "paddle" to "Paddle"), activity, onChange)
    }
}

/** Hike finished: name, note, trim and stats (`openReview`). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(
    pts: List<TrackPoint>,
    review: Review,
    t0: Long,
    marks: Int,
    stubs: Int,
    hasAlt: Boolean,
    maxHeight: Dp,
    elevStep: Double = Track.ELEV_STEP_M,
    sharing: Sharing = Sharing.None,
    initialActivity: String = "hike",
    onTrim: (Int, Int) -> Unit,
    onTrimDrive: () -> Unit,
    onDiscard: () -> Unit,
    onSave: (String, String, Boolean, String) -> Unit,
) {
    val p = LocalPalette.current
    var activity by rememberSaveable { mutableStateOf(initialActivity) }
    var share by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var armed by remember { mutableStateOf(false) }
    val n = pts.size - 1
    BottomSheet(maxHeight) {
        SheetHead("Hike finished", null)
        Sub("Name it, add a note, and trim anything that wasn’t part of the hike.")
        Field("Name", name, { name = it }, HikeViewModel.defaultName(t0), 60)
        Field("Note", note, { note = it }, "Conditions, company, what you saw", 500, lines = 2)
        ActivityChoice(activity) { activity = it }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text("Trim start and end", Modifier.weight(1f), style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
            Text(
                "${Units.clock(pts[review.a].t - pts[0].t)} to ${Units.clock(pts[review.b].t - pts[0].t)}",
                style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2),
            )
        }
        RangeSlider(
            value = review.a.toFloat()..review.b.toFloat(),
            onValueChange = { r -> onTrim(Math.round(r.start), Math.round(r.endInclusive)) },
            valueRange = 0f..n.toFloat(),
            colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.line),
        )
        val drive = review.drive
        if (drive != null && review.b > drive.at) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp).background(p.surface2, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "The last ${Units.duration(pts[n].t - pts[drive.at].t)} look like a drive, at up to ${Math.round(drive.top * Units.MS2MPH)} mph.",
                    Modifier.weight(1f), style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink),
                )
                SbButton("Trim it", onTrimDrive, primary = true, minHeight = 38.dp)
            }
        }
        val s = Track.stats(pts, review.a, review.b, elevStep)
        StatsGrid(statsItems(s, marks, stubs, hasAlt, paddle = activity == "paddle"), modifier = Modifier.padding(top = 8.dp))
        if (s.bw > 0) Note("${Units.distance(s.bw)} bushwhacked. It’s added to your map as a bushwhack path.")
        when (sharing) {
            Sharing.Ask -> ToggleRow("Share to the community map", "Adds this hike’s trails to the public trail map.", share) { share = it }
            Sharing.All -> Note("This hike will be shared to the community map. Change this in Settings.", Modifier.padding(top = 8.dp))
            else -> Unit
        }
        ButtonRow(Modifier.padding(top = 14.dp)) {
            SbButton(if (armed) "Tap again to discard" else "Discard", { if (armed) onDiscard() else armed = true }, Modifier.weight(1f))
            SbButton("Save hike", { onSave(name, note, sharing == Sharing.All || (sharing == Sharing.Ask && share), activity) }, Modifier.weight(1f), primary = true)
        }
    }
}

fun fmtDate(t: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

/** A saved hike's details (`openHike`). */
@Composable
fun HikeSheet(
    h: Hike,
    maxHeight: Dp,
    sharing: Sharing = Sharing.None,
    onShare: (Boolean) -> Unit = {},
    onActivity: (String) -> Unit = {},
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalPalette.current
    var armed by remember(h.id) { mutableStateOf(false) }
    BottomSheet(maxHeight) {
        SheetHead(h.name, onClose)
        Sub(fmtDate(h.date))
        if (h.note.isNotEmpty()) Text(h.note, Modifier.padding(bottom = 12.dp), style = TextStyle(fontFamily = Barlow, fontSize = 16.sp, color = p.ink))
        ActivityChoice(h.activity, onActivity)
        StatsGrid(statsItems(h.stats, h.marks.size, h.stubs.size, h.hasAlt, h.activity == "paddle", app.switchback.online.Conditions.fromJson(h.conditions)))
        if (sharing == Sharing.Ask) {
            ToggleRow("Shared to the community map", "Turn off to take this hike’s trails off the public map.", h.shared, onShare)
        } else if (h.shared) Note("Shared to the community map.")
        ButtonRow(Modifier.padding(top = 14.dp)) {
            SbButton(if (armed) "Tap again to delete" else "Delete hike", { if (armed) onDelete() else armed = true }, Modifier.weight(1f))
            SbButton("Done", onClose, Modifier.weight(1f), primary = true)
        }
    }
}

/** A trail section: length, climb each way, name and planning (`showEdge`). */
@Composable
fun EdgeSheet(net: TrailNetwork, e: Edge, me: XY?, maxHeight: Dp, onSaveName: (String) -> Unit, onPlan: (Node) -> Unit, onClose: () -> Unit) {
    val p = LocalPalette.current
    var name by remember(e) { mutableStateOf(e.name) }
    val bw = e.kind == EdgeKind.Bushwhack
    BottomSheet(maxHeight) {
        SheetHead(e.name.ifEmpty { if (bw) "Bushwhack path" else "Unnamed trail" }, onClose)
        val first = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.first))
        Sub(
            "${if (bw) "An off-trail route you blazed. " else ""}${net.nodeName(e.a)} to ${net.nodeName(e.b)}. " +
                "Walked on ${e.walked.size} hike${if (e.walked.size == 1) "" else "s"}, first mapped $first.",
        )
        val items = mutableListOf("Length" to Units.distance(e.len))
        StatsGrid(items)
        if (e.hasElev) {
            Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(Triple(e.b, e.upAB, e.a), Triple(e.a, e.upBA, e.b)).forEach { (toward, up, from) ->
                    val k = net.difficulty(e, from)
                    Column(Modifier.weight(1f)) {
                        Text("Toward ${net.nodeName(toward)}", style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
                        Text("↑${Units.feet(up)}", style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, color = p.ink))
                        Pill(p.difficulty(k), TrailNetwork.DIFFICULTY[k])
                    }
                }
            }
        } else StatsGrid(listOf("Elevation" to "Not recorded"))
        Field("Trail name", name, { name = it }, "Name this trail", 40)
        val start = net.awayFrom(e, me)
        ButtonRow {
            SbButton("Plan from ${net.nodeName(start)}", { onPlan(start) }, Modifier.weight(1f))
            SbButton("Save name", { onSaveName(name.trim()) }, Modifier.weight(1f), primary = true)
        }
    }
}

/**
 * Route planner (`renderPlanner`): tap ways to build a route leg by leg, with distance, time, climb and
 * descent. Time uses your own moving speed once you've hiked 10 minutes, plus 1 hour per 2,000 ft of climb.
 */
@Composable
fun PlannerSheet(
    net: TrailNetwork,
    route: Route,
    me: XY?,
    heading: Double?,
    hikes: List<Hike>,
    maxHeight: Dp,
    onLeg: (TrailNetwork.Leg) -> Unit,
    onReplace: (Route) -> Unit,
    onBackToStart: () -> Unit,
    onClose: () -> Unit,
) {
    val end = route.end
    val legs = route.legs
    val dist = legs.sumOf { it.e.len }
    val up = legs.sumOf { it.up }
    val down = legs.sumOf { it.down }
    val totDist = hikes.sumOf { it.stats.dist }
    val totMoving = hikes.sumOf { it.stats.moving }
    val speed = if (totMoving > 600) totDist / totMoving else 1.12
    val eta = dist / speed + up * Units.M2FT / 2000 * 3600
    val atEnd = me != null && hypot(end.x - me.x, end.y - me.y) < 40
    BottomSheet(maxHeight) {
        SheetHead(if (legs.isNotEmpty()) "Your route" else net.nodeName(route.start), onClose)
        if (legs.isNotEmpty()) {
            StatsGrid(listOf("Distance" to Units.distance(dist), "About" to Units.duration(eta), "Climb" to Units.feet(up), "Descent" to Units.feet(down)))
            Note((listOf(net.nodeName(route.start)) + legs.map { net.nodeName(it.to) }).joinToString(" → "))
            Row(Modifier.padding(top = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SbButton("Undo", { onReplace(Route(route.start, legs.dropLast(1))) }, Modifier.weight(1f))
                if (end !== route.start) SbButton("Back to start", onBackToStart, Modifier.weight(1f))
                SbButton("Clear", { onReplace(Route(route.start, emptyList())) }, Modifier.weight(1f))
            }
        } else {
            Sub("Tap a way to go. Keep tapping to build a route, like picking roads in a navigation app.")
        }
        SectionTitle(if (legs.isNotEmpty()) "Next, from ${net.nodeName(end)}" else "Ways from here", size = 17, top = 14.dp, color = LocalPalette.current.ink2)
        val brs = net.branches(end)
        val h = if (atEnd) heading else null
        if (brs.isEmpty()) Note("This is the end of the mapped trail.")
        brs.forEach { br -> BranchRow(net, br, h) { onLeg(TrailNetwork.Leg(br.e, end, br.to, br.up, br.down)) } }
        net.stubsAt(end).forEach { StubRow(it.bearing, h) }
    }
}
