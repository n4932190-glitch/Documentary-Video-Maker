package com.example.ui.studio.panels

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ImageFitMode
import com.example.data.model.ImageSortOrder
import com.example.data.model.ProjectImageItem
import com.example.engine.media.MediaAssetManager
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioRose

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageManagerPanel(
    project: DocumentaryProjectData,
    selectedImageIds: Set<String>,
    viewModel: StudioViewModel
) {
    var replaceTargetId by remember { mutableStateOf<String?>(null) }
    var fullScreenPreviewImage by remember { mutableStateOf<ProjectImageItem?>(null) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importImages(uris)
    }

    val safMultiDocPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importImages(uris)
    }

    val replacePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val id = replaceTargetId
        if (uri != null && id != null) {
            viewModel.replaceImage(id, uri)
        }
        replaceTargetId = null
    }

    val duplicateFingerprints = remember(project.images) {
        project.images.groupBy { it.duplicateFingerprint }
            .filter { it.key.isNotBlank() && it.value.size > 1 }
            .keys
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Import Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    multiPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.weight(1f).testTag("import_images_button")
            ) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Photo Picker")
            }
            OutlinedButton(
                onClick = {
                    safMultiDocPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
                },
                modifier = Modifier.weight(1f).testTag("import_images_saf_button")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Files (SAF)")
            }
        }

        // Sort & Select All Strip
        if (project.images.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = selectedImageIds.size == project.images.size,
                    onClick = { viewModel.selectAllImages() },
                    leadingIcon = { Icon(Icons.Default.SelectAll, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("All (${selectedImageIds.size}/${project.images.size})") }
                )
                ImageSortOrder.entries.forEach { order ->
                    FilterChip(
                        selected = false,
                        onClick = { viewModel.sortImages(order) },
                        label = { Text("Sort: ${order.label}") }
                    )
                }
            }
        }

        if (duplicateFingerprints.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioAmber.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Duplicate images detected. You can keep, replace, or remove duplicates below.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (project.images.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, null, tint = StudioIndigo, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No Images Imported", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Import JPG, PNG, or WEBP plates. Image numbers are assigned automatically for your timestamp script.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            project.images.forEachIndexed { index, item ->
                val isSelected = item.id in selectedImageIds
                val isDup = item.duplicateFingerprint in duplicateFingerprints
                val effectiveFit = item.fitModeOverride ?: project.defaultFitMode

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceContainer
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (!item.isAvailable) StudioRose
                        else if (isSelected) StudioIndigo
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.toggleSelectImage(item.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                    contentDescription = "Select Image ${item.imageNumber}"
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black)
                                    .clickable { fullScreenPreviewImage = item }
                            ) {
                                if (item.isAvailable) {
                                    AsyncImage(
                                        model = item.uriString,
                                        contentDescription = item.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                rotationZ = item.adjustments.rotationDegrees.toFloat()
                                                scaleX = if (item.adjustments.flipHorizontal) -1f else 1f
                                                scaleY = if (item.adjustments.flipVertical) -1f else 1f
                                            }
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.BrokenImage,
                                        contentDescription = "Missing file",
                                        tint = StudioRose,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                                Surface(
                                    color = StudioIndigo,
                                    shape = RoundedCornerShape(bottomEnd = 8.dp),
                                    modifier = Modifier.align(Alignment.TopStart)
                                ) {
                                    Text(
                                        text = "#${item.imageNumber}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.width}x${item.height} • ${MediaAssetManager.formatBytes(item.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!item.isAvailable) {
                                    Text(
                                        text = "Source unavailable — tap Replace to relink",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioRose
                                    )
                                } else if (isDup) {
                                    Text(
                                        text = "Duplicate detected",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioAmber
                                    )
                                }
                            }

                            IconButton(onClick = { fullScreenPreviewImage = item }) {
                                Icon(Icons.Default.Fullscreen, contentDescription = "Full-screen preview")
                            }
                        }

                        // Quick Edit & Reorder Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = { if (index > 0) viewModel.moveImageOrder(index, index - 1) },
                                    enabled = index > 0
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up")
                                }
                                IconButton(
                                    onClick = { if (index < project.images.lastIndex) viewModel.moveImageOrder(index, index + 1) },
                                    enabled = index < project.images.lastIndex
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down")
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.updateImageAdjustments(item.id) {
                                            it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90°")
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.updateImageAdjustments(item.id) {
                                            it.copy(flipHorizontal = !it.flipHorizontal)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Flip, contentDescription = "Flip Horizontal")
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = effectiveFit == ImageFitMode.FILL,
                                    onClick = {
                                        val next = if (effectiveFit == ImageFitMode.FILL) ImageFitMode.FIT else ImageFitMode.FILL
                                        viewModel.updateImageFitMode(item.id, next)
                                    },
                                    label = { Text(if (effectiveFit == ImageFitMode.FILL) "Fill" else "Fit") }
                                )
                                IconButton(
                                    onClick = {
                                        replaceTargetId = item.id
                                        replacePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
                                    }
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = "Replace / Relink Image")
                                }
                                IconButton(onClick = { viewModel.removeImage(item.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove Image", tint = StudioRose)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Full-screen Image Preview Dialog
    fullScreenPreviewImage?.let { img ->
        Dialog(
            onDismissRequest = { fullScreenPreviewImage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { fullScreenPreviewImage = null }
            ) {
                AsyncImage(
                    model = img.uriString,
                    contentDescription = img.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = img.adjustments.rotationDegrees.toFloat()
                            scaleX = if (img.adjustments.flipHorizontal) -1f else 1f
                            scaleY = if (img.adjustments.flipVertical) -1f else 1f
                        }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = Color.Black.copy(alpha = 0.7f), shape = RoundedCornerShape(10.dp)) {
                        Text(
                            text = "Image #${img.imageNumber} • ${img.displayName} (${img.width}x${img.height})",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(onClick = { fullScreenPreviewImage = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }
        }
    }
}
