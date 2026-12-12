package com.example.engine.script

import com.example.data.model.AutoTransitionMode
import com.example.data.model.AutoZoomMode
import com.example.data.model.ProjectImageItem
import com.example.data.model.TimelineClip
import com.example.data.model.TimestampEntry
import com.example.data.model.TransitionConfig
import com.example.data.model.TransitionType
import com.example.data.model.ZoomConfig
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

enum class ValidationSeverity {
    ERROR,
    WARNING
}

enum class ValidationIssueType(val title: String) {
    EMPTY_SCRIPT("Missing Timestamp Entries"),
    INVALID_LINE_FORMAT("Invalid Line Format"),
    INVALID_TIMESTAMP("Invalid Timestamp"),
    END_BEFORE_START("End Time Earlier Than Start Time"),
    ZERO_DURATION("Zero-Duration Clip"),
    OVERLAPPING_TIMESTAMPS("Overlapping Timestamps"),
    UNEXPECTED_GAP("Unexpected Gap"),
    MISSING_IMAGE("Missing Image"),
    DUPLICATE_IMAGE_REFERENCE("Duplicate Image Reference"),
    UNREFERENCED_IMAGE("Image Not Referenced by Script")
}

data class ScriptValidationIssue(
    val type: ValidationIssueType,
    val severity: ValidationSeverity,
    val lineNumber: Int? = null,
    val imageNumber: Int? = null,
    val message: String
)

data class ScriptParseResult(
    val entries: List<TimestampEntry>,
    val issues: List<ScriptValidationIssue>,
    val totalDurationUs: Long
) {
    val errorCount: Int get() = issues.count { it.severity == ValidationSeverity.ERROR }
    val warningCount: Int get() = issues.count { it.severity == ValidationSeverity.WARNING }
    val isValidForTimeline: Boolean get() = entries.isNotEmpty() && errorCount == 0
}

object TimestampScriptEngine {

