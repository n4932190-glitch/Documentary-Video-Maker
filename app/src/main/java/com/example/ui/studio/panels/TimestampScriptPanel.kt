package com.example.ui.studio.panels

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocumentaryProjectData
import com.example.engine.script.ScriptParseResult
import com.example.engine.script.TimestampScriptEngine
import com.example.engine.script.ValidationSeverity
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimestampScriptPanel(
    project: DocumentaryProjectData,
    scriptResult: ScriptParseResult,
    viewModel: StudioViewModel
) {
    val txtImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importScriptFromTxtUri(uri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Action Bar
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = { txtImportLauncher.launch(arrayOf("text/plain", "text/*")) },
                modifier = Modifier.testTag("import_script_txt_button")
            ) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import .TXT")
            }
            OutlinedButton(
                onClick = { viewModel.generateStarterScript(5) },
                modifier = Modifier.testTag("generate_starter_script_button")
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto-Fill (5s)")
            }
            OutlinedButton(
                onClick = { viewModel.syncScriptFromTimeline() }
            ) {
                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("From Timeline")
            }
        }

        // Script Editor (Never silently modifies user's script)
        OutlinedTextField(
            value = project.rawScriptText,
            onValueChange = { viewModel.updateRawScript(it) },
            label = { Text("Timestamp Script (HH:MM:SS - HH:MM:SS | Image N)") },
            placeholder = {
                Text(
                    "00:00:00 - 00:00:05 | Image 1\n00:00:05 - 00:00:09 | Image 2",
                    fontFamily = JetBrainsMonoFontFamily
                )
            },
            textStyle = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 13.sp,
                lineHeight = 20.sp
            ),
            minLines = 6,
            maxLines = 12,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("timestamp_script_input")
        )

        // Summary & Apply Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Parsed: ${scriptResult.entries.size} clips • Total ${TimestampScriptEngine.formatTimeUs(scriptResult.totalDurationUs)}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "${scriptResult.errorCount} errors • ${scriptResult.warningCount} warnings",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (scriptResult.errorCount > 0) StudioRose else StudioEmerald
                )
            }
            Button(
                onClick = { viewModel.applyScriptToTimeline() },
                enabled = scriptResult.isValidForTimeline,
                modifier = Modifier.testTag("apply_script_button")
            ) {
                Text("Apply to Timeline")
            }
        }

        // Validation Report
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(
                1.dp,
                when {
                    scriptResult.errorCount > 0 -> StudioRose.copy(alpha = 0.5f)
                    scriptResult.warningCount > 0 -> StudioAmber.copy(alpha = 0.5f)
                    else -> StudioEmerald.copy(alpha = 0.5f)
                }
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Validation Report", style = MaterialTheme.typography.titleSmall)
                if (scriptResult.issues.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CheckCircle, null, tint = StudioEmerald, modifier = Modifier.size(18.dp))
                        Text(
                            "All ${scriptResult.entries.size} timestamp entries matched imported images cleanly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioEmerald
                        )
                    }
                } else {
                    scriptResult.issues.forEach { issue ->
                        val color = if (issue.severity == ValidationSeverity.ERROR) StudioRose else StudioAmber
                        val icon = if (issue.severity == ValidationSeverity.ERROR) Icons.Default.ErrorOutline else Icons.Default.WarningAmber
                        Surface(
                            color = color.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                                Column {
                                    Text(
                                        text = issue.type.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = color
                                    )
                                    Text(
                                        text = issue.message,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
