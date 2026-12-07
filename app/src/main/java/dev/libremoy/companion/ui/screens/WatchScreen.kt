package dev.libremoy.companion.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.data.local.entity.AlarmEntity
import dev.libremoy.companion.data.prefs.WatchMacroAction
import dev.libremoy.companion.viewmodel.MainViewModel

@Composable
fun WatchScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val connState by vm.bleManager.connectionState.collectAsState()
    val scanned by vm.bleManager.scannedDevices.collectAsState()
    val caps by vm.bleManager.capabilities.collectAsState()
    val wfProgress by vm.bleManager.watchFaceProgress.collectAsState()
    val alarms by vm.alarms.collectAsState()

    var raiseToWake by remember { mutableStateOf(vm.prefs.raiseToWake) }
    var dnd by remember { mutableStateOf(vm.prefs.dndEnabled) }
    var sedentary by remember { mutableStateOf(vm.prefs.sedentaryReminder) }
    var is24h by remember { mutableStateOf(vm.prefs.is24HourTime) }
    var isMetric by remember { mutableStateOf(vm.prefs.isMetricUnits) }
    var brightness by remember { mutableFloatStateOf(70f) }

    var wfTimePos by remember { mutableIntStateOf(0) } // 0=Top, 1=Bottom
    var wfColor by remember { mutableStateOf(Color.White) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            vm.uploadWatchFaceFromUri(uri, wfTimePos, wfColor.toArgb())
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Scanner & Pairing
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Device Connection", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.startScan() }) {
                            Text(if (connState == BleConnectionState.SCANNING) "Scanning..." else "Scan BLE")
                        }
                        if (connState != BleConnectionState.DISCONNECTED) {
                            OutlinedButton(onClick = { vm.disconnectWatch() }) {
                                Text("Disconnect")
                            }
                        }
                    }
                    if (scanned.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        scanned.take(6).forEach { dev ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (dev.isMoYoungCandidate) "${dev.name} (MoYoung)" else dev.name,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text("${dev.address}  |  ${dev.rssi} dBm", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                FilledTonalButton(onClick = { vm.connectWatch(dev.address, dev.name) }) {
                                    Text("Pair")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Watch Controls", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { vm.findWatch() },
                            enabled = connState == BleConnectionState.READY
                        ) { Text("Find Watch") }
                        FilledTonalButton(
                            onClick = { vm.syncTimeNow() },
                            enabled = connState == BleConnectionState.READY
                        ) { Text("Sync Time") }
                        FilledTonalButton(
                            onClick = { vm.syncWeatherNow() },
                            enabled = connState == BleConnectionState.READY
                        ) { Text("Weather") }
                    }
                    Spacer(Modifier.height(12.dp))
                    SettingSwitchRow("Raise to Wake", raiseToWake) {
                        raiseToWake = it
                        vm.setRaiseToWake(it)
                    }
                    SettingSwitchRow("Do Not Disturb (22:00-07:00)", dnd) {
                        dnd = it
                        vm.setDnd(it)
                    }
                    SettingSwitchRow("Sedentary Reminder", sedentary) {
                        sedentary = it
                        vm.setSedentary(it)
                    }
                    SettingSwitchRow("24-Hour Clock", is24h) {
                        is24h = it
                        vm.set24Hour(it)
                    }
                    SettingSwitchRow("Metric Units (km / C)", isMetric) {
                        isMetric = it
                        vm.setMetric(it)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Screen Brightness: ${brightness.toInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = brightness,
                        onValueChange = { brightness = it },
                        onValueChangeFinished = { vm.setBrightness(brightness.toInt()) },
                        valueRange = 10f..100f
                    )
                }
            }
        }

        // Alarms
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Alarms", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = {
                            val nextId = (alarms.maxOfOrNull { it.id } ?: -1) + 1
                            if (nextId < 8) {
                                vm.saveAlarm(AlarmEntity(id = nextId, enabled = true, hour = 7, minute = 30))
                            }
                        }) { Text("Add 07:30") }
                    }
                    if (alarms.isEmpty()) {
                        Text("No alarms configured", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        alarms.forEach { alarm ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("%02d:%02d".format(alarm.hour, alarm.minute), style = MaterialTheme.typography.titleMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = alarm.enabled,
                                        onCheckedChange = { vm.saveAlarm(alarm.copy(enabled = it)) }
                                    )
                                    TextButton(onClick = { vm.deleteAlarm(alarm) }) { Text("Del") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom Watch Face Studio
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Custom Watch Face Studio", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Detected resolution: ${caps.screenWidth}x${caps.screenHeight} (${caps.compressionType.name})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { wfTimePos = if (wfTimePos == 0) 1 else 0 }) {
                            Text(if (wfTimePos == 0) "Clock: Top" else "Clock: Bottom")
                        }
                        FilledTonalButton(onClick = {
                            wfColor = when (wfColor) {
                                Color.White -> Color(0xFF80D5D4)
                                Color(0xFF80D5D4) -> Color(0xFFFFD54F)
                                else -> Color.White
                            }
                        }) {
                            Text(
                                when (wfColor) {
                                    Color.White -> "Color: White"
                                    Color(0xFF80D5D4) -> "Color: Teal"
                                    else -> "Color: Amber"
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { imagePicker.launch("image/*") },
                        enabled = connState == BleConnectionState.READY && wfProgress == null
                    ) {
                        Text("Pick Photo & Upload")
                    }
                    wfProgress?.let { pct ->
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("Uploading: $pct%", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Watch Action Hijacker
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Watch Action Hijacker", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Remap incoming watch BLE triggers to custom phone actions.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    MacroDropdown("Camera Shutter (0x66)", vm.prefs.macroCameraShutter) { vm.updateMacroCamera(it) }
                    MacroDropdown("Find Phone (0x62)", vm.prefs.macroFindPhone) { vm.updateMacroFindPhone(it) }
                    MacroDropdown("SOS Trigger (0xA1)", vm.prefs.macroSos) { vm.updateMacroSos(it) }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MacroDropdown(label: String, current: WatchMacroAction, onSelect: (WatchMacroAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(current) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { expanded = true }) {
            Text(selected.label, style = MaterialTheme.typography.labelMedium)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            WatchMacroAction.entries.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    onClick = {
                        selected = action
                        onSelect(action)
                        expanded = false
                    }
                )
            }
        }
    }
}