    private val lineRegex = Regex(
        """^\s*([0-9:.]+)\s*[-–—>]+\s*([0-9:.]+)\s*\|\s*(?:image|img|#)?\s*(\d+)\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun parseAndValidate(
        rawScript: String,
        importedImages: List<ProjectImageItem>
    ): ScriptParseResult {
        val issues = mutableListOf<ScriptValidationIssue>()
        val entries = mutableListOf<TimestampEntry>()
        val importedNumbers = importedImages.map { it.imageNumber }.toSet()

        val lines = rawScript.lines()
        val nonBlankLines = lines.mapIndexedNotNull { idx, text ->
            val trimmed = text.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) null
            else (idx + 1) to trimmed
        }

        if (nonBlankLines.isEmpty()) {
            issues += ScriptValidationIssue(
                type = ValidationIssueType.EMPTY_SCRIPT,
                severity = ValidationSeverity.ERROR,
                message = "No timestamp entries found. Add lines like: 00:00:00 - 00:00:05 | Image 1"
            )
            if (importedImages.isNotEmpty()) {
                importedImages.forEach { img ->
                    issues += ScriptValidationIssue(
                        type = ValidationIssueType.UNREFERENCED_IMAGE,
                        severity = ValidationSeverity.WARNING,
                        imageNumber = img.imageNumber,
                        message = "Image ${img.imageNumber} (${img.displayName}) is not referenced by the script."
                    )
                }
            }
            return ScriptParseResult(entries = emptyList(), issues = issues, totalDurationUs = 0L)
        }

        for ((lineNum, line) in nonBlankLines) {
            val match = lineRegex.matchEntire(line)
            if (match == null) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.INVALID_LINE_FORMAT,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    message = "Line $lineNum has invalid format. Expected 'HH:MM:SS - HH:MM:SS | Image N'."
                )
                continue
            }

            val startStr = match.groupValues[1]
            val endStr = match.groupValues[2]
            val imageNum = match.groupValues[3].toIntOrNull()

            val startUs = parseTimestampToUs(startStr)
            if (startUs == null) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.INVALID_TIMESTAMP,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    message = "Line $lineNum has invalid start timestamp '$startStr'."
                )
            }

            val endUs = parseTimestampToUs(endStr)
            if (endUs == null) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.INVALID_TIMESTAMP,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    message = "Line $lineNum has invalid end timestamp '$endStr'."
                )
            }

            if (imageNum == null || imageNum <= 0) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.INVALID_LINE_FORMAT,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    message = "Line $lineNum must reference a valid positive image number."
                )
                continue
            }

            if (startUs == null || endUs == null) continue

            if (endUs < startUs) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.END_BEFORE_START,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    imageNumber = imageNum,
                    message = "Line $lineNum: End time ($endStr) is earlier than start time ($startStr)."
                )
                continue
            }

            if (endUs == startUs) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.ZERO_DURATION,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    imageNumber = imageNum,
                    message = "Line $lineNum: Image $imageNum has zero duration ($startStr - $endStr)."
                )
                continue
            }

            if (imageNum !in importedNumbers) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.MISSING_IMAGE,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = lineNum,
                    imageNumber = imageNum,
                    message = "Line $lineNum references Image $imageNum, which is not imported."
                )
            }

            entries += TimestampEntry(
                lineNumber = lineNum,
                rawLine = line,
                startUs = startUs,
                endUs = endUs,
                imageNumber = imageNum
            )
        }

        // Duplicate image references
        val refsByImage = entries.groupBy { it.imageNumber }
        refsByImage.forEach { (imgNum, list) ->
            if (list.size > 1) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.DUPLICATE_IMAGE_REFERENCE,
                    severity = ValidationSeverity.WARNING,
                    lineNumber = list.last().lineNumber,
                    imageNumber = imgNum,
                    message = "Image $imgNum is referenced ${list.size} times (lines ${list.joinToString { it.lineNumber.toString() }})."
                )
            }
        }

        // Unreferenced images
        val referencedNumbers = refsByImage.keys
        importedImages.forEach { img ->
            if (img.imageNumber !in referencedNumbers) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.UNREFERENCED_IMAGE,
                    severity = ValidationSeverity.WARNING,
                    imageNumber = img.imageNumber,
                    message = "Image ${img.imageNumber} (${img.displayName}) is not referenced in the script."
                )
            }
        }

        // Chronological checks: overlaps & unexpected gaps
        val sorted = entries.sortedBy { it.startUs }
        if (sorted.isNotEmpty() && sorted.first().startUs > 0L) {
            issues += ScriptValidationIssue(
                type = ValidationIssueType.UNEXPECTED_GAP,
                severity = ValidationSeverity.WARNING,
                lineNumber = sorted.first().lineNumber,
                message = "Timeline starts at ${formatTimeUs(sorted.first().startUs)} instead of 00:00:00 (gap of ${formatDurationShort(sorted.first().startUs)})."
            )
        }

        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val curr = sorted[i]
            if (curr.startUs < prev.endUs) {
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.OVERLAPPING_TIMESTAMPS,
                    severity = ValidationSeverity.ERROR,
                    lineNumber = curr.lineNumber,
                    imageNumber = curr.imageNumber,
                    message = "Line ${curr.lineNumber} (${formatTimeUs(curr.startUs)}) overlaps previous entry ending at ${formatTimeUs(prev.endUs)}."
                )
            } else if (curr.startUs > prev.endUs) {
                val gapUs = curr.startUs - prev.endUs
                issues += ScriptValidationIssue(
                    type = ValidationIssueType.UNEXPECTED_GAP,
                    severity = ValidationSeverity.WARNING,
                    lineNumber = curr.lineNumber,
                    imageNumber = curr.imageNumber,
                    message = "Gap of ${formatDurationShort(gapUs)} between ${formatTimeUs(prev.endUs)} and ${formatTimeUs(curr.startUs)}."
                )
            }
        }

        val totalDurationUs = sorted.maxOfOrNull { it.endUs } ?: 0L
        return ScriptParseResult(
            entries = sorted,
            issues = issues,
            totalDurationUs = totalDurationUs
        )
    }

    /**
     * Parses HH:MM:SS, HH:MM:SS.mmm, MM:SS, or MM:SS.mmm into microseconds.
     */
    fun parseTimestampToUs(input: String): Long? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val dotParts = trimmed.split('.')
        if (dotParts.size > 2) return null

        val hmsPart = dotParts[0]
        val millis: Long = if (dotParts.size == 2) {
            val frac = dotParts[1]
            if (frac.isEmpty() || !frac.all { it.isDigit() }) return null
            val normalized = frac.take(3).padEnd(3, '0')
            normalized.toLongOrNull() ?: return null
        } else 0L

        val segments = hmsPart.split(':')
        if (segments.size !in 2..3) return null
        val nums = segments.map { it.toLongOrNull() ?: return null }

        val hours: Long
        val minutes: Long
        val seconds: Long
        if (nums.size == 3) {
            hours = nums[0]
            minutes = nums[1]
            seconds = nums[2]
        } else {
            hours = 0L
            minutes = nums[0]
            seconds = nums[1]
        }

        if (hours < 0 || minutes !in 0..59 || seconds !in 0..59) return null
        val totalSeconds = hours * 3600L + minutes * 60L + seconds
        return totalSeconds * 1_000_000L + millis * 1_000L
    }

    fun formatTimeUs(us: Long): String {
        val clamped = us.coerceAtLeast(0L)
        val totalSec = clamped / 1_000_000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun formatTimeUsWithTenths(us: Long): String {
        val clamped = us.coerceAtLeast(0L)
        val totalSec = clamped / 1_000_000L
        val tenths = (clamped % 1_000_000L) / 100_000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d.%d", h, m, s, tenths)
    }

    fun formatDurationShort(us: Long): String {
        val ms = (us / 1_000L).coerceAtLeast(0L)
        val sec = ms / 1000.0
        return if (sec >= 60.0) {
            val mins = (sec / 60).toInt()
            val remSec = (sec % 60).toInt()
            "${mins}m ${remSec}s"
        } else if (abs(sec - sec.toLong()) < 0.05) {
            "${sec.toLong()}s"
        } else {
            String.format(Locale.US, "%.1fs", sec)
        }
    }

    fun buildClipsFromEntries(
        entries: List<TimestampEntry>,
        images: List<ProjectImageItem>,
        existingClips: List<TimelineClip>,
        defaultZoomMode: AutoZoomMode,
        defaultTransitionMode: AutoTransitionMode,
        defaultTransitionType: TransitionType,
        defaultTransitionDurationMs: Int,
        randomSeed: Long
    ): List<TimelineClip> {
        val imagesByNumber = images.associateBy { it.imageNumber }
        return entries.mapIndexedNotNull { index, entry ->
            val img = imagesByNumber[entry.imageNumber] ?: return@mapIndexedNotNull null
            val existing = existingClips.getOrNull(index)
                ?.takeIf { it.imageNumber == entry.imageNumber }

            val zoomConfig = existing?.zoomConfig ?: ZoomConfig(autoMode = defaultZoomMode)
            val transitionIn = existing?.transitionIn ?: resolveAutoTransition(
                index = index,
                mode = defaultTransitionMode,
                defaultType = defaultTransitionType,
                durationMs = defaultTransitionDurationMs,
                randomSeed = randomSeed
            )

            TimelineClip(
                id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                imageId = img.id,
                imageNumber = img.imageNumber,
                startUs = entry.startUs,
                endUs = entry.endUs,
                zoomConfig = zoomConfig,
                transitionIn = transitionIn,
                label = img.displayName
            )
        }
    }

    fun resolveAutoTransition(
        index: Int,
        mode: AutoTransitionMode,
        defaultType: TransitionType,
        durationMs: Int,
        randomSeed: Long
    ): TransitionConfig {
        val type = when (mode) {
            AutoTransitionMode.DIRECT_CUTS -> TransitionType.DIRECT_CUT
            AutoTransitionMode.SMOOTH -> TransitionType.CROSS_DISSOLVE
            AutoTransitionMode.SAME_ALL -> defaultType
            AutoTransitionMode.RANDOM -> {
                val pool = listOf(
                    TransitionType.CROSS_DISSOLVE,
                    TransitionType.SLIDE_LEFT,
                    TransitionType.SLIDE_RIGHT,
                    TransitionType.ZOOM_TRANSITION,
                    TransitionType.BLUR_TRANSITION,
                    TransitionType.FADE_IN
                )
                val rng = Random(randomSeed + index * 31L)
                pool[rng.nextInt(pool.size)]
            }
            AutoTransitionMode.SMART_AUTO -> {
                if (index == 0) TransitionType.FADE_IN
                else when (index % 4) {
                    1 -> TransitionType.CROSS_DISSOLVE
                    2 -> TransitionType.SLIDE_LEFT
                    3 -> TransitionType.ZOOM_TRANSITION
                    else -> TransitionType.CROSS_DISSOLVE
                }
            }
        }
        return TransitionConfig(
            type = type,
            durationMs = if (type == TransitionType.DIRECT_CUT) 0 else durationMs,
            enabled = type != TransitionType.DIRECT_CUT,
            manualOverride = false
        )
    }

    fun generateScriptFromClips(clips: List<TimelineClip>): String {
        return clips.sortedBy { it.startUs }.joinToString("\n") { clip ->
            "${formatTimeUs(clip.startUs)} - ${formatTimeUs(clip.endUs)} | Image ${clip.imageNumber}"
        }
    }

    fun generateDefaultScriptForImages(
        images: List<ProjectImageItem>,
        secondsPerImage: Int = 5
    ): String {
        var cursorUs = 0L
        val stepUs = secondsPerImage * 1_000_000L
        return images.sortedBy { it.imageNumber }.joinToString("\n") { img ->
            val start = cursorUs
            val end = cursorUs + stepUs
            cursorUs = end
            "${formatTimeUs(start)} - ${formatTimeUs(end)} | Image ${img.imageNumber}"
        }
    }
}
