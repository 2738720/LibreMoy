package dev.libremoy.companion.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import dev.libremoy.companion.data.prefs.GeminiModelOption
import dev.libremoy.companion.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onOpenRecordings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val hcGranted by vm.hcPermissionsGranted.collectAsState()
    val hcMessage by vm.hcSyncMessage.collectAsState()
    val devMode by vm.prefs.developerModeFlow.collectAsState()
    val showUnsupported by vm.prefs.showUnsupportedSensorsFlow.collectAsState()
    val weatherSummary by vm.prefs.weatherSummaryFlow.collectAsState()
    val cityResults by vm.cityResults.collectAsState()
    val geminiVerifyStatus by vm.geminiVerifyStatus.collectAsState()
    val briefingStatus by vm.briefingStatus.collectAsState()

    val caps by vm.bleManager.capabilities.collectAsState()
    val services by vm.bleManager.discoveredServices.collectAsState()
    val logs by vm.bleManager.packetLogs.collectAsState()

    val hcLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        vm.refreshHealthConnectStatus()
    }

    var cityQuery by remember { mutableStateOf("") }
    var geminiKey by remember { mutableStateOf(vm.prefs.geminiApiKey) }
    var geminiModel by remember { mutableStateOf(vm.prefs.geminiModel) }
    var autoSummarize by remember { mutableStateOf(vm.prefs.autoSummarizeRecordings) }
    var geminiTts by remember { mutableStateOf(vm.prefs.geminiTtsReadAloud) }
    var useWatchBtMic by remember { mutableStateOf(vm.prefs.useWatchBluetoothMic) }
    var morningBriefing by remember { mutableStateOf(vm.prefs.morningBriefingEnabled) }
    var briefingHour by remember { mutableIntStateOf(vm.prefs.morningBriefingHour) }
    var briefingMin by remember { mutableIntStateOf(vm.prefs.morningBriefingMinute) }
    var showBriefingTimePicker by remember { mutableStateOf(false) }

    var antiLeave by remember { mutableStateOf(vm.prefs.antiLeaveBehind) }
    var lowBatAlert by remember { mutableStateOf(vm.prefs.lowBatteryAlert) }
    var autoReconnect by remember { mutableStateOf(vm.prefs.autoReconnect) }
    var webhookUrl by remember { mutableStateOf(vm.prefs.webhookUrl) }
    var manualHex by remember { mutableStateOf("FE EA 20 06 BA 00") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Health Connect
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Health Connect", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    val avail = vm.isHealthConnectAvailable()
                    val lastSync = vm.prefs.lastHealthConnectSyncMs
                    val lastStr = if (lastSync > 0) {
                        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(lastSync))
                    } else "Never"
                    Text(
                        text = when {
                            !avail -> "Health Connect app not installed/available."
                            hcGranted -> "Permissions granted  |  Last sync: $lastStr"
                            else -> "Permissions required  |  Last sync: $lastStr"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (avail && !hcGranted) {
                            Button(onClick = { hcLauncher.launch(vm.getHealthConnectPermissions()) }) {
                                Text("Grant Permissions")
                            }
                        }
                        FilledTonalButton(
                            onClick = { vm.syncHealthConnectNow() },
                            enabled = avail && hcGranted
                        ) { Text("Sync Now") }
                    }
                    hcMessage?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Weather Auto-Search (Open-Meteo Geocoding)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Weather (Open-Meteo)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = weatherSummary.ifBlank { "Current: ${vm.prefs.weatherRegionLabel} (tap Refresh)" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = cityQuery,
                        onValueChange = {
                            cityQuery = it
                            vm.searchCities(it)
                        },
                        label = { Text("Search city (e.g. Embrun, Toronto)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (cityResults.isNotEmpty()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            cityResults.forEach { city ->
                                Text(
                                    text = city.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            vm.selectCity(city)
                                            cityQuery = ""
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp)
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                    FilledTonalButton(onClick = { vm.syncWeatherNow() }) {
                        Text("Refresh & Sync Weather")
                    }
                }
            }
        }

        // Gemini AI & Background Microphone
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gemini AI & Voice Engine", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Optional BYO API key stored locally in EncryptedSharedPreferences.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = geminiKey,
                            onValueChange = {
                                geminiKey = it
                                vm.prefs.geminiApiKey = it
                            },
                            label = { Text("Gemini API Key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = { vm.verifyGeminiKey() }) {
                            Text("Verify Key")
                        }
                    }
                    geminiVerifyStatus?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (status.startsWith("Valid")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }

                    Text("Gemini Model", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GeminiModelOption.entries.forEach { opt ->
                            FilterChip(
                                selected = geminiModel == opt,
                                onClick = {
                                    geminiModel = opt
                                    vm.prefs.geminiModel = opt
                                },
                                label = { Text(opt.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }

                    ToggleRow("Auto-summarize recordings with Gemini", autoSummarize) {
                        autoSummarize = it
                        vm.prefs.autoSummarizeRecordings = it
                    }
                    ToggleRow("Read Gemini replies aloud (TTS)", geminiTts) {
                        geminiTts = it
                        vm.prefs.geminiTtsReadAloud = it
                    }
                    ToggleRow("Use Watch Bluetooth Mic (instead of Phone Mic)", useWatchBtMic) {
                        useWatchBtMic = it
                        vm.prefs.useWatchBluetoothMic = it
                    }
                    ToggleRow("Morning AI Briefing", morningBriefing) {
                        morningBriefing = it
                        vm.prefs.morningBriefingEnabled = it
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(onClick = { showBriefingTimePicker = true }) {
                            Text("Time: %02d:%02d".format(briefingHour, briefingMin))
                        }
                        FilledTonalButton(onClick = { vm.sendTestMorningBriefing() }) {
                            Text("Send Test Briefing Now")
                        }
                    }
                    briefingStatus?.let { status ->
                        Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = onOpenRecordings) {
                        Text("Open Voice Recordings & Study Notes")
                    }
                }
            }
        }

        // Reliability, Sensors & Data Ownership
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Reliability & Data Ownership", style = MaterialTheme.typography.titleMedium)
                    ToggleRow("Auto-Reconnect", autoReconnect) { autoReconnect = it; vm.prefs.autoReconnect = it }
                    ToggleRow("Anti-Leave-Behind Alert", antiLeave) { antiLeave = it; vm.prefs.antiLeaveBehind = it }
                    ToggleRow("Low Battery Alert (<=15%)", lowBatAlert) { lowBatAlert = it; vm.prefs.lowBatteryAlert = it }
                    ToggleRow("Show unsupported sensors (SpO2/BP/Temp)", showUnsupported) { vm.prefs.showUnsupportedSensors = it }

                    OutlinedTextField(
                        value = webhookUrl,
                        onValueChange = { webhookUrl = it; vm.prefs.webhookUrl = it },
                        label = { Text("HTTPS Webhook URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Optional — used with Watch Action Hijacker (e.g., Home Assistant / Discord / IFTTT).",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.exportCsv { ctx.startActivity(Intent.createChooser(it, "Export CSV")) } }) {
                            Text("Export CSV")
                        }
                        FilledTonalButton(onClick = { vm.exportJson { ctx.startActivity(Intent.createChooser(it, "Export JSON")) } }) {
                            Text("Export JSON")
                        }
                    }
                    ToggleRow("Developer Mode (BLE Inspector)", devMode) { vm.prefs.isDeveloperMode = it }
                }
            }
        }

        // BLE Protocol Inspector (Developer Mode)
        if (devMode) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("BLE Protocol Inspector", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { vm.bleManager.clearPacketLogs() }) { Text("Clear") }
                        }
                        Text(
                            "FW: ${caps.firmwareVersion} | Type: ${caps.firmwareType} | SoC: ${caps.mcuPlatform.label} (chipId=${caps.chipId}) | Screen: ${caps.screenWidth}x${caps.screenHeight}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = manualHex,
                                onValueChange = { manualHex = it },
                                label = { Text("Manual Hex (fee2)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { vm.sendRawHex(manualHex) }) { Text("Send") }
                        }
                        if (services.isNotEmpty()) {
                            Text("GATT Table (${services.size} entries):", style = MaterialTheme.typography.labelMedium)
                            services.take(12).forEach { line ->
                                Text(line, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Text("Recent TX/RX/SYS Frames:", style = MaterialTheme.typography.labelMedium)
                        logs.take(30).forEach { log ->
                            Text(
                                "[${log.direction}:${log.uuidShort}] ${log.hex} ${if (log.note.isNotBlank()) "(${log.note})" else ""}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBriefingTimePicker) {
        val pickerState = rememberTimePickerState(initialHour = briefingHour, initialMinute = briefingMin, is24Hour = vm.prefs.is24HourTime)
        AlertDialog(
            onDismissRequest = { showBriefingTimePicker = false },
            title = { Text("Morning Briefing Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(onClick = {
                    briefingHour = pickerState.hour
                    briefingMin = pickerState.minute
                    vm.prefs.morningBriefingHour = briefingHour
                    vm.prefs.morningBriefingMinute = briefingMin
                    showBriefingTimePicker = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showBriefingTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
