package app.switchback.map

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.switchback.compass.GuidedFlowOverlay
import app.switchback.engine.Units
import app.switchback.engine.map.ScaleBar
import app.switchback.engine.track.Track
import app.switchback.ui.SbIcons
import app.switchback.ui.Segmented
import app.switchback.ui.ToastState
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.LocalPalette
import app.switchback.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/** Zoom the camera jumps to on the first fix: about the prototype's 0.8 px per metre. */
private const val FIX_ZOOM = 16.0
private const val MAX_ZOOM = 20.0
private val US_CENTER = LatLng(39.5, -98.35)

@Composable
fun MapScreen(toast: ToastState, vm: MapViewModel = viewModel(), hv: HikeViewModel = viewModel()) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tm = rememberTextMeasurer()
    val mapView = rememberMapViewWithLifecycle()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var cameraTick by remember { mutableIntStateOf(0) }
    var hasPermission by remember { mutableStateOf(hasLocationPermission(context)) }

    val trail by hv.trail.collectAsState()
    val rec by hv.rec.collectAsState()
    val privacy by (LocalContext.current.applicationContext as app.switchback.SwitchbackApp).privacy.state.collectAsState()
    val sheet = hv.sheet
    val review = hv.review
    val proj = trail.proj
    val net = trail.net

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        hasPermission = granted.values.any { it }
        if (hasPermission) vm.onPermissionGranted() else vm.onPermissionDenied()
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    // Taps on the map open a junction's planner or a trail's details (`onTap`).
    val tapState = rememberUpdatedState(Triple(net, proj, sheet))
    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isCompassEnabled = false
            }
            m.setMaxZoomPreference(MAX_ZOOM)
            val start = vm.fix ?: vm.lastKnown
            m.cameraPosition = CameraPosition.Builder()
                .target(start?.let { LatLng(it.lat, it.lon) } ?: US_CENTER)
                .zoom(if (vm.fix != null) FIX_ZOOM else if (start != null) 14.0 else 3.0)
                .build()
            m.addOnCameraMoveListener { cameraTick++ }
            m.addOnCameraIdleListener {
                cameraTick++
                // Community trails for what's on screen, once zoomed in to about town scale.
                if (m.cameraPosition.zoom >= 11) {
                    val b = m.projection.visibleRegion.latLngBounds
                    hv.loadCommunity(b.latitudeSouth, b.latitudeNorth, b.longitudeWest, b.longitudeEast)
                }
            }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) hv.follow = false
            }
            m.addOnMapClickListener { ll ->
                val (n, pr, sh) = tapState.value
                if (sh == Sheet.Review || pr == null) return@addOnMapClickListener false
                val sm = ScreenMap.of(m, pr, density) ?: return@addOnMapClickListener false
                val pt = m.projection.toScreenLocation(ll)
                when (val hit = netHit(n, sm, pt.x, pt.y)) {
                    is Hit.OnNode -> hv.openPlanner(hit.n)
                    is Hit.OnEdge -> hv.showEdge(hit.e)
                    null -> hv.closeSheet()
                }
                true
            }
            m.setStyle(Style.Builder().fromJson(MapLayer.styleJson(p.mapBg.hex(), vm.layer))) { s ->
                style = s
                cameraTick++
            }
            map = m
        }
    }

    LaunchedEffect(style, vm.layer, p.dark) {
        val s = style ?: return@LaunchedEffect
        s.getLayer("background")?.setProperties(PropertyFactory.backgroundColor(p.mapBg.hex()))
        for (l in MapLayer.entries) {
            s.getLayer(l.layerId)?.setProperties(
                PropertyFactory.visibility(if (l == vm.layer) Property.VISIBLE else Property.NONE),
                *darkPaint(l, p.dark),
            )
        }
    }

    LaunchedEffect(hasPermission) {
        if (!hasPermission) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.tracker.fixes().collect { loc ->
                vm.onFix(loc)
                hv.repo.ensureOrigin(loc.latitude, loc.longitude, allowMove = !hv.rec.value.exists)
                val m = map
                if (m != null && !vm.centeredOnce && hv.sheet == Sheet.None) {
                    vm.centeredOnce = true
                    m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), max(m.cameraPosition.zoom, FIX_ZOOM)))
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.sensor.readings().collect { vm.onReading(it, System.nanoTime()) }
        }
    }

    // Keep the recording in view, as the prototype's `follow`.
    LaunchedEffect(rec.points.size, map) {
        val m = map ?: return@LaunchedEffect
        val last = rec.points.lastOrNull() ?: return@LaunchedEffect
        if (!rec.active || !hv.follow) return@LaunchedEffect
        val s = m.projection.toScreenLocation(LatLng(last.lat, last.lon))
        val w = mapView.width
        val h = mapView.height
        val margin = 70 * density
        if (s.x < margin || s.x > w - margin || s.y < 110 * density || s.y > h * .55f) {
            m.animateCamera(CameraUpdateFactory.newLatLng(LatLng(last.lat, last.lon)))
        }
    }

    // Fit the review track or the opened hike.
    LaunchedEffect(hv.fitRequest, map, trail) {
        val m = map ?: return@LaunchedEffect
        val pts: List<Pair<Double, Double>> = when (val sh = hv.sheet) {
            Sheet.Review -> rec.points.map { it.lat to it.lon }
            is Sheet.HikeDetail -> trail.hikes.firstOrNull { it.id == sh.id }?.points?.map { it.lat to it.lon }.orEmpty()
            else -> emptyList()
        }
        if (pts.size < 2) return@LaunchedEffect
        fitTo(m, pts, mapView.height, density)
    }

    // Live clock while recording.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec.active) {
        while (rec.active) { now = System.currentTimeMillis(); delay(1000) }
    }

    BackHandler(enabled = hv.flow == null && sheet != Sheet.None && sheet != Sheet.Review) { hv.closeSheet() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxH = maxHeight
        AndroidView({ mapView }, Modifier.fillMaxSize())

        val m = map
        if (m != null) {
            Canvas(Modifier.fillMaxSize()) {
                cameraTick // redraw as the camera moves
                val pr = proj
                val sm = pr?.let { ScreenMap.of(m, it, density) }
                if (sm != null) {
                    val highlight = when (sheet) {
                        is Sheet.Planner -> sheet.route.legs.map { it.e }.toSet()
                        is Sheet.EdgeDetail -> setOf(sheet.edge)
                        else -> null
                    }
                    val me = hv.meXY(vm.fix)
                    drawNet(sm, p, net, tm, me, dim = sheet == Sheet.Review || sheet is Sheet.HikeDetail, highlight = highlight, route = (sheet as? Sheet.Planner)?.route, mine = trail::isMine)
                    when {
                        sheet == Sheet.Review && review != null && rec.points.size > 1 -> {
                            val pts = rec.points
                            drawTrack(sm, p, pts, 0, pts.size - 1, p.ink2, 2f, floatArrayOf(3f, 5f))
                            drawRuns(sm, p, pts, review.a, review.b)
                            drawMarks(sm, p, rec.marks.map { it.pair() }, rec.stubs.map { it.triple() })
                            endDot(sm, p, pts[review.a], p.good, false)
                            endDot(sm, p, pts[review.b], p.ink, true)
                        }
                        rec.active -> {
                            drawUnlock(sm, p, rec.points)
                            drawRuns(sm, p, rec.points)
                            drawMarks(sm, p, rec.marks.map { it.pair() }, rec.stubs.map { it.triple() })
                        }
                        sheet is Sheet.HikeDetail -> trail.xy(sheet.id)?.let { h ->
                            drawRuns(sm, p, h.pts)
                            drawMarks(sm, p, h.marks.map { it.x to it.y }, h.stubs.map { (xy, b) -> Triple(xy.x, xy.y, b) })
                            if (h.pts.isNotEmpty()) {
                                endDot(sm, p, h.pts.first(), p.good, false)
                                endDot(sm, p, h.pts.last(), p.ink, true)
                            }
                        }
                    }
                }
                vm.fix?.let { f ->
                    val pt = m.projection.toScreenLocation(LatLng(f.lat, f.lon))
                    val mpp = m.projection.getMetersPerPixelAtLatitude(f.lat)
                    drawPosition(Offset(pt.x, pt.y), (f.accuracyM / mpp).toFloat(), vm.heading)
                }
            }
        }

        // Top left: layers and status.
        Column(Modifier.padding(start = 10.dp, top = 10.dp, end = 62.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(
                options = MapLayer.entries.map { it to it.label },
                selected = vm.layer,
                onSelect = vm::selectLayer,
                modifier = Modifier.shadow(2.dp, RoundedCornerShape(10.dp)),
                hPad = 9.dp, // four layers fit beside the zoom buttons on a narrow phone
            )
            val (dot, text) = statusLine(p, vm, rec, hv.flow != null)
            StatusChip(dot, text, clickable = vm.status == LocationStatus.Blocked && !rec.active) { openAppSettings(context) }
            // Which outings make up the trail map.
            Segmented(
                options = listOf("all" to "All", "hike" to "Hikes", "paddle" to "Paddles"),
                selected = hv.mapFilter,
                onSelect = hv::chooseMapFilter,
                modifier = Modifier.shadow(2.dp, RoundedCornerShape(10.dp)),
                fontSize = 14.sp, minHeight = 30.dp, hPad = 9.dp,
            )
            if (rec.active) {
                val v = Track.currentSpeed(rec.points)
                if (v > 4.5) DriveBanner("Moving at ${Math.round(v * Units.MS2MPH)} mph. If you’re driving, stop and trim it off.", Modifier)
            }
        }

        // Top right: zoom and centre.
        Column(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MapButton("Zoom in", p) { map?.animateCamera(CameraUpdateFactory.zoomIn()) }
            MapButton("Zoom out", p) { map?.animateCamera(CameraUpdateFactory.zoomOut()) }
            MapButton("Center on me", p) {
                val mm = map ?: return@MapButton
                val f = vm.fix
                when {
                    sheet == Sheet.Review || sheet is Sheet.HikeDetail -> hv.requestFit()
                    rec.active && rec.points.isNotEmpty() -> {
                        hv.follow = true
                        val l = rec.points.last()
                        mm.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(l.lat, l.lon), max(mm.cameraPosition.zoom, 17.0)))
                    }
                    f != null -> mm.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(f.lat, f.lon), max(mm.cameraPosition.zoom, FIX_ZOOM)))
                    else -> toast.show("Still finding your location")
                }
            }
        }

        // Bottom: scale, attribution, junction card, then the panel or sheet.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                if (m != null) ScaleBarView(m, cameraTick, Modifier.padding(start = 14.dp, bottom = 6.dp))
                Box(Modifier.weight(1f))
                Text(
                    vm.layer.attribution,
                    Modifier.background(p.bg.copy(alpha = .9f)).padding(horizontal = 5.dp, vertical = 1.dp),
                    style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = p.ink2),
                )
            }

            val me = hv.meXY(vm.fix)
            val heading = hv.myHeading(vm.heading)
            val near = if (sheet == Sheet.None && review == null && me != null) net.nearNode(me) else null
            if (near == null) hv.aheadHidden = null
            if (near != null && near !== hv.aheadHidden) {
                AheadCard(
                    net, near, heading, boxH * .45f,
                    onClose = { hv.aheadHidden = near },
                    onPick = { br -> hv.extendRoute(Route(near, emptyList()), app.switchback.engine.trailnet.TrailNetwork.Leg(br.e, near, br.to, br.up, br.down)) },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }

            val sheetMax = boxH * .68f
            when (sheet) {
                Sheet.Review -> if (review != null && rec.points.size > 1) ReviewSheet(
                    rec.points, review, rec.t0 ?: System.currentTimeMillis(), rec.marks.size, rec.stubs.size, rec.hasAlt, sheetMax, rec.elevStep, privacy.sharing, hv.lastActivity,
                    onTrim = hv::trimRange, onTrimDrive = { hv.trimDrive(); toast.show("Drive trimmed off") },
                    onDiscard = { hv.discardHike(); toast.show("Hike discarded") },
                    onSave = { name, note, share, activity -> hv.saveHike(name, note, share, activity) { toast.show(it) } },
                )
                is Sheet.HikeDetail -> trail.hikes.firstOrNull { it.id == sheet.id }?.let { h ->
                    HikeSheet(h, sheetMax, privacy.sharing, onShare = { hv.setShared(h.id, it) }, onActivity = { hv.setActivity(h.id, it) }, onDelete = { hv.deleteHike(h.id); toast.show("Hike deleted") }, onClose = hv::closeSheet)
                } ?: LaunchedEffect(sheet.id) { hv.closeSheet() }
                is Sheet.EdgeDetail -> EdgeSheet(
                    net, sheet.edge, me, sheetMax,
                    onSaveName = { name ->
                        hv.nameEdge(sheet.edge, name) { e ->
                            toast.show("Trail name saved")
                            if (e != null) hv.showEdge(e) else hv.closeSheet()
                        }
                    },
                    onPlan = hv::openPlanner,
                    onClose = hv::closeSheet,
                )
                is Sheet.Planner -> PlannerSheet(
                    net, sheet.route, me, heading, trail.hikes, sheetMax,
                    onLeg = { hv.extendRoute(sheet.route, it) },
                    onReplace = { hv.sheet = Sheet.Planner(it) },
                    onBackToStart = {
                        val back = net.shortestPath(sheet.route.end, sheet.route.start)
                        if (back == null) toast.show("No mapped way back from here yet")
                        else hv.sheet = Sheet.Planner(Route(sheet.route.start, sheet.route.legs + back))
                    },
                    onClose = hv::closeSheet,
                )
                Sheet.None -> if (rec.active) {
                    val stats = Track.stats(rec.points)
                    val elev = remember(rec.points.size) { hv.recorder.liveElevation() }
                    RecordingPanel(
                        Live(
                            Units.clock(rec.t0?.let { (now - it) / 1000.0 } ?: 0.0),
                            "%.2f".format(stats.dist * Units.M2MI),
                            "%.1f".format(Track.currentSpeed(rec.points) * Units.MS2MPH),
                            if (elev != null) "%,d".format((elev * Units.M2FT).roundToInt()) else "—",
                        ),
                        rec.bw,
                        onMark = { hv.markIntersection(vm.compassNeedsCalibration, toast::show) },
                        onStub = { hv.stubTrail({ vm.heading }, toast::show) },
                        onBushwhack = {
                            hv.setBushwhack(!rec.bw)
                            toast.show(if (!rec.bw) "Bushwhacking. This path goes on your map as a bushwhack route." else "Back on trail")
                        },
                        onStop = { if (!hv.stopHike()) toast.show("That hike was too short to save.") },
                    )
                } else if (!rec.reviewing) {
                    IdlePanel {
                        when {
                            !hasPermission -> {
                                toast.show("Allow location to record a hike.")
                                permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            }
                            else -> {
                                if (Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                hv.startHike()
                                toast.show(if (vm.fix != null) "Recording" else "Waiting for a GPS fix")
                            }
                        }
                    }
                }
            }
        }

        hv.flow?.let { f ->
            GuidedFlowOverlay(
                f, reducedMotion = false,
                fixes = {
                    rec.flowFixes?.let { fx -> if (fx.isEmpty()) 0 to (rec.acc ?: 10.0) else fx.size to fx.sumOf { it.acc } / fx.size / sqrt(fx.size.toDouble()) }
                },
                onClose = { hv.flow = null },
            )
        }
    }
}

