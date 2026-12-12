package com.example.ui.studio.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RotateRight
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentaryProjectData
import com.example.ui.studio.StudioViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageEditPanel(
    project: DocumentaryProjectData,
    selectedClipId: String?,
    viewModel: StudioViewModel
) {
    val clip = project.clips.firstOrNull { it.id == selectedClipId } ?: project.clips.firstOrNull()
    val image = clip?.let { c -> project.images.firstOrNull { it.id == c.imageId } }
        ?: project.images.firstOrNull()

    if (image == null) {
        Text(
            "Import an image first to edit color, crop, rotation, blur, borders, and shadows.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val adj = image.adjustments
    val borderColors = listOf(0xFFFFFFFFL, 0xFF000000L, 0xFF6C63FFL, 0xFF38BDF8L, 0xFFF59E0BL)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Editing Image #${image.imageNumber} (${image.displayName})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedButton(
                onClick = { viewModel.resetImageAdjustments(image.id) },
                modifier = Modifier.testTag("reset_adjustments_button")
            ) {
                Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset")
            }
        }

        // Rotate & Flip
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                viewModel.updateImageAdjustments(image.id) { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
            }) {
                Icon(Icons.Default.RotateRight, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Rotate (${adj.rotationDegrees}°)")
            }
            FilterChip(
                selected = adj.flipHorizontal,
                onClick = { viewModel.updateImageAdjustments(image.id) { it.copy(flipHorizontal = !it.flipHorizontal) } },
                leadingIcon = { Icon(Icons.Default.Flip, null, modifier = Modifier.size(16.dp)) },
                label = { Text("Flip H") }
            )
            FilterChip(
                selected = adj.flipVertical,
                onClick = { viewModel.updateImageAdjustments(image.id) { it.copy(flipVertical = !it.flipVertical) } },
                label = { Text("Flip V") }
            )
        }

        // Crop Controls
        Text("Crop Frame", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = adj.cropLeft == 0f && adj.cropRight == 1f && adj.cropTop == 0f && adj.cropBottom == 1f,
                onClick = { viewModel.updateImageAdjustments(image.id) { it.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) } },
                label = { Text("Full") }
            )
            FilterChip(
                selected = adj.cropLeft in 0.08f..0.12f,
                onClick = { viewModel.updateImageAdjustments(image.id) { it.copy(cropLeft = 0.1f, cropTop = 0.1f, cropRight = 0.9f, cropBottom = 0.9f) } },
                label = { Text("Tight 10%") }
            )
            FilterChip(
                selected = adj.cropTop in 0.11f..0.15f && adj.cropLeft == 0f,
                onClick = { viewModel.updateImageAdjustments(image.id) { it.copy(cropLeft = 0f, cropTop = 0.13f, cropRight = 1f, cropBottom = 0.87f) } },
                label = { Text("Cinema 21:9") }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SliderItem("Crop L ${(adj.cropLeft * 100).toInt()}%", adj.cropLeft, 0f..0.4f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(cropLeft = v) }
            }
            SliderItem("Crop R ${(adj.cropRight * 100).toInt()}%", adj.cropRight, 0.6f..1f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(cropRight = v) }
            }
        }

        // Color & Exposure Sliders
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SliderItem("Brightness ${String.format(java.util.Locale.US, "%+.2f", adj.brightness)}", adj.brightness, -0.45f..0.45f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(brightness = v) }
            }
            SliderItem("Contrast ${String.format(java.util.Locale.US, "%.2f", adj.contrast)}", adj.contrast, 0.5f..1.8f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(contrast = v) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SliderItem("Saturation ${String.format(java.util.Locale.US, "%.2f", adj.saturation)}", adj.saturation, 0f..2f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(saturation = v) }
            }
            SliderItem("Warmth ${String.format(java.util.Locale.US, "%+.2f", adj.temperature)}", adj.temperature, -0.5f..0.5f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(temperature = v) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SliderItem("Blur ${adj.blurRadius.toInt()}px", adj.blurRadius, 0f..18f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(blurRadius = v) }
            }
            SliderItem("Sharpness ${(adj.sharpness * 100).toInt()}%", adj.sharpness, 0f..1f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(sharpness = v) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SliderItem("Opacity ${(adj.opacity * 100).toInt()}%", adj.opacity, 0.1f..1f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(opacity = v) }
            }
            SliderItem("Border ${adj.borderWidthDp.toInt()}dp", adj.borderWidthDp, 0f..20f, Modifier.weight(1f)) { v ->
                viewModel.updateImageAdjustments(image.id) { it.copy(borderWidthDp = v) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Border Color", style = MaterialTheme.typography.labelSmall)
                borderColors.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(
                                width = if (adj.borderColorArgb == argb) 2.dp else 1.dp,
                                color = if (adj.borderColorArgb == argb) MaterialTheme.colorScheme.primary else Color.Gray,
                                shape = CircleShape
                            )
                            .clickable {
                                viewModel.updateImageAdjustments(image.id) { it.copy(borderColorArgb = argb) }
                            }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Drop Shadow", style = MaterialTheme.typography.labelSmall)
                Switch(
                    checked = adj.shadowEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateImageAdjustments(image.id) { it.copy(shadowEnabled = enabled) }
                    }
                )
            }
        }
    }
}

@Composable
private fun SliderItem(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
