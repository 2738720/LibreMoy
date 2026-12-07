package dev.libremoy.companion.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.viewmodel.MainViewModel

@Composable
fun DashboardScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val connState by vm.bleManager.connectionState.collectAsState()
    val battery by vm.bleManager.batteryPercent.collectAsState()
    val rssi by vm.bleManager.rssi.collectAsState()
    val caps by vm.bleManager.capabilities.collectAsState()
    val liveSteps by vm.bleManager.latestSteps.collectAsState()
    val liveHr by vm.bleManager.latestHeartRate.collectAsState()
    val liveSpO2 by vm.bleManager.latestSpO2.collectAsState()
    val liveBp by vm.bleManager.latestBp.collectAsState()
    val liveSleep by vm.bleManager.latestSleep.collectAsState()

    val stepsHist by vm.recentSteps.collectAsState()
    val hrHist by vm.recentHeartRate.collectAsState()
    val sleepHist by vm.recentSleep.collectAsState()
    val spo2Hist by vm.recentSpO2.collectAsState()
    val bpHist by vm.recentBp.collectAsState()
    val tempHist by vm.recentTemp.collectAsState()
    val workouts by vm.recentWorkouts.collectAsState()
    val batteryLogs by vm.batteryLogs.collectAsState()
    val restTimerSec by vm.restTimerRemainingSec.collectAsState()

    var timeframeIdx by remember { mutableIntStateOf(0) } // 0=Day, 1=Week, 2=Month
    val timeframes = listOf("Day", "Week", "Month")

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Connection Status Header Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = vm.prefs.pairedName ?: "No Watch Paired",
                            style = MaterialTheme.typography.titleMedium
                        )
                        val statusDesc = when (connState) {
                            BleConnectionState.READY -> buildString {
                                append("Connected")
                                if (caps.firmwareVersion.isNotBlank()) append(" | ${caps.firmwareVersion}")
                                rssi?.let { append(" | ${it} dBm") }
                            }
                            BleConnectionState.CONNECTING, BleConnectionState.DISCOVERING_SERVICES -> "Connecting..."
                            BleConnectionState.SCANNING -> "Scanning..."
                            BleConnectionState.DISCONNECTED -> vm.prefs.pairedMac ?: "Open Watch tab to pair"
                        }
                        Text(
                            text = statusDesc,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    battery?.let { pct ->
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Gym Rest Timer Quick Bar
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
                        Text("Gym Rest Timer", style = MaterialTheme.typography.titleMedium)
                        restTimerSec?.let { rem ->
                            Text(
                                text = "%d:%02d".format(rem / 60, rem % 60),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(60, 90, 120).forEach { sec ->
                            AssistChip(
                                onClick = { vm.startRestTimer(sec) },
                                label = { Text("${sec}s") }
                            )
                        }
                        if (restTimerSec != null) {
                            AssistChip(
                                onClick = { vm.cancelRestTimer() },
                                label = { Text("Cancel") }
                            )
                        }
                    }
                }
            }
        }

        // Timeframe Selector
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                timeframes.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = timeframeIdx == idx,
                        onClick = { timeframeIdx = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = timeframes.size)
                    ) {
                        Text(label)
                    }
                }
            }
        }

        // Hero Steps Card + Chart
        item {
            val daysLimit = when (timeframeIdx) {
                0 -> 1
                1 -> 7
                else -> 30
            }
            val slice = stepsHist.take(daysLimit)
            val totalSteps = if (timeframeIdx == 0) {
                maxOf(liveSteps.steps, slice.firstOrNull()?.steps ?: 0)
            } else {
                slice.sumOf { it.steps }
            }
            val totalKcal = if (timeframeIdx == 0) {
                maxOf(liveSteps.calories, slice.firstOrNull()?.calories ?: 0)
            } else {
                slice.sumOf { it.calories }
            }
            val totalDist = if (timeframeIdx == 0) {
                maxOf(liveSteps.distanceMeters, slice.firstOrNull()?.distanceMeters ?: 0)
            } else {
                slice.sumOf { it.distanceMeters }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Steps", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(totalSteps.toString(), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$totalKcal kcal  |  ${"%.2f".format(totalDist / 1000.0)} km",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (slice.size > 1) {
                        Spacer(Modifier.height(12.dp))
                        val values = slice.reversed().map { it.steps.toFloat() }
                        val barColor = MaterialTheme.colorScheme.primary
                        Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
                            val maxVal = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
                            val slotW = size.width / values.size
                            val barW = (slotW * 0.6f).coerceAtLeast(4f)
                            values.forEachIndexed { idx, v ->
                                val h = (v / maxVal) * size.height
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(idx * slotW + (slotW - barW) / 2f, size.height - h),
                                    size = Size(barW, h),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Vitals Grid (Heart Rate, SpO2, Blood Pressure, Body Temp)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    title = "Heart Rate",
                    value = (liveHr ?: hrHist.firstOrNull()?.bpm)?.let { "$it bpm" } ?: "--",
                    actionLabel = "Measure",
                    enabled = connState == BleConnectionState.READY,
                    onAction = { vm.measureHeartRate() },
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "SpO2",
                    value = (liveSpO2 ?: spo2Hist.firstOrNull()?.percent)?.let { "$it%" }
                        ?: if (!caps.supportsSpO2) "N/A" else "--",
                    actionLabel = "Measure",
                    enabled = connState == BleConnectionState.READY && caps.supportsSpO2,
                    onAction = { vm.measureSpO2() },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val bpVal = liveBp ?: bpHist.firstOrNull()?.let { it.systolic to it.diastolic }
                MetricTile(
                    title = "Blood Pressure",
                    value = bpVal?.let { "${it.first}/${it.second}" }
                        ?: if (!caps.supportsBloodPressure) "N/A" else "--",
                    actionLabel = "Measure",
                    enabled = connState == BleConnectionState.READY && caps.supportsBloodPressure,
                    onAction = { vm.measureBp() },
                    modifier = Modifier.weight(1f)
                )
                val tempVal = tempHist.firstOrNull()?.celsius
                MetricTile(
                    title = "Body Temp",
                    value = tempVal?.let { "%.1f C".format(it) } ?: "--",
                    actionLabel = null,
                    enabled = false,
                    onAction = {},
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Sleep Summary Card
        item {
            val sleep = liveSleep?.let {
                Triple(it.totalMinutes, it.deepMinutes, it.lightMinutes to it.remMinutes)
            } ?: sleepHist.firstOrNull()?.let {
                Triple(it.totalMinutes, it.deepMinutes, it.lightMinutes to it.remMinutes)
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Sleep", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    if (sleep == null || sleep.first == 0) {
                        Text("No sleep data synced yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val total = sleep.first
                        Text("${total / 60}h ${total % 60}m", style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Deep ${sleep.second}m  |  Light ${sleep.third.first}m  |  REM ${sleep.third.second}m",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Battery Analytics & Workouts
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Battery Analytics", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    val estText = estimateBatteryDays(battery, batteryLogs.map { it.timestampMs to it.percent })
                    Text(estText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Workouts logged: ${workouts.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    actionLabel: String?,
    enabled: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium)
            if (actionLabel != null) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = onAction,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun estimateBatteryDays(currentPct: Int?, logs: List<Pair<Long, Int>>): String {
    if (currentPct == null) return "Connect watch to log battery drain"
    if (logs.size < 2) return "Current: $currentPct% (collecting drain baseline...)"
    val newest = logs.first()
    val oldest = logs.last()
    val hours = (newest.first - oldest.first) / 3_600_000.0
    val drop = oldest.second - newest.second
    if (hours < 1.0 || drop <= 0) return "Current: $currentPct% (${logs.size} samples logged)"
    val pctPerDay = (drop / hours) * 24.0
    val daysLeft = currentPct / pctPerDay
    return "Current: $currentPct%  |  Est. %.1f days remaining (%.1f%%/day)".format(daysLeft, pctPerDay)
}
