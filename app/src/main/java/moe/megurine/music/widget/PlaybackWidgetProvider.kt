package moe.megurine.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.megurine.music.R
import moe.megurine.music.music.api.CoverResolver
import moe.megurine.music.music.api.StreamApi
import moe.megurine.music.music.playback.PlaybackUiState
import moe.megurine.music.music.playback.WidgetPlaybackCommand
import moe.megurine.music.music.store.CoverLoader
import moe.megurine.music.music.store.MusicLibrary
import moe.megurine.music.ui.activities.MainActivity
import moe.megurine.music.ui.theme.extractArtworkColor

open class PlaybackWidgetProvider : AppWidgetProvider() {
    internal open val variant = PlaybackWidgetVariant.ANDROID_WIDE

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (variant.xiaomi) confirmXiaomiWidgetPin(context, manager, variant, ids)
        val live = liveState
        if (live != null) {
            selectLiveArtwork(context.applicationContext, live.artworkUrl)
            render(context, manager, ids, variant, live)
            return
        }
        runAsync {
            val saved = withContext(Dispatchers.IO) { MusicLibrary.loadSession() }
            val track = saved?.songs?.getOrNull(saved.index)
            val preview = if (track == null) WidgetState() else WidgetState(
                title = track.name,
                artist = track.artistText,
                hasTrack = true,
                artworkUrl = StreamApi.coverUrl(track, CoverResolver.DETAIL).takeIf { it.isNotBlank() },
            )
            render(context, manager, ids, variant, liveState ?: preview)
            if (track != null && liveState == null) {
                val cover = withTimeoutOrNull(2_500L) {
                    loadWidgetCover(preview.artworkUrl)
                }
                if (cover != null && liveState == null) {
                    render(context, manager, ids, variant, preview, previewCover = cover)
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = onUpdate(context, manager, intArrayOf(appWidgetId))

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PLAYBACK_WIDGET_PINNED) {
            showWidgetPinSuccess(context)
            return
        }
        if (variant.xiaomi && intent.action == ACTION_XIAOMI_UPDATE) {
            val manager = AppWidgetManager.getInstance(context)
            val installedIds = manager.getAppWidgetIds(ComponentName(context, variant.provider))
            val requestedIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
            val ids = if (requestedIds == null) installedIds else installedIds.filter { it in requestedIds }.toIntArray()
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
            return
        }
        val command = when (intent.action) {
            ACTION_TOGGLE -> WidgetPlaybackCommand.TOGGLE
            ACTION_PLAY -> WidgetPlaybackCommand.PLAY
            ACTION_PAUSE -> WidgetPlaybackCommand.PAUSE
            ACTION_PREVIOUS -> WidgetPlaybackCommand.PREVIOUS
            ACTION_NEXT -> WidgetPlaybackCommand.NEXT
            else -> {
                super.onReceive(context, intent)
                return
            }
        }
        if (command.skipsTrack && !acceptTrackSkip(lastSkipTap, SystemClock.elapsedRealtime())) return
        try {
            WidgetPlaybackCommand.start(context, command)
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Could not start playback for a widget action", failure)
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                Log.w(TAG, "Could not update playback widget", exception)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "PlaybackWidget"
        private const val ACTION_XIAOMI_UPDATE = "miui.appwidget.action.APPWIDGET_UPDATE"
        private const val ACTION_TOGGLE = "moe.megurine.music.widget.TOGGLE"
        private const val ACTION_PLAY = "moe.megurine.music.widget.PLAY"
        private const val ACTION_PAUSE = "moe.megurine.music.widget.PAUSE"
        private const val ACTION_PREVIOUS = "moe.megurine.music.widget.PREVIOUS"
        private const val ACTION_NEXT = "moe.megurine.music.widget.NEXT"
        private const val WIDGET_ARTWORK_SIZE_PX = 512
        private val lastSkipTap = AtomicLong(Long.MIN_VALUE)
        private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val liveArtwork = WidgetArtworkSelection<String, Bitmap>()
        private var artworkLoadJob: Job? = null
        private var liveState: WidgetState? = null
        private var preparedArtworkSource: Bitmap? = null
        private val preparedArtwork = LruCache<ArtworkGeometry, Bitmap>(8)
        private var colorSource: Bitmap? = null
        private var sourceColor: Color? = null
        private var artworkTint: Pair<ColorStateList, ColorStateList>? = null
        private var containerColors: Pair<WidgetContainerColors, WidgetContainerColors>? = null

        internal fun publish(context: Context, state: PlaybackUiState) {
            val song = state.song
            val next = if (song == null) WidgetState() else WidgetState(
                title = song.name,
                artist = song.artistText,
                hasTrack = true,
                playing = state.isPlaying,
                artworkUrl = StreamApi.coverUrl(song, CoverResolver.DETAIL).takeIf { it.isNotBlank() },
            )
            publish(context, next)
        }

        internal fun publishPaused(context: Context) {
            liveState?.let { publish(context, it.copy(playing = false)) }
        }

        private fun publish(context: Context, state: WidgetState) {
            if (state == liveState) return
            liveState = state
            renderLiveWidgets(context, state)
        }

        private fun renderLiveWidgets(context: Context, state: WidgetState) {
            val manager = AppWidgetManager.getInstance(context)
            val installed = PlaybackWidgetVariant.entries.map { variant ->
                variant to manager.getAppWidgetIds(ComponentName(context, variant.provider))
            }
            selectLiveArtwork(context.applicationContext, state.artworkUrl.takeIf { installed.any { it.second.isNotEmpty() } })
            for ((variant, ids) in installed) render(context, manager, ids, variant, state)
        }

        private fun selectLiveArtwork(context: Context, key: String?) {
            if (liveArtwork.key == key) return
            artworkLoadJob?.cancel()
            artworkLoadJob = null
            val request = liveArtwork.select(key) ?: return
            artworkLoadJob = artworkScope.launch {
                val cover = loadWidgetCover(request.key)
                ensureActive()
                if (liveArtwork.complete(request, cover)) {
                    liveState?.let { renderLiveWidgets(context, it) }
                }
            }
        }

        private suspend fun loadWidgetCover(url: String?): Bitmap? {
            if (url.isNullOrBlank()) return null
            return try {
                CoverLoader.load(url, maxSize = WIDGET_ARTWORK_SIZE_PX, foreground = false)?.asAndroidBitmap()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                Log.w(TAG, "Could not load playback widget artwork", failure)
                null
            }
        }

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            variant: PlaybackWidgetVariant,
            state: WidgetState,
            previewCover: Bitmap? = null,
        ) {
            if (ids.isEmpty()) return
            val launch = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val compact = variant.style == WidgetStyle.COMPACT
            val mini = variant.style == WidgetStyle.MINI
            val source = previewCover ?: liveArtwork.visible
            val useAndroidTint = variant.style == WidgetStyle.WIDE && !variant.xiaomi
            val accent = if (mini || compact || variant.xiaomi || useAndroidTint) colorForArtwork(source) else null
            val palette = if (variant.xiaomi && accent != null) {
                containerColors ?: (widgetContainerColors(accent, dark = false) to
                    widgetContainerColors(accent, dark = true)).also { containerColors = it }
            } else null
            fun viewsForSize(width: Float, height: Float) = RemoteViews(context.packageName, variant.layout).apply {
                val density = context.resources.displayMetrics.density
                setTextViewText(
                    R.id.widget_title,
                    if (state.hasTrack) state.title?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.music_unknown_title)
                    else context.getString(R.string.widget_empty_title),
                )
                setTextViewText(
                    R.id.widget_artist,
                    if (state.hasTrack) state.artist?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.music_unknown_artist)
                    else context.getString(R.string.widget_empty_artist),
                )
                val widthPx = (width * density).roundToInt()
                val heightPx = (height * density).roundToInt()
                if (mini) {
                    if (accent != null) {
                        val colors = WidgetCanvas.coverTextColors(accent)
                        val foreground = colors.foreground.toArgb()
                        val secondary = colors.foreground.copy(alpha = 0.78f).toArgb()
                        setImageViewBitmap(
                            R.id.widget_mini_background,
                            WidgetCanvas.coverBackground(context, widthPx, heightPx, accent),
                        )
                        setColorInt(R.id.widget_title, "setTextColor", foreground, foreground)
                        setColorInt(R.id.widget_artist, "setTextColor", secondary, secondary)
                        setColorInt(R.id.widget_play_pause, "setColorFilter", foreground, foreground)
                    } else {
                        setImageViewBitmap(
                            R.id.widget_mini_background,
                            WidgetPlaceholder.background(context, widthPx, heightPx),
                        )
                        val (foreground, secondary) = WidgetPlaceholder.emptyTextColors(context)
                        setColorInt(R.id.widget_title, "setTextColor", foreground, foreground)
                        setColorInt(R.id.widget_artist, "setTextColor", secondary, secondary)
                        setColorInt(R.id.widget_play_pause, "setColorFilter", foreground, foreground)
                    }
                    setImageViewBitmap(R.id.widget_play_ring, WidgetCanvas.playRing(context, 38f))
                    setOnClickPendingIntent(R.id.widget_track, launch)
                } else {
                    if (useAndroidTint) {
                        val tint = backdropTint(context, accent)
                        setColorStateList(
                            android.R.id.background,
                            "setBackgroundTintList",
                            tint?.first,
                            tint?.second,
                        )
                    }
                    val cover = coverForLayout(context, compact, height, source)
                    setImageViewBitmap(R.id.widget_artwork, cover ?: WidgetPlaceholder.bitmap(context))
                    if (compact) {
                        setImageViewBitmap(
                            R.id.widget_artwork_fade,
                            WidgetCanvas.semiTransparentScrim(context, widthPx, heightPx),
                        )
                        setImageViewBitmap(R.id.widget_play_ring, WidgetCanvas.playRing(context, 38f))
                        val (foreground, secondary) = if (accent != null) {
                            val colors = WidgetCanvas.coverTextColors(accent)
                            colors.foreground.toArgb() to colors.foreground.copy(alpha = 0.78f).toArgb()
                        } else {
                            WidgetPlaceholder.emptyTextColors(context)
                        }
                        setColorInt(R.id.widget_title, "setTextColor", foreground, foreground)
                        setColorInt(R.id.widget_artist, "setTextColor", secondary, secondary)
                        setColorInt(R.id.widget_play_pause, "setColorFilter", foreground, foreground)
                    } else {
                        val artworkMargin = context.resources.getDimension(
                            R.dimen.playback_widget_wide_artwork_margin,
                        ) / density
                        val controlsWidth = (width - artworkMargin - height).coerceAtLeast(0f)
                        val inset = (controlsWidth / 6f - 12f).coerceAtLeast(0f)
                        setViewLayoutMargin(R.id.widget_track, RemoteViews.MARGIN_START, inset, TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutMargin(R.id.widget_track, RemoteViews.MARGIN_END, inset, TypedValue.COMPLEX_UNIT_DIP)
                    }
                    setOnClickPendingIntent(R.id.widget_track, launch)
                    setOnClickPendingIntent(if (compact) R.id.widget_track_labels else R.id.widget_artwork, launch)
                }
                setImageViewResource(
                    R.id.widget_play_pause,
                    if (state.playing) R.drawable.ic_widget_pause else R.drawable.ic_player_play,
                )
                setContentDescription(
                    R.id.widget_play_pause,
                    context.getString(if (state.playing) R.string.pause else R.string.play),
                )
                fun bindControl(id: Int, action: String) {
                    setBoolean(id, "setEnabled", state.hasTrack)
                    setInt(id, "setImageAlpha", if (state.hasTrack) 255 else 90)
                    setOnClickPendingIntent(id, if (state.hasTrack) controlIntent(context, action) else null)
                }
                bindControl(R.id.widget_play_pause, ACTION_TOGGLE)
                if (variant.style == WidgetStyle.WIDE) {
                    bindControl(R.id.widget_previous, ACTION_PREVIOUS)
                    bindControl(R.id.widget_next, ACTION_NEXT)
                }
                if (variant.xiaomi && !mini) applyArtworkPalette(compact, palette)
            }
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                try {
                    val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                        .takeIf { it > 0 }?.toFloat() ?: variant.minWidthDp
                    val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        .takeIf { it > 0 }?.toFloat() ?: variant.minHeightDp
                    @Suppress("DEPRECATION")
                    val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    val valid = sizes.orEmpty().filter { it.height > 0f && it.width > 0f }.distinct().take(16)
                    val views = if (valid.isNotEmpty()) {
                        RemoteViews(valid.associateWith { viewsForSize(it.width, it.height) })
                    } else {
                        viewsForSize(minWidth, minHeight)
                    }
                    manager.updateAppWidget(id, views)
                } catch (exception: RuntimeException) {
                    Log.w(TAG, "Could not deliver playback widget", exception)
                }
            }
        }

