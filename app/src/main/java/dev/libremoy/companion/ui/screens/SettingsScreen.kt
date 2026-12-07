package dev.libremoy.companion.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import dev.libremoy.companion.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val hcGranted by vm.hcPermissionsGranted.collectAsState()
    val hcMessage by vm.hcSyncMessage.collectAsState()
    val devMode by vm.prefs.developerModeFlow.collectAsState()
    val caps by vm.bleManager.capabilities.collectAsState()
    val services by vm.bleManager.discoveredServices.collectAsState()
    val logs by vm.bleManager.packetLogs.collectAsState()

    val hcLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        vm.refreshHealthConnectStatus()
    }

    var city by remember { mutableStateOf(vm.prefs.weatherCity) }
    var lat by remember { mutableStateOf(vm.prefs.weatherLat.toString()) }
    var lon by remember { mutableStateOf(vm.prefs.weatherLon.toString()) }
    var geminiKey by remember { mutableStateOf(vm.prefs.geminiApiKey) }
    var morningBriefing by remember { mutableStateOf(vm.prefs.morningBriefingEnabled) }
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

        // Open-Meteo Weather
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Weather (Open-Meteo)", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City Name") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Latitude") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = lon, onValueChange = { lon = it }, label = { Text("Longitude") }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = {
                            vm.prefs.weatherCity = city
                            lat.toDoubleOrNull()?.let { vm.prefs.weatherLat = it }
                            lon.toDoubleOrNull()?.let { vm.prefs.weatherLon = it }
                            vm.syncWeatherNow()
                        }) { Text("Save & Sync Weather") }
                    }
                }
            }
        }

        // Gemini AI (Optional BYO Key)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gemini AI Bridge (Optional BYO Key)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Stored locally in EncryptedSharedPreferences. Used only if configured.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = {
                            geminiKey = it
                            vm.prefs.geminiApiKey = it
                        },
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Morning AI Briefing", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = morningBriefing, onCheckedChange = {
                            morningBriefing = it
                            vm.prefs.morningBriefingEnabled = it
                        })
                    }
                }
            }
        }

        // Safety, Macros & Data Ownership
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
                    OutlinedTextField(
                        value = webhookUrl,
                        onValueChange = { webhookUrl = it; vm.prefs.webhookUrl = it },
                        label = { Text("HTTPS Webhook URL (for Macro)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.exportCsv { ctx.startActivity(android.content.Intent.createChooser(it, "Export CSV")) } }) {
                            Text("Export CSV")
                        }
                        FilledTonalButton(onClick = { vm.exportJson { ctx.startActivity(android.content.Intent.createChooser(it, "Export JSON")) } }) {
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
                            "FW: ${caps.firmwareVersion} | Type: ${caps.firmwareType} | SoC: ${caps.mcuPlatform.label} (chipId=${caps.chipId}) | Feature: 0x${caps.featureBitmask.toString(16)}",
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
                        Text("Recent TX/RX Frames:", style = MaterialTheme.typography.labelMedium)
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
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
