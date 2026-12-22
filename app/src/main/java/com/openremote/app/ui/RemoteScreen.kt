package com.openremote.app.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openremote.app.RemoteViewModel
import com.openremote.app.model.*

@Composable
fun RemoteApp(vm: RemoteViewModel) {
    val found by vm.found.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val inputs by vm.inputs.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val icons by vm.icons.collectAsStateWithLifecycle()
    val pin by vm.pin.collectAsStateWithLifecycle()
    val volume by vm.volume.collectAsStateWithLifecycle()
    val pinnedApps by vm.pinnedApps.collectAsStateWithLifecycle()
    val pinnedInputs by vm.pinnedInputs.collectAsStateWithLifecycle()

    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var mode by rememberSaveable { mutableStateOf(ControlMode.DPAD) }
    var channelMode by rememberSaveable { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }

    var showPicker by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showInputs by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }
    var showAddIp by remember { mutableStateOf(false) }
    var editInput by remember { mutableStateOf<Int?>(null) }

    // Stable lambdas so long-lived gesture handlers never hold stale copies.
    val send = remember { { k: Key -> vm.key(k) } }
    val tick = remember { { if (vm.settings.value.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }

    LaunchedEffect(Unit) {
        vm.toast.collect { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
    }
    // Only when there is no remembered TV: open the finder straight away.
    LaunchedEffect(Unit) { if (vm.current.value == null) showPicker = true }
    // The finder scans only while it is open; once a TV is picked there's no reason to keep looking.
    LaunchedEffect(showPicker) { if (showPicker) vm.startScan() else vm.stopScan() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Bg)) {
    // The screen is fixed. The pad slot shrinks on short phones so everything always fits.
    val padSlot = (maxHeight - 556.dp).coerceIn(190.dp, 262.dp)
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        TopBar(
            tv = current,
            onPower = { tick(); send(Key.POWER) },
            onPick = { showPicker = true },
            onInfo = { showInfo = true },
            onSettings = { showSettings = true }
        )
        Spacer(Modifier.height(8.dp))
        ModeToggle(mode) { mode = it }
        Spacer(Modifier.height(12.dp))
        PadArea(mode, settings, padSlot, send, tick)
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth().height(170.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Rocker(Modifier.width(72.dp).fillMaxHeight(), channelMode, { channelMode = it }, settings, volume, { vm.setVolume(it) }, send, tick)
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.AutoMirrored.Filled.ArrowBack, "Back") { tick(); send(Key.BACK) }
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.Default.Home, "Home") { tick(); send(Key.HOME) }
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.Default.Mic, "Voice assistant") { tick(); send(Key.MIC) }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.Default.Menu, "Menu") { tick(); send(Key.MENU) }
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.Default.Keyboard, "Keyboard") { showKeyboard = true }
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.AutoMirrored.Filled.VolumeOff, "Mute") { tick(); send(Key.MUTE) }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.Default.SkipPrevious, "Previous") { tick(); send(Key.PREV) }
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play / pause") {
                        tick(); playing = !playing; send(Key.PLAY_PAUSE)
                    }
                    KeyBtn(Modifier.weight(1f).fillMaxHeight(), Icons.Default.SkipNext, "Next") { tick(); send(Key.NEXT) }
                }
            }
        }

        // Pinned items come first; the rest follow and can be reached by scrolling the row sideways.
        val rowApps = pinnedApps.mapNotNull { id -> apps.firstOrNull { it.id == id } } + apps.filter { it.id !in pinnedApps }
        if (rowApps.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
            ScrollRow(rowApps, { it.id }, { showApps = true }) { app, m ->
                AppTile(m, app, icons[app.id], false) { tick(); vm.launch(app) }
            }
        }

        Spacer(Modifier.height(14.dp))
        val rowInputs = pinnedInputs + (1..6).filter { it !in pinnedInputs }
        ScrollRow(rowInputs, { it }, { showInputs = true }) { i, m ->
            Tile(m, Panel, height = 44.dp, onClick = { tick(); vm.input(i) }, onLong = { editInput = i }) {
                InputContent(inputs[i] ?: defaultInput(i))
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showPicker) TvPickerSheet(
        found, current, scanning,
        onSelect = { vm.select(it); showPicker = false },
        onAddIp = { showAddIp = true },
        onDemo = { vm.addDemo(); showPicker = false },
        onDismiss = { showPicker = false }
    )
    if (showAddIp) AddIpDialog(
        onAdd = { ip, brand -> vm.addManual(ip, brand); showAddIp = false; showPicker = false },
        onDismiss = { showAddIp = false }
    )
    if (showApps) AppsSheet(apps, icons, pinnedApps, onPick = { vm.launch(it); showApps = false }, onTogglePin = { vm.togglePinApp(it) }, onDismiss = { showApps = false })
    pin?.let { req ->
        PinDialog(req, onSubmit = { vm.submitPin(it) }, onResend = { vm.resendPin() }, onDismiss = { vm.dismissPin() })
    }
    if (showInputs) InputsSheet(inputs, pinnedInputs, onPick = { vm.input(it); showInputs = false }, onLong = { editInput = it }, onTogglePin = { vm.togglePinInput(it) }, onDismiss = { showInputs = false })
    if (showSettings) SettingsSheet(settings, vm::setSettings) { showSettings = false }
    if (showInfo) TvInfoDialog(current) { showInfo = false }
    if (showKeyboard) KeyboardDialog(onSend = { vm.text(it) }) { showKeyboard = false }
    editInput?.let { i ->
        InputEditDialog(i, inputs[i] ?: defaultInput(i), onSave = { vm.setInputConfig(i, it); editInput = null }) { editInput = null }
    }
    }
}

