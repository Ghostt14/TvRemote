package com.openremote.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openremote.app.RemoteViewModel
import com.openremote.app.model.*

@Composable
fun RemoteApp(vm: RemoteViewModel) {
    val tvs by vm.tvs.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hdmi by vm.hdmi.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()

    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var mode by rememberSaveable { mutableStateOf(ControlMode.DPAD) }
    var channelMode by rememberSaveable { mutableStateOf(false) }

    var showPicker by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showInputs by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }
    var showAddIp by remember { mutableStateOf(false) }
    var editHdmi by remember { mutableStateOf<Int?>(null) }

    // Stable lambdas so long-lived gesture handlers never hold stale copies.
    val send = remember { { k: Key -> vm.key(k) } }
    val tick = remember { { if (vm.settings.value.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }

    LaunchedEffect(Unit) {
        vm.toast.collect { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
    }
    // First launch with no TVs: open the picker so the user can scan.
    LaunchedEffect(Unit) { if (vm.tvs.value.isEmpty()) showPicker = true }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        TopBar(
            tv = current, conn = conn,
            onPower = { tick(); send(Key.POWER) },
            onPick = { showPicker = true },
            onInfo = { showInfo = true },
            onSettings = { showSettings = true }
        )
        Spacer(Modifier.height(10.dp))
        ModeToggle(mode) { mode = it }
        Spacer(Modifier.height(14.dp))
        ControlArea(mode, channelMode, { channelMode = it }, settings, send, tick)
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundAction(Icons.AutoMirrored.Filled.ArrowBack, "Back") { tick(); send(Key.BACK) }
            RoundAction(Icons.Default.Home, "Home") { tick(); send(Key.HOME) }
            RoundAction(Icons.Default.Mic, "Voice") {
                tick(); send(Key.MIC)
                Toast.makeText(ctx, "Assistant key sent. Voice typing is coming soon.", Toast.LENGTH_SHORT).show()
            }
            RoundAction(Icons.Default.Keyboard, "Keyboard") { showKeyboard = true }
            RoundAction(Icons.AutoMirrored.Filled.VolumeOff, "Mute") { tick(); send(Key.MUTE) }
        }

        Spacer(Modifier.height(20.dp))
        Text("Apps", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth()) {
            Catalog.featured.forEach { app ->
                Tile(Modifier.weight(1f), app.name, onClick = { tick(); vm.launch(app) }) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Color(app.color)), contentAlignment = Alignment.Center) {
                        Text(app.name.first().toString(), color = Color.White, fontSize = 20.sp)
                    }
                }
            }
            Tile(Modifier.weight(1f), "More", onClick = { showApps = true }) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Panel), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Apps, "More apps", tint = Color.White)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text("Inputs", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth()) {
            (1..4).forEach { i ->
                val d = hdmi[i] ?: HdmiDevice.GENERIC
                InputTile(Modifier.weight(1f), i, d, onClick = { tick(); vm.input(i) }, onLong = { editHdmi = i })
            }
            Tile(Modifier.weight(1f), "More", onClick = { showInputs = true }) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Panel), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Apps, "More inputs", tint = Color.White)
                }
            }
        }
        Text("Long-press an input to say what's plugged in.", color = Dim, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        Spacer(Modifier.height(24.dp))
    }

    if (showPicker) TvPickerSheet(
        tvs, current, conn, scanning,
        onSelect = { vm.select(it); showPicker = false },
        onRemove = { vm.remove(it) },
        onScan = { vm.scan() },
        onAddIp = { showAddIp = true },
        onDemo = { vm.addDemo(); showPicker = false },
        onDismiss = { showPicker = false }
    )
    if (showAddIp) AddIpDialog(
        onAdd = { ip, brand -> vm.addManual(ip, brand); showAddIp = false; showPicker = false },
        onDismiss = { showAddIp = false }
    )
    if (showApps) AppsSheet(onPick = { vm.launch(it); showApps = false }, onDismiss = { showApps = false })
    if (showInputs) InputsSheet(hdmi, onPick = { vm.input(it); showInputs = false }, onLong = { editHdmi = it }, onDismiss = { showInputs = false })
    if (showSettings) SettingsSheet(settings, vm::setSettings) { showSettings = false }
    if (showInfo) TvInfoDialog(current, conn) { showInfo = false }
    if (showKeyboard) KeyboardDialog(onSend = { vm.text(it) }, onEnter = { send(Key.OK) }) { showKeyboard = false }
    editHdmi?.let { i ->
        HdmiTypeDialog(i, hdmi[i] ?: HdmiDevice.GENERIC, onPick = { vm.setHdmiDevice(i, it); editHdmi = null }) { editHdmi = null }
    }
}

