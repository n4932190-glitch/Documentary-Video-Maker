package com.example.ui.studio.panels

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.TextAlignmentOption
import com.example.data.model.TextAnimationType
import com.example.engine.script.TimestampScriptEngine
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.OverlayFontOption
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioRose

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextOverlayPanel(
    project: DocumentaryProjectData,
    selectedTextId: String?,
    viewModel: StudioViewModel
) {
    val selected = project.textOverlays.firstOrNull { it.id == selectedTextId }
        ?: project.textOverlays.firstOrNull()

    val textColors = listOf(0xFFFFFFFFL, 0xFFFDE047L, 0xFF38BDF8L, 0xFFFB7185L, 0xFF000000L)
    val bgColors = listOf(0x990A0B10L, 0xCC1E1B4BL, 0x00000000L, 0xCC000000L, 0xCCFFFFFFL)
    val maxDurSec = (project.totalDurationUs / 1_000_000f).coerceAtLeast(5f)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Templates & Add Buttons
        Text("Add Title or Bilingual Subtitle", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = {
                    viewModel.addTextOverlay(
                        text = "ऐतिहासिक अध्याय • Chapter One",
                        templateName = "Hindi + English Subtitle",
                        fontKey = "noto_devanagari",
                        isSubtitle = true,
                        posY = 0.84f,
                        fontSizeSp = 24f
                    )
                },
                modifier = Modifier.testTag("add_hindi_subtitle_button")
            ) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Hindi/Eng Subtitle")
            }
            OutlinedButton(
                onClick = {
                    viewModel.addTextOverlay(
                        text = "THE UNTOLD STORY",
                        templateName = "Chapter Title",
                        fontKey = "playfair_display",
                        isSubtitle = false,
                        posY = 0.48f,
                        fontSizeSp = 38f
                    )
                }
            ) {
                Text("Chapter Title")
            }
            OutlinedButton(
                onClick = {
                    viewModel.addTextOverlay(
                        text = "Archive Footage • 1947",
                        templateName = "Lower Third",
                        fontKey = "space_grotesk",
                        isSubtitle = true,
                        posY = 0.78f,
                        fontSizeSp = 22f
                    )
                }
            ) {
                Text("Lower Third")
            }
        }

        // Overlay List
        if (project.textOverlays.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                project.textOverlays.forEach { item ->
                    FilterChip(
                        selected = selected?.id == item.id,
                        onClick = { viewModel.selectText(item.id) },
                        leadingIcon = { Icon(Icons.Default.Title, null, modifier = Modifier.size(14.dp)) },
                        label = {
                            Text(
                                item.text.ifBlank { item.templateName },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        // Selected Text Editor
        if (selected != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, StudioIndigo.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(selected.templateName, style = MaterialTheme.typography.titleSmall)
                        Row {
                            IconButton(onClick = { viewModel.duplicateTextOverlay(selected.id) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Text")
                            }
                            IconButton(onClick = { viewModel.deleteTextOverlay(selected.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Text", tint = StudioRose)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = selected.text,
                        onValueChange = { viewModel.updateTextOverlay(selected.copy(text = it)) },
                        label = { Text("Text (Supports Hindi हिन्दी & English)") },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = OverlayFontOption.fromKey(selected.fontKey).composeFamily
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("overlay_text_input")
                    )

                    Text("Font Family (Hindi Unicode Supported)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OverlayFontOption.entries.forEach { opt ->
                            FilterChip(
                                selected = selected.fontKey == opt.key,
                                onClick = { viewModel.updateTextOverlay(selected.copy(fontKey = opt.key)) },
                                label = { Text(opt.displayName) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Size: ${selected.fontSizeSp.toInt()}sp", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = selected.fontSizeSp,
                                onValueChange = { viewModel.updateTextOverlay(selected.copy(fontSizeSp = it)) },
                                valueRange = 14f..56f
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Outline: ${selected.outlineWidth.toInt()}px", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = selected.outlineWidth,
                                onValueChange = { viewModel.updateTextOverlay(selected.copy(outlineWidth = it)) },
                                valueRange = 0f..6f
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Start: ${TimestampScriptEngine.formatTimeUs(selected.startUs)}", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = (selected.startUs / 1_000_000f).coerceIn(0f, maxDurSec - 0.5f),
                                onValueChange = { s ->
                                    val startUs = (s * 1_000_000L).toLong()
                                    val endUs = maxOf(selected.endUs, startUs + 500_000L)
                                    viewModel.updateTextOverlay(selected.copy(startUs = startUs, endUs = endUs))
                                },
                                valueRange = 0f..(maxDurSec - 0.5f).coerceAtLeast(0.5f)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("End: ${TimestampScriptEngine.formatTimeUs(selected.endUs)}", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = (selected.endUs / 1_000_000f).coerceIn(0.5f, maxDurSec),
                                onValueChange = { s ->
                                    val endUs = (s * 1_000_000L).toLong().coerceAtLeast(selected.startUs + 500_000L)
                                    viewModel.updateTextOverlay(selected.copy(endUs = endUs))
                                },
                                valueRange = 0.5f..maxDurSec
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pos X: ${(selected.posX * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = selected.posX,
                                onValueChange = { viewModel.updateTextOverlay(selected.copy(posX = it)) },
                                valueRange = 0.1f..0.9f
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pos Y: ${(selected.posY * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = selected.posY,
                                onValueChange = { viewModel.updateTextOverlay(selected.copy(posY = it)) },
                                valueRange = 0.1f..0.92f
                            )
                        }
                    }

                    // Text & Background Colors
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Text", style = MaterialTheme.typography.labelSmall)
                            textColors.forEach { argb ->
                                ColorDot(argb, selected.textColorArgb == argb) {
                                    viewModel.updateTextOverlay(selected.copy(textColorArgb = argb))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Bg", style = MaterialTheme.typography.labelSmall)
                            bgColors.forEach { argb ->
                                ColorDot(argb, selected.backgroundColorArgb == argb) {
                                    viewModel.updateTextOverlay(selected.copy(backgroundColorArgb = argb))
                                }
                            }
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextAlignmentOption.entries.forEach { align ->
                            FilterChip(
                                selected = selected.alignment == align,
                                onClick = { viewModel.updateTextOverlay(selected.copy(alignment = align)) },
                                label = { Text(align.label) }
                            )
                        }
                        TextAnimationType.entries.forEach { anim ->
                            FilterChip(
                                selected = selected.animationType == anim,
                                onClick = { viewModel.updateTextOverlay(selected.copy(animationType = anim)) },
                                label = { Text(anim.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Shadow", style = MaterialTheme.typography.labelSmall)
                            Switch(
                                checked = selected.shadowEnabled,
                                onCheckedChange = { viewModel.updateTextOverlay(selected.copy(shadowEnabled = it)) }
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Subtitle Pill", style = MaterialTheme.typography.labelSmall)
                            Switch(
                                checked = selected.isSubtitleStyle,
                                onCheckedChange = { viewModel.updateTextOverlay(selected.copy(isSubtitleStyle = it)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorDot(argb: Long, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Color(argb.toInt()))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}
