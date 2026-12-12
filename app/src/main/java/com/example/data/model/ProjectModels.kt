package com.example.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    READY("Ready"),
    EXPORTED("Exported")
}

@Serializable
enum class AspectRatioOption(
    val label: String,
    val ratioWidth: Int,
    val ratioHeight: Int
) {
    RATIO_16_9("16:9 Landscape", 16, 9),
    RATIO_9_16("9:16 Vertical", 9, 16),
    RATIO_1_1("1:1 Square", 1, 1);

    val aspectFloat: Float get() = ratioWidth.toFloat() / ratioHeight.toFloat()
}

@Serializable
enum class VideoResolution(
    val label: String,
    val shortSidePx: Int,
    val suggestedMinMbps: Int,
    val suggestedMaxMbps: Int
) {
    HD_720P("720p HD", 720, 4, 6),
    FHD_1080P("1080p Full HD", 1080, 8, 12),
    QHD_1440P("1440p 2K QHD", 1440, 16, 24),
    UHD_4K("2160p 4K UHD", 2160, 35, 50);

    fun dimensionsFor(aspectRatio: AspectRatioOption): Pair<Int, Int> {
        val rawW: Int
        val rawH: Int
        when (aspectRatio) {
            AspectRatioOption.RATIO_16_9 -> {
                rawH = shortSidePx
                rawW = (shortSidePx * 16) / 9
            }
            AspectRatioOption.RATIO_9_16 -> {
                rawW = shortSidePx
                rawH = (shortSidePx * 16) / 9
            }
            AspectRatioOption.RATIO_1_1 -> {
                rawW = shortSidePx
                rawH = shortSidePx
            }
        }
        // Align to macroblock multiple of 16 (or at least 2) for hardware encoder compatibility
        val alignedW = (rawW + 7) / 16 * 16
        val alignedH = (rawH + 7) / 16 * 16
        return alignedW to alignedH
    }

    val defaultBitrateBps: Int
        get() = ((suggestedMinMbps + suggestedMaxMbps) / 2) * 1_000_000
}

@Serializable
enum class VideoCodecOption(val label: String, val mimeType: String) {
    H264("H.264 (AVC)", "video/avc"),
    H265("H.265 (HEVC)", "video/hevc")
}

@Serializable
enum class ImageFitMode(val label: String) {
    FIT("Fit (Letterbox)"),
    FILL("Fill (Crop)")
}

@Serializable
enum class AutoZoomMode(val label: String) {
    AUTO_ZOOM_IN("Auto Zoom In"),
    AUTO_ZOOM_OUT("Auto Zoom Out"),
    AUTO_PAN("Auto Pan"),
    CENTER_FOCUS("Center Focus"),
    FACE_FOCUS("Face Focus"),
    NO_ZOOM("No Zoom")
}

@Serializable
enum class ManualZoomDirection(val label: String) {
    NONE("None"),
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out"),
    PAN_LEFT("Pan Left"),
    PAN_RIGHT("Pan Right"),
    PAN_UP("Pan Up"),
    PAN_DOWN("Pan Down"),
    CUSTOM("Custom Keyframes")
}

@Serializable
enum class EasingType(val label: String) {
    LINEAR("Linear"),
    EASE_IN_OUT("Ease In-Out"),
    EASE_OUT("Ease Out"),
    EASE_IN("Ease In")
}

@Serializable
data class ZoomConfig(
    val autoMode: AutoZoomMode = AutoZoomMode.AUTO_ZOOM_IN,
    val manualOverride: Boolean = false,
    val manualDirection: ManualZoomDirection = ManualZoomDirection.NONE,
    val intensity: Float = 0.22f, // 0.05..0.60
    val speed: Float = 1.0f, // 0.5..2.0
    val startScale: Float = 1.0f,
    val endScale: Float = 1.18f,
    val startX: Float = 0.5f,
    val startY: Float = 0.5f,
    val endX: Float = 0.5f,
    val endY: Float = 0.5f,
    val easing: EasingType = EasingType.EASE_IN_OUT,
    val faceFocusX: Float? = null,
    val faceFocusY: Float? = null
)

@Serializable
enum class AutoTransitionMode(val label: String) {
    SMART_AUTO("Smart Automatic"),
    RANDOM("Random (Seeded)"),
    SMOOTH("Smooth Dissolve"),
    SAME_ALL("Same For All"),
    DIRECT_CUTS("Direct Cuts")
}

@Serializable
enum class TransitionType(val label: String) {
    DIRECT_CUT("Direct Cut"),
    CROSS_DISSOLVE("Cross Dissolve"),
    FADE_IN("Fade In"),
    FADE_OUT("Fade Out"),
    SLIDE_LEFT("Slide Left"),
    SLIDE_RIGHT("Slide Right"),
    SLIDE_UP("Slide Up"),
    SLIDE_DOWN("Slide Down"),
    ZOOM_TRANSITION("Zoom Transition"),
    BLUR_TRANSITION("Blur Transition")
}

@Serializable
data class TransitionConfig(
    val type: TransitionType = TransitionType.CROSS_DISSOLVE,
    val durationMs: Int = 600,
    val intensity: Float = 0.75f,
    val enabled: Boolean = true,
    val manualOverride: Boolean = false
)

@Serializable
data class ImageAdjustments(
    val rotationDegrees: Int = 0, // 0, 90, 180, 270
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val brightness: Float = 0f, // -0.5..0.5
    val contrast: Float = 1.0f, // 0.5..1.8
    val saturation: Float = 1.0f, // 0.0..2.0
    val temperature: Float = 0f, // -0.5..0.5
    val blurRadius: Float = 0f, // 0..20
    val sharpness: Float = 0f, // 0..1
    val opacity: Float = 1.0f, // 0.1..1.0
    val borderWidthDp: Float = 0f, // 0..24
    val borderColorArgb: Long = 0xFFFFFFFFL,
    val shadowEnabled: Boolean = false
)

