package com.openremote.app.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import com.openremote.app.model.ControlMode
import com.openremote.app.model.Key
import com.openremote.app.model.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** A pressable area: fires immediately on touch-down, then repeats while held (like a real remote). */
@Composable
fun RepeatBox(
    modifier: Modifier = Modifier,
    repeat: Boolean = true,
    onPress: () -> Unit,
    content: @Composable BoxScope.(Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(onPress)
    Box(
        modifier
            .background(if (pressed) Panel2 else Color.Transparent)
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    pressed = true
                    current()
                    val job = if (repeat) scope.launch {
                        delay(380)
                        while (true) { current(); delay(85) }
                    } else null
                    try { tryAwaitRelease() } finally { job?.cancel(); pressed = false }
                })
            },
        contentAlignment = Alignment.Center
    ) { content(pressed) }
}

private fun dpadRegion(x: Float, y: Float, w: Float, h: Float): Key? {
    val dx = x - w / 2f
    val dy = y - h / 2f
    val r = kotlin.math.sqrt(dx * dx + dy * dy)
    val outer = minOf(w, h) / 2f
    return when {
        r > outer -> null
        r <= outer * 0.40f -> Key.OK
        abs(dx) > abs(dy) -> if (dx > 0) Key.RIGHT else Key.LEFT
        else -> if (dy > 0) Key.DOWN else Key.UP
    }
}

/** Round pad split into four wedges (diagonal cuts) around a centre OK button; each wedge is one touch area. */
@Composable
fun DPad(size: androidx.compose.ui.unit.Dp, send: (Key) -> Unit, tick: () -> Unit) {
    var pressed by remember { mutableStateOf<Key?>(null) }
    val scope = rememberCoroutineScope()
    val curSend by rememberUpdatedState(send)
    val curTick by rememberUpdatedState(tick)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Panel)
            .pointerInput(Unit) {
                val w = this.size.width.toFloat()
                val h = this.size.height.toFloat()
                detectTapGestures(onPress = { pos ->
                    val k = dpadRegion(pos.x, pos.y, w, h)
                    if (k != null) {
                        pressed = k
                        curTick(); curSend(k)
                        val job = if (k != Key.OK) scope.launch {
                            delay(380)
                            while (true) { curSend(k); delay(85) }
                        } else null
                        try { tryAwaitRelease() } finally { job?.cancel(); pressed = null }
                    }
                })
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val c = center
            val start = when (pressed) {
                Key.UP -> 225f; Key.RIGHT -> 315f; Key.DOWN -> 45f; Key.LEFT -> 135f; else -> null
            }
            if (start != null) {
                drawArc(
                    color = Panel2, startAngle = start, sweepAngle = 90f, useCenter = true,
                    topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r)
                )
            }
            for (a in listOf(45.0, 135.0, 225.0, 315.0)) {
                val d = Offset(Math.cos(Math.toRadians(a)).toFloat(), Math.sin(Math.toRadians(a)).toFloat())
                drawLine(Panel2, c + d * (0.40f * r), c + d * r, strokeWidth = 2.dp.toPx())
            }
            drawCircle(if (pressed == Key.OK) Panel2 else Accent, radius = 0.40f * r, center = c)
        }
        val arrow = Modifier.size(38.dp)
        Icon(Icons.Default.KeyboardArrowUp, "Up", tint = Color.White, modifier = arrow.align(Alignment.TopCenter).offset(y = size * 0.11f))
        Icon(Icons.Default.KeyboardArrowDown, "Down", tint = Color.White, modifier = arrow.align(Alignment.BottomCenter).offset(y = -size * 0.11f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Left", tint = Color.White, modifier = arrow.align(Alignment.CenterStart).offset(x = size * 0.11f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Right", tint = Color.White, modifier = arrow.align(Alignment.CenterEnd).offset(x = -size * 0.11f))
        Text("OK", color = if (pressed == Key.OK) Color.White else Color(0xFF0B1020), fontSize = 22.sp, modifier = Modifier.align(Alignment.Center))
    }
}

