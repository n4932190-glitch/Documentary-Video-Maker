package com.example.ui.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DocuMakerApplication
import com.example.data.db.ExportSessionEntity
import com.example.data.model.AspectRatioOption
import com.example.data.model.AutoTransitionMode
import com.example.data.model.AutoZoomMode
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ExportConfig
import com.example.data.model.ImageFitMode
import com.example.data.model.ProjectImageItem
import com.example.data.model.ProjectSortOrder
import com.example.data.model.ProjectStatus
import com.example.data.model.TextOverlayItem
import com.example.data.model.TransitionType
import com.example.data.model.VideoResolution
import com.example.data.prefs.UserSettings
import com.example.engine.export.NativeMp4Exporter
import com.example.engine.media.MediaAssetManager
import com.example.engine.script.TimestampScriptEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class HomeFilterTab(val label: String) {
    RECENT("Recent"),
    ALL("All Projects"),
    DRAFTS("Drafts"),
    EXPORTED("Exported")
}

data class HomeUiState(
    val projects: List<DocumentaryProjectData> = emptyList(),
    val exportedVideoCount: Int = 0,
    val searchQuery: String = "",
    val selectedTab: HomeFilterTab = HomeFilterTab.ALL,
    val sortOrder: ProjectSortOrder = ProjectSortOrder.LAST_MODIFIED,
    val availableStorageBytes: Long = 0L,
    val totalStorageBytes: Long = 0L,
    val cacheSizeBytes: Long = 0L,
    val interruptedSession: ExportSessionEntity? = null,
    val interruptedConfig: ExportConfig? = null,
    val recoveryMessage: String? = null
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DocuMakerApplication
    private val repository = app.repository
    private val mediaAssetManager = app.mediaAssetManager

    private val searchQuery = MutableStateFlow("")
    private val selectedTab = MutableStateFlow(HomeFilterTab.ALL)
    private val sortOrder = MutableStateFlow(ProjectSortOrder.LAST_MODIFIED)
    private val storageTrigger = MutableStateFlow(0)
    private val interruptedSessionFlow = MutableStateFlow<Pair<ExportSessionEntity, ExportConfig?>?>(null)
    private val recoveryMessageFlow = MutableStateFlow<String?>(null)

    val settings: StateFlow<UserSettings> = app.preferences.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings()
    )

    val uiState: StateFlow<HomeUiState> = combine(
        repository.allProjectsFlow,
        repository.allExportedVideosFlow,
        searchQuery,
        selectedTab,
        sortOrder,
        storageTrigger,
        interruptedSessionFlow,
        recoveryMessageFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allProjects = values[0] as List<DocumentaryProjectData>
        @Suppress("UNCHECKED_CAST")
        val exportedVideos = values[1] as List<*>
        val query = values[2] as String
        val tab = values[3] as HomeFilterTab
        val sort = values[4] as ProjectSortOrder
        @Suppress("UNCHECKED_CAST")
        val interrupted = values[6] as Pair<ExportSessionEntity, ExportConfig?>?
        val recMsg = values[7] as String?

        val filtered = allProjects
            .filter { p ->
                val matchesQuery = query.isBlank() || p.name.contains(query, ignoreCase = true)
                val matchesTab = when (tab) {
                    HomeFilterTab.ALL -> true
                    HomeFilterTab.RECENT -> true
                    HomeFilterTab.DRAFTS -> p.status == ProjectStatus.DRAFT || p.status == ProjectStatus.READY
                    HomeFilterTab.EXPORTED -> p.status == ProjectStatus.EXPORTED
                }
                matchesQuery && matchesTab
            }
            .let { list ->
                when (tab) {
                    HomeFilterTab.RECENT -> list.sortedByDescending { it.updatedAtMs }.take(6)
                    else -> when (sort) {
                        ProjectSortOrder.LAST_MODIFIED -> list.sortedByDescending { it.updatedAtMs }
                        ProjectSortOrder.CREATED_DATE -> list.sortedByDescending { it.createdAtMs }
                        ProjectSortOrder.NAME -> list.sortedBy { it.name.lowercase() }
                        ProjectSortOrder.DURATION -> list.sortedByDescending { it.totalDurationUs }
                    }
                }
            }

        HomeUiState(
            projects = filtered,
            exportedVideoCount = exportedVideos.size,
            searchQuery = query,
            selectedTab = tab,
            sortOrder = sort,
            availableStorageBytes = mediaAssetManager.getAvailableInternalStorageBytes(),
            totalStorageBytes = mediaAssetManager.getTotalInternalStorageBytes(),
            cacheSizeBytes = mediaAssetManager.getAppCacheSizeBytes(),
            interruptedSession = interrupted?.first,
            interruptedConfig = interrupted?.second,
            recoveryMessage = recMsg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        checkInterruptedExports()
    }

    fun checkInterruptedExports() {
        viewModelScope.launch {
            interruptedSessionFlow.value = repository.getInterruptedExportSession()
            storageTrigger.value++
        }
    }

    fun setSearchQuery(q: String) {
        searchQuery.value = q
    }

    fun setSelectedTab(tab: HomeFilterTab) {
        selectedTab.value = tab
    }

    fun setSortOrder(order: ProjectSortOrder) {
        sortOrder.value = order
    }

    fun createProject(
        name: String,
        aspectRatio: AspectRatioOption,
        resolution: VideoResolution,
        fps: Int,
        fitMode: ImageFitMode,
        zoomMode: AutoZoomMode,
        transitionMode: AutoTransitionMode,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val project = DocumentaryProjectData(
                id = UUID.randomUUID().toString(),
                name = name.trim().ifEmpty { "Untitled Documentary" },
                aspectRatio = aspectRatio,
                resolution = resolution,
                fps = fps,
                defaultFitMode = fitMode,
                defaultZoomMode = zoomMode,
                defaultTransitionMode = transitionMode
            )
            repository.saveProject(project)
            onCreated(project.id)
        }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            repository.renameProject(projectId, newName)
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            repository.duplicateProject(projectId)
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }

    fun recoverInterruptedTempExport() {
        val pair = interruptedSessionFlow.value ?: return
        val session = pair.first
        val config = pair.second ?: return
        val tempPath = session.tempFilePath ?: return

        viewModelScope.launch {
            val exporter = NativeMp4Exporter(app, repository, mediaAssetManager)
            val result = exporter.retryPublishFromTemp(tempPath, config, session.sessionId)
            recoveryMessageFlow.value = result.fold(
                onSuccess = { "Recovered MP4 saved to Movies/DocumentaryVideoMaker!" },
                onFailure = { "Recovery failed: ${it.message}. Please re-export the project." }
            )
            interruptedSessionFlow.value = repository.getInterruptedExportSession()
        }
    }

    fun dismissInterruptedSession(deleteTemp: Boolean) {
        val session = interruptedSessionFlow.value?.first ?: return
        viewModelScope.launch {
            repository.dismissInterruptedSession(session.sessionId, deleteTempFile = deleteTemp)
            interruptedSessionFlow.value = null
        }
    }

    fun clearRecoveryMessage() {
        recoveryMessageFlow.value = null
    }

    /**
     * Generates a clearly labeled Sample Documentary project with local synthetic archival frames
     * and a bilingual English + Hindi timestamp script so users can test preview & MP4 export right away.
     */
    fun createSampleDocumentaryProject(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val projectId = UUID.randomUUID().toString()
            val sampleImages = withContext(Dispatchers.IO) {
                val sampleDir = File(app.filesDir, "sample_assets/$projectId").apply { mkdirs() }
                val themes = listOf(
                    Triple("01_Dawn_Over_Valley.png", intArrayOf(0xFF1E293B.toInt(), 0xFF312E81.toInt()), "ACT I • THE BEGINNING"),
                    Triple("02_Archival_Blueprint.png", intArrayOf(0xFF0F172A.toInt(), 0xFF0E7490.toInt()), "ACT II • DISCOVERY"),
                    Triple("03_Golden_Era_Chronicle.png", intArrayOf(0xFF27272A.toInt(), 0xFF7C2D12.toInt()), "ACT III • TRANSFORMATION")
                )
                themes.mapIndexed { idx, (fileName, colors, caption) ->
                    val outFile = File(sampleDir, fileName)
                    val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    val grad = LinearGradient(
                        0f, 0f, 1280f, 720f,
                        colors[0], colors[1], Shader.TileMode.CLAMP
                    )
                    val bgPaint = Paint().apply { shader = grad }
                    canvas.drawRect(0f, 0f, 1280f, 720f, bgPaint)

                    // Subtle geometric documentary grid lines
                    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(45, 255, 255, 255)
                        strokeWidth = 2f
                    }
                    canvas.drawLine(90f, 120f, 1190f, 120f, linePaint)
                    canvas.drawLine(90f, 600f, 1190f, 600f, linePaint)

                    val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = 54f
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    }
                    canvas.drawText(caption, 640f, 360f, txtPaint)

                    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(190, 200, 220, 255)
                        textSize = 28f
                        textAlign = Paint.Align.CENTER
                    }
                    canvas.drawText("SAMPLE ARCHIVAL PLATE #${idx + 1}", 640f, 420f, subPaint)

                    FileOutputStream(outFile).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
                    }
                    bmp.recycle()

                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", outFile)
                    ProjectImageItem(
                        imageNumber = idx + 1,
                        uriString = uri.toString(),
                        displayName = fileName,
                        width = 1280,
                        height = 720,
                        fileSizeBytes = outFile.length(),
                        isAvailable = true
                    )
                }
            }

            val sampleScript = """
                00:00:00 - 00:00:04 | Image 1
                00:00:04 - 00:00:08 | Image 2
                00:00:08 - 00:00:12 | Image 3
            """.trimIndent()

            val parseRes = TimestampScriptEngine.parseAndValidate(sampleScript, sampleImages)
            val clips = TimestampScriptEngine.buildClipsFromEntries(
                entries = parseRes.entries,
                images = sampleImages,
                existingClips = emptyList(),
                defaultZoomMode = AutoZoomMode.AUTO_ZOOM_IN,
                defaultTransitionMode = AutoTransitionMode.SMART_AUTO,
                defaultTransitionType = TransitionType.CROSS_DISSOLVE,
                defaultTransitionDurationMs = 600,
                randomSeed = 42L
            )

            val sampleOverlays = listOf(
                TextOverlayItem(
                    text = "The Untold Chronicle • ऐतिहासिक यात्रा",
                    startUs = 500_000L,
                    endUs = 3_800_000L,
                    fontKey = "noto_devanagari",
                    fontSizeSp = 28f,
                    posY = 0.82f,
                    templateName = "Bilingual Documentary Title"
                )
            )

            val project = DocumentaryProjectData(
                id = projectId,
                name = "Sample Documentary (Demo)",
                status = ProjectStatus.READY,
                aspectRatio = AspectRatioOption.RATIO_16_9,
                resolution = VideoResolution.HD_720P,
                fps = 30,
                rawScriptText = sampleScript,
                images = sampleImages,
                clips = clips,
                textOverlays = sampleOverlays,
                thumbnailUri = sampleImages.firstOrNull()?.uriString,
                isSampleProject = true
            )
            repository.saveProject(project)
            onCreated(project.id)
        }
    }
}
