package moe.megurine.music.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

object AudioFocusMonitor {

    private var audioManager: AudioManager? = null
    private val handler = Handler(Looper.getMainLooper())

    private var enabled = false
    private var playbackRequested = false
    private var focusRequest: AudioFocusRequest? = null
    private var generation = 0L

    private fun isFocusLoss(change: Int): Boolean =
        change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK

    fun init(context: Context) {
        audioManager = context.applicationContext
            .getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        enabled = !MusicLibrary.settings.value.allowPlayWithOthers
    }

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        val wasEnabled = enabled
        enabled = value
        when {
            !value -> clearFocus()
            !wasEnabled && playbackRequested -> acquireFocus()
        }
    }

    fun onPlaybackIntentChanged(play: Boolean) {
        playbackRequested = play
        if (!enabled) return
        if (play) acquireFocus() else clearFocus()
    }

    private fun acquireFocus() {
        val am = audioManager ?: return
        if (focusRequest != null) return
        val myGeneration = ++generation
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                if (enabled && generation == myGeneration && isFocusLoss(change) && playbackRequested) {
                    PlaybackController.pause()
                }
            }, handler)
            .build()
        focusRequest = request
        if (am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
            clearFocus()
        }
    }

    private fun clearFocus() {
        generation++
        focusRequest?.let { req ->
            val _ = runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }
}
