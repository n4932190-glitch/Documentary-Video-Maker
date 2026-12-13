package com.example.engine.render

import kotlin.math.PI
import kotlin.math.cos

enum class ZoomDirection(val label: String) {
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out")
}

enum class ZoomFocusPosition(
    val label: String,
    val focusX: Float,
    val focusY: Float
) {
    CENTRE("Centre", 0.5f, 0.5f),
    LEFT_CENTRE("Left Centre", 0.0f, 0.5f),
    RIGHT_CENTRE("Right Centre", 1.0f, 0.5f),
    UPPER_CENTRE("Upper Centre", 0.5f, 0.0f),
    UPPER_LEFT("Upper Left", 0.0f, 0.0f),
    UPPER_RIGHT("Upper Right", 1.0f, 0.0f),
    LOWER_LEFT("Lower Left", 0.0f, 1.0f),
    LOWER_RIGHT("Lower Right", 1.0f, 1.0f)
}

data class ZoomStepSpec(
    val patternStepOneBased: Int,
    val direction: ZoomDirection,
    val focusPosition: ZoomFocusPosition
) {
    val startScale: Float
        get() = when (direction) {
            ZoomDirection.ZOOM_IN -> AutomaticSmartCameraZoomEngine.MIN_SCALE
            ZoomDirection.ZOOM_OUT -> AutomaticSmartCameraZoomEngine.MAX_SCALE
        }

    val endScale: Float
        get() = when (direction) {
            ZoomDirection.ZOOM_IN -> AutomaticSmartCameraZoomEngine.MAX_SCALE
            ZoomDirection.ZOOM_OUT -> AutomaticSmartCameraZoomEngine.MIN_SCALE
        }
}

/**
 * Automatic Smart Camera Zoom Engine.
 *
 * Applies a deterministic 16-image repeating zoom and focus-anchor sequence
 * strictly driven by actual image order in the project.
 * Zoom scale moves smoothly between 1.00x and 1.25x (80% frame visible at 1.25x)
 * while anchoring on the target focus position without exposing black borders.
 */
object AutomaticSmartCameraZoomEngine {

    const val MIN_SCALE: Float = 1.00f
    const val MAX_SCALE: Float = 1.25f

    val PATTERN_16: List<ZoomStepSpec> = listOf(
        ZoomStepSpec(1, ZoomDirection.ZOOM_IN, ZoomFocusPosition.CENTRE),
        ZoomStepSpec(2, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.CENTRE),
        ZoomStepSpec(3, ZoomDirection.ZOOM_IN, ZoomFocusPosition.LEFT_CENTRE),
        ZoomStepSpec(4, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.LEFT_CENTRE),
        ZoomStepSpec(5, ZoomDirection.ZOOM_IN, ZoomFocusPosition.RIGHT_CENTRE),
        ZoomStepSpec(6, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.RIGHT_CENTRE),
        ZoomStepSpec(7, ZoomDirection.ZOOM_IN, ZoomFocusPosition.UPPER_CENTRE),
        ZoomStepSpec(8, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.UPPER_CENTRE),
        ZoomStepSpec(9, ZoomDirection.ZOOM_IN, ZoomFocusPosition.UPPER_LEFT),
        ZoomStepSpec(10, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.UPPER_LEFT),
        ZoomStepSpec(11, ZoomDirection.ZOOM_IN, ZoomFocusPosition.UPPER_RIGHT),
        ZoomStepSpec(12, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.UPPER_RIGHT),
        ZoomStepSpec(13, ZoomDirection.ZOOM_IN, ZoomFocusPosition.LOWER_LEFT),
        ZoomStepSpec(14, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.LOWER_LEFT),
        ZoomStepSpec(15, ZoomDirection.ZOOM_IN, ZoomFocusPosition.LOWER_RIGHT),
        ZoomStepSpec(16, ZoomDirection.ZOOM_OUT, ZoomFocusPosition.LOWER_RIGHT)
    )

    fun specForImageOrderZeroBased(imageOrderIndex: Int): ZoomStepSpec {
        val safeIdx = if (imageOrderIndex < 0) 0 else imageOrderIndex
        return PATTERN_16[safeIdx % PATTERN_16.size]
    }

    fun evaluateForImageOrder(imageOrderIndex: Int, rawProgress: Float): EvaluatedZoom {
        val spec = specForImageOrderZeroBased(imageOrderIndex)
        val clamped = rawProgress.coerceIn(0f, 1f)
        val eased = 0.5f * (1f - cos(clamped * PI.toFloat()))
        val scale = (spec.startScale + (spec.endScale - spec.startScale) * eased)
            .coerceIn(MIN_SCALE, MAX_SCALE)
        return EvaluatedZoom(
            scale = scale,
            focusX = spec.focusPosition.focusX,
            focusY = spec.focusPosition.focusY
        )
    }

    /**
     * Maps normalized viewport UV [0..1]^2 into zoomed viewport UV [0..1]^2
     * anchored at (focusX, focusY) with scale in [1.00, 1.25].
     * Mathematically guaranteed to remain strictly within [0.0, 1.0]^2, preventing
     * any exposed black borders or out-of-bounds sampling when paired with aspect fit/fill.
     */
    fun mapViewportUv(uvX: Float, uvY: Float, zoom: EvaluatedZoom): Pair<Float, Float> {
        val sc = zoom.scale.coerceAtLeast(MIN_SCALE)
        val fx = zoom.focusX.coerceIn(0f, 1f)
        val fy = zoom.focusY.coerceIn(0f, 1f)
        val zx = ((uvX - fx) / sc + fx).coerceIn(0f, 1f)
        val zy = ((uvY - fy) / sc + fy).coerceIn(0f, 1f)
        return zx to zy
    }
}
