package com.example.ui.studio.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AutoTransitionMode
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.TransitionType
import com.example.ui.studio.StudioViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitionPanel(
    project: DocumentaryProjectData,
    selectedClipId: String?,
    viewModel: StudioViewModel
) {
    val clip = project.clips.firstOrNull { it.id == selectedClipId } ?: project.clips.firstOrNull()
    if (clip == null) {
        Text(
            "Select a timeline clip to configure its incoming transition.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val trans = clip.transitionIn

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Clip Transition: Image #${clip.imageNumber} (${if (trans.manualOverride) "Manual" else "Auto"})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        Text("Automatic Project Modes (Seeded)", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AutoTransitionMode.entries.forEach { mode ->
                FilterChip(
                    selected = project.defaultTransitionMode == mode && !trans.manualOverride,
                    onClick = { viewModel.applyAutoTransitionMode(mode, trans.durationMs.coerceAtLeast(500)) },
                    label = { Text(mode.label) }
                )
            }
        }

        Text("Manual Transition Type (Overrides Auto)", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TransitionType.entries.forEach { type ->
                FilterChip(
                    selected = trans.type == type,
                    onClick = {
                        viewModel.updateClipTransition(
                            clip.id,
                            trans.copy(
                                type = type,
                                enabled = type != TransitionType.DIRECT_CUT,
                                durationMs = if (type == TransitionType.DIRECT_CUT) 0 else trans.durationMs.coerceAtLeast(500),
                                manualOverride = true
                            )
                        )
                    },
                    label = { Text(type.label) },
                    modifier = Modifier.testTag("trans_type_${type.name}")
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Duration: ${trans.durationMs} ms", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = trans.durationMs.toFloat(),
                    onValueChange = { ms ->
                        viewModel.updateClipTransition(clip.id, trans.copy(durationMs = ms.toInt(), manualOverride = true))
                    },
                    valueRange = 150f..2000f
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Intensity: ${(trans.intensity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = trans.intensity,
                    onValueChange = { intensity ->
                        viewModel.updateClipTransition(clip.id, trans.copy(intensity = intensity, manualOverride = true))
                    },
                    valueRange = 0.2f..1.0f
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    viewModel.seekTo((clip.startUs - 300_000L).coerceAtLeast(0L))
                    viewModel.startPlayback()
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Preview")
            }
            Button(
                onClick = { viewModel.applyTransitionToAllClips(trans.copy(manualOverride = true)) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Apply All")
            }
        }

        OutlinedButton(
            onClick = { viewModel.disableAllTransitions() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Block, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Disable All Transitions (Direct Cuts)")
        }
    }
}
