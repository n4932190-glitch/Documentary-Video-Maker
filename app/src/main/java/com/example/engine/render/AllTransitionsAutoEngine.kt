package com.example.engine.render

import com.example.data.model.TimelineClip
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class TransitionEffect(val shaderId: Int, val label: String) {
    CROSS_DISSOLVE(1, "Cross Dissolve"),
    FADE_TO_BLACK(2, "Fade to Black"),
    FADE_TO_WHITE(3, "Fade to White"),
    FLASH(4, "Flash"),
    SLIDE_LEFT(5, "Slide Left"),
    SLIDE_RIGHT(6, "Slide Right"),
    SLIDE_UP(7, "Slide Up"),
    SLIDE_DOWN(8, "Slide Down"),
    LINEAR_WIPE(9, "Linear Wipe"),
    CIRCLE_WIPE(10, "Circle Wipe"),
    DIAGONAL_WIPE(11, "Diagonal Wipe"),
    CLOCK_WIPE(12, "Clock Wipe"),
    ZOOM_IN_TRANSITION(13, "Zoom In Transition"),
    ZOOM_OUT_TRANSITION(14, "Zoom Out Transition"),
    ZOOM_BLUR(15, "Zoom Blur"),
    ZOOM_THROUGH(16, "Zoom Through"),
    WHIP_PAN(17, "Whip Pan"),
    SPIN(18, "Spin"),
    CUBE(19, "Cube"),
    PUSH(20, "Push"),
    MOTION_BLUR(21, "Motion Blur"),
    GAUSSIAN_BLUR(22, "Gaussian Blur"),
    FOCUS_BLUR(23, "Focus Blur"),
    GLITCH(24, "Glitch"),
    PIXELATE(25, "Pixelate"),
    SPLIT(26, "Split"),
    MASK_REVEAL(27, "Mask Reveal"),
    SHATTER(28, "Shatter"),
    MOSAIC(29, "Mosaic"),
    FILM_DISSOLVE(30, "Film Dissolve"),
    FILM_BURN(31, "Film Burn"),
    LIGHT_LEAK(32, "Light Leak")
}

/**
 * All Transitions Auto Engine.
 *
 * Uses a Shuffle Bag over all 32 TransitionEffect entries so:
 * - No two consecutive boundaries ever share the same transition (even across cycle boundaries).
 * - All 32 transitions are exhausted before starting a newly shuffled cycle when enough boundaries exist.
 * - Fewer than 32 boundaries consume distinct transitions without inventing extra boundaries.
 * - Transition duration defaults to 0.5 seconds (500 ms), configurable 0.1s..1.0s in 0.1s steps.
 */
object AllTransitionsAutoEngine {

    const val MIN_DURATION_MS: Int = 100
    const val MAX_DURATION_MS: Int = 1000
    const val STEP_DURATION_MS: Int = 100
    const val DEFAULT_DURATION_MS: Int = 500

    fun clampAndSnapDurationMs(rawMs: Int): Int {
        val clamped = rawMs.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        val snapped = ((clamped + STEP_DURATION_MS / 2) / STEP_DURATION_MS) * STEP_DURATION_MS
        return snapped.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
    }

    fun formatDurationSeconds(durationMs: Int): String {
        val safe = clampAndSnapDurationMs(durationMs)
        return String.format(java.util.Locale.US, "%.1f seconds", safe / 1000f)
    }

    /**
     * Generates a Shuffle Bag sequence of transitions for [boundaryCount] image boundaries.
     */
    fun assignTransitions(
        boundaryCount: Int,
        random: Random = Random.Default
    ): List<TransitionEffect> {
        if (boundaryCount <= 0) return emptyList()
        val allEffects = TransitionEffect.entries
        val result = ArrayList<TransitionEffect>(boundaryCount)
        val bag = ArrayList<TransitionEffect>(allEffects.size)
        var lastAssigned: TransitionEffect? = null

        for (i in 0 until boundaryCount) {
            if (bag.isEmpty()) {
                bag.addAll(allEffects)
                bag.shuffle(random)
                if (lastAssigned != null && bag.size > 1 && bag[0] == lastAssigned) {
                    val swapIdx = 1 + random.nextInt(bag.size - 1)
                    val tmp = bag[0]
                    bag[0] = bag[swapIdx]
                    bag[swapIdx] = tmp
                }
            }
            val next = bag.removeAt(0)
            result.add(next)
            lastAssigned = next
        }
        return result
    }

    /**
     * Ensures clips have valid persisted boundary transitions.
     * - Clip 0 (start of project) has transitionEffect = null.
     * - Clips 1..N-1 represent boundaries 0..N-2.
     * - When [preserveExisting] is true, existing non-null non-repeating transitions are preserved;
     *   any missing or consecutive-duplicate boundary gets drawn from a shuffle bag avoiding neighbors.
     */
    fun syncTransitionsForClips(
        clips: List<TimelineClip>,
        preserveExisting: Boolean = true,
        random: Random = Random.Default
    ): List<TimelineClip> {
        if (clips.isEmpty()) return clips
        if (clips.size == 1) return listOf(clips[0].copy(transitionEffect = null))

        val boundaryCount = clips.size - 1
        if (!preserveExisting) {
            val generated = assignTransitions(boundaryCount, random)
            return clips.mapIndexed { idx, clip ->
                if (idx == 0) clip.copy(transitionEffect = null)
                else clip.copy(transitionEffect = generated[idx - 1])
            }
        }

        // Preserve valid existing boundary transitions while keeping Shuffle Bag invariants for any newly added/duplicated clips
        val allEffects = TransitionEffect.entries
        val usedInCurrentCycle = mutableSetOf<TransitionEffect>()
        val result = MutableList<TimelineClip?>(clips.size) { null }
        result[0] = clips[0].copy(transitionEffect = null)

        var lastAssigned: TransitionEffect? = null
        val bag = ArrayList<TransitionEffect>()

        for (i in 1 until clips.size) {
            val existing = clips[i].transitionEffect
            val validExisting = existing != null && existing != lastAssigned
            if (validExisting && existing != null) {
                result[i] = clips[i]
                lastAssigned = existing
                usedInCurrentCycle.add(existing)
                bag.remove(existing)
                if (usedInCurrentCycle.size >= allEffects.size) {
                    usedInCurrentCycle.clear()
                }
            } else {
                if (bag.isEmpty()) {
                    val remaining = allEffects.filter { it !in usedInCurrentCycle }
                    val pool = if (remaining.isNotEmpty()) remaining else allEffects
                    bag.addAll(pool)
                    bag.shuffle(random)
                    if (lastAssigned != null && bag.size > 1 && bag[0] == lastAssigned) {
                        val swapIdx = 1 + random.nextInt(bag.size - 1)
                        val tmp = bag[0]
                        bag[0] = bag[swapIdx]
                        bag[swapIdx] = tmp
                    }
                }
                val chosen = if (bag.firstOrNull() == lastAssigned && bag.size > 1) {
                    bag.removeAt(1)
                } else if (bag.isNotEmpty()) {
                    bag.removeAt(0)
                } else {
                    allEffects.first { it != lastAssigned }
                }
                result[i] = clips[i].copy(transitionEffect = chosen)
                lastAssigned = chosen
                usedInCurrentCycle.add(chosen)
                if (usedInCurrentCycle.size >= allEffects.size) {
                    usedInCurrentCycle.clear()
                }
            }
        }

        return result.filterNotNull()
    }
}
