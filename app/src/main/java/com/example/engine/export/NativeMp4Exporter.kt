package com.example.engine.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ExportConfig
import com.example.data.model.ExportSessionState
import com.example.data.model.ExportStage
import com.example.data.repo.ProjectRepository
import com.example.engine.media.MediaAssetManager
import com.example.engine.render.AudioMixerEngine
import com.example.engine.render.EglFrameRenderer
import com.example.engine.render.RenderMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

class NativeMp4Exporter(
    private val context: Context,
    private val repository: ProjectRepository,
    private val mediaAssetManager: MediaAssetManager
) {
    suspend fun executeExport(
        project: DocumentaryProjectData,
        config: ExportConfig,
        sessionId: String,
        cancelled: AtomicBoolean,
        onStateUpdate: suspend (ExportSessionState) -> Unit
    ): ExportSessionState = withContext(Dispatchers.Default) {
        val startedAt = System.currentTimeMillis()
        val (outW, outH) = config.resolution.dimensionsFor(config.aspectRatio)
        val totalDurationUs = project.totalDurationUs.coerceAtLeast(1_000_000L)
        val totalFrames = max(1, ((totalDurationUs.toDouble() / 1_000_000.0) * config.fps).toInt())

        val exportDir = File(context.cacheDir, "export_temp").apply { mkdirs() }
        val tempVideoFile = File(exportDir, "${sessionId}_video.mp4")
        val tempAudioFile = File(exportDir, "${sessionId}_audio.m4a")
        val tempFinalFile = File(exportDir, "${sessionId}_final.mp4")

        var currentState = ExportSessionState(
            sessionId = sessionId,
            projectId = project.id,
            projectName = project.name,
            stage = ExportStage.VALIDATING,
            progressPercent = 2,
            totalFrames = totalFrames,
            outputWidth = outW,
            outputHeight = outH,
            fps = config.fps,
            codecLabel = config.codec.label,
            tempFilePath = tempFinalFile.absolutePath,
            startedAtMs = startedAt
        )

        suspend fun emit(
            stage: ExportStage = currentState.stage,
            progress: Int = currentState.progressPercent,
            frame: Int = currentState.currentFrame,
            estBytes: Long = currentState.estimatedSizeBytes,
            publishedUri: String? = currentState.publishedUriString,
            publishedName: String? = currentState.publishedDisplayName,
            errorMsg: String? = currentState.errorMessage,
            recoverable: Boolean = currentState.isRecoverableTempAvailable
        ) {
            val now = System.currentTimeMillis()
            val elapsed = now - startedAt
            val eta = if (progress in 5..98) {
                ((elapsed.toDouble() / progress.toDouble()) * (100 - progress)).toLong()
            } else null

            currentState = currentState.copy(
                stage = stage,
                progressPercent = progress.coerceIn(0, 100),
                currentFrame = frame,
                elapsedMs = elapsed,
                estimatedRemainingMs = eta,
                estimatedSizeBytes = estBytes,
                publishedUriString = publishedUri,
                publishedDisplayName = publishedName,
                errorMessage = errorMsg,
                updatedAtMs = now,
                isRecoverableTempAvailable = recoverable
            )
            repository.saveExportSession(currentState, config)
            onStateUpdate(currentState)
        }

        try {
            emit(stage = ExportStage.VALIDATING, progress = 3)
            if (cancelled.get()) throw InterruptedException("Cancelled by user")

            val caps = EncoderCapabilityChecker.probeCapabilities(context)
            val validation = EncoderCapabilityChecker.validateBeforeExport(
                context, project, config, caps, mediaAssetManager
            )
            if (!validation.canExport) {
                throw IllegalStateException(validation.blockingErrors.joinToString("\n"))
            }

            emit(
                stage = ExportStage.PREPARING,
                progress = 6,
                estBytes = validation.estimatedOutputBytes
            )
            if (cancelled.get()) throw InterruptedException("Cancelled by user")

            // 1. Render & Encode Video via OpenGL ES -> MediaCodec Surface
            emit(stage = ExportStage.RENDERING, progress = 8)
            encodeVideoWithOpenGl(
                project = project,
                config = config,
                outW = outW,
                outH = outH,
                totalFrames = totalFrames,
                totalDurationUs = totalDurationUs,
                outputVideoFile = tempVideoFile,
                cancelled = cancelled
            ) { frameIdx ->
                val pct = 8 + ((frameIdx.toFloat() / totalFrames.toFloat()) * 62f).toInt()
                val now = System.currentTimeMillis()
                if (frameIdx % 10 == 0 || frameIdx == totalFrames) {
                    val elapsed = now - startedAt
                    val eta = if (pct in 5..98) ((elapsed.toDouble() / pct.toDouble()) * (100 - pct)).toLong() else null
                    currentState = currentState.copy(
                        stage = ExportStage.RENDERING,
                        progressPercent = pct,
                        currentFrame = frameIdx,
                        elapsedMs = elapsed,
                        estimatedRemainingMs = eta,
                        updatedAtMs = now
                    )
                    onStateUpdate(currentState)
                }
            }

            if (cancelled.get()) throw InterruptedException("Cancelled by user")

            // 2. Mix & Encode Audio (if active audio tracks exist)
            val hasAudio = config.includeAudio && AudioMixerEngine.hasActiveAudio(project)
            if (hasAudio) {
                emit(stage = ExportStage.ENCODING, progress = 72, frame = totalFrames)
                AudioMixerEngine.mixAndEncodeAac(
                    context = context,
                    project = project,
                    totalDurationUs = totalDurationUs,
                    outputAudioFile = tempAudioFile,
                    cancelled = cancelled
                ) { audioProg ->
                    val pct = 72 + (audioProg * 14f).toInt()
                    currentState = currentState.copy(
                        stage = ExportStage.ENCODING,
                        progressPercent = pct,
                        elapsedMs = System.currentTimeMillis() - startedAt
                    )
                }
                emit(stage = ExportStage.ENCODING, progress = 86)
            } else {
                emit(stage = ExportStage.ENCODING, progress = 86, frame = totalFrames)
            }

            if (cancelled.get()) throw InterruptedException("Cancelled by user")

            // 3. Mux video + audio tracks into final MP4 container
            emit(stage = ExportStage.MUXING, progress = 88)
            muxTracks(
                videoFile = tempVideoFile,
                audioFile = if (hasAudio && tempAudioFile.exists()) tempAudioFile else null,
                outputMp4 = tempFinalFile
            )

            // Clean up intermediate elementary files immediately
            runCatching { tempVideoFile.delete() }
            runCatching { tempAudioFile.delete() }

            if (cancelled.get()) throw InterruptedException("Cancelled by user")

            // 4. Verify MP4 integrity & playability
            emit(stage = ExportStage.VERIFYING, progress = 93, recoverable = tempFinalFile.exists())
            val verification = Mp4VerifierAndPublisher.verifyMp4File(
                file = tempFinalFile,
                expectedWidth = outW,
                expectedHeight = outH,
                expectedDurationMs = totalDurationUs / 1000L,
                expectAudioTrack = hasAudio
            )
            if (!verification.isValid) {
                throw IllegalStateException(verification.failureReason ?: "Final MP4 verification failed.")
            }

            // 5. Publish verified MP4 to MediaStore Movies/DocumentaryVideoMaker/
            emit(
                stage = ExportStage.PUBLISHING,
                progress = 96,
                estBytes = verification.fileSizeBytes,
                recoverable = true
            )
            val publishResult = Mp4VerifierAndPublisher.publishToMediaStore(
                context = context,
                verifiedFile = tempFinalFile,
                config = config,
                verification = verification
            )

            val exportedEntity = publishResult.getOrElse { err ->
                // Preserve recoverable temp MP4 so user can retry saving without re-rendering!
                throw IllegalStateException("Saved temp render is valid, but MediaStore publish failed: ${err.message}")
            }

            repository.recordExportedVideo(exportedEntity)
            repository.markProjectExported(project.id)

            // Temp file only deleted after MediaStore publish succeeds
            runCatching { tempFinalFile.delete() }

            emit(
                stage = ExportStage.COMPLETED,
                progress = 100,
                frame = totalFrames,
                estBytes = exportedEntity.fileSizeBytes,
                publishedUri = exportedEntity.mediaStoreUriString,
                publishedName = exportedEntity.fileName,
                recoverable = false
            )
            return@withContext currentState
        } catch (_: InterruptedException) {
            runCatching { tempVideoFile.delete() }
            runCatching { tempAudioFile.delete() }
            runCatching { tempFinalFile.delete() }
            emit(
                stage = ExportStage.CANCELLED,
                errorMsg = "Export cancelled.",
                recoverable = false
            )
            return@withContext currentState
        } catch (e: Throwable) {
            runCatching { tempVideoFile.delete() }
            runCatching { tempAudioFile.delete() }
            val hasRecoverableFinal = tempFinalFile.exists() && tempFinalFile.length() > 1024L
            emit(
                stage = ExportStage.FAILED,
                errorMsg = e.message ?: "Unexpected export failure.",
                recoverable = hasRecoverableFinal
            )
            return@withContext currentState
        }
    }

    suspend fun retryPublishFromTemp(
        tempFilePath: String,
        config: ExportConfig,
        sessionId: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val file = File(tempFilePath)
        val (outW, outH) = config.resolution.dimensionsFor(config.aspectRatio)
        val verification = Mp4VerifierAndPublisher.verifyMp4File(
            file = file,
            expectedWidth = outW,
            expectedHeight = outH,
            expectedDurationMs = 0L,
            expectAudioTrack = false
        )
        if (!verification.isValid) {
            return@withContext Result.failure(IllegalStateException(verification.failureReason ?: "Temp MP4 is invalid."))
        }
        val res = Mp4VerifierAndPublisher.publishToMediaStore(context, file, config, verification)
        res.onSuccess { entity ->
            repository.recordExportedVideo(entity)
            repository.markProjectExported(config.projectId)
            repository.dismissInterruptedSession(sessionId, deleteTempFile = true)
        }
        res.map { it.mediaStoreUriString }
    }

    private suspend fun encodeVideoWithOpenGl(
        project: DocumentaryProjectData,
        config: ExportConfig,
        outW: Int,
        outH: Int,
        totalFrames: Int,
        totalDurationUs: Long,
        outputVideoFile: File,
        cancelled: AtomicBoolean,
        onFrameEncoded: suspend (Int) -> Unit
    ) {
        val mime = config.codec.mimeType
        val format = MediaFormat.createVideoFormat(mime, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, config.effectiveBitrateBps())
            setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var renderer: EglFrameRenderer? = null

        try {
            encoder = MediaCodec.createEncoderByType(mime)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            encoder.start()

            renderer = EglFrameRenderer(context, inputSurface, outW, outH)
            muxer = MediaMuxer(outputVideoFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var trackIndex = -1
            var muxerStarted = false
            val bufferInfo = MediaCodec.BufferInfo()
            val maxDecodeDim = max(outW, outH).coerceAtLeast(1080)

            fun drainVideoEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    encoder.signalEndOfInputStream()
                }
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val encoded = encoder.getOutputBuffer(outIdx)
                            if (encoded != null && bufferInfo.size > 0 &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                encoded.position(bufferInfo.offset)
                                encoded.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            // Cache decoded bitmaps synchronously via runBlocking on IO or pre-fetched per-frame
            val bitmapCacheLocal = HashMap<String, android.graphics.Bitmap>(4)

            for (frameIdx in 0 until totalFrames) {
                if (cancelled.get()) throw InterruptedException("Cancelled by user")

                val ptsUs = (frameIdx.toLong() * 1_000_000L) / config.fps.toLong()
                val clampedPtsUs = ptsUs.coerceAtMost(totalDurationUs)
                val frameState = RenderMath.evaluateFrame(project, clampedPtsUs)

                // Pre-load needed bitmaps outside GL draw if not cached
                val neededIds = listOfNotNull(
                    frameState.primaryClip?.imageId,
                    frameState.outgoingClip?.imageId
                ).distinct()

                for (id in neededIds) {
                    if (!bitmapCacheLocal.containsKey(id)) {
                        val imgItem = project.images.firstOrNull { it.id == id }
                        if (imgItem != null) {
                            val bmp = mediaAssetManager.loadSampledBitmap(imgItem.uriString, maxDecodeDim)
                            if (bmp != null) {
                                if (bitmapCacheLocal.size >= 4) {
                                    val firstKey = bitmapCacheLocal.keys.first()
                                    bitmapCacheLocal.remove(firstKey)
                                }
                                bitmapCacheLocal[id] = bmp
                            }
                        }
                    }
                }

                renderer.renderFrame(
                    project = project,
                    frameState = frameState,
                    presentationTimeNs = clampedPtsUs * 1_000L
                ) { item ->
                    bitmapCacheLocal[item.id]
                }

                drainVideoEncoder(false)
                onFrameEncoded(frameIdx + 1)
            }

            drainVideoEncoder(true)
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
        } finally {
            runCatching { renderer?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.release() }
        }
    }

    private fun muxTracks(
        videoFile: File,
        audioFile: File?,
        outputMp4: File
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = if (audioFile != null) MediaExtractor() else null
        var muxer: MediaMuxer? = null

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            var vSrcIdx = -1
            var vFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val f = videoExtractor.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("video/")) {
                    vSrcIdx = i
                    vFormat = f
                    break
                }
            }
            require(vSrcIdx >= 0 && vFormat != null) { "Missing elementary video track during muxing." }
            videoExtractor.selectTrack(vSrcIdx)

            var aSrcIdx = -1
            var aFormat: MediaFormat? = null
            if (audioExtractor != null && audioFile != null) {
                audioExtractor.setDataSource(audioFile.absolutePath)
                for (i in 0 until audioExtractor.trackCount) {
                    val f = audioExtractor.getTrackFormat(i)
                    if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                        aSrcIdx = i
                        aFormat = f
                        break
                    }
                }
                if (aSrcIdx >= 0) audioExtractor.selectTrack(aSrcIdx)
            }

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vDstIdx = muxer.addTrack(vFormat)
            val aDstIdx = if (aFormat != null) muxer.addTrack(aFormat) else -1
            muxer.start()

            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            // Copy all video samples
            while (true) {
                buffer.clear()
                val size = videoExtractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(vDstIdx, buffer, info)
                videoExtractor.advance()
            }

            // Copy all audio samples
            if (audioExtractor != null && aDstIdx >= 0) {
                while (true) {
                    buffer.clear()
                    val size = audioExtractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = audioExtractor.sampleTime
                    info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    muxer.writeSampleData(aDstIdx, buffer, info)
                    audioExtractor.advance()
                }
            }

            muxer.stop()
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor?.release() }
            runCatching { muxer?.release() }
        }
    }
}