/** Status line text and dot, per the prototype's `updateLive` while recording. */
private fun statusLine(p: Palette, vm: MapViewModel, rec: app.switchback.record.RecState, flowOpen: Boolean): Pair<Color, String> {
    if (rec.active) {
        val acc = "±${(rec.acc ?: 0.0).roundToInt()} m"
        val l = rec.points.lastOrNull()
        return when {
            rec.points.isEmpty() -> p.accent to "Waiting for a GPS fix"
            flowOpen -> p.accent to "GPS high accuracy: averaging fixes"
            rec.bw -> p.warn to "Bushwhacking: blazing a new path"
            Track.currentSpeed(rec.points) < .4 -> p.warn to "Stopped, GPS $acc"
            l != null && !l.known -> p.accent to "Unlocking new trail, ${Units.distance(rec.newDist)} so far"
            else -> p.good to "On known trail, GPS $acc"
        }
    }
    return when (vm.status) {
        LocationStatus.Finding -> p.accent to "Finding your location…"
        LocationStatus.Found -> p.good to "Your location, ±${vm.fix?.accuracyM?.roundToInt() ?: 0} m"
        LocationStatus.Blocked -> p.warn to "Location is blocked. Tap to allow it."
    }
}

private fun fitTo(m: MapLibreMap, pts: List<Pair<Double, Double>>, heightPx: Int, density: Float) {
    val b = LatLngBounds.Builder()
    pts.forEach { (lat, lon) -> b.include(LatLng(lat, lon)) }
    val bounds = try { b.build() } catch (_: Exception) { return }
    val side = (24 * density).toInt()
    m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, side, (100 * density).toInt(), side, (heightPx * .5f).toInt()))
}

