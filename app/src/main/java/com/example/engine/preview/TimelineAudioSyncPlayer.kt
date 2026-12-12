package com.example.engine.preview

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.model.AudioClip
import com.example.data.model.AudioTrackType
import com.example.data.model.DocumentaryProjectData
import com.example.engine.render.RenderMath

/**
 * Synchronizes multi-track audio playback (Voiceover + Background Music) with the timeline playhead
 * using Media3 ExoPlayer instances, honoring trim, offset, volume, mute, fade-in/out, and playback speed.
 */
class TimelineAudioSyncPlayer(private val context: Context) {

    private data class TrackSlot(
        var clipId: String,
        var uriString: String,
        val player: ExoPlayer
    )

    private val slots = mutableMapOf<String, TrackSlot>()
    private var singlePreviewPlayer: ExoPlayer? = null

    fun syncPlayback(
        project: DocumentaryProjectData,
        playheadUs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float
    ) {
        val timelineMs = playheadUs / 1000L
        val activeAudioClips = project.audioClips.filter { clip ->
            clip.isAvailable && !clip.muted &&
                ((clip.trackType == AudioTrackType.VOICEOVER && project.trackState.voiceoverVisible) ||
                    (clip.trackType == AudioTrackType.MUSIC && project.trackState.musicVisible))
        }

        val activeIds = activeAudioClips.map { it.id }.toSet()
        val staleIds = slots.keys.filter { it !in activeIds }
        staleIds.forEach { id ->
            slots.remove(id)?.player?.release()
        }

        for (clip in activeAudioClips) {
            val slot = slots.getOrPut(clip.id) {
                val p = ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(Uri.parse(clip.uriString)))
                    prepare()
                }
                TrackSlot(clip.id, clip.uriString, p)
            }
            if (slot.uriString != clip.uriString) {
                slot.uriString = clip.uriString
                slot.player.setMediaItem(MediaItem.fromUri(Uri.parse(clip.uriString)))
                slot.player.prepare()
            }

            val player = slot.player
            val gain = RenderMath.evaluateAudioGainAtTimelineMs(clip, timelineMs)
            player.volume = gain.coerceIn(0f, 1f)
            player.playbackParameters = PlaybackParameters(playbackSpeed)

            val clipStart = clip.timelineOffsetMs
            val clipEnd = clip.timelineOffsetMs + clip.effectiveDurationMs
            val inWindow = timelineMs in clipStart..clipEnd

            if (isPlaying && inWindow) {
                val targetMediaPosMs = (clip.trimStartMs + (timelineMs - clipStart)).coerceAtLeast(0L)
                if (kotlin.math.abs(player.currentPosition - targetMediaPosMs) > 260L) {
                    player.seekTo(targetMediaPosMs)
                }
                if (!player.isPlaying) {
                    player.play()
                }
            } else {
                if (player.isPlaying) {
                    player.pause()
                }
                if (inWindow) {
                    val targetMediaPosMs = (clip.trimStartMs + (timelineMs - clipStart)).coerceAtLeast(0L)
                    if (kotlin.math.abs(player.currentPosition - targetMediaPosMs) > 260L) {
                        player.seekTo(targetMediaPosMs)
                    }
                }
            }
        }
    }

    fun previewSingleClip(clip: AudioClip, play: Boolean) {
        if (!play) {
            singlePreviewPlayer?.pause()
            return
        }
        val player = singlePreviewPlayer ?: ExoPlayer.Builder(context).build().also {
            singlePreviewPlayer = it
        }
        player.setMediaItem(MediaItem.fromUri(Uri.parse(clip.uriString)))
        player.prepare()
        player.seekTo(clip.trimStartMs.coerceAtLeast(0L))
        player.volume = if (clip.muted) 0f else clip.volume.coerceIn(0f, 1f)
        player.play()
    }

    fun stopSinglePreview() {
        singlePreviewPlayer?.pause()
    }

    fun pauseAll() {
        slots.values.forEach { it.player.pause() }
    }

    fun release() {
        slots.values.forEach { runCatching { it.player.release() } }
        slots.clear()
        runCatching { singlePreviewPlayer?.release() }
        singlePreviewPlayer = null
    }
}
