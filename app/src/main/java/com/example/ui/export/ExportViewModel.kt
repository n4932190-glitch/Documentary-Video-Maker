package com.example.ui.export

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DocuMakerApplication
import com.example.data.model.DeviceEncoderCapabilities
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ExportConfig
import com.example.data.model.ExportQualityPreset
import com.example.data.model.ExportSessionState
import com.example.data.model.PreExportValidationResult
import com.example.data.model.VideoCodecOption
import com.example.data.model.VideoResolution
import com.example.engine.export.EncoderCapabilityChecker
import com.example.engine.export.ExportCoordinator
import com.example.engine.export.Mp4VerifierAndPublisher
import com.example.engine.export.NativeMp4Exporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ExportViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DocuMakerApplication
    private val repository = app.repository
    private val mediaAssetManager = app.mediaAssetManager

    private val _project = MutableStateFlow<DocumentaryProjectData?>(null)
    val project: StateFlow<DocumentaryProjectData?> = _project.asStateFlow()

    private val _capabilities = MutableStateFlow(EncoderCapabilityChecker.probeCapabilities(application))
    val capabilities: StateFlow<DeviceEncoderCapabilities> = _capabilities.asStateFlow()

    private val _config = MutableStateFlow<ExportConfig?>(null)
    val config: StateFlow<ExportConfig?> = _config.asStateFlow()

    private val _validation = MutableStateFlow<PreExportValidationResult?>(null)
    val validation: StateFlow<PreExportValidationResult?> = _validation.asStateFlow()

    private val _retryStatus = MutableStateFlow<String?>(null)
    val retryStatus: StateFlow<String?> = _retryStatus.asStateFlow()

    val activeSession: StateFlow<ExportSessionState?> = ExportCoordinator.activeSession

    fun loadProject(projectId: String) {
        viewModelScope.launch {
            val loaded = repository.getProject(projectId) ?: return@launch
            _project.value = loaded
            _capabilities.value = EncoderCapabilityChecker.probeCapabilities(app)

            val initialConfig = ExportConfig(
                projectId = loaded.id,
                projectName = loaded.name,
                outputFileName = Mp4VerifierAndPublisher.sanitizeMp4FileName("${loaded.name}_Documentary_Final"),
                resolution = loaded.resolution,
                aspectRatio = loaded.aspectRatio,
                fps = loaded.fps,
                codec = VideoCodecOption.H264,
                qualityPreset = ExportQualityPreset.STANDARD,
                includeAudio = loaded.audioClips.any { !it.muted }
            )
            _config.value = initialConfig
            revalidate(loaded, initialConfig)
        }
    }

    fun updateConfig(transform: (ExportConfig) -> ExportConfig) {
        val curr = _config.value ?: return
        val proj = _project.value ?: return
        val next = transform(curr)
        _config.value = next
        revalidate(proj, next)
    }

    private fun revalidate(proj: DocumentaryProjectData, cfg: ExportConfig) {
        _validation.value = EncoderCapabilityChecker.validateBeforeExport(
            context = app,
            project = proj,
            config = cfg,
            caps = _capabilities.value,
            mediaAssetManager = mediaAssetManager
        )
    }

    fun startExport() {
        val proj = _project.value ?: return
        val cfg = _config.value ?: return
        val valRes = _validation.value
        if (valRes != null && !valRes.canExport) return
        ExportCoordinator.startExport(app, proj, cfg)
    }

    fun cancelExport() {
        ExportCoordinator.cancelActiveExport()
    }

    fun retryPublishTemp(session: ExportSessionState) {
        val cfg = _config.value ?: return
        val path = session.tempFilePath ?: return
        viewModelScope.launch {
            val exporter = NativeMp4Exporter(app, repository, mediaAssetManager)
            val result = exporter.retryPublishFromTemp(path, cfg, session.sessionId)
            _retryStatus.value = result.fold(
                onSuccess = { "Verified MP4 published to Movies/DocumentaryVideoMaker!" },
                onFailure = { "Retry publish failed: ${it.message}" }
            )
        }
    }

    fun applyFallbackResolution(res: VideoResolution) {
        updateConfig { it.copy(resolution = res) }
    }

    fun clearSession() {
        ExportCoordinator.clearSessionBanner()
    }

    fun clearRetryStatus() {
        _retryStatus.value = null
    }
}
