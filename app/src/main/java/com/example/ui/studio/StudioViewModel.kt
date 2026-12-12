package com.example.ui.studio

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DocuMakerApplication
import com.example.data.model.AudioClip
import com.example.data.model.AudioTrackType
import com.example.data.model.AutoTransitionMode
import com.example.data.model.AutoZoomMode
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ImageAdjustments
import com.example.data.model.ImageFitMode
import com.example.data.model.ImageSortOrder
import com.example.data.model.PreviewQuality
import com.example.data.model.ProjectImageItem
import com.example.data.model.ProjectStatus
import com.example.data.model.TextAlignmentOption
import com.example.data.model.TextAnimationType
import com.example.data.model.TextOverlayItem
import com.example.data.model.TimelineClip
import com.example.data.model.TrackLockState
import com.example.data.model.TransitionConfig
import com.example.data.model.TransitionType
import com.example.data.model.ZoomConfig
import com.example.engine.preview.TimelineAudioSyncPlayer
import com.example.engine.script.ScriptParseResult
import com.example.engine.script.TimestampScriptEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class StudioToolTab(val label: String) {
    IMAGES("Images"),
    SCRIPT("Script"),
    AUDIO("Audio"),
    ZOOM("Zoom"),
    TRANSITIONS("Transitions"),
    ADJUST("Adjust"),
    TEXT("Text")
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DocuMakerApplication
    private val repository = app.repository
    val mediaAssetManager = app.mediaAssetManager
    val audioSyncPlayer = TimelineAudioSyncPlayer(application)

    private val _project = MutableStateFlow<DocumentaryProjectData?>(null)
    val project: StateFlow<DocumentaryProjectData?> = _project.asStateFlow()

    private val _playheadUs = MutableStateFlow(0L)
    val playheadUs: StateFlow<Long> = _playheadUs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _loopPlayback = MutableStateFlow(false)
    val loopPlayback: StateFlow<Boolean> = _loopPlayback.asStateFlow()

    private val _previewQuality = MutableStateFlow(PreviewQuality.MEDIUM)
    val previewQuality: StateFlow<PreviewQuality> = _previewQuality.asStateFlow()

    private val _activeTab = MutableStateFlow(StudioToolTab.IMAGES)
    val activeTab: StateFlow<StudioToolTab> = _activeTab.asStateFlow()

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId.asStateFlow()

    private val _selectedAudioId = MutableStateFlow<String?>(null)
    val selectedAudioId: StateFlow<String?> = _selectedAudioId.asStateFlow()

    private val _selectedTextId = MutableStateFlow<String?>(null)
    val selectedTextId: StateFlow<String?> = _selectedTextId.asStateFlow()

    private val _selectedImageIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedImageIds: StateFlow<Set<String>> = _selectedImageIds.asStateFlow()

    private val _timelineZoomScale = MutableStateFlow(1.0f)
    val timelineZoomScale: StateFlow<Float> = _timelineZoomScale.asStateFlow()

    private val _scriptResult = MutableStateFlow(ScriptParseResult(emptyList(), emptyList(), 0L))
    val scriptResult: StateFlow<ScriptParseResult> = _scriptResult.asStateFlow()

    private val _lastSavedAtMs = MutableStateFlow<Long?>(null)
    val lastSavedAtMs: StateFlow<Long?> = _lastSavedAtMs.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val undoStack = ArrayDeque<DocumentaryProjectData>()
    private val redoStack = ArrayDeque<DocumentaryProjectData>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private var playbackJob: Job? = null
    private var dirtySinceLastSave = false

    val settings = app.preferences.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.data.prefs.UserSettings()
    )

    init {
        viewModelScope.launch {
            settings.collect { userSettings ->
                _previewQuality.value = userSettings.previewQuality
            }
        }
        startAutosaveLoop()
    }

    fun loadProject(projectId: String) {
        if (_project.value?.id == projectId) return
        viewModelScope.launch {
            val loaded = repository.getProject(projectId) ?: return@launch
            // Refresh asset availability on load
            val checkedImages = loaded.images.map { img ->
                img.copy(isAvailable = mediaAssetManager.checkUriAvailable(img.uriString))
            }
            val checkedAudio = loaded.audioClips.map { audio ->
                audio.copy(isAvailable = mediaAssetManager.checkUriAvailable(audio.uriString))
            }
            val refreshed = loaded.copy(images = checkedImages, audioClips = checkedAudio)
            _project.value = refreshed
            _selectedClipId.value = refreshed.clips.firstOrNull()?.id
            _selectedAudioId.value = refreshed.audioClips.firstOrNull()?.id
            _selectedTextId.value = refreshed.textOverlays.firstOrNull()?.id
            _scriptResult.value = TimestampScriptEngine.parseAndValidate(refreshed.rawScriptText, refreshed.images)
            _lastSavedAtMs.value = refreshed.updatedAtMs
            undoStack.clear()
            redoStack.clear()
            updateUndoFlags()
        }
    }

    private fun startAutosaveLoop() {
        viewModelScope.launch {
            while (isActive) {
                val intervalSec = settings.value.autosaveIntervalSeconds.coerceIn(5, 120)
                delay(intervalSec * 1000L)
                if (settings.value.autosaveEnabled && dirtySinceLastSave) {
                    saveProjectNow(silent = true)
                }
            }
        }
    }

    fun saveProjectNow(silent: Boolean = false) {
        val current = _project.value ?: return
        viewModelScope.launch {
            repository.saveProject(current)
            dirtySinceLastSave = false
            _lastSavedAtMs.value = System.currentTimeMillis()
            if (!silent) _statusMessage.value = "Project saved"
        }
    }

    private fun mutateProject(recordUndo: Boolean = true, transform: (DocumentaryProjectData) -> DocumentaryProjectData) {
        val current = _project.value ?: return
        if (recordUndo) {
            if (undoStack.size >= 30) undoStack.removeFirst()
            undoStack.addLast(current)
            redoStack.clear()
            updateUndoFlags()
        }
        val next = transform(current).copy(updatedAtMs = System.currentTimeMillis())
        _project.value = next
        dirtySinceLastSave = true
        _scriptResult.value = TimestampScriptEngine.parseAndValidate(next.rawScriptText, next.images)

        val maxDur = next.totalDurationUs.coerceAtLeast(0L)
        if (_playheadUs.value > maxDur) {
            _playheadUs.value = maxDur
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        _project.value?.let { redoStack.addLast(it) }
        _project.value = prev
        dirtySinceLastSave = true
        _scriptResult.value = TimestampScriptEngine.parseAndValidate(prev.rawScriptText, prev.images)
        updateUndoFlags()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        _project.value?.let { undoStack.addLast(it) }
        _project.value = next
        dirtySinceLastSave = true
        _scriptResult.value = TimestampScriptEngine.parseAndValidate(next.rawScriptText, next.images)
        updateUndoFlags()
    }

    private fun updateUndoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun setActiveTab(tab: StudioToolTab) {
        _activeTab.value = tab
    }

    fun selectClip(clipId: String?) {
        _selectedClipId.value = clipId
        val clip = _project.value?.clips?.firstOrNull { it.id == clipId }
        if (clip != null && !_isPlaying.value) {
            seekTo(clip.startUs)
        }
    }

    fun selectAudio(audioId: String?) {
        _selectedAudioId.value = audioId
    }

    fun selectText(textId: String?) {
        _selectedTextId.value = textId
    }

    fun setTimelineZoomScale(scale: Float) {
        _timelineZoomScale.value = scale.coerceIn(0.5f, 4.0f)
    }

    fun setPreviewQuality(quality: PreviewQuality) {
        _previewQuality.value = quality
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    // --- Playback Controls ---

    fun togglePlayPause() {
        if (_isPlaying.value) pausePlayback() else startPlayback()
    }

    fun startPlayback() {
        val p = _project.value ?: return
        if (p.totalDurationUs <= 0L) {
            _statusMessage.value = "Add clips or apply a timestamp script to preview."
            return
        }
        if (_playheadUs.value >= p.totalDurationUs) {
            _playheadUs.value = 0L
        }
        _isPlaying.value = true
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            var lastTickNs = System.nanoTime()
            while (isActive && _isPlaying.value) {
                delay(33L) // ~30fps UI preview loop
                val nowNs = System.nanoTime()
                val dtUs = ((nowNs - lastTickNs) / 1000L * _playbackSpeed.value).toLong()
                lastTickNs = nowNs

                val currentProj = _project.value ?: break
                val totalUs = currentProj.totalDurationUs.coerceAtLeast(1L)
                val nextPos = _playheadUs.value + dtUs
                if (nextPos >= totalUs) {
                    if (_loopPlayback.value) {
                        _playheadUs.value = 0L
                        audioSyncPlayer.syncPlayback(currentProj, 0L, true, _playbackSpeed.value)
                    } else {
                        _playheadUs.value = totalUs
                        pausePlayback()
                        break
                    }
                } else {
                    _playheadUs.value = nextPos
                    audioSyncPlayer.syncPlayback(currentProj, nextPos, true, _playbackSpeed.value)
                }
            }
        }
    }

    fun pausePlayback() {
        _isPlaying.value = false
        playbackJob?.cancel()
        audioSyncPlayer.pauseAll()
    }

    fun stopPlayback() {
        pausePlayback()
        _playheadUs.value = 0L
    }

    fun seekTo(timeUs: Long) {
        val total = _project.value?.totalDurationUs ?: 0L
        val clamped = timeUs.coerceIn(0L, total)
        _playheadUs.value = clamped
        _project.value?.let { proj ->
            audioSyncPlayer.syncPlayback(proj, clamped, _isPlaying.value, _playbackSpeed.value)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
    }

    fun toggleLoopPlayback() {
        _loopPlayback.value = !_loopPlayback.value
    }

    // --- Image Manager ---

    fun importImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val current = _project.value ?: return@launch
            var nextNum = (current.images.maxOfOrNull { it.imageNumber } ?: 0) + 1
            val imported = mutableListOf<ProjectImageItem>()
            for (uri in uris) {
                val item = mediaAssetManager.inspectImportedImage(uri, nextNum++)
                imported += item
            }
            val duplicates = imported.count { newItem ->
                current.images.any { it.duplicateFingerprint.isNotEmpty() && it.duplicateFingerprint == newItem.duplicateFingerprint }
            }

            mutateProject { proj ->
                val allImages = proj.images + imported
                // If timeline has no clips and no script yet, auto-create initial 5s clips & starter script so user can immediately preview
                if (proj.clips.isEmpty() && proj.rawScriptText.isBlank()) {
                    val starterScript = TimestampScriptEngine.generateDefaultScriptForImages(allImages, 5)
                    val parsed = TimestampScriptEngine.parseAndValidate(starterScript, allImages)
                    val clips = TimestampScriptEngine.buildClipsFromEntries(
                        parsed.entries, allImages, emptyList(),
                        proj.defaultZoomMode, proj.defaultTransitionMode,
                        proj.defaultTransitionType, proj.defaultTransitionDurationMs, proj.randomSeed
                    )
                    proj.copy(
                        images = allImages,
                        rawScriptText = starterScript,
                        clips = clips,
                        status = if (clips.isNotEmpty()) ProjectStatus.READY else proj.status,
                        thumbnailUri = proj.thumbnailUri ?: allImages.firstOrNull()?.uriString
                    )
                } else {
                    proj.copy(
                        images = allImages,
                        thumbnailUri = proj.thumbnailUri ?: allImages.firstOrNull()?.uriString
                    )
                }
            }
            _selectedClipId.value = _selectedClipId.value ?: _project.value?.clips?.firstOrNull()?.id
            _isBusy.value = false
            _statusMessage.value = buildString {
                append("Imported ${imported.size} image(s)")
                if (duplicates > 0) append(" ($duplicates duplicate detected)")
            }
        }
    }

    fun replaceImage(imageId: String, newUri: Uri) {
        viewModelScope.launch {
            val target = _project.value?.images?.firstOrNull { it.id == imageId } ?: return@launch
            val inspected = mediaAssetManager.inspectImportedImage(newUri, target.imageNumber)
            mutateProject { proj ->
                val updatedImages = proj.images.map { img ->
                    if (img.id == imageId) inspected.copy(id = img.id, fitModeOverride = img.fitModeOverride, adjustments = img.adjustments)
                    else img
                }
                val updatedClips = proj.clips.map { clip ->
                    if (clip.imageId == imageId) clip.copy(label = inspected.displayName) else clip
                }
                proj.copy(images = updatedImages, clips = updatedClips)
            }
            _statusMessage.value = "Image ${target.imageNumber} replaced"
        }
    }

    fun removeImage(imageId: String) {
        if (_project.value?.trackState?.imagesLocked == true) {
            _statusMessage.value = "Image track is locked."
            return
        }
        mutateProject { proj ->
            val remaining = proj.images.filterNot { it.id == imageId }
                .mapIndexed { idx, item -> item.copy(imageNumber = idx + 1) }
            val numberById = remaining.associate { it.id to it.imageNumber }
            val updatedClips = proj.clips.filter { it.imageId in numberById.keys }
                .map { it.copy(imageNumber = numberById[it.imageId] ?: it.imageNumber) }
            proj.copy(
                images = remaining,
                clips = resequenceClips(updatedClips),
                thumbnailUri = remaining.firstOrNull()?.uriString
            )
        }
        _selectedImageIds.value = _selectedImageIds.value - imageId
    }

    fun sortImages(order: ImageSortOrder) {
        mutateProject { proj ->
            val sorted = when (order) {
                ImageSortOrder.MANUAL -> proj.images
                ImageSortOrder.FILENAME -> proj.images.sortedBy { it.displayName.lowercase() }
                ImageSortOrder.DATE -> proj.images.sortedBy { it.dateAddedMs }
            }.mapIndexed { idx, img -> img.copy(imageNumber = idx + 1) }

            val numberById = sorted.associate { it.id to it.imageNumber }
            val updatedClips = proj.clips.map { clip ->
                clip.copy(imageNumber = numberById[clip.imageId] ?: clip.imageNumber)
            }
            proj.copy(images = sorted, clips = updatedClips)
        }
    }

    fun moveImageOrder(fromIdx: Int, toIdx: Int) {
        mutateProject { proj ->
            if (fromIdx !in proj.images.indices || toIdx !in proj.images.indices) return@mutateProject proj
            val mutable = proj.images.toMutableList()
            val item = mutable.removeAt(fromIdx)
            mutable.add(toIdx, item)
            val renumbered = mutable.mapIndexed { idx, img -> img.copy(imageNumber = idx + 1) }
            val numberById = renumbered.associate { it.id to it.imageNumber }
            val updatedClips = proj.clips.map { clip ->
                clip.copy(imageNumber = numberById[clip.imageId] ?: clip.imageNumber)
            }
            proj.copy(images = renumbered, clips = updatedClips)
        }
    }

    fun toggleSelectImage(imageId: String) {
        val current = _selectedImageIds.value
        _selectedImageIds.value = if (imageId in current) current - imageId else current + imageId
    }

    fun selectAllImages() {
        val all = _project.value?.images?.map { it.id }?.toSet() ?: emptySet()
        _selectedImageIds.value = if (_selectedImageIds.value.size == all.size) emptySet() else all
    }

    fun updateImageFitMode(imageId: String, mode: ImageFitMode?) {
        mutateProject { proj ->
            proj.copy(images = proj.images.map { if (it.id == imageId) it.copy(fitModeOverride = mode) else it })
        }
    }

    fun updateImageAdjustments(imageId: String, transform: (ImageAdjustments) -> ImageAdjustments) {
        mutateProject { proj ->
            proj.copy(
                images = proj.images.map { img ->
                    if (img.id == imageId) img.copy(adjustments = transform(img.adjustments)) else img
                }
            )
        }
    }

    fun resetImageAdjustments(imageId: String) {
        updateImageAdjustments(imageId) { ImageAdjustments() }
    }

    // --- Timestamp Script Manager ---

    fun updateRawScript(text: String) {
        mutateProject(recordUndo = false) { proj ->
            proj.copy(rawScriptText = text)
        }
    }

    fun importScriptFromTxtUri(uri: Uri) {
        viewModelScope.launch {
            val content = runCatching {
                app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (content == null) {
                _statusMessage.value = "Could not read selected TXT file."
            } else {
                mutateProject { it.copy(rawScriptText = content) }
                _statusMessage.value = "Script imported. Review validation report and tap Apply."
            }
        }
    }

    fun generateStarterScript(secondsPerImage: Int = 5) {
        val proj = _project.value ?: return
        if (proj.images.isEmpty()) {
            _statusMessage.value = "Import images first before generating a script."
            return
        }
        val generated = TimestampScriptEngine.generateDefaultScriptForImages(proj.images, secondsPerImage)
        mutateProject { it.copy(rawScriptText = generated) }
    }

    fun applyScriptToTimeline() {
        val proj = _project.value ?: return
        val result = TimestampScriptEngine.parseAndValidate(proj.rawScriptText, proj.images)
        _scriptResult.value = result
        if (!result.isValidForTimeline) {
            _statusMessage.value = "Fix ${result.errorCount} validation error(s) before syncing timeline."
            return
        }
        mutateProject { current ->
            val newClips = TimestampScriptEngine.buildClipsFromEntries(
                entries = result.entries,
                images = current.images,
                existingClips = current.clips,
                defaultZoomMode = current.defaultZoomMode,
                defaultTransitionMode = current.defaultTransitionMode,
                defaultTransitionType = current.defaultTransitionType,
                defaultTransitionDurationMs = current.defaultTransitionDurationMs,
                randomSeed = current.randomSeed
            )
            current.copy(
                clips = newClips,
                status = if (current.status == ProjectStatus.EXPORTED) ProjectStatus.EXPORTED else ProjectStatus.READY
            )
        }
        _selectedClipId.value = _project.value?.clips?.firstOrNull()?.id
        _statusMessage.value = "Synced ${result.entries.size} clips (${TimestampScriptEngine.formatTimeUs(result.totalDurationUs)})"
    }

    fun syncScriptFromTimeline() {
        mutateProject { proj ->
            val syncedText = TimestampScriptEngine.generateScriptFromClips(proj.clips)
            proj.copy(rawScriptText = syncedText)
        }
        _statusMessage.value = "Script updated from timeline"
    }

    // --- Timeline Clip Editing ---

    fun moveTimelineClip(clipId: String, delta: Int) {
        if (_project.value?.trackState?.imagesLocked == true) {
            _statusMessage.value = "Image track is locked."
            return
        }
        mutateProject { proj ->
            val list = proj.clips.sortedBy { it.startUs }.toMutableList()
            val idx = list.indexOfFirst { it.id == clipId }
            val targetIdx = (idx + delta).coerceIn(0, list.lastIndex)
            if (idx < 0 || idx == targetIdx) return@mutateProject proj
            val moved = list.removeAt(idx)
            list.add(targetIdx, moved)
            val resequenced = resequenceClips(list)
            proj.copy(
                clips = resequenced,
                rawScriptText = TimestampScriptEngine.generateScriptFromClips(resequenced)
            )
        }
    }

    fun trimClipDuration(clipId: String, newDurationSeconds: Float) {
        if (_project.value?.trackState?.imagesLocked == true) {
            _statusMessage.value = "Image track is locked."
            return
        }
        val durUs = (newDurationSeconds.coerceIn(0.5f, 120f) * 1_000_000L).toLong()
        mutateProject { proj ->
            val updated = proj.clips.sortedBy { it.startUs }.map { clip ->
                if (clip.id == clipId) clip.copy(endUs = clip.startUs + durUs) else clip
            }
            val resequenced = resequenceClips(updated)
            proj.copy(
                clips = resequenced,
                rawScriptText = TimestampScriptEngine.generateScriptFromClips(resequenced)
            )
        }
    }

    fun duplicateTimelineClip(clipId: String) {
        if (_project.value?.trackState?.imagesLocked == true) {
            _statusMessage.value = "Image track is locked."
            return
        }
        mutateProject { proj ->
            val sorted = proj.clips.sortedBy { it.startUs }.toMutableList()
            val idx = sorted.indexOfFirst { it.id == clipId }
            if (idx < 0) return@mutateProject proj
            val orig = sorted[idx]
            val copy = orig.copy(id = UUID.randomUUID().toString())
            sorted.add(idx + 1, copy)
            val resequenced = resequenceClips(sorted)
            proj.copy(
                clips = resequenced,
                rawScriptText = TimestampScriptEngine.generateScriptFromClips(resequenced)
            )
        }
    }

    fun deleteTimelineClip(clipId: String) {
        if (_project.value?.trackState?.imagesLocked == true) {
            _statusMessage.value = "Image track is locked."
            return
        }
        mutateProject { proj ->
            val filtered = proj.clips.filterNot { it.id == clipId }
            val resequenced = resequenceClips(filtered)
            proj.copy(
                clips = resequenced,
                rawScriptText = TimestampScriptEngine.generateScriptFromClips(resequenced)
            )
        }
        if (_selectedClipId.value == clipId) {
            _selectedClipId.value = _project.value?.clips?.firstOrNull()?.id
        }
    }

    fun updateTrackState(transform: (TrackLockState) -> TrackLockState) {
        mutateProject(recordUndo = false) { proj ->
            proj.copy(trackState = transform(proj.trackState))
        }
    }

    private fun resequenceClips(clips: List<TimelineClip>): List<TimelineClip> {
        var cursor = 0L
        return clips.map { clip ->
            val dur = clip.durationUs.coerceAtLeast(500_000L)
            val next = clip.copy(startUs = cursor, endUs = cursor + dur)
            cursor += dur
            next
        }
    }

    // --- Smart Zoom ---

    fun updateClipZoom(clipId: String, zoomConfig: ZoomConfig) {
        mutateProject { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(zoomConfig = zoomConfig) else it })
        }
    }

    fun applyZoomToAllClips(zoomConfig: ZoomConfig) {
        mutateProject { proj ->
            proj.copy(clips = proj.clips.map { it.copy(zoomConfig = zoomConfig) })
        }
        _statusMessage.value = "Zoom applied to all ${ _project.value?.clips?.size ?: 0 } clips"
    }

    fun detectFaceForClip(clipId: String) {
        val proj = _project.value ?: return
        val clip = proj.clips.firstOrNull { it.id == clipId } ?: return
        val img = proj.images.firstOrNull { it.id == clip.imageId } ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val faceCenter = mediaAssetManager.detectPrimaryFaceCenterNormalized(img.uriString)
            _isBusy.value = false
            if (faceCenter != null) {
                updateClipZoom(
                    clipId,
                    clip.zoomConfig.copy(
                        autoMode = AutoZoomMode.FACE_FOCUS,
                        manualOverride = false,
                        faceFocusX = faceCenter.x,
                        faceFocusY = faceCenter.y
                    )
                )
                _statusMessage.value = "On-device face focus locked at (${(faceCenter.x * 100).toInt()}%, ${(faceCenter.y * 100).toInt()}%)"
            } else {
                updateClipZoom(
                    clipId,
                    clip.zoomConfig.copy(
                        autoMode = AutoZoomMode.CENTER_FOCUS,
                        manualOverride = false,
                        faceFocusX = null,
                        faceFocusY = null
                    )
                )
                _statusMessage.value = "No face detected; safely fell back to Center Focus."
            }
        }
    }

    // --- Transitions ---

    fun updateClipTransition(clipId: String, transition: TransitionConfig) {
        if (_project.value?.trackState?.transitionsLocked == true) {
            _statusMessage.value = "Transitions track is locked."
            return
        }
        mutateProject { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(transitionIn = transition) else it })
        }
    }

    fun applyTransitionToAllClips(transition: TransitionConfig) {
        if (_project.value?.trackState?.transitionsLocked == true) {
            _statusMessage.value = "Transitions track is locked."
            return
        }
        mutateProject { proj ->
            proj.copy(
                defaultTransitionType = transition.type,
                defaultTransitionDurationMs = transition.durationMs,
                clips = proj.clips.map { it.copy(transitionIn = transition) }
            )
        }
        _statusMessage.value = "Applied ${transition.type.label} to all clips"
    }

    fun applyAutoTransitionMode(mode: AutoTransitionMode, durationMs: Int) {
        if (_project.value?.trackState?.transitionsLocked == true) {
            _statusMessage.value = "Transitions track is locked."
            return
        }
        mutateProject { proj ->
            val updated = proj.clips.mapIndexed { idx, clip ->
                val resolved = TimestampScriptEngine.resolveAutoTransition(
                    index = idx,
                    mode = mode,
                    defaultType = proj.defaultTransitionType,
                    durationMs = durationMs,
                    randomSeed = proj.randomSeed
                )
                clip.copy(transitionIn = resolved)
            }
            proj.copy(
                defaultTransitionMode = mode,
                defaultTransitionDurationMs = durationMs,
                clips = updated
            )
        }
        _statusMessage.value = "Transition mode set to ${mode.label}"
    }

    fun disableAllTransitions() {
        applyTransitionToAllClips(
            TransitionConfig(type = TransitionType.DIRECT_CUT, durationMs = 0, enabled = false, manualOverride = true)
        )
    }

    // --- Audio Manager ---

    fun importAudioTrack(uri: Uri, trackType: AudioTrackType) {
        viewModelScope.launch {
            _isBusy.value = true
            val clip = mediaAssetManager.inspectImportedAudio(uri, trackType)
            mutateProject { proj ->
                proj.copy(audioClips = proj.audioClips + clip)
            }
            _selectedAudioId.value = clip.id
            _isBusy.value = false
            _statusMessage.value = "Imported ${trackType.label}: ${clip.displayName}"
        }
    }

    fun replaceAudioTrack(clipId: String, uri: Uri) {
        val existing = _project.value?.audioClips?.firstOrNull { it.id == clipId } ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val inspected = mediaAssetManager.inspectImportedAudio(uri, existing.trackType)
            mutateProject { proj ->
                proj.copy(
                    audioClips = proj.audioClips.map {
                        if (it.id == clipId) inspected.copy(
                            id = it.id,
                            volume = it.volume,
                            timelineOffsetMs = it.timelineOffsetMs,
                            fadeInMs = it.fadeInMs,
                            fadeOutMs = it.fadeOutMs
                        ) else it
                    }
                )
            }
            _isBusy.value = false
        }
    }

    fun updateAudioClip(clipId: String, transform: (AudioClip) -> AudioClip) {
        mutateProject { proj ->
            proj.copy(
                audioClips = proj.audioClips.map { if (it.id == clipId) transform(it) else it }
            )
        }
    }

    fun splitAudioAtPlayhead(clipId: String) {
        val playMs = _playheadUs.value / 1000L
        mutateProject { proj ->
            val target = proj.audioClips.firstOrNull { it.id == clipId } ?: return@mutateProject proj
            val clipStart = target.timelineOffsetMs
            val clipEnd = target.timelineOffsetMs + target.effectiveDurationMs
            if (playMs <= clipStart + 300L || playMs >= clipEnd - 300L) {
                _statusMessage.value = "Move playhead inside the audio clip to split."
                return@mutateProject proj
            }
            val splitOffsetInSource = target.trimStartMs + (playMs - clipStart)
            val part1 = target.copy(trimEndMs = splitOffsetInSource)
            val part2 = target.copy(
                id = UUID.randomUUID().toString(),
                displayName = "${target.displayName} (Part 2)",
                trimStartMs = splitOffsetInSource,
                timelineOffsetMs = playMs
            )
            val nextList = proj.audioClips.flatMap {
                if (it.id == clipId) listOf(part1, part2) else listOf(it)
            }
            proj.copy(audioClips = nextList)
        }
    }

    fun deleteAudioClip(clipId: String) {
        mutateProject { proj ->
            proj.copy(audioClips = proj.audioClips.filterNot { it.id == clipId })
        }
        if (_selectedAudioId.value == clipId) {
            _selectedAudioId.value = _project.value?.audioClips?.firstOrNull()?.id
        }
    }

    // --- Text, Titles & Subtitles ---

    fun addTextOverlay(
        text: String = "Documentary Title",
        templateName: String = "Documentary Subtitle",
        fontKey: String = "noto_devanagari",
        isSubtitle: Boolean = true,
        posY: Float = 0.82f,
        fontSizeSp: Float = 26f
    ) {
        val proj = _project.value ?: return
        val start = _playheadUs.value
        val maxDur = proj.totalDurationUs.coerceAtLeast(4_000_000L)
        val end = (start + 4_000_000L).coerceAtMost(maxDur)
        val newItem = TextOverlayItem(
            text = text,
            startUs = if (end - start < 500_000L) 0L else start,
            endUs = if (end - start < 500_000L) minOf(4_000_000L, maxDur) else end,
            fontKey = fontKey,
            fontSizeSp = fontSizeSp,
            isSubtitleStyle = isSubtitle,
            posY = posY,
            templateName = templateName,
            alignment = TextAlignmentOption.CENTER,
            animationType = TextAnimationType.FADE
        )
        mutateProject { it.copy(textOverlays = it.textOverlays + newItem) }
        _selectedTextId.value = newItem.id
    }

    fun updateTextOverlay(item: TextOverlayItem) {
        mutateProject { proj ->
            proj.copy(textOverlays = proj.textOverlays.map { if (it.id == item.id) item else it })
        }
    }

    fun duplicateTextOverlay(id: String) {
        mutateProject { proj ->
            val orig = proj.textOverlays.firstOrNull { it.id == id } ?: return@mutateProject proj
            val copy = orig.copy(id = UUID.randomUUID().toString(), text = "${orig.text} (Copy)")
            proj.copy(textOverlays = proj.textOverlays + copy)
        }
    }

    fun deleteTextOverlay(id: String) {
        mutateProject { proj ->
            proj.copy(textOverlays = proj.textOverlays.filterNot { it.id == id })
        }
        if (_selectedTextId.value == id) {
            _selectedTextId.value = _project.value?.textOverlays?.firstOrNull()?.id
        }
    }

    override fun onCleared() {
        playbackJob?.cancel()
        audioSyncPlayer.release()
        super.onCleared()
    }
}
