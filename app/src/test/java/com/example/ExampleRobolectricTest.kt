package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.DocuMakerDatabase
import com.example.data.db.ExportedVideoEntity
import com.example.data.model.AspectRatioOption
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.VideoResolution
import com.example.data.repo.ProjectRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Documentary Video Maker", appName)
    }

    @Test
    fun `deleting project preserves exported videos in Room`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DocuMakerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ProjectRepository(db.projectDao(), db.exportSessionDao(), db.exportedVideoDao())

        val project = DocumentaryProjectData(
            id = "proj_1",
            name = "History Doc",
            aspectRatio = AspectRatioOption.RATIO_16_9,
            resolution = VideoResolution.FHD_1080P
        )
        repo.saveProject(project)
        repo.recordExportedVideo(
            ExportedVideoEntity(
                id = "vid_1",
                projectId = "proj_1",
                fileName = "History_Doc_Final.mp4",
                mediaStoreUriString = "content://media/external/video/media/99",
                width = 1920,
                height = 1080,
                fps = 30,
                codec = "H.264 (AVC)",
                durationMs = 12_000L,
                fileSizeBytes = 5_000_000L,
                exportedAtMs = System.currentTimeMillis(),
                hasAudio = true
            )
        )

        repo.deleteProject("proj_1")
        assertNull(repo.getProject("proj_1"))

        val exportedList = repo.allExportedVideosFlow.first()
        assertEquals(1, exportedList.size)
        assertEquals("History_Doc_Final.mp4", exportedList.first().fileName)

        db.close()
    }
}