@Composable
fun TrackPad(modifier: Modifier, sens: Float, send: (Key) -> Unit, tick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(30.dp))
            .background(Panel)
            .pointerInput(Unit) { detectTapGestures(onTap = { tick(); send(Key.OK) }) }
            .pointerInput(sens) {
                var ax = 0f
                var ay = 0f
                val step = 34.dp.toPx() / sens
                detectDragGestures(onDragStart = { ax = 0f; ay = 0f }) { change, d ->
                    change.consume()
                    ax += d.x; ay += d.y
                    if (abs(ax) >= abs(ay)) {
                        while (abs(ax) >= step) { send(if (ax > 0) Key.RIGHT else Key.LEFT); tick(); ax -= step * sign(ax); ay = 0f }
                    } else {
                        while (abs(ay) >= step) { send(if (ay > 0) Key.DOWN else Key.UP); tick(); ay -= step * sign(ay); ax = 0f }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("Swipe to move\nTap to select", color = Dim, textAlign = TextAlign.Center, fontSize = 14.sp)
    }
}

/** Wii-style: hold the pad, point/tilt the phone (screen up, top toward the TV). Quick tap = OK. */
@Composable
fun GyroPad(modifier: Modifier, sens: Float, send: (Key) -> Unit, tick: () -> Unit) {
    val ctx = LocalContext.current
    var active by remember { mutableStateOf(false) }
    val hasGyro = remember {
        (ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
    }
    val currentSend by rememberUpdatedState(send)
    val currentTick by rememberUpdatedState(tick)

    DisposableEffect(active, sens) {
        if (!active || !hasGyro) return@DisposableEffect onDispose { }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        var ax = 0f
        var az = 0f
        var last = 0L
        val th = 0.10f / sens
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (last == 0L) { last = e.timestamp; return }
                val dt = (e.timestamp - last) / 1e9f
                last = e.timestamp
                val wx = e.values[0]
                val wz = e.values[2]
                if (abs(wx) > 0.06f) ax += wx * dt
                if (abs(wz) > 0.06f) az += wz * dt
                if (az >= th) { currentSend(Key.LEFT); currentTick(); az -= th }
                else if (az <= -th) { currentSend(Key.RIGHT); currentTick(); az += th }
                if (ax >= th) { currentSend(Key.UP); currentTick(); ax -= th }
                else if (ax <= -th) { currentSend(Key.DOWN); currentTick(); ax += th }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) { }
        }
        sm.registerListener(l, gyro, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(l) }
    }

    Box(
        modifier
            .clip(RoundedCornerShape(30.dp))
            .background(if (active) Panel2 else Panel)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val t0 = System.currentTimeMillis()
                    active = true
                    tryAwaitRelease()
                    active = false
                    if (System.currentTimeMillis() - t0 < 220) { currentTick(); currentSend(Key.OK) }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (!hasGyro) "No gyroscope on this phone"
            else if (active) "Aiming…" else "Hold and tilt to move\nQuick tap to select",
            color = if (active) Accent else Dim, textAlign = TextAlign.Center, fontSize = 14.sp
        )
    }
}

/** "Slider mode" for volume: the whole panel is the slider. Dragging fires fast up/down presses, then it settles back (we can't read the real level). */
@Composable
fun VolumeSlider(modifier: Modifier, send: (Key) -> Unit, tick: () -> Unit) {
    val steps = 24
    var frac by remember { mutableFloatStateOf(0.5f) }
    var dragging by remember { mutableStateOf(false) }
    var h by remember { mutableIntStateOf(1) }
    var lastStep by remember { mutableIntStateOf(steps / 2) }
    val reset = { dragging = false; frac = 0.5f; lastStep = steps / 2 }
    val shown by animateFloatAsState(frac, if (dragging) snap<Float>() else spring<Float>(), label = "vol")
    Box(
        modifier
            .onSizeChanged { h = it.height.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragStart = { dragging = true }, onDragEnd = reset, onDragCancel = reset) { change, dy ->
                    change.consume()
                    frac = (frac - dy / h).coerceIn(0f, 1f)
                    val s = (frac * steps).toInt()
                    while (lastStep < s) { lastStep++; send(Key.VOL_UP); tick() }
                    while (lastStep > s) { lastStep--; send(Key.VOL_DOWN); tick() }
                }
            }
    ) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(shown.coerceIn(0.02f, 1f)).background(Accent.copy(alpha = 0.40f)))
        Icon(Icons.Default.KeyboardArrowUp, "Louder", tint = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).size(30.dp))
        Icon(Icons.Default.KeyboardArrowDown, "Quieter", tint = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).size(30.dp))
    }
}

