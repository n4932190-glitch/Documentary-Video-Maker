package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    fun observeProjectById(projectId: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectById(projectId: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)
}

@Dao
interface ExportSessionDao {
    @Query("SELECT * FROM export_sessions ORDER BY updatedAtMs DESC LIMIT 1")
    fun observeLatestSession(): Flow<ExportSessionEntity?>

    @Query("SELECT * FROM export_sessions WHERE isActive = 1 ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun getInterruptedSession(): ExportSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ExportSessionEntity)

    @Query("UPDATE export_sessions SET isActive = 0 WHERE sessionId = :sessionId")
    suspend fun markSessionInactive(sessionId: String)

    @Query("UPDATE export_sessions SET isActive = 0 WHERE isActive = 1")
    suspend fun clearActiveFlags()
}

@Dao
interface ExportedVideoDao {
    @Query("SELECT * FROM exported_videos ORDER BY exportedAtMs DESC")
    fun observeAllExportedVideos(): Flow<List<ExportedVideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExportedVideo(video: ExportedVideoEntity)

    @Query("UPDATE exported_videos SET fileName = :newFileName WHERE id = :id")
    suspend fun renameExportedVideo(id: String, newFileName: String)

    @Query("DELETE FROM exported_videos WHERE id = :id")
    suspend fun deleteExportedVideoById(id: String)
}
