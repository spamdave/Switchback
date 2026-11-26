package app.switchback.compass

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.switchback.engine.Angles
import app.switchback.engine.compass.CompassMath
import app.switchback.ui.ButtonRow
import app.switchback.ui.SbButton
import app.switchback.ui.SbLink
import app.switchback.ui.Segmented
import app.switchback.ui.StepButton
import app.switchback.ui.ToastState
import app.switchback.ui.theme.Barlow
import app.switchback.ui.theme.BarlowCondensed
import app.switchback.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CompassScreen(toast: ToastState, vm: CompassViewModel = viewModel()) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val reducedMotion = remember { animationsOff(context) }

    var steer by remember { mutableStateOf(CompassMath.steer(vm.heading, vm.target)) }
    var showNoSensorNote by remember { mutableStateOf(false) }
    var calibrating by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }

    // Sensor readings while the screen is visible.
    LaunchedEffect(vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.sensor.readings().collect(vm::onReading)
        }
    }
    // The prototype gives the sensor 2.5 s before switching to manual turning.
    LaunchedEffect(vm) {
        delay(2500)
        vm.onNoData()
        showNoSensorNote = !vm.hasSensorData
    }
    // Per-frame smoothing, steer text and the arrival buzz.
    LaunchedEffect(vm) {
        var last = 0L
        var wasOn = false
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 1 / 60.0 else (now - last) / 1e9
                last = now
                val s = vm.tick(dt)
                if (s.onHeading && !wasOn && vm.locked) buzz(context)
                wasOn = s.onHeading
                steer = s
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) scope.launch { fillDeclination(context, vm, toast) }
        else toast.show("Set the declination for your area with − and +.")
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val dialSize = min(min(maxWidth * .84f, maxHeight * .44f), 380.dp)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                CompassDial(
                    palette = p,
                    heading = vm.heading,
                    target = vm.target,
                    locked = vm.locked,
                    onHeading = steer.onHeading,
                    manualTurn = !vm.hasSensorData,
                    onRingDrag = vm::rotateTarget,
                    onRingRelease = vm::commitTarget,
                    onCenterDrag = vm::rotateSim,
                    onLockedTouch = {
                        scope.launch {
                            shake.snapTo(0f)
                            shake.animateTo(0f, keyframes { durationMillis = 350; -6f at 87; 6f at 262 })
                        }
                        toast.show("Unlock to change the heading")
                    },
                    modifier = Modifier.size(dialSize).aspectRatio(1f).offset(x = shake.value.dp),
                )

                Readout(heading = vm.heading, steer = steer)
                SensorLine(vm.status, vm.upright)
                if (showNoSensorNote && !vm.hasSensorData) {
                    Text(
                        "No compass sensor found. Drag the center of the dial to turn.",
                        Modifier.background(p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                        style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2, textAlign = TextAlign.Center),
                    )
                }

                Column(Modifier.widthIn(max = 400.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ButtonRow(Modifier.fillMaxWidth()) {
                        SbButton("Set to current", vm::setToCurrent, Modifier.weight(1f), enabled = !vm.locked)
                        SbButton(
                            if (vm.locked) "Unlock" else "Lock heading",
                            {
                                val nowLocked = vm.toggleLock()
                                toast.show(if (nowLocked) "Heading locked at ${CompassMath.wholeDegrees(vm.target)}°" else "Heading unlocked")
                            },
                            Modifier.weight(1f),
                            primary = true,
                        )
                    }
                    Text(
                        if (vm.locked) "Locked at ${CompassMath.wholeDegrees(vm.target)}°. Turn until the green marker sits under the orange index at the top of the phone."
                        else "Spin the outer ring with your thumb to set a heading, or point the phone at a landmark and tap Set to current. Then lock it.",
                        Modifier.widthIn(max = 320.dp),
                        style = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2, textAlign = TextAlign.Center),
                    )
                    NorthRow(
                        trueNorth = vm.trueNorth,
                        declination = vm.declination,
                        onSelect = { on ->
                            vm.selectTrueNorth(on)
                            if (on) {
                                if (hasLocationPermission(context)) scope.launch { fillDeclination(context, vm, toast) }
                                else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                            }
                        },
                        onStep = vm::stepDeclination,
                    )
                    SbLink("Compass seems off? Calibrate") { calibrating = true }
                }
            }
        }
        if (calibrating) {
            CalibrationOverlay(reducedMotion) {
                calibrating = false
                toast.show("Calibration complete")
            }
        }
    }
}

@Composable
private fun Readout(heading: Double, steer: CompassMath.Steer) {
    val p = LocalPalette.current
    val h = CompassMath.wholeDegrees(heading)
    val big = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 66.sp, color = p.ink, fontFeatureSettings = "tnum")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row {
            Text("$h", Modifier.alignByBaseline(), style = big)
            Text("°", Modifier.alignByBaseline(), style = big.copy(fontSize = 40.sp, color = p.ink2))
            Text(
                Angles.cardinal(h.toDouble()),
                // min-width 2.2em keeps the number from jumping as the cardinal name changes length.
                Modifier.alignByBaseline().padding(start = 10.dp).defaultMinSize(minWidth = 62.dp),
                style = big.copy(fontSize = 28.sp, color = p.ink2),
            )
        }
        Text(
            steer.text,
            Modifier.defaultMinSize(minHeight = 26.dp).padding(top = 2.dp),
            style = TextStyle(
                fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 19.sp,
                color = if (steer.onHeading) p.good else p.ink2,
            ),
        )
    }
}

@Composable
private fun SensorLine(status: SensorStatus, upright: Boolean) {
    val p = LocalPalette.current
    val (dot, text) = when (status) {
        SensorStatus.Searching -> p.ink2 to "Looking for the compass sensor…"
        SensorStatus.Live -> p.good to if (upright) "Compass live, sighting through the camera" else "Compass live"
        SensorStatus.NeedsCalibration -> p.warn to "Compass live, but it needs calibrating"
        SensorStatus.Missing -> p.warn to "No compass data yet"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(text, style = TextStyle(fontFamily = Barlow, fontSize = 13.sp, color = p.ink2, textAlign = TextAlign.Center))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NorthRow(trueNorth: Boolean, declination: Double, onSelect: (Boolean) -> Unit, onStep: (Int) -> Unit) {
    val p = LocalPalette.current
    val label = TextStyle(fontFamily = Barlow, fontSize = 14.sp, color = p.ink2)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("North", Modifier.align(Alignment.CenterVertically), style = label)
        Segmented(
            modifier = Modifier.align(Alignment.CenterVertically),
            options = listOf(false to "Magnetic", true to "True"),
            selected = trueNorth,
            onSelect = onSelect,
            fontSize = 14.sp,
            minHeight = 32.dp,
            hPad = 10.dp,
        )
        if (trueNorth) {
            Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StepButton("−", "Less declination") { onStep(-1) }
                Text(CompassMath.formatDeclination(declination), style = label)
                StepButton("+", "More declination") { onStep(1) }
            }
        }
    }
}

private suspend fun fillDeclination(context: Context, vm: CompassViewModel, toast: ToastState) {
    val d = Declination.current(context)
    if (d == null) {
        toast.show("No location fix yet. Set the declination for your area with − and +.")
    } else {
        vm.updateDeclination(d)
        toast.show("Declination set to ${CompassMath.formatDeclination(d)} for where you are")
    }
}

private fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun animationsOff(context: Context) =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private fun buzz(context: Context) {
    val v = context.getSystemService(Vibrator::class.java) ?: return
    if (v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
}
