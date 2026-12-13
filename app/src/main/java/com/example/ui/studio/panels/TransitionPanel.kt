package com.example.ui.studio.panels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentaryProjectData
import com.example.engine.render.AllTransitionsAutoEngine
import com.example.engine.render.TransitionEffect
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioViolet
import kotlin.math.roundToInt

@Composable
fun TransitionPanel(
    project: DocumentaryProjectData,
    selectedClipId: String?,
    viewModel: StudioViewModel
) {
    val sortedClips = project.clips.sortedBy { it.startUs }
    val snappedDurationMs = AllTransitionsAutoEngine.clampAndSnapDurationMs(project.transitionDurationMs)
    val durationStep = (snappedDurationMs / AllTransitionsAutoEngine.STEP_DURATION_MS).coerceIn(1, 10)

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("all_transitions_auto_panel")
    ) {
        // Single ON/OFF Control for Auto Transition
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (project.autoTransitionEnabled) StudioViolet else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "All Transitions Auto Engine",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Text(
                        text = if (project.autoTransitionEnabled) {
                            "Auto Transition ON • Cycles all ${TransitionEffect.entries.size} transitions via Shuffle Bag without repeats."
                        } else {
                            "Auto Transition OFF • Direct cuts between images. Duration setting is preserved."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = project.autoTransitionEnabled,
                    onCheckedChange = { enabled -> viewModel.setAutoTransitionEnabled(enabled) },
                    modifier = Modifier.testTag("auto_transition_switch")
                )
            }
        }

        // Transition Duration Slider (0.1s .. 1.0s, step 0.1s, default 0.5s)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Transition Duration", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = AllTransitionsAutoEngine.formatDurationSeconds(snappedDurationMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = StudioCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("transition_duration_value_text")
                    )
                }
                Slider(
                    value = durationStep.toFloat(),
                    onValueChange = { rawStep ->
                        val ms = rawStep.roundToInt().coerceIn(1, 10) * AllTransitionsAutoEngine.STEP_DURATION_MS
                        viewModel.setTransitionDurationMs(ms)
                    },
                    valueRange = 1f..10f,
                    steps = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transition_duration_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0.1s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Default: 0.5s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("1.0s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Persisted Boundary Sequence
        val boundaryCount = (sortedClips.size - 1).coerceAtLeast(0)
        Text(
            text = "Boundary Transitions ($boundaryCount boundar${if (boundaryCount == 1) "y" else "ies"})",
            style = MaterialTheme.typography.labelLarge
        )

        if (boundaryCount == 0) {
            Text(
                text = "Add at least 2 images on the timeline to apply transitions between image boundaries.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 1 until sortedClips.size) {
                val prev = sortedClips[i - 1]
                val curr = sortedClips[i]
                val isSelected = curr.id == selectedClipId
                val label = if (project.autoTransitionEnabled) {
                    curr.transitionEffect?.label ?: "Direct Cut"
                } else {
                    "Direct Cut (Auto OFF)"
                }

                Surface(
                    color = if (isSelected) {
                        StudioViolet.copy(alpha = 0.22f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("boundary_transition_row_$i")
                        .clickable {
                            viewModel.selectClip(curr.id)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Boundary $i • Image #${prev.imageNumber} → #${curr.imageNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (project.autoTransitionEnabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.seekTo((curr.startUs - 250_000L).coerceAtLeast(0L))
                                viewModel.startPlayback()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Preview Boundary $i"
                            )
                        }
                    }
                }
            }
        }
    }
}
