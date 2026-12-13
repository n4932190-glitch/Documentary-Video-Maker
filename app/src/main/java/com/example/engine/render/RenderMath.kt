package com.example.engine.render

import com.example.data.model.AudioClip
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.EasingType
import com.example.data.model.TextAnimationType
import com.example.data.model.TextOverlayItem
import com.example.data.model.TimelineClip
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

data class EvaluatedZoom(
    val scale: Float,
    val focusX: Float, // 0..1 normalized
    val focusY: Float  // 0..1 normalized
)

data class EvaluatedFrameState(
    val timeUs: Long,
    val primaryClip: TimelineClip?,
    val primaryZoom: EvaluatedZoom,
    val outgoingClip: TimelineClip? = null,
    val outgoingZoom: EvaluatedZoom? = null,
    val transitionEffect: TransitionEffect? = null,
    val transitionProgress: Float = 1f, // 0f = start of transition (outgoing), 1f = fully primary
    val activeTextOverlays: List<EvaluatedTextOverlay> = emptyList()
)

data class EvaluatedTextOverlay(
    val item: TextOverlayItem,
    val alpha: Float,
    val offsetYFraction: Float,
    val scale: Float
)

object RenderMath {

    fun evaluateFrame(project: DocumentaryProjectData, timeUs: Long): EvaluatedFrameState {
        val sortedClips = project.clips.sortedBy { it.startUs }
        if (sortedClips.isEmpty()) {
            return EvaluatedFrameState(
                timeUs = timeUs,
                primaryClip = null,
                primaryZoom = EvaluatedZoom(1f, 0.5f, 0.5f)
            )
        }

        val clampedTime = timeUs.coerceIn(0L, project.totalDurationUs.coerceAtLeast(1L))
        val activeIndex = sortedClips.indexOfFirst { clampedTime >= it.startUs && clampedTime < it.endUs }
            .let { idx -> if (idx >= 0) idx else sortedClips.lastIndex }

        val imageOrderById = project.images.mapIndexed { idx, item -> item.id to idx }.toMap()

        fun imageOrderFor(clip: TimelineClip): Int {
            return imageOrderById[clip.imageId] ?: (clip.imageNumber - 1).coerceAtLeast(0)
        }

        val primary = sortedClips[activeIndex]
        val clipDuration = primary.durationUs.coerceAtLeast(1L)
        val clipElapsed = (clampedTime - primary.startUs).coerceIn(0L, clipDuration)
        val clipProgress = (clipElapsed.toFloat() / clipDuration.toFloat()).coerceIn(0f, 1f)
        val primaryZoom = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(
            imageOrderIndex = imageOrderFor(primary),
            rawProgress = clipProgress
        )

        var outgoingClip: TimelineClip? = null
        var outgoingZoom: EvaluatedZoom? = null
        var activeTransition: TransitionEffect? = null
        var transitionProgress = 1f

        if (project.autoTransitionEnabled && project.trackState.transitionsVisible && activeIndex > 0) {
            val prev = sortedClips[activeIndex - 1]
            val effect = primary.transitionEffect
            if (effect != null) {
                val safeDurationMs = AllTransitionsAutoEngine.clampAndSnapDurationMs(project.transitionDurationMs)
                val requestedTransUs = safeDurationMs * 1_000L
                val maxAllowedUs = min(clipDuration / 2L, prev.durationUs.coerceAtLeast(1L) / 2L)
                val effectiveTransUs = requestedTransUs.coerceAtMost(maxAllowedUs).coerceAtLeast(0L)

                if (effectiveTransUs > 0L && clipElapsed < effectiveTransUs) {
                    val t = (clipElapsed.toFloat() / effectiveTransUs.toFloat()).coerceIn(0f, 1f)
                    activeTransition = effect
                    transitionProgress = ease(EasingType.EASE_IN_OUT, t)
                    outgoingClip = prev
                    outgoingZoom = AutomaticSmartCameraZoomEngine.evaluateForImageOrder(
                        imageOrderIndex = imageOrderFor(prev),
                        rawProgress = 1f
                    )
                }
            }
        }

        val activeTexts = if (project.trackState.textVisible) {
            project.textOverlays.mapNotNull { overlay ->
                if (clampedTime in overlay.startUs..overlay.endUs) {
                    evaluateTextOverlay(overlay, clampedTime)
                } else null
            }
        } else {
            emptyList()
        }

        return EvaluatedFrameState(
            timeUs = clampedTime,
            primaryClip = primary,
            primaryZoom = primaryZoom,
            outgoingClip = outgoingClip,
            outgoingZoom = outgoingZoom,
            transitionEffect = activeTransition,
            transitionProgress = transitionProgress,
            activeTextOverlays = activeTexts
        )
    }

    fun evaluateTextOverlay(item: TextOverlayItem, timeUs: Long): EvaluatedTextOverlay {
        val dur = (item.endUs - item.startUs).coerceAtLeast(1L)
        val elapsed = (timeUs - item.startUs).coerceIn(0L, dur)
        val animWindowUs = min(400_000L, dur / 3L).coerceAtLeast(1L)

        val enter = (elapsed.toFloat() / animWindowUs.toFloat()).coerceIn(0f, 1f)
        val exit = ((dur - elapsed).toFloat() / animWindowUs.toFloat()).coerceIn(0f, 1f)
        val envelope = min(enter, exit)

        return when (item.animationType) {
            TextAnimationType.NONE -> EvaluatedTextOverlay(item, alpha = 1f, offsetYFraction = 0f, scale = 1f)
            TextAnimationType.FADE -> EvaluatedTextOverlay(item, alpha = envelope, offsetYFraction = 0f, scale = 1f)
            TextAnimationType.SLIDE_UP -> EvaluatedTextOverlay(
                item = item,
                alpha = envelope,
                offsetYFraction = (1f - ease(EasingType.EASE_OUT, enter)) * 0.06f,
                scale = 1f
            )
            TextAnimationType.SCALE -> EvaluatedTextOverlay(
                item = item,
                alpha = envelope,
                offsetYFraction = 0f,
                scale = 0.88f + 0.12f * ease(EasingType.EASE_OUT, enter)
            )
        }
    }

    fun evaluateAudioGainAtTimelineMs(clip: AudioClip, timelineMs: Long): Float {
        if (clip.muted || !clip.isAvailable) return 0f
        val clipEndOnTimeline = clip.timelineOffsetMs + clip.effectiveDurationMs
        if (timelineMs < clip.timelineOffsetMs || timelineMs > clipEndOnTimeline) return 0f

        val localMs = (timelineMs - clip.timelineOffsetMs).coerceAtLeast(0L)
        val effectiveDur = clip.effectiveDurationMs.coerceAtLeast(1L)

        var envelope = 1f
        if (clip.fadeInMs > 0 && localMs < clip.fadeInMs) {
            envelope = (localMs.toFloat() / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
        }
        val remaining = effectiveDur - localMs
        if (clip.fadeOutMs > 0 && remaining < clip.fadeOutMs) {
            val outEnv = (remaining.toFloat() / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
            envelope = min(envelope, outEnv)
        }
        return (clip.volume * envelope).coerceIn(0f, 2f)
    }

    fun ease(type: EasingType, t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (type) {
            EasingType.LINEAR -> x
            EasingType.EASE_IN -> x * x
            EasingType.EASE_OUT -> 1f - (1f - x) * (1f - x)
            EasingType.EASE_IN_OUT -> (0.5f * (1f - cos(x * PI.toFloat())))
        }
    }
}
