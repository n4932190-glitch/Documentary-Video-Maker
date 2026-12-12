package com.example.ui.studio.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AutoZoomMode
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.EasingType
import com.example.data.model.ManualZoomDirection
import com.example.ui.studio.StudioViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartZoomPanel(
    project: DocumentaryProjectData,
    selectedClipId: String?,
    viewModel: StudioViewModel
) {
    val clip = project.clips.firstOrNull { it.id == selectedClipId } ?: project.clips.firstOrNull()
    if (clip == null) {
        Text(
            "Select or create a timeline clip first to configure Smart Zoom.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val zoom = clip.zoomConfig

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Clip: Image #${clip.imageNumber} (${clip.label})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        // Manual Override Switch
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Manual Keyframe Override", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Manual zoom & pan settings override automatic Smart Zoom.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = zoom.manualOverride,
                    onCheckedChange = { checked ->
                        viewModel.updateClipZoom(clip.id, zoom.copy(manualOverride = checked))
                    },
                    modifier = Modifier.testTag("manual_zoom_switch")
                )
            }
        }

        if (!zoom.manualOverride) {
            Text("Automatic Smart Zoom", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoZoomMode.entries.forEach { mode ->
                    FilterChip(
                        selected = zoom.autoMode == mode,
                        onClick = { viewModel.updateClipZoom(clip.id, zoom.copy(autoMode = mode)) },
                        label = { Text(mode.label) }
                    )
                }
            }

            OutlinedButton(
                onClick = { viewModel.detectFaceForClip(clip.id) },
                modifier = Modifier.fillMaxWidth().testTag("detect_face_zoom_button")
            ) {
                Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan Image for On-Device Face Focus")
            }
        } else {
            Text("Manual Direction / Keyframes", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ManualZoomDirection.entries.forEach { dir ->
                    FilterChip(
                        selected = zoom.manualDirection == dir,
                        onClick = { viewModel.updateClipZoom(clip.id, zoom.copy(manualDirection = dir)) },
                        label = { Text(dir.label) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Start Scale: ${String.format(java.util.Locale.US, "%.2fx", zoom.startScale)}", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = zoom.startScale,
                        onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(startScale = it)) },
                        valueRange = 1.0f..2.2f
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("End Scale: ${String.format(java.util.Locale.US, "%.2fx", zoom.endScale)}", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = zoom.endScale,
                        onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(endScale = it)) },
                        valueRange = 1.0f..2.2f
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Start X: ${(zoom.startX * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = zoom.startX,
                        onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(startX = it)) },
                        valueRange = 0.1f..0.9f
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Start Y: ${(zoom.startY * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = zoom.startY,
                        onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(startY = it)) },
                        valueRange = 0.1f..0.9f
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("End X: ${(zoom.endX * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = zoom.endX,
                        onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(endX = it)) },
                        valueRange = 0.1f..0.9f
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("End Y: ${(zoom.endY * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = zoom.endY,
                        onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(endY = it)) },
                        valueRange = 0.1f..0.9f
                    )
                }
            }
        }

        // Intensity, Speed, Easing
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Intensity: ${(zoom.intensity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = zoom.intensity,
                    onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(intensity = it)) },
                    valueRange = 0.0f..0.60f
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Speed: ${String.format(java.util.Locale.US, "%.2fx", zoom.speed)}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = zoom.speed,
                    onValueChange = { viewModel.updateClipZoom(clip.id, zoom.copy(speed = it)) },
                    valueRange = 0.5f..2.0f
                )
            }
        }

        Text("Easing Curve", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EasingType.entries.forEach { easing ->
                FilterChip(
                    selected = zoom.easing == easing,
                    onClick = { viewModel.updateClipZoom(clip.id, zoom.copy(easing = easing)) },
                    label = { Text(easing.label) }
                )
            }
        }

        Button(
            onClick = { viewModel.applyZoomToAllClips(zoom) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.CenterFocusStrong, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Apply Zoom Settings to All Clips")
        }
    }
}
