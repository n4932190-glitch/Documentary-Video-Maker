package com.example.engine.export

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.data.model.DeviceEncoderCapabilities
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ExportConfig
import com.example.data.model.PreExportValidationResult
import com.example.data.model.VideoCodecOption
import com.example.data.model.VideoResolution
import com.example.engine.media.MediaAssetManager
import com.example.engine.script.TimestampScriptEngine
import kotlin.math.max

object EncoderCapabilityChecker {

    private val allFpsCandidates = listOf(24, 25, 30, 50, 60)

    fun probeCapabilities(context: Context): DeviceEncoderCapabilities {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var h264Info: MediaCodecInfo? = null
        var h265Info: MediaCodecInfo? = null

        for (info in codecList.codecInfos) {
            if (!info.isEncoder) continue
            val types = info.supportedTypes.map { it.lowercase() }
            if (MediaFormat.MIMETYPE_VIDEO_AVC in types) {
                if (h264Info == null || (!isSoftwareCodec(info.name) && isSoftwareCodec(h264Info.name))) {
                    h264Info = info
                }
            }
            if (MediaFormat.MIMETYPE_VIDEO_HEVC in types) {
                if (h265Info == null || (!isSoftwareCodec(info.name) && isSoftwareCodec(h265Info.name))) {
                    h265Info = info
                }
            }
        }

        val primaryInfo = h264Info ?: h265Info
        val videoCaps = primaryInfo?.getCapabilitiesForType(
            if (h264Info != null) MediaFormat.MIMETYPE_VIDEO_AVC else MediaFormat.MIMETYPE_VIDEO_HEVC
        )?.videoCapabilities

        val maxWidth = videoCaps?.supportedWidths?.upper ?: 1920
        val maxHeight = videoCaps?.supportedHeights?.upper ?: 1080

        val supportedResolutions = VideoResolution.entries.filter { res ->
            val (w, h) = res.dimensionsFor(com.example.data.model.AspectRatioOption.RATIO_16_9)
            if (videoCaps == null) {
                res == VideoResolution.HD_720P || res == VideoResolution.FHD_1080P
            } else {
                videoCaps.isSizeSupported(w, h) || videoCaps.isSizeSupported(h, w)
            }
        }.ifEmpty { listOf(VideoResolution.HD_720P) }

        val supportedFps = allFpsCandidates.filter { fps ->
            if (videoCaps == null) fps <= 30
            else {
                val (w, h) = supportedResolutions.last().dimensionsFor(com.example.data.model.AspectRatioOption.RATIO_16_9)
                runCatching {
                    val rates = videoCaps.getSupportedFrameRatesFor(w, h)
                    fps.toDouble() <= rates.upper + 0.5
                }.getOrDefault(fps <= 30)
            }
        }.ifEmpty { listOf(24, 30) }

        val availableStorage = try {
            StatFs(Environment.getDataDirectory().path).availableBytes
        } catch (_: Exception) {
            0L
        }

        val notes = mutableListOf<String>()
        if (VideoResolution.UHD_4K !in supportedResolutions) {
            notes += "4K UHD (3840x2160) is not supported by this device's hardware video encoder (max ${maxWidth}x${maxHeight})."
        }
        if (h265Info == null) {
            notes += "H.265 (HEVC) hardware/software encoder unavailable; H.264 (AVC) will be used."
        }

        return DeviceEncoderCapabilities(
            supportsH264 = h264Info != null,
            supportsH265 = h265Info != null,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            supportedResolutions = supportedResolutions,
            supportedFps = supportedFps,
            maxTextureSize = 4096,
            availableStorageBytes = availableStorage,
            h264EncoderName = h264Info?.name ?: "Software/Default AVC",
            h265EncoderName = h265Info?.name,
            diagnosticNotes = notes
        )
    }

