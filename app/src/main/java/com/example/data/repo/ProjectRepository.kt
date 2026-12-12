package com.example.data.repo

import com.example.data.db.ExportSessionDao
import com.example.data.db.ExportSessionEntity
import com.example.data.db.ExportedVideoDao
import com.example.data.db.ExportedVideoEntity
import com.example.data.db.ProjectDao
import com.example.data.db.ProjectEntity
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ExportConfig
import com.example.data.model.ExportSessionState
import com.example.data.model.ExportStage
import com.example.data.model.ProjectStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val exportSessionDao: ExportSessionDao,
    private val exportedVideoDao: ExportedVideoDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val allProjectsFlow: Flow<List<DocumentaryProjectData>> =
        projectDao.observeAllProjects().map { list ->
            list.mapNotNull { deserializeProject(it) }
        }

    val allExportedVideosFlow: Flow<List<ExportedVideoEntity>> =
        exportedVideoDao.observeAllExportedVideos()

    fun observeProject(projectId: String): Flow<DocumentaryProjectData?> =
        projectDao.observeProjectById(projectId).map { entity ->
            entity?.let { deserializeProject(it) }
        }

    suspend fun getProject(projectId: String): DocumentaryProjectData? {
        return projectDao.getProjectById(projectId)?.let { deserializeProject(it) }
    }

    suspend fun saveProject(project: DocumentaryProjectData) {
        val updated = project.copy(
            schemaVersion = DocumentaryProjectData.CURRENT_SCHEMA_VERSION,
            updatedAtMs = System.currentTimeMillis(),
            thumbnailUri = project.thumbnailUri ?: project.images.firstOrNull()?.uriString
        )
        val serialized = json.encodeToString(DocumentaryProjectData.serializer(), updated)
        projectDao.upsertProject(
            ProjectEntity(
                id = updated.id,
                name = updated.name,
                status = updated.status.name,
                createdAtMs = updated.createdAtMs,
                updatedAtMs = updated.updatedAtMs,
                durationUs = updated.totalDurationUs,
                imageCount = updated.images.size,
                thumbnailUri = updated.thumbnailUri,
                schemaVersion = updated.schemaVersion,
                serializedJson = serialized
            )
        )
    }

    suspend fun renameProject(projectId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val existing = getProject(projectId) ?: return
        saveProject(existing.copy(name = trimmed))
    }

    suspend fun duplicateProject(projectId: String): DocumentaryProjectData? {
        val existing = getProject(projectId) ?: return null
        val now = System.currentTimeMillis()
        val copy = existing.copy(
            id = UUID.randomUUID().toString(),
            name = "${existing.name} (Copy)",
            status = ProjectStatus.DRAFT,
            createdAtMs = now,
            updatedAtMs = now,
            isSampleProject = false
        )
        saveProject(copy)
        return copy
    }

    /**
     * Deleting a project NEVER automatically deletes any exported MP4 files or exported_videos records.
     */
    suspend fun deleteProject(projectId: String) {
        projectDao.deleteProjectById(projectId)
    }

    suspend fun markProjectExported(projectId: String) {
        val existing = getProject(projectId) ?: return
        saveProject(existing.copy(status = ProjectStatus.EXPORTED))
    }

    suspend fun saveExportSession(session: ExportSessionState, config: ExportConfig) {
        val configJson = json.encodeToString(ExportConfig.serializer(), config)
        exportSessionDao.upsertSession(
            ExportSessionEntity(
                sessionId = session.sessionId,
                projectId = session.projectId,
                projectName = session.projectName,
                stage = session.stage.name,
                progressPercent = session.progressPercent,
                tempFilePath = session.tempFilePath,
                publishedUriString = session.publishedUriString,
                errorMessage = session.errorMessage,
                startedAtMs = session.startedAtMs,
                updatedAtMs = System.currentTimeMillis(),
                isActive = !session.stage.isTerminal,
                serializedConfigJson = configJson
            )
        )
    }

    suspend fun getInterruptedExportSession(): Pair<ExportSessionEntity, ExportConfig?>? {
        val entity = exportSessionDao.getInterruptedSession() ?: return null
        val config = runCatching {
            json.decodeFromString(ExportConfig.serializer(), entity.serializedConfigJson)
        }.getOrNull()
        return entity to config
    }

    suspend fun dismissInterruptedSession(sessionId: String, deleteTempFile: Boolean = false) {
        val interrupted = exportSessionDao.getInterruptedSession()
        if (deleteTempFile && interrupted?.sessionId == sessionId) {
            interrupted.tempFilePath?.let { path ->
                runCatching { File(path).delete() }
            }
        }
        exportSessionDao.markSessionInactive(sessionId)
    }

    suspend fun recordExportedVideo(video: ExportedVideoEntity) {
        exportedVideoDao.insertExportedVideo(video)
    }

    suspend fun renameExportedVideoRecord(id: String, newFileName: String) {
        exportedVideoDao.renameExportedVideo(id, newFileName)
    }

    suspend fun deleteExportedVideoRecord(id: String) {
        exportedVideoDao.deleteExportedVideoById(id)
    }

    fun exportProjectSnapshotJson(project: DocumentaryProjectData): String {
        return json.encodeToString(DocumentaryProjectData.serializer(), project)
    }

    private fun deserializeProject(entity: ProjectEntity): DocumentaryProjectData? {
        return runCatching {
            val decoded = json.decodeFromString(DocumentaryProjectData.serializer(), entity.serializedJson)
            migrateSchemaIfNeeded(decoded)
        }.getOrNull()
    }

    private fun migrateSchemaIfNeeded(project: DocumentaryProjectData): DocumentaryProjectData {
        // Versioned project data model migration hook for future schema versions
        return if (project.schemaVersion < DocumentaryProjectData.CURRENT_SCHEMA_VERSION) {
            project.copy(schemaVersion = DocumentaryProjectData.CURRENT_SCHEMA_VERSION)
        } else {
            project
        }
    }
}