@Composable
private fun RockerButton(modifier: Modifier, icon: ImageVector, key: Key, send: (Key) -> Unit, tick: () -> Unit) {
    RepeatBox(modifier.fillMaxWidth(), onPress = { tick(); send(key) }) { p ->
        Icon(icon, key.name, tint = if (p) Accent else Color.White, modifier = Modifier.size(34.dp))
    }
}

@Composable
private fun UpDown(upKey: Key, downKey: Key, send: (Key) -> Unit, tick: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        RockerButton(Modifier.weight(1f), Icons.Default.KeyboardArrowUp, upKey, send, tick)
        RockerButton(Modifier.weight(1f), Icons.Default.KeyboardArrowDown, downKey, send, tick)
    }
}

/** The big pad: D-pad, trackpad or gyro area. */
@Composable
fun PadArea(mode: ControlMode, settings: Settings, send: (Key) -> Unit, tick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = maxWidth.coerceAtMost(270.dp)
        when (mode) {
            ControlMode.DPAD -> DPad(side, send, tick)
            ControlMode.TRACKPAD -> TrackPad(Modifier.fillMaxWidth().height(270.dp), settings.trackpadSens, send, tick)
            ControlMode.GYRO -> GyroPad(Modifier.fillMaxWidth().height(270.dp), settings.gyroSens, send, tick)
        }
    }
}

/**
 * Volume panel on the left of the pair; the channel panel waits off to the right.
 * Swipe the small header sideways: volume shrinks and slides out to the left while channels slide in from the right.
 */
@Composable
fun Rocker(
    modifier: Modifier,
    channelMode: Boolean,
    onChannelMode: (Boolean) -> Unit,
    settings: Settings,
    send: (Key) -> Unit,
    tick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val prog = remember { Animatable(if (channelMode) 1f else 0f) }
    var headW by remember { mutableIntStateOf(1) }
    var bodyW by remember { mutableIntStateOf(1) }
    val settle = {
        val target = if (prog.value > 0.5f) 1f else 0f
        onChannelMode(target == 1f)
        tick()
        scope.launch { prog.animateTo(target, tween(240)) }
        Unit
    }
    Column(modifier.clip(RoundedCornerShape(26.dp)).background(Panel)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { headW = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragEnd = { settle() }, onDragCancel = { settle() }) { change, dx ->
                        change.consume()
                        scope.launch { prog.snapTo((prog.value - dx / headW * 1.6f).coerceIn(0f, 1f)) }
                    }
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.SwapHoriz, "Swipe to switch volume / channel", tint = Dim, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (prog.value > 0.5f) "CH" else "VOL", color = Color.White, fontSize = 12.sp)
        }
        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { bodyW = it.width.coerceAtLeast(1) }) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val p = prog.value
                    translationX = -p * bodyW
                    scaleX = 1f - 0.35f * p
                    scaleY = scaleX
                    alpha = 1f - p
                }
            ) {
                if (settings.volumeSlider) VolumeSlider(Modifier.fillMaxSize(), send, tick)
                else UpDown(Key.VOL_UP, Key.VOL_DOWN, send, tick)
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val p = prog.value
                    translationX = (1f - p) * bodyW
                    scaleX = 0.65f + 0.35f * p
                    scaleY = scaleX
                    alpha = p
                }
            ) {
                UpDown(Key.CH_UP, Key.CH_DOWN, send, tick)
            }
        }
    }
}
