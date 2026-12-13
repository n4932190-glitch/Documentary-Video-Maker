package com.example

import com.example.data.model.AudioClip
import com.example.data.model.AudioTrackType
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ProjectImageItem
import com.example.engine.export.Mp4VerifierAndPublisher
import com.example.engine.render.RenderMath
import com.example.engine.script.TimestampScriptEngine
import com.example.engine.script.ValidationIssueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimestampScriptEngineTest {

    private fun sampleImages(count: Int) = (1..count).map { num ->
        ProjectImageItem(
            id = "img_$num",
            imageNumber = num,
            uriString = "content://test/$num",
            displayName = "Image_$num.jpg",
            width = 1920,
            height = 1080
        )
    }

    @Test
    fun `valid script parses exact microsecond durations and matches images`() {
        val script = """
            00:00:00 - 00:00:05 | Image 1
            00:00:05 - 00:00:09 | Image 2
            00:00:09 - 00:00:14 | Image 3
        """.trimIndent()

        val result = TimestampScriptEngine.parseAndValidate(script, sampleImages(3))
        assertTrue(result.isValidForTimeline)
        assertEquals(0, result.errorCount)
        assertEquals(0, result.warningCount)
        assertEquals(3, result.entries.size)
        assertEquals(14_000_000L, result.totalDurationUs)
        assertEquals(4_000_000L, result.entries[1].durationUs)
    }

    @Test
    fun `validation catches missing image, overlap, gap, reversed time, zero duration, and invalid line`() {
        val script = """
            00:00:00 - 00:00:05 | Image 1
            00:00:04 - 00:00:08 | Image 9
            00:00:10 - 00:00:10 | Image 2
            00:00:15 - 00:00:12 | Image 1
            bad line without delimiter
            00:99:00 - 00:99:05 | Image 2
        """.trimIndent()

        val result = TimestampScriptEngine.parseAndValidate(script, sampleImages(3))
        assertFalse(result.isValidForTimeline)

        val types = result.issues.map { it.type }.toSet()
        assertTrue(ValidationIssueType.MISSING_IMAGE in types)
        assertTrue(ValidationIssueType.OVERLAPPING_TIMESTAMPS in types)
        assertTrue(ValidationIssueType.ZERO_DURATION in types)
        assertTrue(ValidationIssueType.END_BEFORE_START in types)
        assertTrue(ValidationIssueType.INVALID_LINE_FORMAT in types)
        assertTrue(ValidationIssueType.INVALID_TIMESTAMP in types)
        assertTrue(ValidationIssueType.UNREFERENCED_IMAGE in types)
    }

    @Test
    fun `shuffle bag clip generation preserves total project duration and persists transitions`() {
        val images = sampleImages(4)
        val script = """
            00:00:00 - 00:00:04 | Image 1
            00:00:04 - 00:00:08 | Image 2
            00:00:08 - 00:00:12 | Image 3
            00:00:12 - 00:00:16 | Image 4
        """.trimIndent()
        val parsed = TimestampScriptEngine.parseAndValidate(script, images)
        val clips = TimestampScriptEngine.buildClipsFromEntries(
            entries = parsed.entries,
            images = images,
            existingClips = emptyList()
        )
        assertEquals(4, clips.size)
        assertEquals(null, clips[0].transitionEffect)
        assertEquals(3, clips.drop(1).mapNotNull { it.transitionEffect }.toSet().size)

        val rebuilt = TimestampScriptEngine.buildClipsFromEntries(
            entries = parsed.entries,
            images = images,
            existingClips = clips
        )
        assertEquals(clips.map { it.transitionEffect }, rebuilt.map { it.transitionEffect })

        val proj = DocumentaryProjectData(name = "Test", images = images, clips = clips)
        assertEquals(16_000_000L, proj.totalDurationUs)
    }

    @Test
    fun `audio fade envelope computes accurately`() {
        val audio = AudioClip(
            trackType = AudioTrackType.VOICEOVER,
            uriString = "content://audio/1",
            displayName = "vo.mp3",
            durationMs = 10_000L,
            trimStartMs = 0L,
            trimEndMs = 10_000L,
            timelineOffsetMs = 2_000L,
            volume = 1.0f,
            fadeInMs = 1_000,
            fadeOutMs = 1_000
        )
        assertEquals(0f, RenderMath.evaluateAudioGainAtTimelineMs(audio, 1_500L), 0.01f)
        assertEquals(0.5f, RenderMath.evaluateAudioGainAtTimelineMs(audio, 2_500L), 0.02f)
        assertEquals(1.0f, RenderMath.evaluateAudioGainAtTimelineMs(audio, 5_000L), 0.01f)
        assertEquals(0.5f, RenderMath.evaluateAudioGainAtTimelineMs(audio, 11_500L), 0.02f)
    }

    @Test
    fun `filename sanitization appends mp4 extension cleanly`() {
        assertEquals("Cadbury_Documentary_Final.mp4", Mp4VerifierAndPublisher.sanitizeMp4FileName("Cadbury Documentary Final"))
        assertEquals("Test_Video.mp4", Mp4VerifierAndPublisher.sanitizeMp4FileName("Test/Video.mp4"))
    }
}
