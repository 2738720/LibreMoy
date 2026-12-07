package dev.libremoy.companion.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.protocol.WatchFaceBakeConfig
import dev.libremoy.companion.ble.protocol.WatchFaceFontStyle
import dev.libremoy.companion.ble.protocol.WatchFacePreset
import dev.libremoy.companion.ble.protocol.WatchFaceRenderer
import dev.libremoy.companion.data.local.entity.AlarmEntity
import dev.libremoy.companion.data.prefs.WatchMacroAction
import dev.libremoy.companion.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WatchScreen(
    vm: MainViewModel,
    onOpenRecordings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val connState by vm.bleManager.connectionState.collectAsState()
    val scanned by vm.bleManager.scannedDevices.collectAsState()
    val caps by vm.bleManager.capabilities.collectAsState()
    val battery by vm.bleManager.batteryPercent.collectAsState()
    val rssi by vm.bleManager.rssi.collectAsState()
    val wfProgress by vm.bleManager.watchFaceProgress.collectAsState()
    val alarms by vm.alarms.collectAsState()
    val liveSteps by vm.bleManager.latestSteps.collectAsState()
    val weatherDisplay by vm.prefs.weatherSummaryFlow.collectAsState()
    val stepGoal by vm.prefs.dailyStepGoalFlow.collectAsState()

    var manualRescan by remember { mutableStateOf(false) }

    var raiseToWake by remember { mutableStateOf(vm.prefs.raiseToWake) }
    var dnd by remember { mutableStateOf(vm.prefs.dndEnabled) }
    var dndStartH by remember { mutableIntStateOf(vm.prefs.dndStartHour) }
    var dndStartM by remember { mutableIntStateOf(vm.prefs.dndStartMinute) }
    var dndEndH by remember { mutableIntStateOf(vm.prefs.dndEndHour) }
    var dndEndM by remember { mutableIntStateOf(vm.prefs.dndEndMinute) }
    var showDndDialog by remember { mutableStateOf(false) }

    var sedentary by remember { mutableStateOf(vm.prefs.sedentaryReminder) }
    var is24h by remember { mutableStateOf(vm.prefs.is24HourTime) }
    var isMetric by remember { mutableStateOf(vm.prefs.isMetricUnits) }
    var brightness by remember { mutableFloatStateOf(70f) }

    // Alarm Picker dialog
    var editingAlarm by remember { mutableStateOf<AlarmEntity?>(null) }
    var showAlarmDialog by remember { mutableStateOf(false) }

    // Watch Face Studio state
    var wfPreset by remember { mutableStateOf(WatchFacePreset.MINIMAL_DARK) }
    var wfGalleryBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var wfTimePos by remember { mutableIntStateOf(0) }
    var wfColor by remember { mutableStateOf(Color.White) }
    var wfAccent by remember { mutableStateOf(Color(0xFF80D5D4)) }
    var wfFontStyle by remember { mutableStateOf(WatchFaceFontStyle.BOLD) }
    var bakeWeather by remember { mutableStateOf(true) }
    var bakeNextEvent by remember { mutableStateOf(false) }
    var bakeStepBar by remember { mutableStateOf(true) }
    var customTag by remember { mutableStateOf("") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            wfGalleryBitmap = vm.decodeBitmapFromUri(uri)
            wfPreset = WatchFacePreset.GALLERY_PHOTO
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    fun ensureMacroPermissions(action: WatchMacroAction) {
        val needed = mutableListOf<String>()
        if (action == WatchMacroAction.RECORDER_TOGGLE || action == WatchMacroAction.GEMINI_VOICE) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.RECORD_AUDIO)
            }
        }
        if (action == WatchMacroAction.DROP_LOCATION_PIN) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
    }

    // Watch Face live preview bitmap
    val wfWidth = caps.screenWidth.takeIf { it > 0 } ?: 320
    val wfHeight = caps.screenHeight.takeIf { it > 0 } ?: 380
    val nextEvent = remember(bakeNextEvent) { if (bakeNextEvent) vm.getNextCalendarEvent() else "" }
    val previewBitmap = remember(
        wfWidth, wfHeight, wfPreset, wfGalleryBitmap, wfColor, wfAccent,
        wfFontStyle, wfTimePos, bakeWeather, weatherDisplay, bakeNextEvent,
        nextEvent, bakeStepBar, liveSteps.steps, stepGoal, customTag
    ) {
        WatchFaceRenderer.render(
            WatchFaceBakeConfig(
                width = wfWidth,
                height = wfHeight,
                preset = wfPreset,
                galleryBitmap = wfGalleryBitmap,
                accentColor = wfAccent.toArgb(),
                textColor = wfColor.toArgb(),
                fontStyle = wfFontStyle,
                timePosition = wfTimePos,
                bakeWeather = bakeWeather,
                weatherText = weatherDisplay,
                bakeNextEvent = bakeNextEvent,
                nextEventText = nextEvent,
                bakeStepBar = bakeStepBar,
                currentSteps = liveSteps.steps,
                stepGoal = stepGoal,
                customTag = customTag
            )
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Connected Device Card OR Scanner Card
        item {
            if (connState != BleConnectionState.DISCONNECTED && connState != BleConnectionState.SCANNING && !manualRescan) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Connected Device", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(vm.prefs.pairedName ?: "iTime Elite", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            buildString {
                                append(if (caps.firmwareVersion.isNotBlank()) "FW: ${caps.firmwareVersion}" else vm.prefs.pairedMac ?: "")
                                battery?.let { append("  |  Battery: $it%") }
                                rssi?.let { append("  |  Signal: ${it} dBm") }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.disconnectWatch() }) {
                                Text("Disconnect")
                            }
                            FilledTonalButton(onClick = {
                                manualRescan = true
                                vm.startScan()
                            }) {
                                Text("Scan for Another Device")
                            }
                        }
                    }
                }
            } else {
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
                            Text("Device Scanner", style = MaterialTheme.typography.titleMedium)
                            if (manualRescan) {
                                TextButton(onClick = { manualRescan = false }) { Text("Done") }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.startScan() }) {
                                Text(if (connState == BleConnectionState.SCANNING) "Scanning..." else "Scan BLE")
                            }
                            if (connState != BleConnectionState.DISCONNECTED) {
                                OutlinedButton(onClick = { vm.disconnectWatch() }) { Text("Disconnect") }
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
                                    FilledTonalButton(onClick = {
                                        manualRescan = false
                                        vm.connectWatch(dev.address, dev.name)
                                    }) { Text("Pair") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Watch Controls & Editable DND Schedule
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Watch Controls", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { vm.findWatch() }, enabled = connState == BleConnectionState.READY) { Text("Find Watch") }
                        FilledTonalButton(onClick = { vm.syncTimeNow() }, enabled = connState == BleConnectionState.READY) { Text("Sync Time") }
                        FilledTonalButton(onClick = { vm.syncWeatherNow() }, enabled = connState == BleConnectionState.READY) { Text("Weather") }
                        FilledTonalButton(onClick = onOpenRecordings) { Text("Recordings") }
                    }
                    Spacer(Modifier.height(12.dp))
                    SettingSwitchRow("Raise to Wake", raiseToWake) { raiseToWake = it; vm.setRaiseToWake(it) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Do Not Disturb", style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = { showDndDialog = true },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Schedule: %02d:%02d - %02d:%02d (Edit)".format(dndStartH, dndStartM, dndEndH, dndEndM))
                            }
                        }
                        Switch(checked = dnd, onCheckedChange = {
                            dnd = it
                            vm.setDndSchedule(it, dndStartH, dndStartM, dndEndH, dndEndM)
                        })
                    }
                    SettingSwitchRow("Sedentary Reminder", sedentary) { sedentary = it; vm.setSedentary(it) }
                    SettingSwitchRow("24-Hour Clock", is24h) { is24h = it; vm.set24Hour(it) }
                    SettingSwitchRow("Metric Units (km / C)", isMetric) { isMetric = it; vm.setMetric(it) }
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

        // Alarms with Real TimePicker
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
                                editingAlarm = AlarmEntity(id = nextId, enabled = true, hour = 7, minute = 30, repeatMask = 127, label = "")
                                showAlarmDialog = true
                            }
                        }) { Text("Add Alarm") }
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "%02d:%02d  %s".format(alarm.hour, alarm.minute, alarm.label),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(formatRepeatMask(alarm.repeatMask), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editingAlarm = alarm; showAlarmDialog = true }) { Text("Edit") }
                                    Switch(checked = alarm.enabled, onCheckedChange = { vm.saveAlarm(alarm.copy(enabled = it)) })
                                    TextButton(onClick = { vm.deleteAlarm(alarm) }) { Text("Del") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom Watch Face Studio (320x380 + 6 Presets + Live-Data Baker)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Custom Watch Face Studio", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Target: ${wfWidth}x${wfHeight} (${caps.compressionType.name})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Watch Face Preview",
                            modifier = Modifier.size(width = 112.dp, height = 133.dp).clip(RoundedCornerShape(18.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(onClick = { imagePicker.launch("image/*") }) {
                                Text("Pick Gallery Photo")
                            }
                            FilledTonalButton(onClick = { wfTimePos = if (wfTimePos == 0) 1 else 0 }) {
                                Text(if (wfTimePos == 0) "Clock: Top" else "Clock: Bottom")
                            }
                            FilledTonalButton(onClick = {
                                wfFontStyle = when (wfFontStyle) {
                                    WatchFaceFontStyle.BOLD -> WatchFaceFontStyle.SANS
                                    WatchFaceFontStyle.SANS -> WatchFaceFontStyle.MONO
                                    WatchFaceFontStyle.MONO -> WatchFaceFontStyle.BOLD
                                }
                            }) { Text("Font: ${wfFontStyle.label}") }
                            FilledTonalButton(onClick = {
                                val next = when (wfAccent) {
                                    Color(0xFF80D5D4) -> Color(0xFFFFB74D)
                                    Color(0xFFFFB74D) -> Color(0xFF81C784)
                                    Color(0xFF81C784) -> Color(0xFFFFFFFF)
                                    else -> Color(0xFF80D5D4)
                                }
                                wfAccent = next
                                wfColor = if (next == Color.White) Color.White else Color(0xFFF0F4F4)
                            }) { Text("Cycle Palette") }
                        }
                    }

                    Text("Built-in Presets", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WatchFacePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = wfPreset == preset,
                                onClick = { wfPreset = preset },
                                label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }

                    Text("Live-Data Background Baker", style = MaterialTheme.typography.labelMedium)
                    SettingSwitchRow("Bake Weather & Temp", bakeWeather) { bakeWeather = it }
                    SettingSwitchRow("Bake Next Calendar Event", bakeNextEvent) { bakeNextEvent = it }
                    SettingSwitchRow("Bake Daily Step Goal Bar", bakeStepBar) { bakeStepBar = it }
                    OutlinedTextField(
                        value = customTag,
                        onValueChange = { customTag = it },
                        label = { Text("Custom Tag (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { vm.uploadRenderedWatchFace(previewBitmap, wfTimePos, wfColor.toArgb()) },
                        enabled = connState == BleConnectionState.READY && wfProgress == null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Upload ${wfWidth}x${wfHeight} Watch Face") }

                    wfProgress?.let { pct ->
                        LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("Uploading: $pct%", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Expanded Watch Action Hijacker (15 actions)
        item {
            var hijackMedia by remember { mutableStateOf(vm.prefs.hijackMediaControls) }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Watch Action Hijacker", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Remap watch BLE triggers to phone macros. Works even when locked.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    MacroDropdown("Camera Shutter (0x66)", vm.prefs.macroCameraShutter) {
                        ensureMacroPermissions(it)
                        vm.updateMacroCamera(it)
                    }
                    MacroDropdown("Find Phone (0x62)", vm.prefs.macroFindPhone) {
                        ensureMacroPermissions(it)
                        vm.updateMacroFindPhone(it)
                    }
                    MacroDropdown("SOS Trigger (0xA1)", vm.prefs.macroSos) {
                        ensureMacroPermissions(it)
                        vm.updateMacroSos(it)
                    }
                    SettingSwitchRow("Override Media Play/Pause (0x67)", hijackMedia) {
                        hijackMedia = it
                        vm.prefs.hijackMediaControls = it
                    }
                    if (hijackMedia) {
                        MacroDropdown("Media Play/Pause (0x67)", vm.prefs.macroMediaPlayPause) {
                            ensureMacroPermissions(it)
                            vm.updateMacroMedia(it)
                        }
                    }
                }
            }
        }
    }

    if (showAlarmDialog && editingAlarm != null) {
        val initial = editingAlarm!!
        val timeState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = is24h)
        var label by remember(initial.id) { mutableStateOf(initial.label) }
        var mask by remember(initial.id) { mutableIntStateOf(initial.repeatMask) }
        val dayLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

        AlertDialog(
            onDismissRequest = { showAlarmDialog = false },
            title = { Text("Configure Alarm") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimePicker(state = timeState)
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        dayLabels.forEachIndexed { idx, day ->
                            val bit = 1 shl idx
                            val selected = (mask and bit) != 0
                            FilterChip(
                                selected = selected,
                                onClick = { mask = if (selected) mask and bit.inv() else mask or bit },
                                label = { Text(day, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveAlarm(
                        initial.copy(
                            hour = timeState.hour,
                            minute = timeState.minute,
                            repeatMask = mask,
                            label = label.trim(),
                            enabled = true
                        )
                    )
                    showAlarmDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAlarmDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDndDialog) {
        val startState = rememberTimePickerState(initialHour = dndStartH, initialMinute = dndStartM, is24Hour = is24h)
        val endState = rememberTimePickerState(initialHour = dndEndH, initialMinute = dndEndM, is24Hour = is24h)
        var pickingEnd by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showDndDialog = false },
            title = { Text(if (pickingEnd) "DND End Time" else "DND Start Time") },
            text = {
                if (pickingEnd) TimePicker(state = endState) else TimePicker(state = startState)
            },
            confirmButton = {
                if (!pickingEnd) {
                    TextButton(onClick = { pickingEnd = true }) { Text("Next (End Time)") }
                } else {
                    TextButton(onClick = {
                        dndStartH = startState.hour
                        dndStartM = startState.minute
                        dndEndH = endState.hour
                        dndEndM = endState.minute
                        dnd = true
                        vm.setDndSchedule(true, dndStartH, dndStartM, dndEndH, dndEndM)
                        showDndDialog = false
                    }) { Text("Save Schedule") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDndDialog = false }) { Text("Cancel") }
            }
        )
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

private fun formatRepeatMask(mask: Int): String {
    if (mask == 0) return "Once"
    if (mask == 127) return "Every day"
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    return days.filterIndexed { idx, _ -> (mask and (1 shl idx)) != 0 }.joinToString(", ")
}
