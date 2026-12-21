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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.hypot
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

private fun dpadRegion(x: Float, y: Float, w: Float, h: Float, half: Float): Key {
    val dx = x - w / 2f
    val dy = y - h / 2f
    if (abs(dx) <= half && abs(dy) <= half) return Key.OK
    return if (abs(dx) / w > abs(dy) / h) { if (dx > 0) Key.RIGHT else Key.LEFT } else { if (dy > 0) Key.DOWN else Key.UP }
}

/** Rounded-square pad cut into four wedges (cuts run to the corners) around a centre OK button. */
@Composable
fun DPad(width: androidx.compose.ui.unit.Dp, send: (Key) -> Unit, tick: () -> Unit) {
    var pressed by remember { mutableStateOf<Key?>(null) }
    val scope = rememberCoroutineScope()
    val curSend by rememberUpdatedState(send)
    val curTick by rememberUpdatedState(tick)
    Box(
        Modifier
            .width(width)
            .height(width * 0.89f)
            .clip(RoundedCornerShape(38.dp))
            .background(Panel)
            .pointerInput(Unit) {
                val w = this.size.width.toFloat()
                val h = this.size.height.toFloat()
                val okHalf = 31.dp.toPx()
                detectTapGestures(onPress = { pos ->
                    val k = dpadRegion(pos.x, pos.y, w, h, okHalf)
                    pressed = k
                    curTick(); curSend(k)
                    val job = if (k != Key.OK) scope.launch {
                        delay(350)
                        while (true) { curSend(k); delay(80) }
                    } else null
                    try { tryAwaitRelease() } finally { job?.cancel(); pressed = null }
                })
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val c = center
            val tl = Offset(0f, 0f); val tr = Offset(w, 0f); val bl = Offset(0f, h); val br = Offset(w, h)
            val wedge = when (pressed) {
                Key.UP -> listOf(tl, tr); Key.DOWN -> listOf(bl, br)
                Key.LEFT -> listOf(tl, bl); Key.RIGHT -> listOf(tr, br)
                else -> null
            }
            if (wedge != null) {
                val path = Path().apply {
                    moveTo(c.x, c.y); lineTo(wedge[0].x, wedge[0].y); lineTo(wedge[1].x, wedge[1].y); close()
                }
                drawPath(path, Panel2)
            }
            val hf = 31.dp.toPx()
            for (corner in listOf(tl, tr, bl, br)) {
                val sx = if (corner.x > c.x) 1f else -1f
                val sy = if (corner.y > c.y) 1f else -1f
                drawLine(Panel2, Offset(c.x + sx * hf, c.y + sy * hf), corner, strokeWidth = 2.dp.toPx())
            }
            drawRoundRect(
                if (pressed == Key.OK) Panel2 else Accent,
                topLeft = Offset(c.x - hf, c.y - hf), size = Size(2 * hf, 2 * hf), cornerRadius = CornerRadius(12.dp.toPx())
            )
        }
        val arrow = Modifier.size(36.dp)
        Icon(Icons.Default.KeyboardArrowUp, "Up", tint = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp).then(arrow))
        Icon(Icons.Default.KeyboardArrowDown, "Down", tint = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).then(arrow))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Left", tint = Color.White, modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp).then(arrow))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Right", tint = Color.White, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).then(arrow))
        Text("OK", color = if (pressed == Key.OK) Color.White else Color(0xFF0B1020), fontSize = 20.sp, modifier = Modifier.align(Alignment.Center))
    }
}

private fun dirOf(x: Float, y: Float): Key =
    if (abs(x) >= abs(y)) { if (x > 0) Key.RIGHT else Key.LEFT } else { if (y > 0) Key.DOWN else Key.UP }

/**
 * A quick flick sends exactly ONE key. Keep the finger moving past ~0.25 s and it turns into
 * continuous scrolling (one key per step of movement). A tap is OK.
 */
