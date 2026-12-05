package moe.megurine.music.music

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal class CrossfadeController(
    private val scope: CoroutineScope,
    private val activePlayer: () -> ExoPlayer?,
    private val canTransition: () -> Boolean,
    private val createStandby: (MediaItem) -> ExoPlayer,
    private val releasePlayer: (ExoPlayer) -> Unit,
    private val promote: (ExoPlayer, ExoPlayer, Float) -> Unit,
    private val setActiveGain: (Float) -> Unit,
    private val playbackVolume: () -> Float,
) {
    private data class Target(
        val outgoingIndex: Int,
        val incomingIndex: Int,
        val outgoing: MediaItem,
        val incoming: MediaItem,
    )

    private data class Overlap(
        val outgoing: ExoPlayer,
        val incoming: ExoPlayer,
        val outgoingStart: Long,
        val incomingStart: Long,
        val duration: Long,
        var promoted: Boolean = false,
        var progress: Float = 0f,
    )

    var enabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            reset()
            restartMonitor()
        }

    var seconds: Int = 4
        set(value) {
            if (field == value) return
            field = value.coerceIn(MIN_SECONDS, MAX_SECONDS)
            reset()
        }

    private var target: Target? = null
    private var standby: ExoPlayer? = null
    private var overlap: Overlap? = null
    private var monitor: Job? = null

    fun onPlaybackIntentChanged(playWhenReady: Boolean) {
        val current = overlap ?: return
        if (!playWhenReady) {
            val secondary = if (current.promoted) current.outgoing else current.incoming
            secondary.pause()
        } else {
            restartMonitor()
        }
    }

    fun reset() {
        val current = overlap
        overlap = null
        val incoming = standby
        standby = null
        if (current != null) {
            if (current.promoted) releasePlayer(current.outgoing)
            else incoming?.let(releasePlayer)
            setActiveGain(1f)
        } else {
            incoming?.let(releasePlayer)
        }
        target = null
    }

    fun release() {
        monitor?.cancel()
        monitor = null
        reset()
    }

    private fun restartMonitor() {
        monitor?.cancel()
        monitor = if (!enabled) null else scope.launch {
            while (isActive) {
                tick()
                val player = activePlayer()
                val remaining = player?.let { it.duration - it.currentPosition }
                delay(when {
                    player?.playWhenReady != true -> 1_000L
                    overlap != null -> 20L
                    !player.isPlaying || remaining == null || remaining > 60_000L -> 1_000L
                    remaining > 35_000L -> 250L
                    else -> 40L
                })
            }
        }
    }

    private fun tick() {
        val player = activePlayer() ?: return
        val current = overlap
        val prepared = target
        if (current != null && prepared != null) {
            val incoming = standby ?: run { reset(); return }
            if (!canTransition() || player.playbackState == Player.STATE_IDLE ||
                player.playerError != null || player.repeatMode == Player.REPEAT_MODE_ONE ||
                incoming.currentMediaItemIndex != prepared.incomingIndex
            ) {
                reset()
                return
            }
            if (!player.playWhenReady) return
            if (current.outgoing.currentMediaItemIndex != prepared.outgoingIndex) {
                if (!current.promoted && player.currentMediaItemIndex == prepared.incomingIndex &&
                    isReady(incoming) && incoming.currentPosition > current.incomingStart
                ) {
                    promoteOnce(current, incoming, 1f)
                }
                reset()
                return
            }
            advance(current, incoming)
            return
        }

        val duration = player.duration
        val nextIndex = player.nextMediaItemIndex
        val item = player.currentMediaItem
        if (!canTransition() || !player.playWhenReady || duration <= 0 || duration == C.TIME_UNSET ||
            nextIndex !in 0 until player.mediaItemCount || nextIndex == player.currentMediaItemIndex ||
            player.repeatMode == Player.REPEAT_MODE_ONE || item == null || player.playerError != null
        ) {
            if (target != null) reset()
            return
        }
        val nextItem = player.getMediaItemAt(nextIndex)
        val next = Target(player.currentMediaItemIndex, nextIndex, item, nextItem)
        if (target != next) {
            reset()
            target = next
        }
        if (!player.isPlaying) return

        val remaining = duration - player.currentPosition
        val crossfadeDuration = seconds * 1_000L
        val start = (duration - crossfadeDuration).coerceAtLeast(0L)
        if (standby == null && player.currentPosition >= start - 5_000L) {
            standby = createStandby(nextItem).apply {
                volume = 0f
                repeatMode = player.repeatMode
                trackSelectionParameters = player.trackSelectionParameters
                setMediaItems(
                    List(player.mediaItemCount, player::getMediaItemAt),
                    nextIndex,
                    0L,
                )
                setPlaybackSpeed(player.playbackParameters.speed)
                prepare()
            }
        }
        val incoming = standby ?: return
        if (player.currentPosition < start || !isReady(incoming) || remaining <= 100L) return
        val incomingRemaining = incoming.duration - incoming.currentPosition
        if (incomingRemaining <= 100L) return
        overlap = Overlap(
            player, incoming, player.currentPosition, incoming.currentPosition,
            minOf(crossfadeDuration, remaining, incomingRemaining).coerceAtLeast(1L),
        )
        incoming.play()
    }

    private fun advance(current: Overlap, incoming: ExoPlayer) {
        val outgoing = current.outgoing
        if (incoming.playerError != null || incoming.playbackState == Player.STATE_ENDED) {
            reset()
            return
        }
        if (current.promoted) {
            outgoing.playWhenReady = incoming.isPlaying && !outgoing.isAtTrackEnd()
        } else {
            incoming.playWhenReady = outgoing.isPlaying
        }

        val outgoingProgress = ((outgoing.currentPosition - current.outgoingStart).toFloat() / current.duration)
            .coerceAtLeast(0f)
        val incomingProgress = ((incoming.currentPosition - current.incomingStart).toFloat() / current.duration)
            .coerceAtLeast(0f)
        val progress = max(current.progress, minOf(outgoingProgress, incomingProgress).coerceAtMost(1f))
        current.progress = progress
        val smoothed = progress * progress * (3f - 2f * progress)
        val angle = smoothed * Math.PI.toFloat() / 2f
        val outgoingGain = cos(angle)
        val incomingGain = sin(angle)
        val reachedEnd = progress >= 1f || outgoing.isAtTrackEnd() || outgoing.playerError != null ||
            outgoing.duration - outgoing.currentPosition <= 50L
        if (!current.promoted && (progress >= 0.5f || reachedEnd) && isReady(incoming) &&
            incoming.currentPosition > current.incomingStart
        ) {
            promoteOnce(current, incoming, incomingGain)
        }
        if (reachedEnd) {
            reset()
            return
        }
        if (current.promoted) {
            outgoing.volume = playbackVolume() * outgoingGain
            setActiveGain(incomingGain)
        } else {
            setActiveGain(outgoingGain)
            incoming.volume = playbackVolume() * incomingGain
        }
    }

    private fun promoteOnce(current: Overlap, incoming: ExoPlayer, incomingGain: Float) {
        if (current.promoted) return
        current.promoted = true
        current.outgoing.setPauseAtEndOfMediaItems(true)
        promote(current.outgoing, incoming, incomingGain)
    }

    private fun isReady(player: ExoPlayer) =
        player.playbackState == Player.STATE_READY && player.playerError == null

    private fun ExoPlayer.isAtTrackEnd() = playbackState == Player.STATE_ENDED ||
        (!playWhenReady && duration > 0 && duration - currentPosition <= 50L)

    companion object {
        const val MIN_SECONDS = 3
        const val MAX_SECONDS = 10
    }
}