        private fun controlIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, PlaybackWidgetProvider::class.java)
                    .setAction(action)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                PendingIntent.FLAG_IMMUTABLE,
            )

        private fun colorForArtwork(artwork: Bitmap?): Color? {
            if (colorSource !== artwork) {
                colorSource = artwork
                sourceColor = artwork?.extractArtworkColor()
                artworkTint = null
                containerColors = null
            }
            return sourceColor
        }

        private fun backdropTint(context: Context, color: Color?): Pair<ColorStateList, ColorStateList>? {
            artworkTint?.let { return it }
            artworkTint = color?.toArgb()?.let { accent ->
                fun tintedSurface(nightMode: Int, fraction: Float): ColorStateList {
                    val configuration = Configuration(context.resources.configuration).apply {
                        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
                    }
                    val base = context.createConfigurationContext(configuration)
                        .getColor(R.color.playback_widget_surface)
                    return ColorStateList.valueOf(ColorUtils.blendARGB(base, accent, fraction))
                }
                tintedSurface(Configuration.UI_MODE_NIGHT_NO, 0.10f) to
                    tintedSurface(Configuration.UI_MODE_NIGHT_YES, 0.18f)
            }
            return artworkTint
        }

        private fun RemoteViews.applyArtworkPalette(
            compact: Boolean,
            palette: Pair<WidgetContainerColors, WidgetContainerColors>?,
        ) {
            val background = palette?.let { it.first.background.toArgb() to it.second.background.toArgb() }
            val foreground = palette?.let { it.first.foreground.toArgb() to it.second.foreground.toArgb() }
            if (compact) {
                setArtworkColor(R.id.widget_artwork_fade, "setColorFilter", background, android.R.color.black)
            } else {
                setArtworkColor(R.id.widget_dynamic_background, "setBackgroundColor", background, android.R.color.transparent)
                setArtworkColor(R.id.widget_title, "setTextColor", foreground, R.color.playback_widget_content)
                setArtworkColor(R.id.widget_artist, "setTextColor", foreground, R.color.playback_widget_secondary)
                for (id in intArrayOf(R.id.widget_previous, R.id.widget_play_pause, R.id.widget_next)) {
                    setArtworkColor(id, "setColorFilter", foreground, R.color.playback_widget_content)
                }
            }
        }

        private fun RemoteViews.setArtworkColor(id: Int, method: String, colors: Pair<Int, Int>?, fallback: Int) {
            if (colors == null) setColor(id, method, fallback)
            else setColorInt(id, method, colors.first, colors.second)
        }

        private fun coverForLayout(
            context: Context,
            compact: Boolean,
            height: Float,
            artwork: Bitmap?,
        ): Bitmap? {
            if (compact || artwork == null || artwork.width == artwork.height) return artwork
            val source = artwork
            if (preparedArtworkSource !== source) {
                preparedArtworkSource = source
                preparedArtwork.evictAll()
            }
            val resources = context.resources
            val density = resources.displayMetrics.density
            val marginDp = resources.getDimension(R.dimen.playback_widget_wide_artwork_margin) / density
            val coverHeight = (height - 2f * marginDp).coerceAtLeast(1f)
            val coverWidth = coverHeight
            val outputEdge = minOf(WIDGET_ARTWORK_SIZE_PX, maxOf(source.width, source.height))
            val outputScale = outputEdge / maxOf(coverWidth, coverHeight)
            val bitmapWidth = (coverWidth * outputScale).roundToInt().coerceAtLeast(1)
            val bitmapHeight = (coverHeight * outputScale).roundToInt().coerceAtLeast(1)
            val geometry = ArtworkGeometry(bitmapWidth, bitmapHeight)
            preparedArtwork.get(geometry)?.let { return it }
            val scale = maxOf(bitmapWidth.toFloat() / source.width, bitmapHeight.toFloat() / source.height)
            val transform = Matrix().apply {
                setScale(scale, scale)
                postTranslate((bitmapWidth - source.width * scale) / 2f, (bitmapHeight - source.height * scale) / 2f)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    .apply { setLocalMatrix(transform) }
            }
            return createBitmap(bitmapWidth, bitmapHeight).also {
                Canvas(it).drawRect(0f, 0f, bitmapWidth.toFloat(), bitmapHeight.toFloat(), paint)
                preparedArtwork.put(geometry, it)
            }
        }

        private fun acceptTrackSkip(lastTap: AtomicLong, now: Long): Boolean {
            val previous = lastTap.getAndSet(now)
            return previous == Long.MIN_VALUE || now - previous > 300L
        }
    }
}

