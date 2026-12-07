package dev.libremoy.companion.ui.screens

import android.Manifest
import android.content.Intent
import android.media.MediaPlayer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.libremoy.companion.data.local.entity.VoiceRecordingEntity
import dev.libremoy.companion.service.AudioCaptureMode
import dev.libremoy.companion.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRecordingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val recordings by vm.voiceRecordings.collectAsState()
    val audioState by vm.audioManager.state.collectAsState()

    var playingId by remember { mutableLongStateOf(-1L) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var renamingRec by remember { mutableStateOf<VoiceRecordingEntity?>(null) }
    var expandedId by remember { mutableLongStateOf(-1L) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.audioManager.toggleLectureRecording()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            }
            mediaPlayer = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Voice Recordings & AI Notes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                                text = when (audioState.mode) {
                                    AudioCaptureMode.LECTURE_RECORDING -> audioState.statusText
                                    AudioCaptureMode.GEMINI_LISTENING -> audioState.statusText
                                    AudioCaptureMode.IDLE -> "Lecture Recorder Ready"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (vm.prefs.useWatchBluetoothMic) "Source: Watch Bluetooth Mic" else "Source: Phone Microphone",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = {
                            if (vm.audioManager.hasMicPermission()) {
                                vm.audioManager.toggleLectureRecording()
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }) {
                            Text(if (audioState.mode == AudioCaptureMode.LECTURE_RECORDING) "Stop REC" else "Start REC")
                        }
                    }
                }
            }

            if (recordings.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No recordings yet. Start a recording above or trigger Lecture Mode from your watch.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            items(recordings, key = { it.id }) { rec ->
                val isPlaying = playingId == rec.id
                val isExpanded = expandedId == rec.id
                val dateStr = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(rec.createdAtMs))
                val durStr = "%02d:%02d".format(rec.durationSec / 60, rec.durationSec % 60)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(rec.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "$dateStr  |  $durStr  |  AI: ${rec.aiStatus}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (rec.watchSummary.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(rec.watchSummary, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (rec.aiError.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(rec.aiError, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                if (isPlaying) {
                                    runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
                                    mediaPlayer = null
                                    playingId = -1L
                                } else {
                                    runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
                                    val mp = MediaPlayer().apply {
                                        setDataSource(rec.filePath)
                                        setOnCompletionListener {
                                            playingId = -1L
                                            release()
                                            mediaPlayer = null
                                        }
                                        prepare()
                                        start()
                                    }
                                    mediaPlayer = mp
                                    playingId = rec.id
                                }
                            }) {
                                Text(if (isPlaying) "Stop" else "Play")
                            }
                            FilledTonalButton(
                                onClick = { vm.audioManager.summarizeRecording(rec.id) },
                                enabled = rec.aiStatus != "PENDING"
                            ) {
                                Text(if (rec.aiStatus == "PENDING") "Analyzing..." else "AI Notes")
                            }
                            OutlinedButton(onClick = { expandedId = if (isExpanded) -1L else rec.id }) {
                                Text(if (isExpanded) "Hide" else "Read")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { renamingRec = rec }) { Text("Rename") }
                            TextButton(onClick = {
                                vm.shareRecordingMarkdown(rec) { intent ->
                                    ctx.startActivity(Intent.createChooser(intent, "Export Markdown"))
                                }
                            }) { Text("Export .md") }
                            TextButton(onClick = {
                                if (isPlaying) {
                                    runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
                                    mediaPlayer = null
                                    playingId = -1L
                                }
                                vm.deleteRecording(rec)
                            }) { Text("Delete") }
                        }

                        if (isExpanded) {
                            Spacer(Modifier.height(8.dp))
                            if (rec.studyNotes.isNotBlank()) {
                                Text("Study Notes", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(rec.studyNotes, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(8.dp))
                            }
                            if (rec.transcript.isNotBlank()) {
                                Text("Transcript", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(rec.transcript, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (rec.studyNotes.isBlank() && rec.transcript.isBlank()) {
                                Text("No AI notes generated yet. Tap 'AI Notes' to transcribe & summarize.", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    renamingRec?.let { rec ->
        var text by remember(rec.id) { mutableStateOf(rec.title) }
        AlertDialog(
            onDismissRequest = { renamingRec = null },
            title = { Text("Rename Recording") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    vm.renameRecording(rec, text)
                    renamingRec = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renamingRec = null }) { Text("Cancel") } }
        )
    }
}
