package moe.megurine.music.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

object AudioFocusMonitor {

    private var audioManager: AudioManager? = null
    private val handler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { command -> handler.post(command) }

    private var enabled = false
    private var playbackRequested = false
    private var focusPausePending = false
    private var resumeOnGain = false
    private var ducked = false
    private var modeListenerRegistered = false
    private var focusRequest: AudioFocusRequest? = null
    private var generation = 0L

    private fun isCallMode(mode: Int): Boolean =
        mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION

    private val modeListener = AudioManager.OnModeChangedListener { mode ->
        if (enabled || !playbackRequested) return@OnModeChangedListener
        if (!isCallMode(mode)) return@OnModeChangedListener
        resumeOnGain = false
        PlaybackController.pause()
    }

    fun init(context: Context) {
        val manager = context.applicationContext
            .getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager = manager
        enabled = !MusicLibrary.settings.value.allowPlayWithOthers
        if (manager != null && !modeListenerRegistered) {
            manager.addOnModeChangedListener(mainExecutor, modeListener)
            modeListenerRegistered = true
        }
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
        if (play) {
            playbackRequested = true
            focusPausePending = false
            resumeOnGain = false
            if (enabled) acquireFocus()
            return
        }
        if (focusPausePending) {
            focusPausePending = false
            return
        }
        playbackRequested = false
        resumeOnGain = false
        if (enabled) clearFocus()
    }

    private fun handleFocusChange(change: Int) {
        when {
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (!playbackRequested || ducked) return
                ducked = true
                PlaybackController.duckVolume()
            }
            change == AudioManager.AUDIOFOCUS_GAIN -> {
                if (ducked) {
                    ducked = false
                    PlaybackController.unduckVolume()
                }
                if (resumeOnGain) {
                    resumeOnGain = false
                    if (playbackRequested) PlaybackController.play()
                }
            }
            change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (!playbackRequested) return
                val inCall = isCallMode(audioManager?.mode ?: AudioManager.MODE_NORMAL)
                if (change == AudioManager.AUDIOFOCUS_LOSS && !inCall) {
                    focusPausePending = true
                    resumeOnGain = true
                } else {
                    resumeOnGain = false
                }
                PlaybackController.pause()
            }
        }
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
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener({ change ->
                if (generation == myGeneration) handleFocusChange(change)
            }, handler)
            .build()
        focusRequest = request
        if (am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
            clearFocus()
        }
    }

    private fun clearFocus() {
        generation++
        if (ducked) {
            ducked = false
            PlaybackController.unduckVolume()
        }
        focusRequest?.let { req ->
            val _ = runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }
}