@Composable
fun TrackPad(modifier: Modifier, sens: Float, send: (Key) -> Unit, tick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(30.dp))
            .background(Panel)
            .pointerInput(sens) {
                val tapSlop = 10.dp.toPx()
                val flickMin = 16.dp.toPx()
                val step = 46.dp.toPx() / sens
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var tx = 0f; var ty = 0f
                    var ax = 0f; var ay = 0f
                    var moved = false
                    var continuous = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            if (!continuous) {
                                if (!moved) { tick(); send(Key.OK) }
                                else if (hypot(tx, ty) >= flickMin) { tick(); send(dirOf(tx, ty)) }
                            }
                            break
                        }
                        val d = ch.positionChange()
                        tx += d.x; ty += d.y
                        if (!moved && hypot(tx, ty) > tapSlop) moved = true
                        if (moved) ch.consume()
                        if (moved && !continuous && ch.uptimeMillis - down.uptimeMillis > 230) {
                            continuous = true; ax = 0f; ay = 0f
                        }
                        if (continuous) {
                            ax += d.x; ay += d.y
                            if (abs(ax) >= abs(ay)) {
                                while (abs(ax) >= step) { send(if (ax > 0) Key.RIGHT else Key.LEFT); tick(); ax -= step * sign(ax); ay = 0f }
                            } else {
                                while (abs(ay) >= step) { send(if (ay > 0) Key.DOWN else Key.UP); tick(); ay -= step * sign(ay); ax = 0f }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("Flick to move\nTap to select", color = Dim, textAlign = TextAlign.Center, fontSize = 14.sp)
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

/**
 * "Slider mode" for volume. The panel shows the TV's volume as a big number over a flat fill.
 * To change it, press the top edge of the fill (the line) and hold for half a second, then drag.
 * Touches anywhere else are ignored, so brushing past never changes the volume by accident.
 */
@Composable
fun VolumeSlider(modifier: Modifier, level: Int, onSet: (Int) -> Unit, tick: () -> Unit) {
    var h by remember { mutableIntStateOf(1) }
    var grabbed by remember { mutableStateOf(false) }
    val curSet by rememberUpdatedState(onSet)
    val curLevel by rememberUpdatedState(level)
    val curTick by rememberUpdatedState(tick)
    Box(
        modifier
            .onSizeChanged { h = it.height.coerceAtLeast(1) }
            .pointerInput(Unit) {
                val reach = 36.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val lineY = h * (1f - curLevel / 100f)
                    if (abs(down.position.y - lineY) > reach) return@awaitEachGesture
                    var letGo = false
                    withTimeoutOrNull(500) { waitForUpOrCancellation(); letGo = true }
                    if (letGo) return@awaitEachGesture
                    grabbed = true
                    curTick()
                    val startLevel = curLevel
                    val startY = (currentEvent.changes.firstOrNull { it.id == down.id } ?: down).position.y
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        curSet((startLevel + 100f * (startY - ch.position.y) / h).roundToInt().coerceIn(0, 100))
                    }
                    grabbed = false
                }
            }
    ) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight((level / 100f).coerceIn(0.01f, 1f))
                .background(Accent.copy(alpha = if (grabbed) 0.45f else 0.30f))
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(if (grabbed) Color.White else Accent))
        }
        Text("$level", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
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

/** The big pad: D-pad, trackpad or gyro area. All share one fixed-height slot so nothing below jumps. */
@Composable
fun PadArea(mode: ControlMode, settings: Settings, send: (Key) -> Unit, tick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(262.dp), contentAlignment = Alignment.Center) {
        val w = maxWidth.coerceAtMost(260.dp)
        val wide = maxWidth.coerceAtMost(320.dp)
        when (mode) {
            ControlMode.DPAD -> DPad(w, send, tick)
            ControlMode.TRACKPAD -> TrackPad(Modifier.width(wide).height(236.dp), settings.trackpadSens, send, tick)
            ControlMode.GYRO -> GyroPad(Modifier.width(wide).height(236.dp), settings.gyroSens, send, tick)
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
    volume: Int,
    onVolume: (Int) -> Unit,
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
    Column(
        modifier.clip(RoundedCornerShape(26.dp)).drawBehind { drawRect(lerp(Panel, Color(0xFF080A0D), prog.value)) }
    ) {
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
                if (settings.volumeSlider) VolumeSlider(Modifier.fillMaxSize(), volume, onVolume, tick)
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