private data class ArtworkGeometry(val width: Int, val height: Int)

class MiniPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.ANDROID_MINI
}

class CompactPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.ANDROID_COMPACT
}

class XiaomiMiniPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_MINI
}

class XiaomiCompactPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_COMPACT
}

class XiaomiWidePlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_WIDE
}

internal enum class WidgetStyle { WIDE, COMPACT, MINI }

internal enum class PlaybackWidgetVariant(
    val provider: Class<out PlaybackWidgetProvider>,
    val layout: Int,
    val minWidthDp: Float,
    val minHeightDp: Float,
    val style: WidgetStyle,
    val xiaomi: Boolean = false,
) {
    ANDROID_WIDE(PlaybackWidgetProvider::class.java, R.layout.playback_widget, 232f, 108f, WidgetStyle.WIDE),
    ANDROID_COMPACT(CompactPlaybackWidgetProvider::class.java, R.layout.playback_widget_compact, 108f, 100f, WidgetStyle.COMPACT),
    ANDROID_MINI(MiniPlaybackWidgetProvider::class.java, R.layout.playback_widget_mini, 108f, 52f, WidgetStyle.MINI),
    XIAOMI_WIDE(XiaomiWidePlaybackWidgetProvider::class.java, R.layout.playback_widget, 300f, 110f, WidgetStyle.WIDE, xiaomi = true),
    XIAOMI_COMPACT(XiaomiCompactPlaybackWidgetProvider::class.java, R.layout.playback_widget_compact, 110f, 110f, WidgetStyle.COMPACT, xiaomi = true),
    XIAOMI_MINI(XiaomiMiniPlaybackWidgetProvider::class.java, R.layout.playback_widget_mini, 110f, 56f, WidgetStyle.MINI, xiaomi = true),
}

private data class WidgetState(
    val title: String? = null,
    val artist: String? = null,
    val hasTrack: Boolean = false,
    val playing: Boolean = false,
    val artworkUrl: String? = null,
)
