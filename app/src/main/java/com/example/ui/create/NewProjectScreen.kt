package com.example.ui.create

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AspectRatioOption
import com.example.data.model.AutoTransitionMode
import com.example.data.model.AutoZoomMode
import com.example.data.model.ImageFitMode
import com.example.data.model.VideoResolution
import com.example.data.prefs.UserSettings
import com.example.engine.export.EncoderCapabilityChecker
import com.example.ui.theme.StudioAmber

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewProjectScreen(
    defaultSettings: UserSettings,
    onBack: () -> Unit,
    onCreateProject: (
        name: String,
        aspectRatio: AspectRatioOption,
        resolution: VideoResolution,
        fps: Int,
        fitMode: ImageFitMode,
        zoomMode: AutoZoomMode,
        transitionMode: AutoTransitionMode
    ) -> Unit
) {
    val context = LocalContext.current
    val caps = remember { EncoderCapabilityChecker.probeCapabilities(context) }

    var projectName by remember { mutableStateOf("New Documentary") }
    var aspectRatio by remember(defaultSettings) { mutableStateOf(defaultSettings.defaultAspectRatio) }
    var resolution by remember(defaultSettings) { mutableStateOf(defaultSettings.defaultResolution) }
    var fps by remember(defaultSettings) { mutableIntStateOf(defaultSettings.defaultFps) }
    var fitMode by remember { mutableStateOf(ImageFitMode.FILL) }
    var zoomMode by remember(defaultSettings) { mutableStateOf(defaultSettings.defaultZoomMode) }
    var transitionMode by remember(defaultSettings) { mutableStateOf(defaultSettings.defaultTransitionMode) }

    val fpsOptions = listOf(24, 25, 30, 50, 60)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Create Documentary Project") },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Project Name") },
                    placeholder = { Text("e.g., History of Architecture") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_project_name_input")
                )

                SectionLabel("Aspect Ratio")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AspectRatioOption.entries.forEach { option ->
                        FilterChip(
                            selected = aspectRatio == option,
                            onClick = { aspectRatio = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("aspect_${option.name}")
                        )
                    }
                }

                SectionLabel("Target Resolution")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoResolution.entries.forEach { res ->
                        val supported = res in caps.supportedResolutions
                        FilterChip(
                            selected = resolution == res,
                            onClick = { resolution = res },
                            label = {
                                Text(if (supported) res.label else "${res.label} (Limited)")
                            },
                            modifier = Modifier.testTag("resolution_${res.name}")
                        )
                    }
                }

                if (resolution !in caps.supportedResolutions) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = StudioAmber.copy(alpha = 0.14f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StudioAmber)
                            Text(
                                text = "${resolution.label} exceeds this device's hardware encoder ceiling (${caps.maxWidth}x${caps.maxHeight}). You can still edit, and export will recommend ${caps.supportedResolutions.last().label}.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                SectionLabel("Frame Rate (FPS)")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fpsOptions.forEach { value ->
                        FilterChip(
                            selected = fps == value,
                            onClick = { fps = value },
                            label = { Text("$value FPS") },
                            modifier = Modifier.testTag("fps_$value")
                        )
                    }
                }

                SectionLabel("Default Image Fitting")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageFitMode.entries.forEach { mode ->
                        FilterChip(
                            selected = fitMode == mode,
                            onClick = { fitMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }

                SectionLabel("Default Smart Zoom")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoZoomMode.entries.forEach { mode ->
                        FilterChip(
                            selected = zoomMode == mode,
                            onClick = { zoomMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }

                SectionLabel("Default Transition Mode")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoTransitionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = transitionMode == mode,
                            onClick = { transitionMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                Button(
                    onClick = {
                        onCreateProject(
                            projectName,
                            aspectRatio,
                            resolution,
                            fps,
                            fitMode,
                            zoomMode,
                            transitionMode
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("create_project_submit_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Text("  Create & Open Studio", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}
