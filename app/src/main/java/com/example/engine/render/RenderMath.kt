package com.example.engine.render

import com.example.data.model.AudioClip
import com.example.data.model.AutoZoomMode
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.EasingType
import com.example.data.model.ManualZoomDirection
import com.example.data.model.TextAnimationType
import com.example.data.model.TextOverlayItem
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionConfig
import com.example.data.model.TransitionType
import com.example.data.model.ZoomConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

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
    val transition: TransitionConfig? = null,
    val transitionProgress: Float = 1f, // 0f = start of transition, 1f = fully primary
    val fadeBlackOverlayAlpha: Float = 0f,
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
            return EvaluatedFrameState(timeUs = timeUs, primaryClip = null, primaryZoom = EvaluatedZoom(1f, 0.5f, 0.5f))
        }

        val clampedTime = timeUs.coerceIn(0L, project.totalDurationUs.coerceAtLeast(1L))
        val activeIndex = sortedClips.indexOfFirst { clampedTime >= it.startUs && clampedTime < it.endUs }
            .let { idx -> if (idx >= 0) idx else sortedClips.lastIndex }

        val primary = sortedClips[activeIndex]
        val clipDuration = primary.durationUs.coerceAtLeast(1L)
        val clipElapsed = (clampedTime - primary.startUs).coerceIn(0L, clipDuration)
        val clipProgress = (clipElapsed.toFloat() / clipDuration.toFloat()).coerceIn(0f, 1f)
        val primaryZoom = evaluateZoom(primary.zoomConfig, clipProgress)

        var outgoingClip: TimelineClip? = null
        var outgoingZoom: EvaluatedZoom? = null
        var activeTransition: TransitionConfig? = null
        var transitionProgress = 1f
        var fadeBlackAlpha = 0f

        if (project.trackState.transitionsVisible && primary.transitionIn.enabled && primary.transitionIn.type != TransitionType.DIRECT_CUT) {
            val requestedTransUs = primary.transitionIn.durationMs * 1_000L
            val prev = if (activeIndex > 0) sortedClips[activeIndex - 1] else null
            val maxAllowedUs = if (prev != null) {
                min(clipDuration / 2L, prev.durationUs.coerceAtLeast(1L) / 2L)
            } else {
                clipDuration / 2L
            }
            val effectiveTransUs = requestedTransUs.coerceAtMost(maxAllowedUs).coerceAtLeast(0L)

            if (effectiveTransUs > 0L && clipElapsed < effectiveTransUs) {
                val t = (clipElapsed.toFloat() / effectiveTransUs.toFloat()).coerceIn(0f, 1f)
                activeTransition = primary.transitionIn
                transitionProgress = ease(EasingType.EASE_IN_OUT, t)
                if (primary.transitionIn.type == TransitionType.FADE_IN) {
                    fadeBlackAlpha = (1f - transitionProgress).coerceIn(0f, 1f)
                } else if (prev != null) {
                    outgoingClip = prev
                    outgoingZoom = evaluateZoom(prev.zoomConfig, 1f)
                }
            } else if (primary.transitionIn.type == TransitionType.FADE_OUT && effectiveTransUs > 0L) {
                val remaining = clipDuration - clipElapsed
                if (remaining < effectiveTransUs) {
                    val t = 1f - (remaining.toFloat() / effectiveTransUs.toFloat()).coerceIn(0f, 1f)
                    activeTransition = primary.transitionIn
                    fadeBlackAlpha = ease(EasingType.EASE_IN_OUT, t)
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
            transition = activeTransition,
            transitionProgress = transitionProgress,
            fadeBlackOverlayAlpha = fadeBlackAlpha,
            activeTextOverlays = activeTexts
        )
    }

    fun evaluateZoom(config: ZoomConfig, rawProgress: Float): EvaluatedZoom {
        val speedAdjusted = (rawProgress * config.speed).coerceIn(0f, 1f)
        val t = ease(config.easing, speedAdjusted)
        val delta = config.intensity.coerceIn(0f, 0.7f)

        if (config.manualOverride) {
            return when (config.manualDirection) {
                ManualZoomDirection.NONE -> EvaluatedZoom(1f, 0.5f, 0.5f)
                ManualZoomDirection.ZOOM_IN -> EvaluatedZoom(
                    scale = lerp(config.startScale, maxOf(config.endScale, 1f + delta), t),
                    focusX = lerp(config.startX, config.endX, t),
                    focusY = lerp(config.startY, config.endY, t)
                )
                ManualZoomDirection.ZOOM_OUT -> EvaluatedZoom(
                    scale = lerp(maxOf(config.startScale, 1f + delta), minOf(config.endScale, 1f), t),
                    focusX = lerp(config.startX, config.endX, t),
                    focusY = lerp(config.startY, config.endY, t)
                )
                ManualZoomDirection.PAN_LEFT -> EvaluatedZoom(
                    scale = maxOf(config.startScale, 1.15f + delta * 0.5f),
                    focusX = lerp(0.68f, 0.32f, t),
                    focusY = config.startY
                )
                ManualZoomDirection.PAN_RIGHT -> EvaluatedZoom(
                    scale = maxOf(config.startScale, 1.15f + delta * 0.5f),
                    focusX = lerp(0.32f, 0.68f, t),
                    focusY = config.startY
                )
                ManualZoomDirection.PAN_UP -> EvaluatedZoom(
                    scale = maxOf(config.startScale, 1.15f + delta * 0.5f),
                    focusX = config.startX,
                    focusY = lerp(0.68f, 0.32f, t)
                )
                ManualZoomDirection.PAN_DOWN -> EvaluatedZoom(
                    scale = maxOf(config.startScale, 1.15f + delta * 0.5f),
                    focusX = config.startX,
                    focusY = lerp(0.32f, 0.68f, t)
                )
                ManualZoomDirection.CUSTOM -> EvaluatedZoom(
                    scale = lerp(config.startScale, config.endScale, t),
                    focusX = lerp(config.startX, config.endX, t),
                    focusY = lerp(config.startY, config.endY, t)
                )
            }
        }

        return when (config.autoMode) {
            AutoZoomMode.NO_ZOOM -> EvaluatedZoom(1f, 0.5f, 0.5f)
            AutoZoomMode.AUTO_ZOOM_IN -> EvaluatedZoom(
                scale = lerp(1.0f, 1.0f + delta, t),
                focusX = 0.5f,
                focusY = 0.5f
            )
            AutoZoomMode.AUTO_ZOOM_OUT -> EvaluatedZoom(
                scale = lerp(1.0f + delta, 1.0f, t),
                focusX = 0.5f,
                focusY = 0.5f
            )
            AutoZoomMode.AUTO_PAN -> EvaluatedZoom(
                scale = 1.16f + delta * 0.4f,
                focusX = lerp(0.38f, 0.62f, t),
                focusY = lerp(0.46f, 0.54f, t)
            )
            AutoZoomMode.CENTER_FOCUS -> EvaluatedZoom(
                scale = lerp(1.04f, 1.04f + delta * 0.65f, t),
                focusX = 0.5f,
                focusY = 0.5f
            )
            AutoZoomMode.FACE_FOCUS -> {
                val fx = config.faceFocusX ?: 0.5f
                val fy = config.faceFocusY ?: 0.45f
                EvaluatedZoom(
                    scale = lerp(1.05f, 1.05f + delta, t),
                    focusX = lerp(0.5f, fx, t),
                    focusY = lerp(0.5f, fy, t)
                )
            }
        }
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

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