@Composable
private fun TopBar(tv: Tv?, onPower: () -> Unit, onPick: () -> Unit, onInfo: () -> Unit, onSettings: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPower, modifier = Modifier.size(46.dp).background(Panel, CircleShape)) {
            Icon(Icons.Default.PowerSettingsNew, "Power", tint = Danger)
        }
        Row(
            Modifier.weight(1f).padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onPick).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tv?.name ?: "Add a TV", color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ArrowDropDown, "Switch TV", tint = Color.White)
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(46.dp).background(Panel, CircleShape)) {
                Icon(Icons.Default.MoreVert, "Menu", tint = Color.White)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("TV info") }, leadingIcon = { Icon(Icons.Default.Tv, null) }, onClick = { menu = false; onInfo() })
                DropdownMenuItem(text = { Text("App settings") }, leadingIcon = { Icon(Icons.Default.Settings, null) }, onClick = { menu = false; onSettings() })
            }
        }
    }
}

@Composable
private fun ModeToggle(mode: ControlMode, onSelect: (ControlMode) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(Panel).padding(3.dp)) {
            listOf(
                Triple(ControlMode.DPAD, "D-pad", Icons.Default.Gamepad),
                Triple(ControlMode.TRACKPAD, "Trackpad", Icons.Default.TouchApp),
                Triple(ControlMode.GYRO, "Gyro", Icons.Default.Sensors)
            ).forEach { (m, label, icon) ->
                val sel = m == mode
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (sel) Accent else Color.Transparent)
                        .clickable { onSelect(m) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, label, tint = if (sel) Color(0xFF0B1020) else Dim, modifier = Modifier.size(16.dp))
                    if (sel) {
                        Spacer(Modifier.width(5.dp))
                        Text(label, color = Color(0xFF0B1020), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyBtn(modifier: Modifier, icon: ImageVector, label: String, onClick: () -> Unit) {
    RepeatBox(modifier.clip(RoundedCornerShape(16.dp)).background(Panel), repeat = false, onPress = onClick) { p ->
        Icon(icon, label, tint = if (p) Accent else Color.White, modifier = Modifier.size(22.dp))
    }
}

/** Small rectangular launcher tile. */
@Composable
fun Tile(
    modifier: Modifier, color: Color, height: Dp = 46.dp,
    onClick: () -> Unit, onLong: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLong)
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .pointerInput(Unit) { detectTapGestures(onTap = { click() }, onLongPress = { long?.invoke() }) },
        contentAlignment = Alignment.Center,
        content = content
    )
}

private val fallbackColors = listOf(0xFF3B5BDB, 0xFF0CA678, 0xFFE8590C, 0xFF9C36B5, 0xFFC2255C, 0xFF1098AD)

/** A small rectangle for an installed app: its real icon if the TV gave one, else our logo, else a letter. */
@Composable
fun AppTile(modifier: Modifier, app: TvApp, icon: androidx.compose.ui.graphics.ImageBitmap?, showName: Boolean, pinned: Boolean = false, pinMode: Boolean = false, onClick: () -> Unit) {
    val entry = Catalog.match(app.name)
    val color = when {
        icon != null -> Panel2
        entry != null -> Color(entry.color)
        else -> Color(fallbackColors[(app.name.hashCode() and 0x7FFFFFFF) % fallbackColors.size])
    }
    Tile(modifier, color, height = if (showName) 46.dp else 44.dp, onClick = onClick) {
        if (icon != null) {
            Image(icon, app.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (entry?.icon != null) Icon(painterResource(entry.icon), app.name, tint = Color.White, modifier = Modifier.size(22.dp))
                else Text(app.name.take(1).uppercase(), color = Color.White, fontSize = 18.sp)
                if (showName) Text(app.name, color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        PinOverlay(pinMode, pinned)
    }
}

@Composable
fun InputContent(c: InputConfig) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        InputIconView(InputIcons.get(c.iconId), 20.dp)
        Text(c.name, color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BoxScope.PinBadge() {
    Icon(Icons.Default.PushPin, "Pinned", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(12.dp))
}

/**
 * A row that shows four tiles at a time and scrolls sideways for the rest.
 * The "more" button stays fixed on the right and is square-ish.
 */
@Composable
private fun <T> ScrollRow(list: List<T>, key: (T) -> Any, onMore: () -> Unit, tile: @Composable (T, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val tileW = (maxWidth - 24.dp) / MAX_PINS
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = key) { tile(it, Modifier.width(tileW)) }
            }
        }
        Tile(Modifier.width(44.dp), Panel, height = 44.dp, onClick = onMore) {
            Icon(Icons.Default.Apps, "More", tint = Color.White)
        }
    }
}

/** While pinning: unpinned tiles are greyed out, pinned ones glow light blue with a pin. */
@Composable
fun BoxScope.PinOverlay(pinMode: Boolean, pinned: Boolean) {
    if (pinMode) {
        Box(
            Modifier.fillMaxSize().background(if (pinned) PinBlue.copy(alpha = 0.60f) else Color(0xFF2B323D).copy(alpha = 0.80f))
        )
    }
    if (pinned) PinBadge()
}
