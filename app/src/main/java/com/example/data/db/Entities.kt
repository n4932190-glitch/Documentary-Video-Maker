package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val status: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val durationUs: Long,
    val imageCount: Int,
    val thumbnailUri: String?,
    val schemaVersion: Int,
    val serializedJson: String
)

@Entity(tableName = "export_sessions")
data class ExportSessionEntity(
    @PrimaryKey val sessionId: String,
    val projectId: String,
    val projectName: String,
    val stage: String,
    val progressPercent: Int,
    val tempFilePath: String?,
    val publishedUriString: String?,
    val errorMessage: String?,
    val startedAtMs: Long,
    val updatedAtMs: Long,
    val isActive: Boolean,
    val serializedConfigJson: String
)

@Entity(tableName = "exported_videos")
data class ExportedVideoEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val fileName: String,
    val mediaStoreUriString: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val codec: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val exportedAtMs: Long,
    val hasAudio: Boolean
)
