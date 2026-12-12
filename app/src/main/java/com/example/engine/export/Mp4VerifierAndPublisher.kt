package com.example.engine.export

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.db.ExportedVideoEntity
import com.example.data.model.ExportConfig
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import kotlin.math.abs

data class Mp4VerificationResult(
    val isValid: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val hasVideoTrack: Boolean = false,
    val hasAudioTrack: Boolean = false,
    val fileSizeBytes: Long = 0L,
    val failureReason: String? = null
)

object Mp4VerifierAndPublisher {

    const val EXPORT_SUBFOLDER = "DocumentaryVideoMaker"

    /**
     * Strict 8-step MP4 verification before publishing to MediaStore:
     * 1. File exists & non-empty
     * 2. Video track exists
     * 3. Audio track exists if expected
     * 4. Dimensions match expected output
     * 5. Duration > 0 and consistent with project timeline
     * 6. Playable keyframe decoded via MediaMetadataRetriever
     */
    fun verifyMp4File(
        file: File,
        expectedWidth: Int,
        expectedHeight: Int,
        expectedDurationMs: Long,
        expectAudioTrack: Boolean
    ): Mp4VerificationResult {
        if (!file.exists() || !file.isFile || file.length() < 1024L) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "Final MP4 file is missing or empty (${file.length()} bytes)."
            )
        }

        val extractor = MediaExtractor()
        var hasVideo = false
        var hasAudio = false
        var trackWidth = 0
        var trackHeight = 0

        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    hasVideo = true
                    if (fmt.containsKey(MediaFormat.KEY_WIDTH)) trackWidth = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    if (fmt.containsKey(MediaFormat.KEY_HEIGHT)) trackHeight = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
        } catch (e: Exception) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "MP4 container could not be parsed: ${e.message}"
            )
        } finally {
            runCatching { extractor.release() }
        }

        if (!hasVideo) {
            return Mp4VerificationResult(isValid = false, failureReason = "Verified MP4 is missing a video track.")
        }
        if (expectAudioTrack && !hasAudio) {
            return Mp4VerificationResult(isValid = false, failureReason = "Verified MP4 is missing the expected AAC audio track.")
        }

        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var decodedFrameOk = false
        var metaW = trackWidth
        var metaH = trackHeight

        try {
            retriever.setDataSource(file.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            if (wStr != null && wStr > 0) metaW = wStr
            if (hStr != null && hStr > 0) metaH = hStr

            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            decodedFrameOk = frame != null && frame.width > 0 && frame.height > 0
            frame?.recycle()
        } catch (e: Exception) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "MP4 playability check failed: ${e.message}"
            )
        } finally {
            runCatching { retriever.release() }
        }

        if (!decodedFrameOk) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "Unable to decode video frame from finalized MP4."
            )
        }

        if (durationMs <= 0L) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "MP4 reported invalid duration ($durationMs ms)."
            )
        }

        if (expectedDurationMs > 1500L && abs(durationMs - expectedDurationMs) > maxOf(2500L, expectedDurationMs / 5)) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "MP4 duration ($durationMs ms) diverges from expected timeline ($expectedDurationMs ms)."
            )
        }

        val dimMatch = (metaW == expectedWidth && metaH == expectedHeight) ||
            (abs(metaW - expectedWidth) <= 16 && abs(metaH - expectedHeight) <= 16)
        if (!dimMatch) {
            return Mp4VerificationResult(
                isValid = false,
                failureReason = "Output resolution mismatch: expected ${expectedWidth}x${expectedHeight}, got ${metaW}x${metaH}."
            )
        }

        return Mp4VerificationResult(
            isValid = true,
            width = metaW,
            height = metaH,
            durationMs = durationMs,
            hasVideoTrack = hasVideo,
            hasAudioTrack = hasAudio,
            fileSizeBytes = file.length()
        )
    }

    /**
     * Publishes a verified MP4 into Movies/DocumentaryVideoMaker/ via Android MediaStore.
     */
    fun publishToMediaStore(
        context: Context,
        verifiedFile: File,
        config: ExportConfig,
        verification: Mp4VerificationResult
    ): Result<ExportedVideoEntity> {
        val safeName = sanitizeMp4FileName(config.outputFileName)
        val resolver = context.contentResolver

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.TITLE, safeName.removeSuffix(".mp4"))
            put(MediaStore.Video.Media.DURATION, verification.durationMs)
            put(MediaStore.Video.Media.WIDTH, verification.width)
            put(MediaStore.Video.Media.HEIGHT, verification.height)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/$EXPORT_SUBFOLDER"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        var insertedUri: Uri? = null
        return try {
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            insertedUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("MediaStore failed to allocate output URI in Movies/$EXPORT_SUBFOLDER")

            resolver.openOutputStream(insertedUri)?.use { outStream ->
                FileInputStream(verifiedFile).use { inStream ->
                    inStream.copyTo(outStream, bufferSize = 64 * 1024)
                }
                outStream.flush()
            } ?: throw IllegalStateException("Unable to open MediaStore output stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, publishValues, null, null)
            }

            // Confirm the published MediaStore entry is readable
            val confirmedSize = resolver.openAssetFileDescriptor(insertedUri, "r")?.use { it.length } ?: 0L
            if (confirmedSize <= 0L && verification.fileSizeBytes > 0L) {
                throw IllegalStateException("Published MediaStore file is empty.")
            }

            Result.success(
                ExportedVideoEntity(
                    id = UUID.randomUUID().toString(),
                    projectId = config.projectId,
                    fileName = safeName,
                    mediaStoreUriString = insertedUri.toString(),
                    width = verification.width,
                    height = verification.height,
                    fps = config.fps,
                    codec = config.codec.label,
                    durationMs = verification.durationMs,
                    fileSizeBytes = verification.fileSizeBytes,
                    exportedAtMs = System.currentTimeMillis(),
                    hasAudio = verification.hasAudioTrack
                )
            )
        } catch (e: Exception) {
            if (insertedUri != null) {
                runCatching { resolver.delete(insertedUri, null, null) }
            }
            Result.failure(e)
        }
    }

    fun sanitizeMp4FileName(raw: String): String {
        val base = raw.trim()
            .ifEmpty { "Documentary_Export" }
            .replace(Regex("[^a-zA-Z0-9_\\-. ]"), "_")
            .replace(" ", "_")
        return if (base.endsWith(".mp4", ignoreCase = true)) base else "$base.mp4"
    }
}
