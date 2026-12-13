package com.example.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AudioTrackType
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.PreviewQuality
import com.example.data.model.TimelineClip
import com.example.engine.preview.TimelinePreviewViewport
import com.example.engine.script.TimestampScriptEngine
import com.example.ui.studio.panels.AudioManagerPanel
import com.example.ui.studio.panels.ImageEditPanel
import com.example.ui.studio.panels.ImageManagerPanel
import com.example.ui.studio.panels.SmartZoomPanel
import com.example.ui.studio.panels.TextOverlayPanel
import com.example.ui.studio.panels.TimestampScriptPanel
import com.example.ui.studio.panels.TransitionPanel
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioViolet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    projectId: String,
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    onExportClick: (String) -> Unit
) {
    LaunchedEffect(projectId) {
        viewModel.loadProject(projectId)
    }

    val project by viewModel.project.collectAsStateWithLifecycle()
    val playheadUs by viewModel.playheadUs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val loopPlayback by viewModel.loopPlayback.collectAsStateWithLifecycle()
    val previewQuality by viewModel.previewQuality.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val selectedClipId by viewModel.selectedClipId.collectAsStateWithLifecycle()
    val selectedAudioId by viewModel.selectedAudioId.collectAsStateWithLifecycle()
    val selectedTextId by viewModel.selectedTextId.collectAsStateWithLifecycle()
    val selectedImageIds by viewModel.selectedImageIds.collectAsStateWithLifecycle()
    val timelineZoomScale by viewModel.timelineZoomScale.collectAsStateWithLifecycle()
    val scriptResult by viewModel.scriptResult.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showFullScreenPreview by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    LaunchedEffect(statusMsg) {
        val msg = statusMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val currentProject = project
    if (currentProject == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LinearProgressIndicator()
        }
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.pausePlayback()
                        viewModel.saveProjectNow(silent = true)
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Dashboard")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = currentProject.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${currentProject.aspectRatio.ratioWidth}:${currentProject.aspectRatio.ratioHeight} • ${currentProject.resolution.label} • ${currentProject.fps}fps",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.undo() }, enabled = canUndo, modifier = Modifier.testTag("undo_button")) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = { viewModel.redo() }, enabled = canRedo, modifier = Modifier.testTag("redo_button")) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(onClick = { viewModel.saveProjectNow() }, modifier = Modifier.testTag("save_project_button")) {
                        Icon(Icons.Default.Save, contentDescription = "Save Project")
                    }
                    Button(
                        onClick = {
                            viewModel.pausePlayback()
                            viewModel.saveProjectNow(silent = true)
                            onExportClick(currentProject.id)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 6.dp).testTag("studio_export_button")
                    ) {
                        Icon(Icons.Default.Upload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export")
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
        ) {
            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // 1. Video Preview Viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(Color.Black)
            ) {
                TimelinePreviewViewport(
                    project = currentProject,
                    playheadUs = playheadUs,
                    previewQuality = previewQuality,
                    mediaAssetManager = viewModel.mediaAssetManager,
                    modifier = Modifier.fillMaxSize()
                )

                // Quality Chip + Fullscreen Button
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box {
                        Surface(
                            color = Color.Black.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable { showQualityMenu = true }
                        ) {
                            Text(
                                text = previewQuality.name,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                            PreviewQuality.entries.forEach { q ->
                                DropdownMenuItem(
                                    text = { Text(q.label) },
                                    onClick = {
                                        viewModel.setPreviewQuality(q)
                                        showQualityMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { showFullScreenPreview = true }
                    ) {
                        Icon(
                            Icons.Default.Fullscreen,
                            contentDescription = "Fullscreen Preview",
                            tint = Color.White,
                            modifier = Modifier.padding(4.dp).size(18.dp)
                        )
                    }
                }
            }

            // 2. Transport Controls + Seek Bar
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    val totalUs = currentProject.totalDurationUs.coerceAtLeast(1L)
                    Slider(
                        value = (playheadUs.toFloat() / totalUs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac -> viewModel.seekTo((frac * totalUs).toLong()) },
                        modifier = Modifier.fillMaxWidth().height(28.dp).testTag("timeline_seek_bar")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${TimestampScriptEngine.formatTimeUsWithTenths(playheadUs)} / ${TimestampScriptEngine.formatTimeUs(currentProject.totalDurationUs)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { viewModel.stopPlayback() }, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop")
                            }
                            IconButton(
                                onClick = { viewModel.togglePlayPause() },
                                modifier = Modifier.size(42.dp).testTag("play_pause_button")
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = StudioIndigo
                                )
                            }
                            IconButton(onClick = { viewModel.toggleLoopPlayback() }, modifier = Modifier.size(38.dp)) {
                                Icon(
                                    Icons.Default.Repeat,
                                    contentDescription = "Loop Playback",
                                    tint = if (loopPlayback) StudioCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                TextButton(onClick = { showSpeedMenu = true }) {
                                    Text("${playbackSpeed}x", style = MaterialTheme.typography.labelMedium)
                                }
                                DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                    listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
                                        DropdownMenuItem(
                                            text = { Text("${spd}x") },
                                            onClick = {
                                                viewModel.setPlaybackSpeed(spd)
                                                showSpeedMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Multi-Track Timeline Section
            MultiTrackTimelineSection(
                project = currentProject,
                playheadUs = playheadUs,
                selectedClipId = selectedClipId,
                selectedAudioId = selectedAudioId,
                selectedTextId = selectedTextId,
                timelineZoomScale = timelineZoomScale,
                viewModel = viewModel
            )

            // 4. Studio Tool Dock Tabs
            ScrollableTabRow(
                selectedTabIndex = activeTab.ordinal,
                edgePadding = 8.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                StudioToolTab.entries.forEach { tab ->
                    Tab(
                        selected = activeTab == tab,
                        onClick = { viewModel.setActiveTab(tab) },
                        text = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // 5. Active Workspace Panel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                when (activeTab) {
                    StudioToolTab.IMAGES -> ImageManagerPanel(currentProject, selectedImageIds, viewModel)
                    StudioToolTab.SCRIPT -> TimestampScriptPanel(currentProject, scriptResult, viewModel)
                    StudioToolTab.AUDIO -> AudioManagerPanel(currentProject, selectedAudioId, viewModel)
                    StudioToolTab.ZOOM -> SmartZoomPanel(currentProject, selectedClipId, viewModel)
                    StudioToolTab.TRANSITIONS -> TransitionPanel(currentProject, selectedClipId, viewModel)
                    StudioToolTab.ADJUST -> ImageEditPanel(currentProject, selectedClipId, viewModel)
                    StudioToolTab.TEXT -> TextOverlayPanel(currentProject, selectedTextId, viewModel)
                }
            }
        }
    }

    // Full-Screen Preview Dialog
    if (showFullScreenPreview) {
        Dialog(
            onDismissRequest = { showFullScreenPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                TimelinePreviewViewport(
                    project = currentProject,
                    playheadUs = playheadUs,
                    previewQuality = previewQuality,
                    mediaAssetManager = viewModel.mediaAssetManager,
                    modifier = Modifier.fillMaxSize()
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.togglePlayPause() }) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = "${TimestampScriptEngine.formatTimeUs(playheadUs)} / ${TimestampScriptEngine.formatTimeUs(currentProject.totalDurationUs)}",
                        color = Color.White,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                    IconButton(onClick = { showFullScreenPreview = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Exit Fullscreen", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiTrackTimelineSection(
    project: DocumentaryProjectData,
    playheadUs: Long,
    selectedClipId: String?,
    selectedAudioId: String?,
    selectedTextId: String?,
    timelineZoomScale: Float,
    viewModel: StudioViewModel
) {
    val pxPerSec = 26f * timelineZoomScale
    val sortedClips = remember(project.clips) { project.clips.sortedBy { it.startUs } }
    val selectedClip = sortedClips.firstOrNull { it.id == selectedClipId }
    val totalSec = (project.totalDurationUs / 1_000_000f).coerceAtLeast(10f)
    val trackWidthDp = (totalSec * pxPerSec).dp.coerceAtLeast(320.dp)
    val scrollState = rememberScrollState()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Timeline Header & Zoom Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Timeline Tracks", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.setTimelineZoomScale(timelineZoomScale - 0.3f) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Zoom Out Timeline", modifier = Modifier.size(16.dp))
                    }
                    Text("${(timelineZoomScale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    IconButton(
                        onClick = { viewModel.setTimelineZoomScale(timelineZoomScale + 0.3f) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Zoom In Timeline", modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Selected Clip Quick Actions (Move, Trim Duration, Duplicate, Delete)
            if (selectedClip != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Clip #${selectedClip.imageNumber} (${String.format(java.util.Locale.US, "%.1fs", selectedClip.durationUs / 1_000_000f)})",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row {
                                IconButton(
                                    onClick = { viewModel.moveTimelineClip(selectedClip.id, -1) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move Left", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.moveTimelineClip(selectedClip.id, 1) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move Right", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.duplicateTimelineClip(selectedClip.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Clip", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.deleteTimelineClip(selectedClip.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete Clip", tint = StudioRose, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Duration", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp))
                            Slider(
                                value = (selectedClip.durationUs / 1_000_000f).coerceIn(1f, 30f),
                                onValueChange = { sec -> viewModel.trimClipDuration(selectedClip.id, sec) },
                                valueRange = 1f..30f,
                                modifier = Modifier.weight(1f).height(24.dp)
                            )
                        }
                    }
                }
            }

            // Track Rows with Lock & Visibility Controls + Horizontal Scroller
            Row(modifier = Modifier.fillMaxWidth()) {
                // Track Labels Column
                Column(
                    modifier = Modifier.width(86.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Spacer(Modifier.height(18.dp)) // ruler spacer
                    TrackHeaderCell(
                        title = "Images",
                        locked = project.trackState.imagesLocked,
                        visible = project.trackState.imagesVisible,
                        onLockToggle = { viewModel.updateTrackState { it.copy(imagesLocked = !it.imagesLocked) } },
                        onVisToggle = { viewModel.updateTrackState { it.copy(imagesVisible = !it.imagesVisible) } }
                    )
                    TrackHeaderCell(
                        title = "Trans.",
                        locked = project.trackState.transitionsLocked,
                        visible = project.trackState.transitionsVisible,
                        onLockToggle = { viewModel.updateTrackState { it.copy(transitionsLocked = !it.transitionsLocked) } },
                        onVisToggle = { viewModel.updateTrackState { it.copy(transitionsVisible = !it.transitionsVisible) } }
                    )
                    TrackHeaderCell(
                        title = "Voice",
                        locked = project.trackState.voiceoverLocked,
                        visible = project.trackState.voiceoverVisible,
                        onLockToggle = { viewModel.updateTrackState { it.copy(voiceoverLocked = !it.voiceoverLocked) } },
                        onVisToggle = { viewModel.updateTrackState { it.copy(voiceoverVisible = !it.voiceoverVisible) } }
                    )
                    TrackHeaderCell(
                        title = "Music",
                        locked = project.trackState.musicLocked,
                        visible = project.trackState.musicVisible,
                        onLockToggle = { viewModel.updateTrackState { it.copy(musicLocked = !it.musicLocked) } },
                        onVisToggle = { viewModel.updateTrackState { it.copy(musicVisible = !it.musicVisible) } }
                    )
                    TrackHeaderCell(
                        title = "Text",
                        locked = project.trackState.textLocked,
                        visible = project.trackState.textVisible,
                        onLockToggle = { viewModel.updateTrackState { it.copy(textLocked = !it.textLocked) } },
                        onVisToggle = { viewModel.updateTrackState { it.copy(textVisible = !it.textVisible) } }
                    )
                }

                // Scrollable Tracks Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(scrollState)
                ) {
                    Column(
                        modifier = Modifier.width(trackWidthDp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Timeline Ruler
                        Row(modifier = Modifier.fillMaxWidth().height(18.dp)) {
                            val stepSec = 5
                            val marks = (totalSec.toInt() / stepSec) + 1
                            for (m in 0..marks) {
                                Text(
                                    text = "${m * stepSec}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width((stepSec * pxPerSec).dp)
                                )
                            }
                        }

                        // Images Track
                        Row(modifier = Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            sortedClips.forEach { clip ->
                                val wDp = ((clip.durationUs / 1_000_000f) * pxPerSec).dp.coerceAtLeast(28.dp)
                                val isSel = clip.id == selectedClipId
                                Box(
                                    modifier = Modifier
                                        .width(wDp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isSel) StudioIndigo else StudioIndigo.copy(alpha = 0.45f))
                                        .border(
                                            width = if (isSel) 1.5.dp else 0.5.dp,
                                            color = if (isSel) Color.White else Color.Transparent,
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .clickable { viewModel.selectClip(clip.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "#${clip.imageNumber}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Transitions Track
                        Row(modifier = Modifier.fillMaxWidth().height(28.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            sortedClips.forEachIndexed { idx, clip ->
                                val wDp = ((clip.durationUs / 1_000_000f) * pxPerSec).dp.coerceAtLeast(28.dp)
                                val hasActiveTrans = idx > 0 && project.autoTransitionEnabled && clip.transitionEffect != null
                                val transLabel = when {
                                    idx == 0 -> "Start"
                                    !project.autoTransitionEnabled -> "Direct Cut"
                                    else -> clip.transitionEffect?.label ?: "Direct Cut"
                                }
                                Box(
                                    modifier = Modifier
                                        .width(wDp)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(StudioViolet.copy(alpha = if (hasActiveTrans) 0.45f else 0.15f))
                                        .clickable {
                                            viewModel.selectClip(clip.id)
                                            viewModel.setActiveTab(StudioToolTab.TRANSITIONS)
                                        },
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = transLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }

                        // Voiceover Track
                        AudioTrackTimelineRow(
                            clips = project.audioClips.filter { it.trackType == AudioTrackType.VOICEOVER },
                            pxPerSec = pxPerSec,
                            accent = StudioCyan,
                            selectedId = selectedAudioId,
                            onClick = { id ->
                                viewModel.selectAudio(id)
                                viewModel.setActiveTab(StudioToolTab.AUDIO)
                            }
                        )

                        // Music Track
                        AudioTrackTimelineRow(
                            clips = project.audioClips.filter { it.trackType == AudioTrackType.MUSIC },
                            pxPerSec = pxPerSec,
                            accent = StudioIndigo,
                            selectedId = selectedAudioId,
                            onClick = { id ->
                                viewModel.selectAudio(id)
                                viewModel.setActiveTab(StudioToolTab.AUDIO)
                            }
                        )

                        // Text Overlay Track
                        Box(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                            project.textOverlays.forEach { txt ->
                                val offsetDp = ((txt.startUs / 1_000_000f) * pxPerSec).dp
                                val wDp = (((txt.endUs - txt.startUs) / 1_000_000f) * pxPerSec).dp.coerceAtLeast(32.dp)
                                val isSel = txt.id == selectedTextId
                                Box(
                                    modifier = Modifier
                                        .padding(start = offsetDp)
                                        .width(wDp)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (isSel) StudioAmber else StudioAmber.copy(alpha = 0.45f))
                                        .clickable {
                                            viewModel.selectText(txt.id)
                                            viewModel.setActiveTab(StudioToolTab.TEXT)
                                        },
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = txt.text,
                                        color = Color.Black,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 4.dp)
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

@Composable
private fun TrackHeaderCell(
    title: String,
    locked: Boolean,
    visible: Boolean,
    onLockToggle: () -> Unit,
    onVisToggle: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.weight(1f))
        IconButton(onClick = onLockToggle, modifier = Modifier.size(22.dp)) {
            Icon(
                if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                contentDescription = "Lock $title",
                tint = if (locked) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
        }
        IconButton(onClick = onVisToggle, modifier = Modifier.size(22.dp)) {
            Icon(
                if (visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = "Toggle $title visibility",
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun AudioTrackTimelineRow(
    clips: List<com.example.data.model.AudioClip>,
    pxPerSec: Float,
    accent: Color,
    selectedId: String?,
    onClick: (String) -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth().height(28.dp)) {
        clips.forEach { clip ->
            val offsetDp = ((clip.timelineOffsetMs / 1000f) * pxPerSec).dp
            val wDp = ((clip.effectiveDurationMs / 1000f) * pxPerSec).dp.coerceAtLeast(36.dp)
            val isSel = clip.id == selectedId
            Box(
                modifier = Modifier
                    .padding(start = offsetDp)
                    .width(wDp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (isSel) accent else accent.copy(alpha = 0.45f))
                    .clickable { onClick(clip.id) },
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = clip.displayName,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}
