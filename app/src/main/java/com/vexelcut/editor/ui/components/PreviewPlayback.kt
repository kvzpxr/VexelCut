package com.vexelcut.editor.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.withFrameNanos
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.vexelcut.editor.model.MediaClip
import com.vexelcut.editor.model.MediaType
import com.vexelcut.editor.model.TimelineMath
import com.vexelcut.editor.model.VideoProject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What the preview should be showing: a clip and a position inside its file. */
internal data class ShownFrame(val clip: MediaClip, val sourceMs: Long)

/** A player that seeks to the exact frame, not merely to the nearest key frame. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun buildPreviewPlayer(context: Context): ExoPlayer {
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(1500, 5000, 250, 500)
        .build()
    return ExoPlayer.Builder(context)
        .setLoadControl(loadControl)
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_OFF
            setSeekParameters(SeekParameters.EXACT)
        }
}

/** Keeps the main player on the clip and frame that are under the line. */
internal class PreviewController(val player: ExoPlayer) {
    var loadedUri: String? = null
        private set
    private var activeClipId: String? = null

    private fun load(uri: String, sourceMs: Long) {
        loadedUri = uri
        player.setMediaItem(MediaItem.fromUri(Uri.parse(uri)))
        player.prepare()
        player.seekTo(sourceMs)
    }

    /** Paused: show exactly this frame. */
    fun showFrame(clip: MediaClip, sourceMs: Long) {
        player.playWhenReady = false
        activeClipId = clip.id
        // Seeking to the very end of a file shows nothing new, so stop one frame short.
        val last = (clip.trimEndMs - 30L).coerceAtLeast(clip.trimStartMs)
        val target = sourceMs.coerceAtMost(last).coerceAtLeast(0L)
        if (clip.uriString != loadedUri) {
            load(clip.uriString, target)
            return
        }
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (abs(player.currentPosition - target) > 1L) player.seekTo(target)
    }

    /** Playing: start or carry on with [clip]; seeks only when the player is somewhere else. */
    fun playFrom(clip: MediaClip, sourceMs: Long) {
        player.setPlaybackSpeed(clip.speed.coerceIn(0.25f, 4f))
        player.volume = if (clip.isMuted) 0f else clip.volume.coerceIn(0f, 1f)
        if (clip.uriString != loadedUri) {
            load(clip.uriString, sourceMs)
        } else if (clip.id != activeClipId) {
            // Two halves of a split clip follow on without any seek.
            val tolerance = if (activeClipId == null) 30L else 150L
            if (activeClipId == null && player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED || abs(player.currentPosition - sourceMs) > tolerance) {
                player.seekTo(sourceMs)
            }
        }
        activeClipId = clip.id
        if (!player.playWhenReady) player.play()
    }

    fun pause() {
        player.playWhenReady = false
    }

    /** The line was moved by hand, so check the player's position again. */
    fun resync() {
        activeClipId = null
    }
}

/**
 * Moves the line while playing. For video the player is the clock, for photos the
 * display's frame time is, so the line never drifts away from what is on screen.
 * Returns at the end of the timeline; cancel the coroutine to stop earlier.
 */
internal suspend fun runPlayback(
    controller: PreviewController,
    music: ExoPlayer,
    project: () -> VideoProject,
    linePosition: () -> Long,
    onPosition: (Long) -> Unit,
    onEnded: () -> Unit
) {
    var position = linePosition().toDouble()
    var pushed = linePosition()
    controller.resync()
    music.playWhenReady = false
    var previous = withFrameNanos { it }
    while (true) {
        val frame = withFrameNanos { it }
        val elapsedMs = ((frame - previous) / 1_000_000.0).coerceIn(0.0, 100.0)
        previous = frame

        val line = linePosition()
        if (line != pushed) {
            position = line.toDouble()
            pushed = line
            controller.resync()
            music.playWhenReady = false
        }
        val current = project()
        val spans = TimelineMath.layout(current.clips)
        val total = spans.lastOrNull()?.endMs ?: 0L
        val span = TimelineMath.spanAt(spans, position.toLong())
        if (span == null || position >= total) break
        val clip = current.clips[span.index]

        if (clip.type == MediaType.IMAGE) {
            controller.pause()
            position += elapsedMs
        } else {
            val wanted = TimelineMath.sourceMsAt(clip, (position - span.startMs).toLong())
            controller.playFrom(clip, wanted)
            val player = controller.player
            if (player.playerError != null) {
                // A file the player cannot read is stepped over by the clock instead of stopping the line.
                position += elapsedMs
            } else if (player.playbackState == Player.STATE_ENDED) {
                position = span.endMs.toDouble()
            } else if (player.playbackState == Player.STATE_READY) {
                val source = player.currentPosition
                if (source >= clip.trimEndMs - 8L) {
                    position = span.endMs.toDouble()
                } else if (source >= clip.trimStartMs) {
                    position = max(position, span.startMs + TimelineMath.localMsAt(clip, source))
                        .coerceAtMost(span.endMs - 1.0)
                }
            }
        }
        if (position >= total) break
        pushed = position.toLong()
        onPosition(pushed)
        syncMusic(music, current, pushed, total)
    }
    controller.pause()
    music.playWhenReady = false
    onEnded()
}

private fun syncMusic(music: ExoPlayer, project: VideoProject, positionMs: Long, totalMs: Long) {
    val track = project.backgroundAudio
    val end = if (track.durationMs > 0L) min(track.durationMs, totalMs) else totalMs
    if (track.uriString.isNullOrBlank() || positionMs >= end) {
        music.playWhenReady = false
        return
    }
    val adrift = music.playbackState == Player.STATE_READY && abs(music.currentPosition - positionMs) > 300L
    if (!music.playWhenReady || adrift) {
        music.seekTo(positionMs)
        music.playWhenReady = true
    }
}