    fun isResolutionSupportedForCodec(
        codec: VideoCodecOption,
        width: Int,
        height: Int
    ): Boolean {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in codecList.codecInfos) {
            if (!info.isEncoder) continue
            if (info.supportedTypes.any { it.equals(codec.mimeType, ignoreCase = true) }) {
                val caps = runCatching { info.getCapabilitiesForType(codec.mimeType).videoCapabilities }.getOrNull()
                if (caps != null && caps.isSizeSupported(width, height)) {
                    return true
                }
            }
        }
        return false
    }

    fun isFpsSupportedForCodec(
        codec: VideoCodecOption,
        width: Int,
        height: Int,
        fps: Int
    ): Boolean {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in codecList.codecInfos) {
            if (!info.isEncoder) continue
            if (info.supportedTypes.any { it.equals(codec.mimeType, ignoreCase = true) }) {
                val caps = runCatching { info.getCapabilitiesForType(codec.mimeType).videoCapabilities }.getOrNull()
                if (caps != null && caps.isSizeSupported(width, height)) {
                    val supported = runCatching { caps.areSizeAndRateSupported(width, height, fps.toDouble()) }
                        .getOrDefault(fps <= 30)
                    if (supported) return true
                }
            }
        }
        return fps <= 30
    }

    fun validateBeforeExport(
        context: Context,
        project: DocumentaryProjectData,
        config: ExportConfig,
        caps: DeviceEncoderCapabilities,
        mediaAssetManager: MediaAssetManager
    ): PreExportValidationResult {
        val blocking = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (project.clips.isEmpty() || project.totalDurationUs <= 0L) {
            blocking += "Timeline has no valid clips. Import images and apply a valid timestamp script first."
        }

        if (project.rawScriptText.isNotBlank()) {
            val scriptResult = TimestampScriptEngine.parseAndValidate(project.rawScriptText, project.images)
            if (scriptResult.errorCount > 0) {
                blocking += "Timestamp script has ${scriptResult.errorCount} validation error(s). Fix them in Script Manager before exporting."
            }
        }

        val imageMap = project.images.associateBy { it.id }
        val referencedImageIds = project.clips.map { it.imageId }.distinct()
        var missingImages = 0
        referencedImageIds.forEach { imgId ->
            val item = imageMap[imgId]
            if (item == null || !mediaAssetManager.checkUriAvailable(item.uriString)) {
                missingImages++
            }
        }
        if (missingImages > 0) {
            blocking += "$missingImages referenced image file(s) are unavailable or moved. Relink or replace them in Image Manager."
        }

        val activeAudioClips = project.audioClips.filter { !it.muted }
        var missingAudio = 0
        activeAudioClips.forEach { audio ->
            if (!mediaAssetManager.checkUriAvailable(audio.uriString)) {
                missingAudio++
            }
        }
        if (missingAudio > 0) {
            blocking += "$missingAudio active audio file(s) cannot be accessed. Replace or mute them before export."
        }

        val (outW, outH) = config.resolution.dimensionsFor(config.aspectRatio)
        val resSupported = isResolutionSupportedForCodec(config.codec, outW, outH)
        var recommendedFallback: VideoResolution? = null
        if (!resSupported) {
            recommendedFallback = caps.supportedResolutions.lastOrNull() ?: VideoResolution.FHD_1080P
            blocking += "${config.resolution.label} (${outW}x${outH}) is not supported by ${config.codec.label} on this device (max ${caps.maxWidth}x${caps.maxHeight}). Switch to ${recommendedFallback.label}."
        }

        if (config.codec == VideoCodecOption.H265 && !caps.supportsH265) {
            blocking += "H.265 (HEVC) encoding is not supported on this device. Switch codec to H.264 (AVC)."
        }

        if (!isFpsSupportedForCodec(config.codec, outW, outH, config.fps)) {
            warnings += "${config.fps} FPS at ${config.resolution.label} exceeds reported encoder rate limits; export may fall back or take longer."
        }

        val durationSec = max(1.0, project.totalDurationUs / 1_000_000.0)
        val audioBps = if (config.includeAudio && activeAudioClips.isNotEmpty()) 192_000L else 0L
        val estimatedBytes = ((config.effectiveBitrateBps().toLong() + audioBps) * durationSec / 8.0).toLong()
        val requiredBytes = (estimatedBytes * 2.2).toLong() + 40L * 1024L * 1024L

        if (caps.availableStorageBytes in 1 until requiredBytes) {
            blocking += "Insufficient free storage. Need ~${MediaAssetManager.formatBytes(requiredBytes)}, available ${MediaAssetManager.formatBytes(caps.availableStorageBytes)}."
        } else if (caps.availableStorageBytes in 1 until (requiredBytes * 2)) {
            warnings += "Low storage space (${MediaAssetManager.formatBytes(caps.availableStorageBytes)} free)."
        }

        return PreExportValidationResult(
            canExport = blocking.isEmpty(),
            blockingErrors = blocking,
            warnings = warnings,
            recommendedFallbackResolution = recommendedFallback,
            estimatedOutputBytes = estimatedBytes
        )
    }

    private fun isSoftwareCodec(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("omx.google.") || lower.startsWith("c2.android.")
    }
}
