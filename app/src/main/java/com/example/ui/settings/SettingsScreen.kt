package com.example.ui.settings

import android.app.Application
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.DocuMakerApplication
import com.example.data.model.AspectRatioOption
import com.example.data.model.PreviewQuality
import com.example.data.model.VideoResolution
import com.example.data.prefs.UserSettings
import com.example.engine.media.MediaAssetManager
import com.example.engine.render.AllTransitionsAutoEngine
import com.example.ui.theme.StudioRose
import com.example.ui.theme.ThemeMode
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DocuMakerApplication
    val prefs = app.preferences
    val mediaAssetManager = app.mediaAssetManager

    val settings: StateFlow<UserSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var cacheBytes by remember { mutableLongStateOf(viewModel.mediaAssetManager.getAppCacheSizeBytes()) }
    val freeStorage = remember { viewModel.mediaAssetManager.getAvailableInternalStorageBytes() }
    val totalStorage = remember { viewModel.mediaAssetManager.getTotalInternalStorageBytes() }
    var showAboutDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Studio Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Appearance", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { scope.launch { viewModel.prefs.updateThemeMode(mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Text("Default Aspect Ratio", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AspectRatioOption.entries.forEach { ratio ->
                        FilterChip(
                            selected = settings.defaultAspectRatio == ratio,
                            onClick = { scope.launch { viewModel.prefs.updateDefaultAspectRatio(ratio) } },
                            label = { Text(ratio.label) }
                        )
                    }
                }

                Text("Default Resolution & FPS", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoResolution.entries.forEach { res ->
                        FilterChip(
                            selected = settings.defaultResolution == res,
                            onClick = { scope.launch { viewModel.prefs.updateDefaultResolution(res) } },
                            label = { Text(res.label) }
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(24, 25, 30, 50, 60).forEach { fps ->
                        FilterChip(
                            selected = settings.defaultFps == fps,
                            onClick = { scope.launch { viewModel.prefs.updateDefaultFps(fps) } },
                            label = { Text("$fps FPS") }
                        )
                    }
                }

                Text("Default Auto Transition Settings", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Automatic Smart Camera Zoom Engine is always enabled across new projects using the 16-step image-order sequence.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Default Auto Transition", style = MaterialTheme.typography.titleSmall)
                            Switch(
                                checked = settings.defaultAutoTransitionEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { viewModel.prefs.updateDefaultAutoTransitionEnabled(enabled) }
                                }
                            )
                        }
                        val durMs = AllTransitionsAutoEngine.clampAndSnapDurationMs(settings.defaultTransitionDurationMs)
                        val durStep = (durMs / AllTransitionsAutoEngine.STEP_DURATION_MS).coerceIn(1, 10)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Default Transition Duration", style = MaterialTheme.typography.labelMedium)
                            Text(
                                AllTransitionsAutoEngine.formatDurationSeconds(durMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = durStep.toFloat(),
                            onValueChange = { rawStep ->
                                val ms = rawStep.roundToInt().coerceIn(1, 10) * AllTransitionsAutoEngine.STEP_DURATION_MS
                                scope.launch { viewModel.prefs.updateDefaultTransitionDurationMs(ms) }
                            },
                            valueRange = 1f..10f,
                            steps = 8
                        )
                    }
                }

                Text("Preview Quality", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewQuality.entries.forEach { q ->
                        FilterChip(
                            selected = settings.previewQuality == q,
                            onClick = { scope.launch { viewModel.prefs.updatePreviewQuality(q) } },
                            label = { Text(q.label) }
                        )
                    }
                }

                // Autosave
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Project Autosave", style = MaterialTheme.typography.titleSmall)
                                Text("Automatically saves edits every ${settings.autosaveIntervalSeconds}s", style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(
                                checked = settings.autosaveEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { viewModel.prefs.updateAutosave(enabled, settings.autosaveIntervalSeconds) }
                                }
                            )
                        }
                        if (settings.autosaveEnabled) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(10, 15, 30, 60).forEach { sec ->
                                    FilterChip(
                                        selected = settings.autosaveIntervalSeconds == sec,
                                        onClick = { scope.launch { viewModel.prefs.updateAutosave(true, sec) } },
                                        label = { Text("${sec}s") }
                                    )
                                }
                            }
                        }
                    }
                }

                // Storage & Cache Management
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Storage & Cache", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Available: ${MediaAssetManager.formatBytes(freeStorage)} / ${MediaAssetManager.formatBytes(totalStorage)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Export Folder: Movies/DocumentaryVideoMaker/",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Decode Cache & Temp Size: ${MediaAssetManager.formatBytes(cacheBytes)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = {
                            val freed = viewModel.mediaAssetManager.clearAppTempCache()
                            cacheBytes = viewModel.mediaAssetManager.getAppCacheSizeBytes()
                            scope.launch {
                                snackbarHostState.showSnackbar("Cleared ${MediaAssetManager.formatBytes(freed)} of cache")
                            }
                        }) {
                            Icon(Icons.Default.CleaningServices, null)
                            Text("  Clear Preview Cache")
                        }
                    }
                }

                // About & Reset
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { showAboutDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Info, null)
                        Text("  About (v1.0)")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                viewModel.prefs.resetDefaults()
                                snackbarHostState.showSnackbar("Settings reset to defaults")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.RestartAlt, null, tint = StudioRose)
                        Text("  Reset Settings", color = StudioRose)
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("Documentary Video Maker") },
            text = {
                Text(
                    "Version 1.0\n\n" +
                        "Native Android documentary production studio powered by Jetpack Compose, Room, DataStore, Media3, OpenGL ES 2.0, MediaCodec, and MediaMuxer.\n\n" +
                        "All MP4 exports are rendered, verified, and published directly on-device to Movies/DocumentaryVideoMaker/."
                )
            },
            confirmButton = {
                Button(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}
