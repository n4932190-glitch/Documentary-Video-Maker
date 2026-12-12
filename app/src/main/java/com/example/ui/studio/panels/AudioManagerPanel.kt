package com.example.ui.studio.panels

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AudioClip
import com.example.data.model.AudioTrackType
import com.example.data.model.DocumentaryProjectData
import com.example.engine.script.TimestampScriptEngine
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioRose
import kotlin.math.abs

@Composable
fun AudioManagerPanel(
    project: DocumentaryProjectData,
    selectedAudioId: String?,
    viewModel: StudioViewModel
) {
    var pendingTrackType by remember { mutableStateOf(AudioTrackType.VOICEOVER) }
    var replaceAudioId by remember { mutableStateOf<String?>(null) }
    var previewPlayingClipId by remember { mutableStateOf<String?>(null) }

    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importAudioTrack(uri, pendingTrackType)
        }
    }

    val replaceAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val id = replaceAudioId
        if (uri != null && id != null) {
            viewModel.replaceAudioTrack(id, uri)
        }
        replaceAudioId = null
    }

    val videoDurationMs = project.totalDurationUs / 1000L
    val totalVoiceoverEndMs = project.audioClips
        .filter { it.trackType == AudioTrackType.VOICEOVER && !it.muted }
        .maxOfOrNull { it.timelineOffsetMs + it.effectiveDurationMs } ?: 0L

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Import Buttons (Voiceover vs Music)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    pendingTrackType = AudioTrackType.VOICEOVER
                    importAudioLauncher.launch(arrayOf("audio/*"))
                },
                modifier = Modifier.weight(1f).testTag("import_voiceover_button")
            ) {
                Icon(Icons.Default.Mic, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("+ Voiceover")
            }
            OutlinedButton(
                onClick = {
                    pendingTrackType = AudioTrackType.MUSIC
                    importAudioLauncher.launch(arrayOf("audio/*"))
                },
                modifier = Modifier.weight(1f).testTag("import_music_button")
            ) {
                Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("+ Bg Music")
            }
        }

        // Voiceover vs Video Duration Comparison Alert
        if (totalVoiceoverEndMs > 0L && videoDurationMs > 0L) {
            val diffMs = totalVoiceoverEndMs - videoDurationMs
            if (abs(diffMs) > 1000L) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioAmber.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (diffMs > 0) {
                                "Voiceover is ${TimestampScriptEngine.formatDurationShort(diffMs * 1000L)} LONGER than video (${TimestampScriptEngine.formatTimeUs(videoDurationMs)}). Audio after video end will be trimmed on export."
                            } else {
                                "Voiceover is ${TimestampScriptEngine.formatDurationShort(-diffMs * 1000L)} SHORTER than video (${TimestampScriptEngine.formatTimeUs(videoDurationMs)})."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        if (project.audioClips.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.AudioFile, null, tint = StudioCyan, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No Audio Tracks Imported", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Import MP3, WAV, M4A, or AAC voiceovers and background music. Both tracks are mixed into AAC during MP4 export.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            project.audioClips.forEach { clip ->
                val isSelected = clip.id == selectedAudioId
                val isPreviewing = previewPlayingClipId == clip.id
                AudioTrackCard(
                    clip = clip,
                    isSelected = isSelected,
                    isPreviewing = isPreviewing,
                    onSelect = { viewModel.selectAudio(clip.id) },
                    onTogglePreview = {
                        if (isPreviewing) {
                            viewModel.audioSyncPlayer.stopSinglePreview()
                            previewPlayingClipId = null
                        } else {
                            viewModel.audioSyncPlayer.previewSingleClip(clip, true)
                            previewPlayingClipId = clip.id
                        }
                    },
                    onReplace = {
                        replaceAudioId = clip.id
                        replaceAudioLauncher.launch(arrayOf("audio/*"))
                    },
                    onSplit = { viewModel.splitAudioAtPlayhead(clip.id) },
                    onDelete = {
                        if (isPreviewing) {
                            viewModel.audioSyncPlayer.stopSinglePreview()
                            previewPlayingClipId = null
                        }
                        viewModel.deleteAudioClip(clip.id)
                    },
                    onUpdate = { transform -> viewModel.updateAudioClip(clip.id, transform) }
                )
            }
        }
    }
}