@Serializable
data class ProjectImageItem(
    val id: String = UUID.randomUUID().toString(),
    val imageNumber: Int,
    val uriString: String,
    val displayName: String,
    val width: Int = 0,
    val height: Int = 0,
    val fileSizeBytes: Long = 0L,
    val dateAddedMs: Long = System.currentTimeMillis(),
    val duplicateFingerprint: String = "",
    val fitModeOverride: ImageFitMode? = null,
    val adjustments: ImageAdjustments = ImageAdjustments(),
    val isAvailable: Boolean = true
)

@Serializable
data class TimelineClip(
    val id: String = UUID.randomUUID().toString(),
    val imageId: String,
    val imageNumber: Int,
    val startUs: Long,
    val endUs: Long,
    val zoomConfig: ZoomConfig = ZoomConfig(),
    val transitionIn: TransitionConfig = TransitionConfig(),
    val label: String = ""
) {
    val durationUs: Long get() = (endUs - startUs).coerceAtLeast(0L)
}

@Serializable
data class TimestampEntry(
    val lineNumber: Int,
    val rawLine: String,
    val startUs: Long,
    val endUs: Long,
    val imageNumber: Int
) {
    val durationUs: Long get() = (endUs - startUs).coerceAtLeast(0L)
}

@Serializable
enum class AudioTrackType(val label: String) {
    VOICEOVER("Voiceover"),
    MUSIC("Background Music")
}

@Serializable
data class AudioClip(
    val id: String = UUID.randomUUID().toString(),
    val trackType: AudioTrackType,
    val uriString: String,
    val displayName: String,
    val mimeType: String = "audio/mpeg",
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val timelineOffsetMs: Long = 0L,
    val volume: Float = if (trackType == AudioTrackType.VOICEOVER) 1.0f else 0.35f,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val muted: Boolean = false,
    val waveformPeaks: List<Float> = emptyList(),
    val isAvailable: Boolean = true
) {
    val effectiveDurationMs: Long
        get() = ((if (trimEndMs > 0L) trimEndMs else durationMs) - trimStartMs).coerceAtLeast(0L)
}

@Serializable
enum class TextAlignmentOption(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

@Serializable
enum class TextAnimationType(val label: String) {
    NONE("None"),
    FADE("Fade In/Out"),
    SLIDE_UP("Slide Up"),
    SCALE("Pop Scale")
}

@Serializable
data class TextOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val startUs: Long,
    val endUs: Long,
    val fontKey: String = "noto_devanagari",
    val fontSizeSp: Float = 28f,
    val textColorArgb: Long = 0xFFFFFFFFL,
    val backgroundColorArgb: Long = 0x990A0B10L,
    val alignment: TextAlignmentOption = TextAlignmentOption.CENTER,
    val posX: Float = 0.5f,
    val posY: Float = 0.82f,
    val shadowEnabled: Boolean = true,
    val outlineWidth: Float = 2f,
    val outlineColorArgb: Long = 0xFF000000L,
    val animationType: TextAnimationType = TextAnimationType.FADE,
    val isSubtitleStyle: Boolean = true,
    val templateName: String = "Documentary Subtitle"
)

@Serializable
data class TrackLockState(
    val imagesLocked: Boolean = false,
    val transitionsLocked: Boolean = false,
    val voiceoverLocked: Boolean = false,
    val musicLocked: Boolean = false,
    val textLocked: Boolean = false,
    val imagesVisible: Boolean = true,
    val transitionsVisible: Boolean = true,
    val voiceoverVisible: Boolean = true,
    val musicVisible: Boolean = true,
    val textVisible: Boolean = true
)

@Serializable
enum class PreviewQuality(val label: String, val maxDimPx: Int) {
    LOW("Fast (480p)", 480),
    MEDIUM("Balanced (720p)", 720),
    HIGH("Sharp (1080p)", 1080)
}

@Serializable
enum class ImageSortOrder(val label: String) {
    MANUAL("Manual Order"),
    FILENAME("Filename"),
    DATE("Date Added")
}

@Serializable
enum class ProjectSortOrder(val label: String) {
    LAST_MODIFIED("Last Modified"),
    CREATED_DATE("Created Date"),
    NAME("Name A-Z"),
    DURATION("Duration")
}

@Serializable
data class DocumentaryProjectData(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val status: ProjectStatus = ProjectStatus.DRAFT,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_16_9,
    val resolution: VideoResolution = VideoResolution.FHD_1080P,
    val fps: Int = 30,
    val defaultFitMode: ImageFitMode = ImageFitMode.FILL,
    val defaultZoomMode: AutoZoomMode = AutoZoomMode.AUTO_ZOOM_IN,
    val defaultTransitionMode: AutoTransitionMode = AutoTransitionMode.SMART_AUTO,
    val defaultTransitionType: TransitionType = TransitionType.CROSS_DISSOLVE,
    val defaultTransitionDurationMs: Int = 600,
    val randomSeed: Long = System.currentTimeMillis(),
    val rawScriptText: String = "",
    val images: List<ProjectImageItem> = emptyList(),
    val clips: List<TimelineClip> = emptyList(),
    val audioClips: List<AudioClip> = emptyList(),
    val textOverlays: List<TextOverlayItem> = emptyList(),
    val trackState: TrackLockState = TrackLockState(),
    val thumbnailUri: String? = null,
    val isSampleProject: Boolean = false
) {
    val totalDurationUs: Long
        get() = clips.maxOfOrNull { it.endUs } ?: 0L

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
