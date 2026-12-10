@file:OptIn(ExperimentalMaterial3Api::class)

package com.openremote.app.ui

import androidx.compose.foundation.background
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
import com.openremote.app.model.*

@Composable
fun TvPickerSheet(
    tvs: List<Tv>, current: Tv?, conn: ConnState, scanning: Boolean,
    onSelect: (Tv) -> Unit, onRemove: (Tv) -> Unit, onScan: () -> Unit,
    onAddIp: () -> Unit, onDemo: () -> Unit, onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Your TVs", fontSize = 20.sp)
            Spacer(Modifier.height(8.dp))
            if (tvs.isEmpty()) {
                Text("No TVs yet. Scan your Wi-Fi, or add one by its IP address.", color = Dim, modifier = Modifier.padding(vertical = 12.dp))
            }
            tvs.forEach { tv ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onSelect(tv) }.padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Tv, null, tint = Dim)
                    Column(Modifier.weight(1f).padding(12.dp)) {
                        Text(tv.name, maxLines = 1)
                        Text("${tv.ip} · ${tv.brand.label}", color = Dim, fontSize = 12.sp)
                    }
                    if (tv.id == current?.id) Icon(Icons.Default.Check, "Selected", tint = Accent)
                    IconButton(onClick = { onRemove(tv) }) { Icon(Icons.Default.Delete, "Remove", tint = Dim) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onScan, enabled = !scanning) {
                    if (scanning) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF0B1020))
                        Spacer(Modifier.width(8.dp))
                        Text("Scanning…")
                    } else Text("Scan Wi-Fi")
                }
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
fun AppsSheet(onPick: (AppEntry) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.heightIn(max = 460.dp).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(Catalog.all) { app ->
                Tile(Modifier, app.name, onClick = { onPick(app) }) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color(app.color)), contentAlignment = Alignment.Center) {
                        Text(app.name.first().toString(), color = Color.White, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun InputsSheet(hdmi: Map<Int, HdmiDevice>, onPick: (Int) -> Unit, onLong: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.heightIn(max = 460.dp).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items((1..6).toList()) { i ->
                InputTile(Modifier, i, hdmi[i] ?: HdmiDevice.GENERIC, onClick = { onPick(i) }, onLong = if (i <= 4) ({ onLong(i) }) else null)
            }
        }
    }
}

@Composable
fun HdmiTypeDialog(index: Int, current: HdmiDevice, onPick: (HdmiDevice) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What's on HDMI $index?") },
        text = {
            Column {
                HdmiDevice.values().forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(d) }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(deviceIcon(d), null, tint = if (d == current) Accent else Dim)
                        Spacer(Modifier.width(12.dp))
                        Text(d.label, color = if (d == current) Accent else Color.White)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun TvInfoDialog(tv: Tv?, conn: ConnState, onDismiss: () -> Unit) {
    val status = when (conn) {
        ConnState.Idle -> "Not connected"
        ConnState.Connecting -> "Connecting…"
        is ConnState.Connected -> conn.note
        is ConnState.Failed -> conn.reason
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("TV settings") },
        text = {
            if (tv == null) Text("No TV selected yet.", color = Dim)
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow("Name", tv.name)
                InfoRow("Model", tv.model.ifBlank { "Not reported" })
                InfoRow("IP address", tv.ip)
                InfoRow("MAC address", tv.mac.ifBlank { "Not reported" })
                InfoRow("Platform", tv.brand.label)
                InfoRow("Status", status)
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
