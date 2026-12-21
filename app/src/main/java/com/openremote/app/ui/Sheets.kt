@file:OptIn(ExperimentalMaterial3Api::class)

package com.openremote.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openremote.app.PinRequest
import com.openremote.app.model.*

@Composable
fun TvPickerSheet(
    tvs: List<Tv>, current: Tv?, scanning: Boolean,
    onSelect: (Tv) -> Unit, onScan: () -> Unit, onAddIp: () -> Unit, onDemo: () -> Unit, onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("TVs in the Same Network", fontSize = 20.sp)
            Spacer(Modifier.height(8.dp))
            if (tvs.isEmpty()) {
                Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (scanning) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking for TVs…", color = Dim)
                    } else {
                        Text("No TVs found. Make sure the TV is on and on this Wi-Fi, or add it by IP.", color = Dim)
                    }
                }
            }
            tvs.forEach { tv ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onSelect(tv) }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Tv, null, tint = Dim)
                    Column(Modifier.weight(1f).padding(12.dp)) {
                        Text(tv.name, maxLines = 1)
                        Text("${tv.brand.label} · ${tv.ip}", color = Dim, fontSize = 12.sp)
                    }
                    if (tv.id == current?.id) Icon(Icons.Default.Check, "Selected", tint = Accent)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onScan, enabled = !scanning) { Text(if (scanning) "Scanning…" else "Scan again") }
                OutlinedButton(onClick = onAddIp) { Text("Add by IP") }
                TextButton(onClick = onDemo) { Text("Demo TV") }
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

@Composable
fun AppsSheet(apps: List<TvApp>, icons: Map<String, androidx.compose.ui.graphics.ImageBitmap>, onPick: (TvApp) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.heightIn(max = 460.dp).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(apps) { app -> AppTile(Modifier, app, icons[app.id], true) { onPick(app) } }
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
fun InputsSheet(inputs: Map<Int, InputConfig>, onPick: (Int) -> Unit, onLong: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.heightIn(max = 460.dp).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items((1..6).toList()) { i ->
                Tile(Modifier, Panel2, height = 58.dp, onClick = { onPick(i) }, onLong = { onLong(i) }) {
                    InputContent(inputs[i] ?: defaultInput(i))
                }
            }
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
fun ChannelsSheet(onDigit: (String) -> Unit, send: (Key) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("CH-", "0", "CH+")).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { label ->
                        Box(
                            Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(18.dp)).background(Panel2)
                                .clickable {
                                    when (label) {
                                        "CH-" -> send(Key.CH_DOWN)
                                        "CH+" -> send(Key.CH_UP)
                                        else -> onDigit(label)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) { Text(label, fontSize = 20.sp) }
                    }
                }
            }
        }
    }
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
fun KeyboardDialog(onSend: (String) -> Unit, onEnter: () -> Unit, onDismiss: () -> Unit) {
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
        confirmButton = {
            Row {
                TextButton(onClick = { onEnter() }) { Text("OK key") }
                TextButton(onClick = { if (text.isNotEmpty()) { onSend(text); text = "" } }) { Text("Send") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun SettingsSheet(s: Settings, onChange: (Settings) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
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
