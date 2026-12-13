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
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentaryProjectData
import com.example.engine.render.AutomaticSmartCameraZoomEngine
import com.example.engine.render.ZoomDirection
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioIndigo

@Composable
fun SmartZoomPanel(
    project: DocumentaryProjectData,
    selectedClipId: String?,
    viewModel: StudioViewModel
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("smart_camera_zoom_panel")
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = null,
                        tint = StudioCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Automatic Smart Camera Zoom Engine",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Automatically animates each image between 1.00x and 1.25x (80% visible frame at peak zoom) following the 16-image repeating focus sequence based on project image order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (project.images.isEmpty()) {
            Text(
                text = "Import images to see the assigned camera zoom and focus positions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        Text(
            text = "Project Image Zoom Schedule (${project.images.size} image${if (project.images.size == 1) "" else "s"})",
            style = MaterialTheme.typography.labelLarge
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            project.images.forEachIndexed { orderIdx, img ->
                val spec = AutomaticSmartCameraZoomEngine.specForImageOrderZeroBased(orderIdx)
                val matchingClip = project.clips.firstOrNull { it.imageId == img.id }
                val isSelected = matchingClip != null && matchingClip.id == selectedClipId
                val isZoomIn = spec.direction == ZoomDirection.ZOOM_IN
                val scaleLabel = if (isZoomIn) "1.00x → 1.25x" else "1.25x → 1.00x"

                Surface(
                    color = if (isSelected) {
                        StudioIndigo.copy(alpha = 0.22f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("zoom_schedule_row_${orderIdx + 1}")
                        .clickable(enabled = matchingClip != null) {
                            matchingClip?.let { viewModel.selectClip(it.id) }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isZoomIn) Icons.Default.ZoomIn else Icons.Default.ZoomOut,
                                contentDescription = spec.direction.label,
                                tint = if (isZoomIn) StudioCyan else StudioIndigo,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#${orderIdx + 1} • ${img.displayName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${spec.direction.label} ($scaleLabel) • Step ${spec.patternStepOneBased}/16",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = spec.focusPosition.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
