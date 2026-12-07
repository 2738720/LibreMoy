package dev.libremoy.companion.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.service.AudioCaptureMode
import dev.libremoy.companion.viewmodel.MainViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    vm: MainViewModel,
    onOpenRecordings: () -> Unit,
    modifier: Modifier = Modifier
) {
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
    val batteryLogs by vm.batteryLogs.collectAsState()
    val recordings by vm.voiceRecordings.collectAsState()
    val pins by vm.locationPins.collectAsState()
    val restTimer by vm.restTimerManager.state.collectAsState()
    val audioState by vm.audioManager.state.collectAsState()
    val showUnsupported by vm.prefs.showUnsupportedSensorsFlow.collectAsState()
    val stepGoal by vm.prefs.dailyStepGoalFlow.collectAsState()
    val readinessInsight by vm.readinessInsight.collectAsState()

    var timeframeIdx by remember { mutableIntStateOf(0) } // 0=Day, 1=Week, 2=Month
    val timeframes = listOf("Day", "Week", "Month")
    var showCustomRestDialog by remember { mutableStateOf(false) }
    var showGoalDialog by remember { mutableStateOf(false) }

    val daysLimit = when (timeframeIdx) {
        0 -> 1
        1 -> 7
        else -> 30
    }
    val stepSlice = stepsHist.take(daysLimit)
    val todaySteps = maxOf(liveSteps.steps, stepsHist.firstOrNull()?.steps ?: 0)
    val totalSteps = if (timeframeIdx == 0) todaySteps else stepSlice.sumOf { it.steps }
    val totalKcal = if (timeframeIdx == 0) maxOf(liveSteps.calories, stepsHist.firstOrNull()?.calories ?: 0) else stepSlice.sumOf { it.calories }
    val totalDist = if (timeframeIdx == 0) maxOf(liveSteps.distanceMeters, stepsHist.firstOrNull()?.distanceMeters ?: 0) else stepSlice.sumOf { it.distanceMeters }

    // Computed HR stats
    val nowMs = System.currentTimeMillis()
    val hrWindowMs = daysLimit * 86_400_000L
    val hrWindowSamples = hrHist.filter { nowMs - it.timestampMs <= hrWindowMs }.map { it.bpm }
    val currentHr = liveHr ?: hrHist.firstOrNull()?.bpm
    val restingHr = hrWindowSamples.sorted().let { sorted ->
        if (sorted.isEmpty()) null else sorted.take(maxOf(1, sorted.size / 5)).average().toInt()
    }
    val peakHr = hrWindowSamples.maxOrNull()

    // Computed Sleep & Readiness
    val latestSleepMin = liveSleep?.totalMinutes ?: sleepHist.firstOrNull()?.totalMinutes ?: 0
    val latestDeepMin = liveSleep?.deepMinutes ?: sleepHist.firstOrNull()?.deepMinutes ?: 0
    val readinessScore = computeReadinessScore(latestSleepMin, latestDeepMin, restingHr, todaySteps, stepGoal)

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
                        Text(vm.prefs.pairedName ?: "No Watch Paired", style = MaterialTheme.typography.titleMedium)
                        val statusDesc = when {
                            audioState.mode != AudioCaptureMode.IDLE -> audioState.statusText
                            connState == BleConnectionState.READY -> buildString {
                                append("Connected")
                                if (caps.firmwareVersion.isNotBlank()) append(" | ${caps.firmwareVersion}")
                                rssi?.let { append(" | ${it} dBm") }
                            }
                            connState == BleConnectionState.CONNECTING || connState == BleConnectionState.DISCOVERING_SERVICES -> "Connecting..."
                            connState == BleConnectionState.SCANNING -> "Scanning..."
                            else -> vm.prefs.pairedMac ?: "Open Watch tab to pair"
                        }
                        Text(statusDesc, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    battery?.let { pct ->
                        Text("$pct%", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Voice Recordings & AI Notes Quick Card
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
                        Text("Voice Recordings & AI Notes", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${recordings.size} saved  |  ${if (audioState.mode == AudioCaptureMode.LECTURE_RECORDING) audioState.statusText else "Lecture Mode ready"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = onOpenRecordings) {
                        Text("Open")
                    }
                }
            }
        }

        // Gym Rest Timer Upgrade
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
                        if (restTimer.isActive) {
                            Text(
                                text = "%d:%02d".format(restTimer.remainingSeconds / 60, restTimer.remainingSeconds % 60),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (restTimer.isActive && restTimer.totalSeconds > 0) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { restTimer.remainingSeconds.toFloat() / restTimer.totalSeconds },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 90, 120, 180).forEach { sec ->
                            AssistChip(onClick = { vm.restTimerManager.start(sec) }, label = { Text("${sec}s") })
                        }
                        AssistChip(onClick = { showCustomRestDialog = true }, label = { Text("Custom") })
                        if (restTimer.isActive) {
                            AssistChip(
                                onClick = { vm.restTimerManager.togglePause() },
                                label = { Text(if (restTimer.isPaused) "Resume" else "Pause") }
                            )
                            AssistChip(onClick = { vm.restTimerManager.reset() }, label = { Text("Reset") })
                            AssistChip(onClick = { vm.restTimerManager.cancel() }, label = { Text("Cancel") })
                        }
                    }
                }
            }
        }

        // Day / Week / Month Selector
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                timeframes.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = timeframeIdx == idx,
                        onClick = { timeframeIdx = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = timeframes.size)
                    ) { Text(label) }
                }
            }
        }

        // Step Goal Progress & Bar Chart
        item {
            val activeMin = totalSteps / 100
            val streakDays = computeStepStreak(stepsHist.map { it.steps }, stepGoal)
            val goalPct = (todaySteps.toFloat() / stepGoal.coerceAtLeast(1)).coerceIn(0f, 1f)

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
                        Text("Steps", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { showGoalDialog = true }) {
                            Text("Goal: $stepGoal")
                        }
                    }
                    Text(totalSteps.toString(), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { goalPct }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "$totalKcal kcal  |  ${"%.2f".format(totalDist / 1000.0)} km  |  ~${activeMin}m active  |  ${streakDays}d streak",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (stepSlice.size > 1) {
                        Spacer(Modifier.height(12.dp))
                        val values = stepSlice.reversed().map { it.steps.toFloat() }
                        val barColor = MaterialTheme.colorScheme.primary
                        Canvas(modifier = Modifier.fillMaxWidth().height(76.dp)) {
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

        // Heart Rate Zones, Resting HR & Line Chart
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
                        Column {
                            Text("Heart Rate & Zones", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = currentHr?.let { "$it bpm (${hrZoneLabel(it)})" } ?: "No samples yet",
                                style = MaterialTheme.typography.displaySmall
                            )
                        }
                        FilledTonalButton(
                            onClick = { vm.measureHeartRate() },
                            enabled = connState == BleConnectionState.READY
                        ) { Text("Measure") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Resting: ${restingHr?.let { "$it bpm" } ?: "--"}  |  Peak: ${peakHr?.let { "$it bpm" } ?: "--"}  |  Samples: ${hrWindowSamples.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hrWindowSamples.size >= 2) {
                        Spacer(Modifier.height(12.dp))
                        val points = hrWindowSamples.take(40).reversed().map { it.toFloat() }
                        val lineColor = MaterialTheme.colorScheme.primary
                        Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
                            val minV = (points.minOrNull() ?: 40f) - 5f
                            val maxV = ((points.maxOrNull() ?: 120f) + 5f).coerceAtLeast(minV + 10f)
                            val path = Path()
                            points.forEachIndexed { idx, v ->
                                val x = if (points.size == 1) 0f else (idx.toFloat() / (points.size - 1)) * size.width
                                val y = size.height - ((v - minV) / (maxV - minV)) * size.height
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path, color = lineColor, style = Stroke(width = 4f, cap = StrokeCap.Round))
                        }
                    }
                }
            }
        }

        // Readiness / Recovery Score + Optional Gemini Insight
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
                        Column {
                            Text("Readiness / Recovery", style = MaterialTheme.typography.titleMedium)
                            Text("$readinessScore / 100", style = MaterialTheme.typography.displaySmall)
                        }
                        if (vm.prefs.geminiApiKey.isNotBlank()) {
                            FilledTonalButton(onClick = {
                                vm.refreshReadinessInsight(readinessScore, latestSleepMin, restingHr, todaySteps)
                            }) { Text("AI Insight") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { readinessScore / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Computed locally from sleep duration/depth, resting HR, and step load.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    readinessInsight?.let { insight ->
                        Spacer(Modifier.height(8.dp))
                        Text(insight, style = MaterialTheme.typography.bodyMedium)
                    }
                }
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

        // Optional Unsupported Sensors (hidden unless toggled in Settings)
        if (showUnsupported) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val spo2Val = (liveSpO2 ?: spo2Hist.firstOrNull()?.percent)?.let { "$it%" } ?: "N/A"
                    val bpVal = (liveBp ?: bpHist.firstOrNull()?.let { it.systolic to it.diastolic })?.let { "${it.first}/${it.second}" } ?: "N/A"
                    val tempVal = tempHist.firstOrNull()?.celsius?.let { "%.1f C".format(it) } ?: "N/A"
                    SmallSensorCard("SpO2", spo2Val, Modifier.weight(1f))
                    SmallSensorCard("Blood Pressure", bpVal, Modifier.weight(1f))
                    SmallSensorCard("Body Temp", tempVal, Modifier.weight(1f))
                }
            }
        }

        // Battery Analytics & Location Pins
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Battery Analytics", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        estimateBatteryDays(battery, batteryLogs.map { it.timestampMs to it.percent }),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (pins.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Saved Location Pins (${pins.size})", style = MaterialTheme.typography.labelMedium)
                        pins.take(3).forEach { pin ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "%.4f, %.4f (%s)".format(pin.latitude, pin.longitude, pin.note),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = { vm.deleteLocationPin(pin.id) }) { Text("Del") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomRestDialog) {
        var secInput by remember { mutableStateOf(vm.prefs.defaultRestTimerSec.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomRestDialog = false },
            title = { Text("Custom Rest Timer (sec)") },
            text = { OutlinedTextField(value = secInput, onValueChange = { secInput = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    secInput.toIntOrNull()?.let { vm.restTimerManager.start(it) }
                    showCustomRestDialog = false
                }) { Text("Start") }
            },
            dismissButton = { TextButton(onClick = { showCustomRestDialog = false }) { Text("Cancel") } }
        )
    }

    if (showGoalDialog) {
        var goalInput by remember { mutableStateOf(stepGoal.toString()) }
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Daily Step Goal") },
            text = { OutlinedTextField(value = goalInput, onValueChange = { goalInput = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    goalInput.toIntOrNull()?.let { vm.prefs.dailyStepGoal = it }
                    showGoalDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SmallSensorCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun hrZoneLabel(bpm: Int): String = when {
    bpm < 95 -> "Rest"
    bpm < 115 -> "Warm-up"
    bpm < 135 -> "Fat Burn"
    bpm < 155 -> "Cardio"
    else -> "Peak"
}

private fun computeStepStreak(recentSteps: List<Int>, goal: Int): Int {
    var streak = 0
    for (s in recentSteps) {
        if (s >= goal) streak++ else break
    }
    return streak
}

private fun computeReadinessScore(sleepMin: Int, deepMin: Int, restingHr: Int?, steps: Int, goal: Int): Int {
    val sleepScore = ((sleepMin / 480f) * 45f).coerceIn(10f, 45f) + ((deepMin / 120f) * 15f).coerceIn(0f, 15f)
    val hrScore = if (restingHr == null) 20f else (30f - ((restingHr - 55).coerceAtLeast(0) * 0.5f)).coerceIn(10f, 30f)
    val loadScore = ((steps.toFloat() / goal.coerceAtLeast(1)) * 10f).coerceIn(2f, 10f)
    return (sleepScore + hrScore + loadScore).toInt().coerceIn(0, 100)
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