@Composable
private fun TopBar(tv: Tv?, conn: ConnState, onPower: () -> Unit, onPick: () -> Unit, onInfo: () -> Unit, onSettings: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val (dot, status) = when (conn) {
        ConnState.Idle -> Dim to "No TV selected"
        ConnState.Connecting -> Warn to "Connecting…"
        is ConnState.Connected -> Good to conn.note
        is ConnState.Failed -> Danger to conn.reason
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPower, modifier = Modifier.size(46.dp).background(Panel, CircleShape)) {
            Icon(Icons.Default.PowerSettingsNew, "Power", tint = Danger)
        }
        Column(
            Modifier.weight(1f).padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onPick).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(dot, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(tv?.name ?: "Add a TV", fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Default.ArrowDropDown, "Switch TV", tint = Dim)
            }
            Text(status, color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(46.dp).background(Panel, CircleShape)) {
                Icon(Icons.Default.MoreVert, "Menu")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("TV settings") }, leadingIcon = { Icon(Icons.Default.Tv, null) }, onClick = { menu = false; onInfo() })
                DropdownMenuItem(text = { Text("App settings") }, leadingIcon = { Icon(Icons.Default.Settings, null) }, onClick = { menu = false; onSettings() })
            }
        }
    }
}

@Composable
private fun ModeToggle(mode: ControlMode, onSelect: (ControlMode) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Panel).padding(4.dp)) {
        listOf(
            Triple(ControlMode.DPAD, "D-pad", Icons.Default.Gamepad),
            Triple(ControlMode.TRACKPAD, "Trackpad", Icons.Default.TouchApp),
            Triple(ControlMode.GYRO, "Gyro", Icons.Default.Sensors)
        ).forEach { (m, label, icon) ->
            val sel = m == mode
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                    .background(if (sel) Accent else Color.Transparent)
                    .clickable { onSelect(m) }.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = if (sel) Color(0xFF0B1020) else Dim, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, color = if (sel) Color(0xFF0B1020) else Dim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    RepeatBox(Modifier.size(58.dp).clip(CircleShape).background(Panel), repeat = false, onPress = onClick) { p ->
        Icon(icon, label, tint = if (p) Accent else Color.White)
    }
}

@Composable
fun Tile(modifier: Modifier, label: String, onClick: () -> Unit, onLong: (() -> Unit)? = null, icon: @Composable () -> Unit) {
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLong)
    Column(
        modifier.pointerInput(Unit) {
            detectTapGestures(onTap = { click() }, onLongPress = { long?.invoke() })
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Text(label, color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

fun deviceIcon(d: HdmiDevice): ImageVector = when (d) {
    HdmiDevice.GENERIC -> Icons.Default.SettingsInputHdmi
    HdmiDevice.PS5, HdmiDevice.XBOX -> Icons.Default.SportsEsports
    HdmiDevice.SWITCH -> Icons.Default.VideogameAsset
    HdmiDevice.APPLE_TV, HdmiDevice.STREAMER -> Icons.Default.Cast
    HdmiDevice.PC -> Icons.Default.Computer
    HdmiDevice.CABLE -> Icons.Default.LiveTv
}

fun deviceColor(d: HdmiDevice): Color = when (d) {
    HdmiDevice.GENERIC -> Panel
    HdmiDevice.PS5 -> Color(0xFF2D6BFF)
    HdmiDevice.XBOX -> Color(0xFF107C10)
    HdmiDevice.SWITCH -> Color(0xFFE60012)
    HdmiDevice.APPLE_TV -> Color(0xFF555B66)
    HdmiDevice.PC -> Color(0xFF6B4DE6)
    HdmiDevice.CABLE -> Color(0xFFB8860B)
    HdmiDevice.STREAMER -> Color(0xFF2A8C82)
}

/** 1..4 = HDMI, 5 = tuner, 6 = AV */
@Composable
fun InputTile(modifier: Modifier, index: Int, device: HdmiDevice, onClick: () -> Unit, onLong: (() -> Unit)? = null) {
    val label = when (index) {
        in 1..4 -> if (device == HdmiDevice.GENERIC) "HDMI $index" else device.label
        5 -> "Tuner"
        else -> "AV"
    }
    val icon = when (index) { 5 -> Icons.Default.LiveTv; 6 -> Icons.Default.Cable; else -> deviceIcon(device) }
    val color = if (index in 1..4) deviceColor(device) else Panel
    Tile(modifier, label, onClick, onLong) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = Color.White)
        }
    }
}
