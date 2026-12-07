package dev.libremoy.companion.ui.screens

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import dev.libremoy.companion.data.local.entity.AppNotificationRuleEntity
import dev.libremoy.companion.viewmodel.InstalledAppEntry
import dev.libremoy.companion.viewmodel.MainViewModel

@Composable
fun NotificationsScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val hasListenerPerm = remember {
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    }
    val installedApps by vm.installedApps.collectAsState()
    val rules by vm.notificationRules.collectAsState()
    val ruleMap = remember(rules) { rules.associateBy { it.packageName } }

    var searchQuery by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(vm.prefs.showSystemApps) }
    var navRelay by remember { mutableStateOf(vm.prefs.navRelayEnabled) }
    var geminiBatch by remember { mutableStateOf(vm.prefs.geminiBatchEnabled) }
    var batchSec by remember { mutableFloatStateOf(vm.prefs.geminiBatchWindowSec.toFloat()) }
    var editingApp by remember { mutableStateOf<InstalledAppEntry?>(null) }

    val filteredApps = remember(installedApps, searchQuery, showSystemApps) {
        installedApps.filter { app ->
            val systemOk = showSystemApps || !app.isSystemApp
            val queryOk = searchQuery.isBlank() ||
                app.label.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            systemOk && queryOk
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Notification Relay", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (hasListenerPerm) "Notification access granted." else "Notification access required to forward alerts.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasListenerPerm) {
                            Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                                Text("Grant Access")
                            }
                        }
                        FilledTonalButton(onClick = { vm.sendTestNotification() }) {
                            Text("Send Test Alert")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Turn-by-Turn Navigation Relay", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = navRelay, onCheckedChange = {
                            navRelay = it
                            vm.prefs.navRelayEnabled = it
                        })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gemini AI Batch Summarizer", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = geminiBatch, onCheckedChange = {
                            geminiBatch = it
                            vm.prefs.geminiBatchEnabled = it
                        })
                    }
                    if (geminiBatch) {
                        Text("Batch Window: ${batchSec.toInt()}s", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = batchSec,
                            onValueChange = { batchSec = it },
                            onValueChangeFinished = { vm.prefs.geminiBatchWindowSec = batchSec.toInt() },
                            valueRange = 5f..10f,
                            steps = 4
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show system apps", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = showSystemApps, onCheckedChange = {
                            showSystemApps = it
                            vm.prefs.showSystemApps = it
                        })
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search installed apps (${filteredApps.size})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(filteredApps, key = { it.packageName }) { app ->
            val rule = ruleMap[app.packageName]
            val enabled = rule?.enabled == true
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.bodyMedium)
                        Text(app.packageName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { editingApp = app }) {
                        Text("Filters")
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = {
                            vm.toggleAppNotification(
                                app.packageName,
                                app.label,
                                it,
                                rule?.keywordWhitelist.orEmpty(),
                                rule?.keywordBlacklist.orEmpty()
                            )
                        }
                    )
                }
            }
        }
    }

    editingApp?.let { app ->
        val existing: AppNotificationRuleEntity? = ruleMap[app.packageName]
        var whitelist by remember(app.packageName) { mutableStateOf(existing?.keywordWhitelist.orEmpty()) }
        var blacklist by remember(app.packageName) { mutableStateOf(existing?.keywordBlacklist.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingApp = null },
            title = { Text("Keyword Filters: ${app.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = whitelist,
                        onValueChange = { whitelist = it },
                        label = { Text("Whitelist (comma-separated)") }
                    )
                    OutlinedTextField(
                        value = blacklist,
                        onValueChange = { blacklist = it },
                        label = { Text("Blacklist (comma-separated)") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.toggleAppNotification(app.packageName, app.label, existing?.enabled ?: true, whitelist, blacklist)
                    editingApp = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingApp = null }) { Text("Cancel") }
            }
        )
    }
}
