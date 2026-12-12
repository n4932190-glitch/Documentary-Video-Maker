package com.example.engine.render

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.example.data.model.AudioClip
import com.example.data.model.AudioTrackType
import com.example.data.model.DocumentaryProjectData
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tanh

object AudioMixerEngine {

    private const val TARGET_SAMPLE_RATE = 44_100
    private const val TARGET_CHANNELS = 2
    private const val AAC_BITRATE = 192_000
    private const val CHUNK_FRAMES = 1024 // Standard AAC frame size

    fun hasActiveAudio(project: DocumentaryProjectData): Boolean {
        return project.audioClips.any { clip ->
            !clip.muted && clip.isAvailable && clip.effectiveDurationMs > 0L &&
                ((clip.trackType == AudioTrackType.VOICEOVER && project.trackState.voiceoverVisible) ||
                    (clip.trackType == AudioTrackType.MUSIC && project.trackState.musicVisible))
        }
    }

    /**
     * Decodes, trims, resamples, mixes (Voiceover + Music with fades & offsets), and encodes AAC
     * into [outputAudioFile] matching the exact [totalDurationUs] of the video timeline.
     * Streams in bounded 1024-frame chunks without holding full audio tracks in RAM.
     */
    fun mixAndEncodeAac(
        context: Context,
        project: DocumentaryProjectData,
        totalDurationUs: Long,
        outputAudioFile: File,
        cancelled: AtomicBoolean,
        onProgress: (Float) -> Unit
    ) {
        val activeClips = project.audioClips.filter { clip ->
            !clip.muted && clip.isAvailable && clip.effectiveDurationMs > 0L &&
                ((clip.trackType == AudioTrackType.VOICEOVER && project.trackState.voiceoverVisible) ||
                    (clip.trackType == AudioTrackType.MUSIC && project.trackState.musicVisible))
        }

        val decoders = activeClips.mapNotNull { clip ->
            runCatching { StreamingClipDecoder(context, clip) }.getOrNull()
        }

        val aacFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            TARGET_SAMPLE_RATE,
            TARGET_CHANNELS
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AAC_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK_FRAMES * TARGET_CHANNELS * 4)
        }

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null

        try {
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            encoder.configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(outputAudioFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var audioTrackIndex = -1
            var muxerStarted = false

            val totalSamplesTarget = ((totalDurationUs.toDouble() / 1_000_000.0) * TARGET_SAMPLE_RATE).toLong()
            var sampleCursor = 0L

            val mixFloat = FloatArray(CHUNK_FRAMES * TARGET_CHANNELS)
            val pcmShort = ShortArray(CHUNK_FRAMES * TARGET_CHANNELS)
            val pcmByteBuf = ByteArray(CHUNK_FRAMES * TARGET_CHANNELS * 2)
            val outInfo = MediaCodec.BufferInfo()

            fun drainEncoder(endOfStream: Boolean) {
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(outInfo, if (endOfStream) 10_000 else 0)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                audioTrackIndex = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val encodedBuf = encoder.getOutputBuffer(outIdx)
                            if (encodedBuf != null && outInfo.size > 0 &&
                                (outInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                muxerStarted
                            ) {
                                encodedBuf.position(outInfo.offset)
                                encodedBuf.limit(outInfo.offset + outInfo.size)
                                muxer.writeSampleData(audioTrackIndex, encodedBuf, outInfo)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((outInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            while (sampleCursor < totalSamplesTarget) {
                if (cancelled.get()) throw InterruptedException("Export cancelled")

                val framesThisChunk = min(CHUNK_FRAMES.toLong(), totalSamplesTarget - sampleCursor).toInt()
                mixFloat.fill(0f)

                val chunkStartMs = (sampleCursor * 1000L) / TARGET_SAMPLE_RATE
                val chunkEndMs = ((sampleCursor + framesThisChunk) * 1000L) / TARGET_SAMPLE_RATE

                for (decoder in decoders) {
                    val clip = decoder.clip
                    val clipStart = clip.timelineOffsetMs
                    val clipEnd = clip.timelineOffsetMs + clip.effectiveDurationMs
                    if (chunkEndMs < clipStart || chunkStartMs > clipEnd) continue

                    for (f in 0 until framesThisChunk) {
                        val absSample = sampleCursor + f
                        val timelineMs = (absSample * 1000L) / TARGET_SAMPLE_RATE
                        if (timelineMs in clipStart..clipEnd) {
                            val (left, right) = decoder.nextStereoSample(timelineMs)
                            val gain = RenderMath.evaluateAudioGainAtTimelineMs(clip, timelineMs)
                            mixFloat[f * 2] += left * gain
                            mixFloat[f * 2 + 1] += right * gain
                        }
                    }
                }

                // Soft limit and pack into little-endian 16-bit PCM
                for (i in 0 until framesThisChunk * TARGET_CHANNELS) {
                    val limited = if (mixFloat[i] > 1f || mixFloat[i] < -1f) {
                        tanh(mixFloat[i].toDouble()).toFloat()
                    } else {
                        mixFloat[i]
                    }
                    pcmShort[i] = (limited * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                }
                ByteBuffer.wrap(pcmByteBuf).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    .put(pcmShort, 0, framesThisChunk * TARGET_CHANNELS)

                val ptsUs = (sampleCursor * 1_000_000L) / TARGET_SAMPLE_RATE
                val inIdx = encoder.dequeueInputBuffer(15_000)
                if (inIdx >= 0) {
                    val inBuf = encoder.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        inBuf.clear()
                        val byteCount = framesThisChunk * TARGET_CHANNELS * 2
                        inBuf.put(pcmByteBuf, 0, byteCount)
                        encoder.queueInputBuffer(inIdx, 0, byteCount, ptsUs, 0)
                    }
                }
                drainEncoder(false)

                sampleCursor += framesThisChunk
                onProgress((sampleCursor.toFloat() / totalSamplesTarget.coerceAtLeast(1L)).coerceIn(0f, 1f))
            }

            // Queue EOS
            val eosIdx = encoder.dequeueInputBuffer(15_000)
            if (eosIdx >= 0) {
                val ptsUs = (sampleCursor * 1_000_000L) / TARGET_SAMPLE_RATE
                encoder.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainEncoder(true)

            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
        } finally {
            decoders.forEach { runCatching { it.release() } }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.release() }
        }
    }

    private class StreamingClipDecoder(
        context: Context,
        val clip: AudioClip
    ) {
        private val extractor = MediaExtractor()
        private var decoder: MediaCodec? = null
        private var srcSampleRate = TARGET_SAMPLE_RATE
        private var srcChannels = TARGET_CHANNELS

        private var pcmQueue = FloatArray(0)
        private var queueReadPos = 0
        private var queueWritePos = 0
        private var inputDone = false
        private var outputDone = false
        private var initializedSeek = false

        init {
            extractor.setDataSource(context, Uri.parse(clip.uriString), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            require(trackIndex >= 0 && format != null) { "No audio track found in ${clip.displayName}" }

            extractor.selectTrack(trackIndex)
            srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            val mime = format.getString(MediaFormat.KEY_MIME)!!

            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            pcmQueue = FloatArray(TARGET_SAMPLE_RATE * TARGET_CHANNELS) // 1s rolling ring/staging buffer
        }

        fun nextStereoSample(timelineMs: Long): Pair<Float, Float> {
            if (!initializedSeek) {
                initializedSeek = true
                if (clip.trimStartMs > 0L) {
                    extractor.seekTo(clip.trimStartMs * 1_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }
            }

            while (queueReadPos + 1 >= queueWritePos && !outputDone) {
                decodeMore()
            }

            return if (queueReadPos + 1 < queueWritePos) {
                val l = pcmQueue[queueReadPos]
                val r = pcmQueue[queueReadPos + 1]
                queueReadPos += 2
                l to r
            } else {
                0f to 0f
            }
        }

        private fun decodeMore() {
            val dec = decoder ?: run {
                outputDone = true
                return
            }

            // Compact staging buffer if needed
            if (queueReadPos > 0) {
                val remaining = queueWritePos - queueReadPos
                if (remaining > 0) {
                    System.arraycopy(pcmQueue, queueReadPos, pcmQueue, 0, remaining)
                }
                queueWritePos = remaining
                queueReadPos = 0
            }

            val info = MediaCodec.BufferInfo()
            var loops = 0
            while (queueWritePos < TARGET_SAMPLE_RATE && !outputDone && loops < 32) {
                loops++
                if (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = dec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                dec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(info, 5_000)
                if (outIdx >= 0) {
                    val outBuf = dec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        val ptsMs = info.presentationTimeUs / 1000L
                        val clipEndSourceMs = if (clip.trimEndMs > 0L) clip.trimEndMs else clip.durationMs
                        if (ptsMs >= clip.trimStartMs - 100L && (clipEndSourceMs <= 0L || ptsMs <= clipEndSourceMs + 100L)) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            appendResampledPcm(outBuf)
                        }
                    }
                    dec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val newFmt = dec.outputFormat
                    if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcSampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        srcChannels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    outputDone = true
                }
            }
        }

        private fun appendResampledPcm(buf: ByteBuffer) {
            val shorts = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val totalShorts = shorts.remaining()
            val srcFrames = totalShorts / srcChannels
            if (srcFrames <= 0) return

            val ratio = TARGET_SAMPLE_RATE.toDouble() / srcSampleRate.toDouble()
            val outFrames = (srcFrames * ratio).toInt().coerceAtLeast(1)
            val needed = queueWritePos + outFrames * 2
            if (needed > pcmQueue.size) {
                pcmQueue = pcmQueue.copyOf(maxOf(needed, pcmQueue.size * 2))
            }

            for (of in 0 until outFrames) {
                val srcPos = (of / ratio).toFloat()
                val idx0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
                val idx1 = (idx0 + 1).coerceIn(0, srcFrames - 1)
                val frac = srcPos - idx0

                val l0 = shorts.get(idx0 * srcChannels) / 32768f
                val l1 = shorts.get(idx1 * srcChannels) / 32768f
                val r0 = if (srcChannels > 1) shorts.get(idx0 * srcChannels + 1) / 32768f else l0
                val r1 = if (srcChannels > 1) shorts.get(idx1 * srcChannels + 1) / 32768f else l1

                pcmQueue[queueWritePos++] = l0 + (l1 - l0) * frac
                pcmQueue[queueWritePos++] = r0 + (r1 - r0) * frac
            }
        }

        fun release() {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }
}
