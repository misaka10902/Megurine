package moe.megurine.music.music.playback

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.util.UUID

internal enum class WidgetPlaybackCommand {
    TOGGLE, PLAY, PAUSE, PREVIOUS, NEXT;

    val skipsTrack: Boolean get() = this == PREVIOUS || this == NEXT

    companion object {
        const val ACTION = "moe.megurine.music.action.WIDGET_PLAYBACK"
        private const val REQUEST = "widget_request"
        private val pending = mutableMapOf<String, WidgetPlaybackCommand>()

        fun start(context: Context, command: WidgetPlaybackCommand) {
            val request = UUID.randomUUID().toString()
            pending[request] = command
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java).setAction(ACTION).putExtra(REQUEST, request),
                )
            } catch (failure: RuntimeException) {
                pending.remove(request)
                throw failure
            }
        }

        fun take(intent: Intent): WidgetPlaybackCommand? = pending.remove(intent.getStringExtra(REQUEST))
    }
}
