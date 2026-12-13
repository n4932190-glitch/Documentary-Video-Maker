package com.example

import com.example.data.model.AspectRatioOption
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ProjectImageItem
import com.example.data.model.TimelineClip
import com.example.engine.render.AllTransitionsAutoEngine
import com.example.engine.render.AutomaticSmartCameraZoomEngine
import com.example.engine.render.EvaluatedZoom
import com.example.engine.render.RenderMath
import com.example.engine.render.TransitionEffect
import com.example.engine.render.ZoomDirection
import com.example.engine.render.ZoomFocusPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CameraZoomAndTransitionEngineTest {

    @Test
    fun `16 image repeating zoom pattern matches specification exactly and wraps from image 17`() {
        val expected = listOf(
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.CENTRE,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.CENTRE,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.LEFT_CENTRE,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.LEFT_CENTRE,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.RIGHT_CENTRE,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.RIGHT_CENTRE,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.UPPER_CENTRE,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.UPPER_CENTRE,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.UPPER_LEFT,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.UPPER_LEFT,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.UPPER_RIGHT,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.UPPER_RIGHT,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.LOWER_LEFT,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.LOWER_LEFT,
            ZoomDirection.ZOOM_IN to ZoomFocusPosition.LOWER_RIGHT,
            ZoomDirection.ZOOM_OUT to ZoomFocusPosition.LOWER_RIGHT
        )

        for (i in 0 until 16) {
            val spec = AutomaticSmartCameraZoomEngine.specForImageOrderZeroBased(i)
            assertEquals("Step ${i + 1} direction", expected[i].first, spec.direction)
            assertEquals("Step ${i + 1} focus", expected[i].second, spec.focusPosition)
            assertEquals(i + 1, spec.patternStepOneBased)
        }

        // Image 17..32 wrap cleanly
        for (i in 16 until 32) {
            val wrapped = AutomaticSmartCameraZoomEngine.specForImageOrderZeroBased(i)
            val base = AutomaticSmartCameraZoomEngine.specForImageOrderZeroBased(i - 16)
            assertEquals(base.direction, wrapped.direction)
            assertEquals(base.focusPosition, wrapped.focusPosition)
        }
    }

    @Test
    fun `zoom in and zoom out scales move smoothly between 1_00x and 1_25x with zero border exposure`() {
        val zoomInStart = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(0, 0f)
        val zoomInMid = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(0, 0.5f)
        val zoomInEnd = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(0, 1f)
        assertEquals(1.00f, zoomInStart.scale, 0.0001f)
        assertEquals(1.125f, zoomInMid.scale, 0.001f)
        assertEquals(1.25f, zoomInEnd.scale, 0.0001f)

        val zoomOutStart = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(1, 0f)
        val zoomOutEnd = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(1, 1f)
        assertEquals(1.25f, zoomOutStart.scale, 0.0001f)
        assertEquals(1.00f, zoomOutEnd.scale, 0.0001f)

        // All 8 focus positions across full scale range remain strictly within [0,1]^2 UV bounds
        for (focus in ZoomFocusPosition.entries) {
            for (scale in listOf(1.00f, 1.125f, 1.25f)) {
                val zoom = EvaluatedZoom(scale, focus.focusX, focus.focusY)
                for (u in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                    for (v in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                        val (zx, zy) = AutomaticSmartCameraZoomEngine.mapViewportUv(u, v, zoom)
                        assertTrue("zx >= 0 for $focus at $scale", zx in 0f..1f)
                        assertTrue("zy >= 0 for $focus at $scale", zy in 0f..1f)
                    }
                }
            }
        }
    }

    @Test
    fun `zoom sequence follows actual project image order regardless of filenames`() {
        val images = listOf(
            ProjectImageItem(id = "a", imageNumber = 1, uriString = "c://1", displayName = "16_Zebra.png"),
            ProjectImageItem(id = "b", imageNumber = 2, uriString = "c://2", displayName = "01_Alpha.png")
        )
        val clips = listOf(
            TimelineClip(id = "c1", imageId = "a", imageNumber = 1, startUs = 0L, endUs = 4_000_000L),
            TimelineClip(id = "c2", imageId = "b", imageNumber = 2, startUs = 4_000_000L, endUs = 8_000_000L)
        )
        val project = DocumentaryProjectData(name = "Order", images = images, clips = clips)

        val frameFirst = RenderMath.evaluateFrame(project, 0L)
        assertEquals(ZoomFocusPosition.CENTRE.focusX, frameFirst.primaryZoom.focusX, 0.001f)
        assertEquals(1.00f, frameFirst.primaryZoom.scale, 0.001f)

        // Reordered: b is now index 0, a is now index 1 (Zoom Out Centre)
        val reorderedProject = project.copy(images = listOf(images[1], images[0]))
        val frameAfterReorder = RenderMath.evaluateFrame(reorderedProject, 50_000L)
        assertEquals(1.25f, frameAfterReorder.primaryZoom.scale, 0.01f)
    }

    @Test
    fun `all 32 transitions exist and shuffle bag exhausts all 32 without consecutive duplicates`() {
        assertEquals(32, TransitionEffect.entries.size)
        assertEquals(32, TransitionEffect.entries.map { it.shaderId }.toSet().size)

        // 64 boundaries -> 2 full 32-item cycles
        val seq = AllTransitionsAutoEngine.assignTransitions(64, Random(2026L))
        assertEquals(64, seq.size)

        // First 32 cover all 32 unique transitions; second 32 also cover all 32 unique transitions
        assertEquals(32, seq.subList(0, 32).toSet().size)
        assertEquals(32, seq.subList(32, 64).toSet().size)

        // Zero consecutive repeats even across boundary 31 -> 32
        for (i in 1 until seq.size) {
            assertNotEquals("Consecutive repeat at boundary $i", seq[i - 1], seq[i])
        }

        // Fewer than 32 boundaries -> distinct transitions, exact count
        val smallSeq = AllTransitionsAutoEngine.assignTransitions(10, Random(99L))
        assertEquals(10, smallSeq.size)
        assertEquals(10, smallSeq.toSet().size)

        // Zero boundaries -> empty
        assertTrue(AllTransitionsAutoEngine.assignTransitions(0).isEmpty())
    }

    @Test
    fun `auto transition off disables transitions while preserving duration and total timeline length`() {
        val images = (1..3).map {
            ProjectImageItem(id = "i$it", imageNumber = it, uriString = "c://$it", displayName = "$it.png")
        }
        val clips = AllTransitionsAutoEngine.syncTransitionsForClips(
            listOf(
                TimelineClip(id = "c1", imageId = "i1", imageNumber = 1, startUs = 0L, endUs = 4_000_000L),
                TimelineClip(id = "c2", imageId = "i2", imageNumber = 2, startUs = 4_000_000L, endUs = 8_000_000L),
                TimelineClip(id = "c3", imageId = "i3", imageNumber = 3, startUs = 8_000_000L, endUs = 12_000_000L)
            ),
            preserveExisting = false,
            random = Random(7L)
        )

        val projOn = DocumentaryProjectData(
            name = "Test",
            aspectRatio = AspectRatioOption.RATIO_16_9,
            autoTransitionEnabled = true,
            transitionDurationMs = 500,
            images = images,
            clips = clips
        )
        assertEquals(500, projOn.transitionDurationMs)
        assertEquals(12_000_000L, projOn.totalDurationUs)

        // During transition boundary (4.25s = 250ms into clip 2 of 500ms transition)
        val stateOn = RenderMath.evaluateFrame(projOn, 4_250_000L)
        assertNotNull(stateOn.transitionEffect)
        assertNotNull(stateOn.outgoingClip)
        assertTrue(stateOn.transitionProgress in 0.05f..0.95f)

        // Turn OFF and change duration to 800ms -> transitions must stay OFF and total duration unchanged
        val projOff = projOn.copy(
            autoTransitionEnabled = false,
            transitionDurationMs = AllTransitionsAutoEngine.clampAndSnapDurationMs(800)
        )
        val stateOff = RenderMath.evaluateFrame(projOff, 4_250_000L)
        assertNull(stateOff.transitionEffect)
        assertNull(stateOff.outgoingClip)
        assertEquals(800, projOff.transitionDurationMs)
        assertEquals(12_000_000L, projOff.totalDurationUs)
    }

    @Test
    fun `transition duration bounds snap to 0_1s through 1_0s and clamp safely for short clips`() {
        assertEquals(500, AllTransitionsAutoEngine.DEFAULT_DURATION_MS)
        assertEquals(100, AllTransitionsAutoEngine.clampAndSnapDurationMs(10))
        assertEquals(1000, AllTransitionsAutoEngine.clampAndSnapDurationMs(2500))
        assertEquals(300, AllTransitionsAutoEngine.clampAndSnapDurationMs(280))
        assertEquals("0.5 seconds", AllTransitionsAutoEngine.formatDurationSeconds(500))

        // Short 600ms clips with 1000ms transition -> clamped to half clip (300ms) so no overlap artifacts
        val images = (1..2).map {
            ProjectImageItem(id = "i$it", imageNumber = it, uriString = "c://$it", displayName = "$it.png")
        }
        val clips = AllTransitionsAutoEngine.syncTransitionsForClips(
            listOf(
                TimelineClip(id = "c1", imageId = "i1", imageNumber = 1, startUs = 0L, endUs = 600_000L),
                TimelineClip(id = "c2", imageId = "i2", imageNumber = 2, startUs = 600_000L, endUs = 1_200_000L)
            )
        )
        val shortProj = DocumentaryProjectData(
            name = "Short",
            autoTransitionEnabled = true,
            transitionDurationMs = 1000,
            images = images,
            clips = clips
        )
        // 150ms into clip 2 -> active transition (within 300ms clamped window)
        assertNotNull(RenderMath.evaluateFrame(shortProj, 750_000L).transitionEffect)
        // 400ms into clip 2 -> transition complete
        assertNull(RenderMath.evaluateFrame(shortProj, 1_000_000L).transitionEffect)
    }
}