/** Prototype's dark mode: street tiles inverted, the others dimmed 30%. */
private fun darkPaint(l: MapLayer, dark: Boolean) = when {
    !dark -> arrayOf(
        PropertyFactory.rasterBrightnessMin(0f), PropertyFactory.rasterBrightnessMax(1f),
        PropertyFactory.rasterHueRotate(0f), PropertyFactory.rasterContrast(0f),
    )
    l == MapLayer.Street -> arrayOf(
        PropertyFactory.rasterBrightnessMin(.9f), PropertyFactory.rasterBrightnessMax(.08f),
        PropertyFactory.rasterHueRotate(180f), PropertyFactory.rasterContrast(-.1f),
    )
    else -> arrayOf(
        PropertyFactory.rasterBrightnessMin(0f), PropertyFactory.rasterBrightnessMax(.7f),
        PropertyFactory.rasterHueRotate(0f), PropertyFactory.rasterContrast(0f),
    )
}

private val DotBlue = Color(0xFF2C78C8)

/** The prototype's `posDot`: accuracy ring, heading cone, then the dot. */
private fun DrawScope.drawPosition(c: Offset, accuracyPx: Float, heading: Double?) {
    val d = density
    drawCircle(Color(44, 120, 200, 46), max(10f * d, accuracyPx), c)
    if (heading != null) {
        val r = Math.toRadians(heading)
        val dx = sin(r).toFloat()
        val dy = -cos(r).toFloat()
        val cone = Path().apply {
            moveTo(c.x + dx * 32 * d, c.y + dy * 32 * d)
            lineTo(c.x - dy * 10 * d, c.y + dx * 10 * d)
            lineTo(c.x + dy * 10 * d, c.y - dx * 10 * d)
            close()
        }
        drawPath(cone, Color(44, 120, 200, 102))
    }
    drawCircle(DotBlue, 7 * d, c)
    drawCircle(Color.White, 7 * d, c, style = Stroke(2.5f * d))
}