@Composable
private fun AudioTrackCard(
    clip: AudioClip,
    isSelected: Boolean,
    isPreviewing: Boolean,
    onSelect: () -> Unit,
    onTogglePreview: () -> Unit,
    onReplace: () -> Unit,
    onSplit: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: ((AudioClip) -> AudioClip) -> Unit
) {
    val accent = if (clip.trackType == AudioTrackType.VOICEOVER) StudioCyan else StudioIndigo
    Card(
        onClick = onSelect,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(
            1.dp,
            if (!clip.isAvailable) StudioRose else if (isSelected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (clip.trackType == AudioTrackType.VOICEOVER) Icons.Default.Mic else Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${clip.trackType.label}: ${clip.displayName}",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Duration: ${TimestampScriptEngine.formatTimeUs(clip.effectiveDurationMs * 1000L)} • Offset: ${clip.timelineOffsetMs / 1000f}s",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row {
                    IconButton(onClick = onTogglePreview) {
                        Icon(
                            if (isPreviewing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Preview Audio"
                        )
                    }
                    IconButton(onClick = { onUpdate { it.copy(muted = !it.muted) } }) {
                        Icon(
                            if (clip.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute Toggle",
                            tint = if (clip.muted) StudioRose else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onSplit) {
                        Icon(Icons.Default.ContentCut, contentDescription = "Split at Playhead")
                    }
                    IconButton(onClick = onReplace) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = "Replace Audio")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove Audio", tint = StudioRose)
                    }
                }
            }

            // Real Waveform Display
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
            ) {
                val peaks = clip.waveformPeaks.ifEmpty { List(48) { 0.3f } }
                val barW = (size.width / peaks.size.toFloat()).coerceAtLeast(2f)
                val midY = size.height / 2f
                peaks.forEachIndexed { i, amp ->
                    val h = (amp.coerceIn(0.05f, 1f) * size.height * 0.9f)
                    val x = i * barW + barW / 2f
                    drawLine(
                        color = if (clip.muted) accent.copy(alpha = 0.25f) else accent,
                        start = Offset(x, midY - h / 2f),
                        end = Offset(x, midY + h / 2f),
                        strokeWidth = (barW * 0.65f).coerceAtLeast(1.5f)
                    )
                }
            }

            // Volume Slider
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vol ${(clip.volume * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(64.dp))
                Slider(
                    value = clip.volume,
                    onValueChange = { v -> onUpdate { it.copy(volume = v) } },
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f)
                )
            }

            if (isSelected) {
                val maxDurSec = (clip.durationMs / 1000f).coerceAtLeast(1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Offset ${String.format(java.util.Locale.US, "%.1fs", clip.timelineOffsetMs / 1000f)}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(74.dp))
                    Slider(
                        value = (clip.timelineOffsetMs / 1000f).coerceIn(0f, 60f),
                        onValueChange = { s -> onUpdate { it.copy(timelineOffsetMs = (s * 1000L).toLong()) } },
                        valueRange = 0f..60f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Trim In ${String.format(java.util.Locale.US, "%.1fs", clip.trimStartMs / 1000f)}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(74.dp))
                    Slider(
                        value = (clip.trimStartMs / 1000f).coerceIn(0f, maxDurSec - 0.5f),
                        onValueChange = { s ->
                            val startMs = (s * 1000L).toLong()
                            val endMs = if (clip.trimEndMs <= startMs + 500L) clip.durationMs else clip.trimEndMs
                            onUpdate { it.copy(trimStartMs = startMs, trimEndMs = endMs) }
                        },
                        valueRange = 0f..(maxDurSec - 0.5f).coerceAtLeast(0.5f),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val endVal = ((if (clip.trimEndMs > 0L) clip.trimEndMs else clip.durationMs) / 1000f).coerceIn(0.5f, maxDurSec)
                    Text("Trim Out ${String.format(java.util.Locale.US, "%.1fs", endVal)}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(74.dp))
                    Slider(
                        value = endVal,
                        onValueChange = { s ->
                            val endMs = (s * 1000L).toLong().coerceAtLeast(clip.trimStartMs + 500L)
                            onUpdate { it.copy(trimEndMs = endMs) }
                        },
                        valueRange = 0.5f..maxDurSec,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fade In: ${clip.fadeInMs}ms", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = clip.fadeInMs.toFloat(),
                            onValueChange = { v -> onUpdate { it.copy(fadeInMs = v.toInt()) } },
                            valueRange = 0f..4000f
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fade Out: ${clip.fadeOutMs}ms", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = clip.fadeOutMs.toFloat(),
                            onValueChange = { v -> onUpdate { it.copy(fadeOutMs = v.toInt()) } },
                            valueRange = 0f..4000f
                        )
                    }
                }
            }
        }
    }
}
