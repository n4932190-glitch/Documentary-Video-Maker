package com.example

import android.app.Application
import com.example.data.db.DocuMakerDatabase
import com.example.data.prefs.AppPreferences
import com.example.data.repo.ProjectRepository
import com.example.engine.media.MediaAssetManager

class DocuMakerApplication : Application() {

    lateinit var database: DocuMakerDatabase
        private set

    lateinit var repository: ProjectRepository
        private set

    lateinit var preferences: AppPreferences
        private set

    lateinit var mediaAssetManager: MediaAssetManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = DocuMakerDatabase.getInstance(this)
        repository = ProjectRepository(
            projectDao = database.projectDao(),
            exportSessionDao = database.exportSessionDao(),
            exportedVideoDao = database.exportedVideoDao()
        )
        preferences = AppPreferences(this)
        mediaAssetManager = MediaAssetManager(this)
    }
}
