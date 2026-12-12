package com.example.ui.export

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ExportQualityPreset
import com.example.data.model.ExportSessionState
import com.example.data.model.ExportStage
import com.example.data.model.VideoCodecOption
import com.example.data.model.VideoResolution
import com.example.engine.media.MediaAssetManager
import com.example.engine.script.TimestampScriptEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioRose

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    projectId: String,
    viewModel: ExportViewModel,
    onBack: () -> Unit,
    onOpenExportedLibrary: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(projectId) {
        viewModel.loadProject(projectId)
    }

    val project by viewModel.project.collectAsStateWithLifecycle()
    val caps by viewModel.capabilities.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val validation by viewModel.validation.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val retryStatus by viewModel.retryStatus.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(retryStatus) {
        retryStatus?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearRetryStatus()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.startExport()
    }

    fun triggerExportWithOptionalNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.startExport()
    }

    val cfg = config
    val proj = project
    val sessionForThisProject = activeSession?.takeIf { it.projectId == projectId }
    val isExportRunning = sessionForThisProject != null && !sessionForThisProject.stage.isTerminal

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Export Native MP4") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (cfg == null || proj == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(innerPadding))
            return@Scaffold
        }

        val (outW, outH) = cfg.resolution.dimensionsFor(cfg.aspectRatio)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 700.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Export Session Progress / Completion Card
                sessionForThisProject?.let { session ->
                    ExportProgressCard(
                        session = session,
                        onCancel = { viewModel.cancelExport() },
                        onRetryPublish = { viewModel.retryPublishTemp(session) },
                        onOpenLibrary = {
                            viewModel.clearSession()
                            onOpenExportedLibrary()
                        },
                        onDismiss = { viewModel.clearSession() }
                    )
                }

                // Output Filename
                OutlinedTextField(
                    value = cfg.outputFileName,
                    onValueChange = { name -> viewModel.updateConfig { it.copy(outputFileName = name) } },
                    label = { Text("Output MP4 Filename") },
                    supportingText = { Text("Saved to Movies/DocumentaryVideoMaker/") },
                    enabled = !isExportRunning,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("export_filename_input")
                )

                // Resolution
                Text("Resolution (${outW} × ${outH})", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoResolution.entries.forEach { res ->
                        val supported = res in caps.supportedResolutions
                        FilterChip(
                            selected = cfg.resolution == res,
                            enabled = !isExportRunning,
                            onClick = { viewModel.updateConfig { it.copy(resolution = res) } },
                            label = {
                                Text(if (supported) res.label else "${res.label} (Unsupported)")
                            },
                            modifier = Modifier.testTag("export_res_${res.name}")
                        )
                    }
                }

                // Frame Rate
                Text("Frame Rate", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(24, 25, 30, 50, 60).forEach { fps ->
                        FilterChip(
                            selected = cfg.fps == fps,
                            enabled = !isExportRunning,
                            onClick = { viewModel.updateConfig { it.copy(fps = fps) } },
                            label = { Text("$fps FPS") }
                        )
                    }
                }

                // Video Codec
                Text("Video Codec & Audio", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoCodecOption.entries.forEach { codec ->
                        val supported = if (codec == VideoCodecOption.H264) caps.supportsH264 else caps.supportsH265
                        FilterChip(
                            selected = cfg.codec == codec,
                            enabled = !isExportRunning && supported,
                            onClick = { viewModel.updateConfig { it.copy(codec = codec) } },
                            label = {
                                Text(if (supported) codec.label else "${codec.label} (N/A)")
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Include Mixed AAC Audio", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${proj.audioClips.count { !it.muted }} active audio track(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.includeAudio,
                        enabled = !isExportRunning,
                        onCheckedChange = { inc -> viewModel.updateConfig { it.copy(includeAudio = inc) } }
                    )
                }

                // Quality Preset & Custom Bitrate
                Text(
                    "Bitrate Preset (${String.format(java.util.Locale.US, "%.1f", cfg.effectiveBitrateBps() / 1_000_000f)} Mbps)",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportQualityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = cfg.qualityPreset == preset,
                            enabled = !isExportRunning,
                            onClick = { viewModel.updateConfig { it.copy(qualityPreset = preset) } },
                            label = { Text(preset.label) }
                        )
                    }
                }

                if (cfg.qualityPreset == ExportQualityPreset.CUSTOM) {
                    val mbps = ((cfg.customBitrateBps ?: cfg.resolution.defaultBitrateBps) / 1_000_000f).coerceIn(2f, 60f)
                    Slider(
                        value = mbps,
                        enabled = !isExportRunning,
                        onValueChange = { v ->
                            viewModel.updateConfig { it.copy(customBitrateBps = (v * 1_000_000f).toInt()) }
                        },
                        valueRange = 2f..60f
                    )
                }

                // Device Capability & Pre-Export Validation Card
                validation?.let { valRes ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(
                            1.dp,
                            if (!valRes.canExport) StudioRose.copy(alpha = 0.55f)
                            else if (valRes.warnings.isNotEmpty()) StudioAmber.copy(alpha = 0.5f)
                            else StudioEmerald.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Pre-Export Device & Project Check", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Encoder: ${if (cfg.codec == VideoCodecOption.H264) caps.h264EncoderName else caps.h265EncoderName ?: "N/A"} • " +
                                    "Est. Size: ${MediaAssetManager.formatBytes(valRes.estimatedOutputBytes)} • " +
                                    "Free Storage: ${MediaAssetManager.formatBytes(caps.availableStorageBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            valRes.blockingErrors.forEach { err ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Default.ErrorOutline, null, tint = StudioRose, modifier = Modifier.size(16.dp))
                                    Text(err, style = MaterialTheme.typography.bodySmall, color = StudioRose)
                                }
                            }

                            valRes.recommendedFallbackResolution?.let { fallback ->
                                OutlinedButton(
                                    onClick = { viewModel.applyFallbackResolution(fallback) }
                                ) {
                                    Text("Switch to Supported ${fallback.label}")
                                }
                            }

                            valRes.warnings.forEach { warn ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Default.WarningAmber, null, tint = StudioAmber, modifier = Modifier.size(16.dp))
                                    Text(warn, style = MaterialTheme.typography.bodySmall, color = StudioAmber)
                                }
                            }

                            if (valRes.canExport && valRes.warnings.isEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, null, tint = StudioEmerald, modifier = Modifier.size(16.dp))
                                    Text("All encoder, storage, image, and audio checks passed.", style = MaterialTheme.typography.bodySmall, color = StudioEmerald)
                                }
                            }
                        }
                    }
                }

                // Primary Export CTA
                Button(
                    onClick = { triggerExportWithOptionalNotifPermission() },
                    enabled = !isExportRunning && (validation?.canExport == true),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_export_button")
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isExportRunning) "Export In Progress..." else "Render & Save MP4",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportProgressCard(
    session: ExportSessionState,
    onCancel: () -> Unit,
    onRetryPublish: () -> Unit,
    onOpenLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val borderColor = when (session.stage) {
        ExportStage.COMPLETED -> StudioEmerald
        ExportStage.FAILED -> StudioRose
        ExportStage.CANCELLED -> StudioAmber
        else -> StudioIndigo
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("export_progress_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = when (session.stage) {
                            ExportStage.COMPLETED -> Icons.Default.CheckCircle
                            ExportStage.FAILED -> Icons.Default.ErrorOutline
                            else -> Icons.Default.Movie
                        },
                        contentDescription = null,
                        tint = borderColor
                    )
                    Text(session.stage.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${session.progressPercent}%",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.titleMedium,
                    color = borderColor
                )
            }

            if (!session.stage.isTerminal) {
                LinearProgressIndicator(
                    progress = { (session.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
            }

            val etaText = session.estimatedRemainingMs?.let { " • ETA ${TimestampScriptEngine.formatDurationShort(it * 1000L)}" } ?: ""
            Text(
                text = "${session.outputWidth}x${session.outputHeight} @ ${session.fps}fps (${session.codecLabel}) • " +
                    "Frame ${session.currentFrame}/${session.totalFrames} • " +
                    "Elapsed ${TimestampScriptEngine.formatDurationShort(session.elapsedMs * 1000L)}$etaText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (session.estimatedSizeBytes > 0L) {
                Text(
                    text = "Size: ${MediaAssetManager.formatBytes(session.estimatedSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan
                )
            }

            session.errorMessage?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = StudioRose)
            }

            if (session.stage == ExportStage.COMPLETED) {
                Text(
                    text = "Verified MP4 saved to Movies/DocumentaryVideoMaker/${session.publishedDisplayName ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioEmerald
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenLibrary) {
                        Icon(Icons.Default.VideoLibrary, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Exported Videos")
                    }
                    OutlinedButton(onClick = onDismiss) { Text("Done") }
                }
            } else if (session.stage == ExportStage.FAILED) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (session.isRecoverableTempAvailable) {
                        Button(onClick = onRetryPublish) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry Save to MediaStore")
                        }
                    }
                    OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
                }
            } else if (session.stage == ExportStage.CANCELLED) {
                OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
            } else {
                OutlinedButton(
                    onClick = onCancel,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StudioRose),
                    modifier = Modifier.testTag("cancel_export_button")
                ) {
                    Icon(Icons.Default.Cancel, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel Export")
                }
            }
        }
    }
}