@Composable
private fun StatusChip(dot: Color, text: String, clickable: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .shadow(1.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(14.dp))
            .clickable(enabled = clickable, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(text, style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2))
    }
}

@Composable
private fun MapButton(label: String, p: Palette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(42.dp)
            .shadow(2.dp, shape)
            .clip(shape)
            .background(p.surface)
            .border(1.dp, p.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        when (label) {
            "Zoom in" -> Text("+", style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 22.sp, color = p.ink))
            "Zoom out" -> Text("−", style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 22.sp, color = p.ink))
            else -> Icon(SbIcons.Locate, contentDescription = null, tint = p.ink, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ScaleBarView(map: MapLibreMap, cameraTick: Int, modifier: Modifier) {
    val p = LocalPalette.current
    val density = LocalDensity.current.density
    cameraTick
    val lat = map.cameraPosition.target?.latitude ?: 0.0
    val bar = ScaleBar.forScale(map.projection.getMetersPerPixelAtLatitude(lat) * density)
    Column(modifier) {
        Text(
            bar.label,
            Modifier.padding(start = 2.dp, bottom = 1.dp).background(p.bg.copy(alpha = .75f), RoundedCornerShape(3.dp)).padding(horizontal = 2.dp),
            style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = p.ink, textAlign = TextAlign.Start),
        )
        Canvas(Modifier.size(width = bar.lengthDp.dp + 4.dp, height = 8.dp)) {
            val w = bar.lengthDp.toFloat() * density
            val x0 = 2 * density
            val y = size.height - 2 * density
            val path = Path().apply { moveTo(x0, y - 6 * density); lineTo(x0, y); lineTo(x0 + w, y); lineTo(x0 + w, y - 6 * density) }
            drawPath(path, p.bg.copy(alpha = .9f), style = Stroke(5 * density))
            drawPath(path, p.ink, style = Stroke(2 * density))
        }
    }
}

private fun Color.hex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

private fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
