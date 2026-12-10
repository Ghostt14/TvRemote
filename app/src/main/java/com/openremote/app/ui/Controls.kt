package com.openremote.app.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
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

@Composable
private fun BoxScope.Arrow(icon: ImageVector, at: Alignment, key: Key, send: (Key) -> Unit, tick: () -> Unit) {
    RepeatBox(Modifier.align(at).padding(8.dp).size(58.dp).clip(CircleShape), onPress = { tick(); send(key) }) { p ->
        Icon(icon, key.name, tint = if (p) Accent else Color.White, modifier = Modifier.size(34.dp))
    }
}

@Composable
fun DPad(size: androidx.compose.ui.unit.Dp, send: (Key) -> Unit, tick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Panel)) {
        Arrow(Icons.Default.KeyboardArrowUp, Alignment.TopCenter, Key.UP, send, tick)
        Arrow(Icons.Default.KeyboardArrowDown, Alignment.BottomCenter, Key.DOWN, send, tick)
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, Alignment.CenterStart, Key.LEFT, send, tick)
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, Alignment.CenterEnd, Key.RIGHT, send, tick)
        RepeatBox(
            Modifier.align(Alignment.Center).size(70.dp).clip(CircleShape).background(Accent),
            repeat = false,
            onPress = { tick(); send(Key.OK) }
        ) { p ->
            Text("OK", color = if (p) Color.White else Color(0xFF0B1020), fontSize = 18.sp)
        }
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

/** "Slider mode" for volume: dragging only fires fast up/down presses, then recentres (we can't read the real level). */
@Composable
fun VolumeSlider(modifier: Modifier, send: (Key) -> Unit, tick: () -> Unit) {
    val steps = 24
    var frac by remember { mutableFloatStateOf(0.5f) }
    var h by remember { mutableIntStateOf(1) }
    var lastStep by remember { mutableIntStateOf(steps / 2) }
    val reset = { frac = 0.5f; lastStep = steps / 2 }
    Box(
        modifier
            .onSizeChanged { h = it.height.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = reset, onDragCancel = reset) { change, dy ->
                    change.consume()
                    frac = (frac - dy / h).coerceIn(0f, 1f)
                    val s = (frac * steps).toInt()
                    while (lastStep < s) { lastStep++; send(Key.VOL_UP); tick() }
                    while (lastStep > s) { lastStep--; send(Key.VOL_DOWN); tick() }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.fillMaxHeight().padding(vertical = 6.dp).width(30.dp).clip(RoundedCornerShape(15.dp)).background(Panel2)) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(frac.coerceAtLeast(0.06f)).background(Accent))
        }
    }
}

@Composable
private fun RockerButton(modifier: Modifier, icon: ImageVector, key: Key, send: (Key) -> Unit, tick: () -> Unit) {
    RepeatBox(modifier.fillMaxWidth(), onPress = { tick(); send(key) }) { p ->
        Icon(icon, key.name, tint = if (p) Accent else Color.White, modifier = Modifier.size(36.dp))
    }
}

@Composable
fun ControlArea(
    mode: ControlMode,
    channelMode: Boolean,
    onChannelMode: (Boolean) -> Unit,
    settings: Settings,
    send: (Key) -> Unit,
    tick: () -> Unit
) {
    val rockerW = 68.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(272.dp)) {
        val railPx = with(LocalDensity.current) { (maxWidth - rockerW).toPx() }
        val x = remember(railPx) { Animatable(if (channelMode) railPx else 0f) }
        val scope = rememberCoroutineScope()
        val padW = (maxWidth - (rockerW + 8.dp) * 2).coerceAtLeast(130.dp)

        Box(Modifier.align(Alignment.Center)) {
            when (mode) {
                ControlMode.DPAD -> DPad(padW.coerceAtMost(200.dp), send, tick)
                ControlMode.TRACKPAD -> TrackPad(Modifier.width(padW).height(250.dp), settings.trackpadSens, send, tick)
                ControlMode.GYRO -> GyroPad(Modifier.width(padW).height(250.dp), settings.gyroSens, send, tick)
            }
        }

        val settle = {
            val t = if (x.value > railPx / 2) railPx else 0f
            onChannelMode(t > 0f)
            scope.launch { x.animateTo(t) }
            Unit
        }

        Column(
            Modifier
                .offset { IntOffset(x.value.roundToInt(), 0) }
                .width(rockerW)
                .fillMaxHeight()
                .clip(RoundedCornerShape(34.dp))
                .background(Panel),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .pointerInput(railPx) {
                        detectHorizontalDragGestures(onDragEnd = { settle() }, onDragCancel = { settle() }) { change, dx ->
                            change.consume()
                            scope.launch { x.snapTo((x.value + dx).coerceIn(0f, railPx)) }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.SwapHoriz, "Drag to switch volume / channel", tint = Dim, modifier = Modifier.size(18.dp))
                Text(if (channelMode) "CH" else "VOL", color = Accent, fontSize = 12.sp)
            }
            if (settings.volumeSlider && !channelMode) {
                VolumeSlider(Modifier.weight(1f).fillMaxWidth(), send, tick)
            } else {
                RockerButton(Modifier.weight(1f), Icons.Default.KeyboardArrowUp, if (channelMode) Key.CH_UP else Key.VOL_UP, send, tick)
                RockerButton(Modifier.weight(1f), Icons.Default.KeyboardArrowDown, if (channelMode) Key.CH_DOWN else Key.VOL_DOWN, send, tick)
            }
        }
    }
}
