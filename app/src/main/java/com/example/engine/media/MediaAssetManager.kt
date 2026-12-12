package com.example.engine.media

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.PointF
import android.media.FaceDetector
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.OpenableColumns
import android.util.LruCache
import android.media.ExifInterface
import com.example.data.model.AudioClip
import com.example.data.model.AudioTrackType
import com.example.data.model.ProjectImageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MediaAssetManager(private val context: Context) {

    // Bounded bitmap cache sized to 1/8th of available VM memory
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheSizeKb = (maxMemoryKb / 8).coerceIn(4 * 1024, 64 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun takePersistableReadPermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Photo Picker or temporary providers may not support persistable permissions; handled gracefully
        } catch (_: IllegalArgumentException) {
        }
    }

    suspend fun inspectImportedImage(uri: Uri, imageNumber: Int): ProjectImageItem = withContext(Dispatchers.IO) {
        takePersistableReadPermission(uri)
        val resolver = context.contentResolver
        val (displayName, fileSize) = queryDisplayNameAndSize(resolver, uri)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }

        val width = bounds.outWidth.coerceAtLeast(0)
        val height = bounds.outHeight.coerceAtLeast(0)
        val fingerprint = computeDuplicateFingerprint(resolver, uri, width, height, fileSize)

        ProjectImageItem(
            imageNumber = imageNumber,
            uriString = uri.toString(),
            displayName = displayName.ifBlank { "Image_$imageNumber" },
            width = width,
            height = height,
            fileSizeBytes = fileSize,
            duplicateFingerprint = fingerprint,
            isAvailable = width > 0 && height > 0
        )
    }

    suspend fun inspectImportedAudio(uri: Uri, trackType: AudioTrackType): AudioClip = withContext(Dispatchers.IO) {
        takePersistableReadPermission(uri)
        val resolver = context.contentResolver
        val (displayName, _) = queryDisplayNameAndSize(resolver, uri)
        val mimeType = resolver.getType(uri) ?: "audio/mpeg"

        val durationMs = extractAudioDurationMs(uri)
        val peaks = extractAudioWaveformPeaks(uri, targetBins = 72)

        AudioClip(
            trackType = trackType,
            uriString = uri.toString(),
            displayName = displayName.ifBlank { "${trackType.label}.mp3" },
            mimeType = mimeType,
            durationMs = durationMs,
            trimStartMs = 0L,
            trimEndMs = durationMs,
            timelineOffsetMs = 0L,
            waveformPeaks = peaks,
            isAvailable = durationMs > 0L
        )
    }

    fun checkUriAvailable(uriString: String): Boolean {
        return try {
            val uri = Uri.parse(uriString)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun loadSampledBitmap(uriString: String, maxDimensionPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "${uriString}_$maxDimensionPx"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        val resolver = context.contentResolver

        val decoded = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx, maxDimensionPx)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var raw = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null

            val exifRotation = readExifRotation(resolver, uri)
            if (exifRotation != 0) {
                val matrix = Matrix().apply { postRotate(exifRotation.toFloat()) }
                val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                if (rotated != raw) raw.recycle()
                raw = rotated
            }

            // Downscale precisely to maxDimensionPx if still larger
            val longest = max(raw.width, raw.height)
            if (longest > maxDimensionPx && maxDimensionPx > 0) {
                val scale = maxDimensionPx.toFloat() / longest.toFloat()
                val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
                val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                if (scaled != raw) raw.recycle()
                raw = scaled
            }
            raw
        }.getOrNull()

        if (decoded != null) {
            bitmapCache.put(cacheKey, decoded)
        }
        decoded
    }

    /**
     * On-device face detection using Android's built-in FaceDetector (works offline with zero external API).
     * Falls back safely to null (center focus) if no face is detected or decoding fails.
     */
    suspend fun detectPrimaryFaceCenterNormalized(uriString: String): PointF? = withContext(Dispatchers.IO) {
        val sampled = loadSampledBitmap(uriString, 640) ?: return@withContext null
        return@withContext runCatching {
            val evenWidth = (sampled.width / 2) * 2
            val evenHeight = (sampled.height / 2) * 2
            if (evenWidth < 16 || evenHeight < 16) return@runCatching null

            val rgb565 = Bitmap.createBitmap(evenWidth, evenHeight, Bitmap.Config.RGB_565)
            val canvas = Canvas(rgb565)
            canvas.drawBitmap(sampled, 0f, 0f, null)

            val detector = FaceDetector(evenWidth, evenHeight, 3)
            val faces = arrayOfNulls<FaceDetector.Face>(3)
            val count = detector.findFaces(rgb565, faces)
            rgb565.recycle()

            if (count > 0) {
                val best = faces.filterNotNull().maxByOrNull { it.confidence() }
                if (best != null) {
                    val mid = PointF()
                    best.getMidPoint(mid)
                    PointF(
                        (mid.x / evenWidth.toFloat()).coerceIn(0.15f, 0.85f),
                        (mid.y / evenHeight.toFloat()).coerceIn(0.15f, 0.85f)
                    )
                } else null
            } else null
        }.getOrNull()
    }

    fun clearBitmapCache() {
        bitmapCache.evictAll()
    }

    fun getAppCacheSizeBytes(): Long {
        fun dirSize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        return dirSize(context.cacheDir) + dirSize(context.externalCacheDir)
    }

    fun clearAppTempCache(): Long {
        clearBitmapCache()
        val before = getAppCacheSizeBytes()
        runCatching {
            context.cacheDir.listFiles()?.forEach { child ->
                if (child.name != "export_temp") {
                    child.deleteRecursively()
                }
            }
        }
        return (before - getAppCacheSizeBytes()).coerceAtLeast(0L)
    }

    fun getAvailableInternalStorageBytes(): Long {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    fun getTotalInternalStorageBytes(): Long {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.totalBytes
        } catch (_: Exception) {
            0L
        }
    }

    private fun extractAudioDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durStr?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractAudioWaveformPeaks(uri: Uri, targetBins: Int): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return List(targetBins) { 0.35f }

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return List(targetBins) { 0.35f }
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val binMax = FloatArray(targetBins)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var framesProcessed = 0

            // Sample up to ~350 decoded buffers evenly or sequentially for fast responsive waveform generation
            while (!outputDone && framesProcessed < 1200) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000)
                if (outIdx >= 0) {
                    val outBuf: ByteBuffer? = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        var peak = 0
                        val step = max(1, shorts.remaining() / 64)
                        var idx = 0
                        while (idx < shorts.remaining()) {
                            val sample = abs(shorts.get(idx).toInt())
                            if (sample > peak) peak = sample
                            idx += step
                        }
                        val normPeak = (peak / 32768f).coerceIn(0.05f, 1f)
                        val bin = if (durationUs > 0L) {
                            ((bufferInfo.presentationTimeUs.toDouble() / durationUs.toDouble()) * targetBins)
                                .toInt()
                                .coerceIn(0, targetBins - 1)
                        } else {
                            (framesProcessed % targetBins)
                        }
                        if (normPeak > binMax[bin]) binMax[bin] = normPeak
                        framesProcessed++
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    break
                }
            }

            // Smooth empty bins if sparse
            for (i in binMax.indices) {
                if (binMax[i] <= 0.01f) {
                    binMax[i] = 0.12f
                }
            }
            binMax.toList()
        } catch (_: Exception) {
            List(targetBins) { idx -> 0.25f + 0.45f * ((idx % 5) / 5f) }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun queryDisplayNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String, Long> {
        var name = ""
        var size = 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: ""
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
        }
        return name to size
    }

    private fun computeDuplicateFingerprint(
        resolver: ContentResolver,
        uri: Uri,
        width: Int,
        height: Int,
        fileSize: Long
    ): String {
        val headBytes = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(256)
                val read = stream.read(buf)
                if (read > 0) buf.take(read).fold(0L) { acc, b -> acc * 31L + (b.toInt() and 0xFF) } else 0L
            } ?: 0L
        }.getOrDefault(0L)
        return "${width}x${height}_${fileSize}_$headBytes"
    }

    private fun readExifRotation(resolver: ContentResolver, uri: Uri): Int {
        return runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return max(1, inSampleSize)
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(java.util.Locale.US, "%.2f GB", gb)
        }
    }
}
