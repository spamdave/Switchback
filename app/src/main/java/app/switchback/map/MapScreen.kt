package app.switchback.map

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.switchback.engine.map.ScaleBar
import app.switchback.ui.Segmented
import app.switchback.ui.SbIcons
import app.switchback.ui.ToastState
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.LocalPalette
import app.switchback.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/** Zoom the camera jumps to on the first fix: about the prototype's 0.8 px per metre. */
private const val FIX_ZOOM = 16.0
private const val MAX_ZOOM = 20.0
private val US_CENTER = LatLng(39.5, -98.35)

@Composable
fun MapScreen(toast: ToastState, vm: MapViewModel = viewModel()) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = rememberMapViewWithLifecycle()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    // Bumped on every camera move so the overlay redraws in step with the map.
    var cameraTick by remember { mutableIntStateOf(0) }
    var hasPermission by remember { mutableStateOf(hasLocationPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        hasPermission = granted.values.any { it }
        if (hasPermission) vm.onPermissionGranted() else vm.onPermissionDenied()
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    // One-time map setup.
    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.apply {
                isRotateGesturesEnabled = false // north stays up, as in the prototype
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false // drawn below, like the prototype
                isCompassEnabled = false
            }
            m.setMaxZoomPreference(MAX_ZOOM)
            val start = vm.fix ?: vm.lastKnown
            m.cameraPosition = CameraPosition.Builder()
                .target(start?.let { LatLng(it.lat, it.lon) } ?: US_CENTER)
                .zoom(if (vm.fix != null) FIX_ZOOM else if (start != null) 14.0 else 3.0)
                .build()
            m.addOnCameraMoveListener { cameraTick++ }
            m.addOnCameraIdleListener { cameraTick++ }
            m.setStyle(Style.Builder().fromJson(MapLayer.styleJson(p.mapBg.hex(), vm.layer))) { s ->
                style = s
                cameraTick++
            }
            map = m
        }
    }

    // Layer and theme changes restyle the existing layers in place.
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

    // GPS and compass while the map is on screen.
    LaunchedEffect(hasPermission) {
        if (!hasPermission) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.tracker.fixes().collect { loc ->
                vm.onFix(loc)
                val m = map
                if (m != null && !vm.centeredOnce) {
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

    Box(Modifier.fillMaxSize()) {
        AndroidView({ mapView }, Modifier.fillMaxSize())

        // Location dot, accuracy ring and heading cone.
        val m = map
        val fix = vm.fix
        if (m != null && fix != null) {
            Canvas(Modifier.fillMaxSize()) {
                cameraTick // read so camera moves redraw
                val pt = m.projection.toScreenLocation(LatLng(fix.lat, fix.lon))
                val mpp = m.projection.getMetersPerPixelAtLatitude(fix.lat)
                drawPosition(Offset(pt.x, pt.y), (fix.accuracyM / mpp).toFloat(), vm.heading)
            }
        }

        // Top left: layer switch and location status.
        Column(
            Modifier.padding(start = 10.dp, top = 10.dp, end = 62.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Segmented(
                options = MapLayer.entries.map { it to it.label },
                selected = vm.layer,
                onSelect = vm::selectLayer,
                modifier = Modifier.shadow(2.dp, RoundedCornerShape(10.dp)),
            )
            StatusChip(vm.status, vm.fix) {
                if (vm.status == LocationStatus.Blocked) openAppSettings(context)
            }
        }

        // Top right: zoom and centre.
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MapButton("Zoom in", p) { map?.animateCamera(CameraUpdateFactory.zoomIn()) }
            MapButton("Zoom out", p) { map?.animateCamera(CameraUpdateFactory.zoomOut()) }
            MapButton("Center on me", p) {
                val f = vm.fix
                val mm = map
                if (f == null || mm == null) toast.show("Still finding your location")
                else mm.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(f.lat, f.lon), max(mm.cameraPosition.zoom, FIX_ZOOM)))
            }
        }

        // Bottom: scale bar and attribution.
        if (m != null) {
            ScaleBarView(m, cameraTick, Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 22.dp))
        }
        Text(
            vm.layer.attribution,
            Modifier
                .align(Alignment.BottomEnd)
                .background(p.bg.copy(alpha = .9f))
                .padding(horizontal = 5.dp, vertical = 1.dp),
            style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = p.ink2),
        )
    }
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
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPosition(c: Offset, accuracyPx: Float, heading: Double?) {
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
private fun StatusChip(status: LocationStatus, fix: Fix?, onClick: () -> Unit) {
    val p = LocalPalette.current
    val (dot, text) = when (status) {
        LocationStatus.Finding -> p.accent to "Finding your location…"
        LocationStatus.Found -> p.good to "Your location, ±${fix?.accuracyM?.roundToInt() ?: 0} m"
        LocationStatus.Blocked -> p.warn to "Location is blocked. Tap to allow it."
    }
    Row(
        Modifier
            .shadow(1.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(14.dp))
            .clickable(enabled = status == LocationStatus.Blocked, role = Role.Button, onClick = onClick)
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
    cameraTick // recompute as the camera moves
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
