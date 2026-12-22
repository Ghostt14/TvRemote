@file:OptIn(ExperimentalMaterial3Api::class)

package com.openremote.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openremote.app.PinRequest
import com.openremote.app.model.*

/**
 * Bottom panel drawn inside the screen (no separate window), so it appears instantly.
 * Tap outside or press back to close.
 */
@Composable
fun AppSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
    ) {
        AnimatedVisibility(
            visible = shown,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(150)) { it }
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Panel)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                    .navigationBarsPadding().padding(top = 12.dp),
                content = content
            )
        }
    }
}

@Composable
fun TvPickerSheet(
    tvs: List<Tv>, current: Tv?, scanning: Boolean,
    onSelect: (Tv) -> Unit, onAddIp: () -> Unit, onDemo: () -> Unit, onDismiss: () -> Unit
) {
    AppSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("TVs in the Same Network", fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (scanning) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                TextButton(onClick = onDemo, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Demo", fontSize = 13.sp) }
                TextButton(onClick = onAddIp, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Add IP", fontSize = 13.sp) }
            }
            if (tvs.isEmpty()) {
                Text("Looking for TVs… make sure the TV is on and on this Wi-Fi.", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp))
            }
            tvs.forEach { tv ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelect(tv) }.padding(horizontal = 6.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Tv, null, tint = Dim, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("${tv.name} · ${tv.brand.label} · ${tv.ip}", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (tv.id == current?.id) Icon(Icons.Default.Check, "Selected", tint = Accent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun AddIpDialog(onAdd: (String, Brand) -> Unit, onDismiss: () -> Unit) {
    var ip by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf(Brand.ROKU) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a TV") },
        text = {
            Column {
                OutlinedTextField(
                    value = ip, onValueChange = { ip = it }, singleLine = true,
                    label = { Text("TV IP address") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Brand.values().filter { it != Brand.DEMO && it != Brand.UNKNOWN }.forEach {
                        FilterChip(selected = it == brand, onClick = { brand = it }, label = { Text(it.label) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (ip.isNotBlank()) onAdd(ip, brand) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Small round pin button that floats over the corner of the first tile. */
@Composable
private fun PinFab(pinMode: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    Box(
        modifier.size(26.dp).shadow(4.dp, CircleShape).clip(CircleShape)
            .background(if (pinMode) PinBlue else Panel2).clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.PushPin, if (pinMode) "Done pinning" else "Pin", tint = if (pinMode) Color(0xFF0B1020) else Color.White, modifier = Modifier.size(14.dp))
    }
}

@Composable
fun AppsSheet(
    apps: List<TvApp>, icons: Map<String, androidx.compose.ui.graphics.ImageBitmap>, pinned: List<String>,
    onPick: (TvApp) -> Unit, onTogglePin: (TvApp) -> Unit, onDismiss: () -> Unit
) {
    var pinMode by remember { mutableStateOf(false) }
    AppSheet(onDismiss) {
        Box(Modifier.padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 20.dp)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.heightIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(apps) { app ->
                    AppTile(Modifier, app, icons[app.id], true, app.id in pinned, pinMode) { if (pinMode) onTogglePin(app) else onPick(app) }
                }
            }
            PinFab(pinMode, { pinMode = !pinMode }, Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-12).dp))
        }
    }
}

/** Asks for the pairing code the TV is showing. */
@Composable
fun PinDialog(req: PinRequest, onSubmit: (String) -> Unit, onResend: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(req.wrong) { if (req.wrong) text = "" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pair with ${req.tvName}") },
        text = {
            Column {
                Text(
                    if (req.wrong) "That code didn't work. Check the TV for the new one." else "Type the ${req.digits}-character code now showing on your TV. You only need to do this once.",
                    color = if (req.wrong) Danger else Dim
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isLetterOrDigit() }.take(req.digits).uppercase() },
                    singleLine = true,
                    modifier = Modifier.focusRequester(focus),
                    label = { Text("Code") },
                    keyboardOptions = KeyboardOptions(keyboardType = if (req.hex) KeyboardType.Ascii else KeyboardType.Number)
                )
            }
        },
        confirmButton = { TextButton(enabled = text.length == req.digits, onClick = { onSubmit(text) }) { Text("Pair") } },
        dismissButton = {
            Row {
                TextButton(onClick = onResend) { Text("Show code again") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun InputsSheet(
    inputs: Map<Int, InputConfig>, pinned: List<Int>,
    onPick: (Int) -> Unit, onLong: (Int) -> Unit, onTogglePin: (Int) -> Unit, onDismiss: () -> Unit
) {
    var pinMode by remember { mutableStateOf(false) }
    AppSheet(onDismiss) {
        Box(Modifier.padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 20.dp)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.heightIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items((1..6).toList()) { i ->
                    Tile(Modifier, Panel2, height = 46.dp, onClick = { if (pinMode) onTogglePin(i) else onPick(i) }, onLong = { onLong(i) }) {
                        InputContent(inputs[i] ?: defaultInput(i))
                        PinOverlay(pinMode, i in pinned)
                    }
                }
            }
            PinFab(pinMode, { pinMode = !pinMode }, Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-12).dp))
        }
    }
}

@Composable
fun InputEditDialog(index: Int, current: InputConfig, onSave: (InputConfig) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current.name) }
    var iconId by remember { mutableStateOf(current.iconId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name this input") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it.take(14) }, singleLine = true, label = { Text("Name") })
                Spacer(Modifier.height(12.dp))
                Column(Modifier.height(210.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InputIcons.all.chunked(5).forEach { rowIcons ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowIcons.forEach { ic ->
                                Box(
                                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(10.dp)).background(Panel2)
                                        .then(if (ic.id == iconId) Modifier.border(2.dp, Accent, RoundedCornerShape(10.dp)) else Modifier)
                                        .clickable { iconId = ic.id },
                                    contentAlignment = Alignment.Center
                                ) { InputIconView(ic, 24.dp) }
                            }
                            repeat(5 - rowIcons.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(InputConfig(name.ifBlank { defaultInput(index).name }, iconId)) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(defaultInput(index)) }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun TvInfoDialog(tv: Tv?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("TV info") },
        text = {
            if (tv == null) Text("No TV selected yet.", color = Dim)
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow("Name", tv.name)
                InfoRow("Model", tv.model.ifBlank { "Not reported" })
                InfoRow("IP address", tv.ip)
                InfoRow("MAC address", tv.mac.ifBlank { "Not reported" })
                InfoRow("Platform", tv.brand.label)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(label, color = Dim, fontSize = 12.sp)
        Text(value, fontSize = 15.sp)
    }
}

@Composable
fun KeyboardDialog(onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Type on TV") },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                modifier = Modifier.focusRequester(focus), label = { Text("Text to send") }
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotEmpty()) { onSend(text); text = "" } }) { Text("Send") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun SettingsSheet(s: Settings, onChange: (Settings) -> Unit, onDismiss: () -> Unit) {
    AppSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            Text("App settings", fontSize = 20.sp)
            Spacer(Modifier.height(8.dp))
            SwitchRow("Volume as slider", "Drag for fast up/down presses instead of arrow buttons", s.volumeSlider) { onChange(s.copy(volumeSlider = it)) }
            SwitchRow("Haptic feedback", "Small vibration on every press", s.haptics) { onChange(s.copy(haptics = it)) }
            SwitchRow("Auto-connect", "Reconnect to the last TV when the app opens", s.autoConnect) { onChange(s.copy(autoConnect = it)) }
            SwitchRow("Phone volume buttons", "Control the TV volume with the phone's buttons", s.hardwareVolume) { onChange(s.copy(hardwareVolume = it)) }
            SliderRow("Trackpad sensitivity", s.trackpadSens) { onChange(s.copy(trackpadSens = it)) }
            SliderRow("Gyro sensitivity", s.gyroSens) { onChange(s.copy(gyroSens = it)) }
            Spacer(Modifier.height(12.dp))
            Text("Tip: long-press an input to rename it and pick an icon (PlayStation, Xbox, Switch…).", color = Dim, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Text("OpenRemote 0.1.0 · GPL-3.0 · open source", color = Dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(sub, color = Dim, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(title: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(title)
        Slider(value = value, onValueChange = onChange, valueRange = 0.5f..2f)
    }
}
