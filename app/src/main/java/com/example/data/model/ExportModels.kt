package com.example.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ExportStage(val label: String, val isTerminal: Boolean = false) {
    QUEUED("Queued"),
    VALIDATING("Validating Project & Device"),
    PREPARING("Preparing Media & OpenGL Surface"),
    RENDERING("Rendering Frames"),
    ENCODING("Encoding Video & Audio"),
    MUXING("Muxing MP4 Container"),
    VERIFYING("Verifying Final MP4"),
    PUBLISHING("Publishing to Movies/DocumentaryVideoMaker"),
    COMPLETED("Completed & Verified", isTerminal = true),
    FAILED("Export Failed", isTerminal = true),
    CANCELLED("Export Cancelled", isTerminal = true)
}

@Serializable
enum class ExportQualityPreset(val label: String, val bitrateMultiplier: Float) {
    DRAFT_FAST("Draft Fast (0.6x)", 0.6f),
    STANDARD("Standard (1.0x)", 1.0f),
    HIGH("High Quality (1.35x)", 1.35f),
    ULTRA_MASTER("Master (1.6x)", 1.6f),
    CUSTOM("Custom Bitrate", 1.0f)
}

@Serializable
data class ExportConfig(
    val projectId: String,
    val projectName: String,
    val outputFileName: String,
    val resolution: VideoResolution,
    val aspectRatio: AspectRatioOption,
    val fps: Int,
    val codec: VideoCodecOption,
    val qualityPreset: ExportQualityPreset = ExportQualityPreset.STANDARD,
    val customBitrateBps: Int? = null,
    val includeAudio: Boolean = true
) {
    fun effectiveBitrateBps(): Int {
        if (qualityPreset == ExportQualityPreset.CUSTOM && customBitrateBps != null) {
            return customBitrateBps.coerceIn(1_000_000, 80_000_000)
        }
        return (resolution.defaultBitrateBps * qualityPreset.bitrateMultiplier).toInt()
    }
}

@Serializable
data class ExportSessionState(
    val sessionId: String = UUID.randomUUID().toString(),
    val projectId: String = "",
    val projectName: String = "",
    val stage: ExportStage = ExportStage.QUEUED,
    val progressPercent: Int = 0,
    val currentFrame: Int = 0,
    val totalFrames: Int = 0,
    val elapsedMs: Long = 0L,
    val estimatedRemainingMs: Long? = null,
    val outputWidth: Int = 1920,
    val outputHeight: Int = 1080,
    val fps: Int = 30,
    val codecLabel: String = "H.264",
    val estimatedSizeBytes: Long = 0L,
    val tempFilePath: String? = null,
    val publishedUriString: String? = null,
    val publishedDisplayName: String? = null,
    val errorMessage: String? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val isRecoverableTempAvailable: Boolean = false
)

@Serializable
data class DeviceEncoderCapabilities(
    val supportsH264: Boolean = true,
    val supportsH265: Boolean = false,
    val maxWidth: Int = 1920,
    val maxHeight: Int = 1080,
    val supportedResolutions: List<VideoResolution> = listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P),
    val supportedFps: List<Int> = listOf(24, 25, 30),
    val maxTextureSize: Int = 4096,
    val availableStorageBytes: Long = 0L,
    val h264EncoderName: String = "Default AVC",
    val h265EncoderName: String? = null,
    val diagnosticNotes: List<String> = emptyList()
)

@Serializable
data class PreExportValidationResult(
    val canExport: Boolean,
    val blockingErrors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val recommendedFallbackResolution: VideoResolution? = null,
    val estimatedOutputBytes: Long = 0L
)
