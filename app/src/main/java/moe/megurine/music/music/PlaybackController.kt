package moe.megurine.music.music

import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import moe.megurine.music.HyperApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlayMode { ORDER, SHUFFLE, REPEAT_ONE }

data class PlaybackUiState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
    val mode: PlayMode = PlayMode.ORDER,
    val volume: Float = 1f,
    val error: String? = null,
    
    val radio: Boolean = false,
) {
    val hasSong: Boolean get() = song != null
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

object PlaybackController {

    private const val ERROR_RETRY_LIMIT = 3

    // 位置看门狗参数：正常播放 400ms 内的前进量远小于 TOLERANCE，
    // 只有缓存空洞/坏段造成的整体前跳才会越界。
    private const val POSITION_JUMP_TOLERANCE_MS = 4_000L
    private const val POSITION_JUMP_FRESH_MS = 2_500L
    private const val POSITION_JUMP_SUPPRESS_MS = 3_000L

    private var player: Player? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null

    private var queue: List<Song> = emptyList()

    @Volatile private var radioActive = false
    private var radioOffsetMs = 0L
    private var radioWasPlaying = false

    private var liveLyricLines: List<LyricLine> = emptyList()


    private var bufferWatchSongId = ""
    private var bufferWatchStartMs = 0L
    private var bufferWatchFired = false

    private var bufferWatchSongHasPlayed = false

    // 播放位置看门狗：缓存出现空洞/坏段时播放器会瞬间前跳（跳回已缓存段或直接跳到曲末）。
    // 这里记住正常播放时的位置，发现异常前跳就拉回去并清缓存重连。
    private var watchPosMs = -1L
    private var watchAtMs = 0L
    private var watchSuppressUntilMs = 0L
    private var jumpRecovering = false


    private var errorRetryCount = 0

    // 仅用于让暂停按键的 UI 图标立即响应：音频淡出仍走原逻辑，不改。
    @Volatile private var uiPausePending = false

    private val _playBarLyric = MutableStateFlow("")
    val playBarLyric: StateFlow<String> = _playBarLyric
    private var liveLyricSongId: String = ""
    private var lastPublishedTitle: String? = null
    private var lyricLoadJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            sync()
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            AudioFocusMonitor.onPlaybackIntentChanged(playWhenReady)
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                resetBufferWatch()
                errorRetryCount = 0
                prefetchNext()
            }
            if (playbackState == Player.STATE_ENDED) {
                val p = player
                if (p != null && p.mediaItemCount > 0) {
                    p.seekTo(0, 0L)
                    p.play()
                }
            }
            sync()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            resetBufferWatch()
            watchPosMs = -1L
            watchAtMs = 0L
            bufferWatchSongHasPlayed = false
            errorRetryCount = 0
            sync()
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && !radioActive) {
                _state.value.song?.let { MusicLibrary.addHistory(it) }
            }

            _state.value.song?.takeIf { it.isCloud }?.let { song ->
                scope.launch { WebDavApi.ensureOffline(HyperApp.instance, song) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(error = error.message ?: "播放失败", isLoading = false) }
            if (radioActive) {
                scope.launch {
                    delay(2500)
                    if (radioActive) player?.let { p ->
                        p.prepare()
                        p.play()
                    }
                }
                return
            }

            scope.launch {
                delay(1_000)
                val p = player ?: return@launch
                if (radioActive || !p.playWhenReady) return@launch
                if (errorRetryCount >= ERROR_RETRY_LIMIT) return@launch
                errorRetryCount++
                val resumeAt = p.currentPosition.takeIf { it > 0L } ?: _state.value.positionMs
                invalidateCurrentCache(p)
                markExternalSeek(resumeAt)
                p.seekTo(resumeAt.coerceAtLeast(0L))
                p.prepare()
                p.play()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = sync()

        override fun onVolumeChanged(volume: Float) {
            _state.update { it.copy(volume = volume) }
        }
    }

    fun attach(exo: Player) {
        if (player === exo) return
        player?.removeListener(listener)
        player = exo
        exo.addListener(listener)
        AudioFocusMonitor.onPlaybackIntentChanged(exo.playWhenReady)
        exo.volume = MusicLibrary.settings.value.volume
        exo.playbackParameters = PlaybackParameters(MusicLibrary.settings.value.playbackSpeed)

        (exo as? ExoPlayer)?.setAudioAttributes(audioAttributes(), false)
        applyMode(exo, _state.value.mode)
        bufferWatchSongHasPlayed = false
        errorRetryCount = 0
        watchPosMs = -1L
        watchAtMs = 0L
        restoreSession(exo)
        if (radioActive) startRadio(ListenMoeController.state.value.station)
        sync()
        startTicker()
    }

    fun detach(keepRadio: Boolean = false) {
        saveSession()
        if (!keepRadio) {
            ListenMoeController.exit()
            radioActive = false
        }
        AudioFocusMonitor.onPlaybackIntentChanged(false)
        player?.removeListener(listener)
        player = null
        ticker?.cancel()
        ticker = null
        lyricLoadJob?.cancel()
        liveLyricLines = emptyList()
        liveLyricSongId = ""
    }

    fun isAttached(): Boolean = player != null

    
    fun audioSessionId(): Int = (player as? ExoPlayer)?.audioSessionId ?: 0

    fun saveSession(blocking: Boolean = false) {
        if (radioActive) return
        val songs = queue
        if (songs.isEmpty()) return
        val p = player
        val index = (p?.currentMediaItemIndex ?: _state.value.index).coerceIn(0, songs.lastIndex)
        val position = (p?.currentPosition ?: _state.value.positionMs).coerceAtLeast(0L)
        MusicLibrary.saveSession(songs, index, position, _state.value.mode, blocking)
    }

    private fun restoreSession(p: Player) {
        if (queue.isNotEmpty() || radioActive) return
        val saved = MusicLibrary.loadSession() ?: return
        if (saved.songs.isEmpty()) return
        val index = saved.index.coerceIn(0, saved.songs.lastIndex)
        queue = saved.songs
        _state.value = PlaybackUiState(
            song = saved.songs[index],
            isPlaying = false,
            isLoading = false,
            positionMs = saved.positionMs,
            durationMs = saved.songs[index].durationMs,
            queue = saved.songs,
            index = index,
            mode = saved.mode,
            volume = _state.value.volume,
        )
        applyMode(p, saved.mode)
        p.setMediaItems(saved.songs.map { it.toMediaItem(currentBr) }, index, saved.positionMs)
        if (MusicLibrary.settings.value.autoResume) {
            p.prepare()
            p.play()
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val p = player
                if (radioActive) {
                    val playing = p?.isPlaying == true
                    if (playing) {
                        val raw = ListenMoeController.positionMs()
                        if (!radioWasPlaying) radioOffsetMs = _state.value.positionMs - raw
                        val song = ListenMoeController.state.value.song
                        _state.update {
                            it.copy(
                                positionMs = (raw + radioOffsetMs).coerceAtLeast(0L),
                                durationMs = song?.durationMs?.takeIf { d -> d > 0L } ?: it.durationMs,
                            )
                        }
                    }
                    radioWasPlaying = playing
                } else if (p != null && p.isPlaying) {
                    bufferWatchSongHasPlayed = true
                    watchPositionJump(p)
                    _state.update {
                        it.copy(
                            positionMs = p.currentPosition.coerceAtLeast(0L),
                            durationMs = p.duration.safeDuration(it.durationMs),
                        )
                    }
                    publishCurrentLyric()
                }
                p?.let { watchBufferTimeout(it) }
                delay(if (radioActive) 200 else 400)
            }
        }
    }

    private fun resetBufferWatch() {
        bufferWatchSongId = ""
        bufferWatchStartMs = 0L
        bufferWatchFired = false
    }

    /**
     * 播放位置看门狗。缓存出现空洞或坏段时，下层的读取/续传会把播放位置整体前移，
     * 表现为「播到中间突然跳到曲末」或「跳回之前已缓存的一段」。这里在正常播放期间
     * 记录位置，一旦相邻两次采样之间出现远超正常步进的前跳，就把位置拉回跳变点、
     * 清掉该曲可能损坏的缓存段并重新解析直链重连。本地文件不走缓存，直接跳过。
     */
    private fun watchPositionJump(p: Player) {
        val now = SystemClock.elapsedRealtime()
        val pos = p.currentPosition.coerceAtLeast(0L)
        if (radioActive || p.playbackState != Player.STATE_READY) return
        if (jumpRecovering || now < watchSuppressUntilMs) {
            watchPosMs = pos
            watchAtMs = now
            return
        }
        val prev = watchPosMs
        val fresh = watchAtMs > 0L && now - watchAtMs <= POSITION_JUMP_FRESH_MS
        if (prev >= 0L && fresh && pos - prev > POSITION_JUMP_TOLERANCE_MS) {
            recoverFromPositionJump(p, prev)
            return
        }
        watchPosMs = pos
        watchAtMs = now
    }

    private fun recoverFromPositionJump(p: Player, resumeAt: Long) {
        val song = _state.value.song ?: return
        if (song.isLocal) return
        jumpRecovering = true
        watchPosMs = resumeAt
        watchAtMs = SystemClock.elapsedRealtime()
        watchSuppressUntilMs = watchAtMs + POSITION_JUMP_SUPPRESS_MS
        invalidateCurrentCache(p)
        p.seekTo(resumeAt.coerceAtLeast(0L))
        p.prepare()
        p.play()
        sync()
        scope.launch {
            delay(1_500)
            jumpRecovering = false
        }
    }

    /** 用户/切歌等主动跳转后，短暂免检，避免看门狗把我们自己的 seek 当成异常前跳。 */
    private fun markExternalSeek(positionMs: Long) {
        watchPosMs = positionMs.coerceAtLeast(0L)
        watchAtMs = SystemClock.elapsedRealtime()
        watchSuppressUntilMs = watchAtMs + POSITION_JUMP_SUPPRESS_MS
    }

    /**
     * 缓冲/加载失败重连前，清掉当前曲目在 SimpleCache 里可能已损坏的缓存段，
     * 并失效 StreamApi 直链缓存强制重新解析。否则重试会命中失败前写入的旧片段，
     * 表现为「播到之前卡住的地方跳到之前加载出的某一段」。
     * 仅作用于走 GdStreamDataSource + SimpleCache 的网络虚拟流，本地/云端/WebDAV 不碰。
     */
    private fun invalidateCurrentCache(p: Player) {
        val uri = p.currentMediaItem?.localConfiguration?.uri?.toString() ?: return
        if (!uri.contains("types=url", ignoreCase = true)) return
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        val id = parsed.getQueryParameter("id")
        val br = parsed.getQueryParameter("br")?.toIntOrNull()
        val source = parsed.getQueryParameter("source")
        if (id.isNullOrBlank() || br == null || source.isNullOrBlank()) return
        MediaCache.removeVirtualKey(HyperApp.instance, uri)
        StreamApi.invalidateStreamUrl(id, br, source)
    }



    private fun watchBufferTimeout(p: Player) {
        val song = _state.value.song
        val waiting = !radioActive && p.playWhenReady &&
            p.playbackState == Player.STATE_BUFFERING
        if (!waiting || song == null || song.isLocal) {
            if (!waiting) resetBufferWatch()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (bufferWatchSongId != song.id) {
            bufferWatchSongId = song.id
            bufferWatchStartMs = now
            bufferWatchFired = false
            return
        }
        if (bufferWatchStartMs == 0L) {
            bufferWatchStartMs = now
            return
        }
        if (bufferWatchFired) return
        val limitMs = MusicLibrary.settings.value.bufferWaitSeconds * 1_000L
        if (now - bufferWatchStartMs >= limitMs) {
            bufferWatchFired = true
            if (bufferWatchSongHasPlayed) {
                invalidateCurrentCache(p)
                markExternalSeek(p.currentPosition)
                p.seekTo(p.currentPosition.coerceAtLeast(0L))
                p.prepare()
            } else {
                skipAfterBufferTimeout()
            }
        }
    }

    private fun skipAfterBufferTimeout() {
        val p = player ?: return
        val index = p.currentMediaItemIndex.coerceAtLeast(0)
        if (queue.size <= 1) {
            Toast.makeText(HyperApp.instance, "加载失败", Toast.LENGTH_SHORT).show()
            p.pause()
            return
        }
        Toast.makeText(HyperApp.instance, "加载失败，已切换到下一首", Toast.LENGTH_SHORT).show()
        val target = (index + 1) % queue.size
        p.seekTo(target, 0L)
        p.prepare()
        p.play()
        sync()
    }

    private fun Long.safeDuration(fallback: Long): Long =
        if (this == C.TIME_UNSET || this <= 0L) fallback else this

    private fun sync() {
        val p = player ?: return
        val index = p.currentMediaItemIndex
        val current = (
            queue.getOrNull(index)
                ?: p.currentMediaItem?.mediaId?.let { id -> queue.firstOrNull { it.id == id } }
            )?.let { song ->
                if (!song.isCloud) {
                    song
                } else {
                    CloudTags.read(HyperApp.instance, song.remotePath)
                        ?.let { CloudTags.apply(song, it) } ?: song
                }
            }
        val radio = radioActive

        if (current != null && index in queue.indices && queue[index] != current) {
            queue = queue.toMutableList().also { it[index] = current }
            MusicLibrary.patchSongMetadata(current)
        }
        _state.update {
            it.copy(
                song = current ?: it.song,
                isPlaying = if (uiPausePending) false else p.isPlaying,
                isLoading = p.playbackState == Player.STATE_BUFFERING,
                positionMs = if (radio) {
                    radioPositionMs()
                } else {
                    p.currentPosition.coerceAtLeast(0L)
                },
                durationMs = if (radio) {
                    ListenMoeController.state.value.song?.durationMs
                        ?.takeIf { d -> d > 0L } ?: it.durationMs
                } else {
                    p.duration.safeDuration(current?.durationMs ?: it.durationMs)
                },
                queue = queue,
                index = index,
                mode = it.mode,
                error = null,
                radio = radio,
            )
        }
        if (current?.id != liveLyricSongId) loadLiveLyrics(current)
        saveSession()
    }

    private val currentBr: Int get() = MusicLibrary.settings.value.quality.br

    
    private fun prefetchNext() {
        if (radioActive) return
        val p = player ?: return
        if (queue.isEmpty()) return
        val next = p.nextMediaItemIndex
        if (next !in queue.indices) return
        val song = queue[next]
        if (song.isLocal || song.isCloud) return
        scope.launch { StreamApi.prefetch(song, currentBr) }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0, startPositionMs: Long = 0L) {
        if (songs.isEmpty()) return
        leaveRadio()
        val index = startIndex.coerceIn(0, songs.lastIndex)
        _state.update {
            it.copy(
                queue = songs,
                index = index,
                song = songs[index],
                error = null,
                isLoading = true,
            )
        }
        MusicLibrary.addHistory(songs[index])
        scope.launch { prepareAndPlay(songs, index, startPositionMs) }
    }

    fun isRadio(): Boolean = radioActive

    fun radioPositionMs(): Long =
        if (radioActive) (ListenMoeController.positionMs() + radioOffsetMs).coerceAtLeast(0L) else 0L

    fun startRadio(station: ListenMoeStation) {
        radioActive = true
        radioOffsetMs = 0L
        radioWasPlaying = false
        queue = emptyList()
        MusicLibrary.clearSession()
        val p = player
        if (p == null) {
            _state.value = PlaybackUiState(
                song = radioPlaceholder(station),
                isLoading = true,
                queue = emptyList(),
                index = 0,
                mode = _state.value.mode,
                volume = _state.value.volume,
                radio = true,
            )
            return
        }
        fadeJob?.cancel()
        uiPausePending = false
        p.volume = MusicLibrary.settings.value.volume
        bufferWatchSongHasPlayed = false
        errorRetryCount = 0
        val item = MediaItem.Builder()
            .setMediaId("listenmoe:${station.key}")
            .setUri(station.streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("LISTEN.moe ${station.shortLabel}")
                    .setArtist("LISTEN.moe")
                    .setAlbumTitle(station.label)
                    .setArtworkUri(Uri.parse("https://listen.moe/images/share.jpg"))
                    .build(),
            )
            .build()
        p.setMediaItem(item)
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.prepare()
        play()
        val known = ListenMoeController.state.value.song
        _state.value = PlaybackUiState(
            song = known?.toSong() ?: radioPlaceholder(station),
            isPlaying = p.isPlaying,
            isLoading = known == null,
            positionMs = ListenMoeController.positionMs(),
            durationMs = known?.durationMs ?: 0L,
            queue = emptyList(),
            index = 0,
            mode = _state.value.mode,
            volume = _state.value.volume,
            radio = true,
        )
        sync()
    }

    fun onRadioSong(song: ListenMoeSong) {
        if (!radioActive) return
        radioOffsetMs = 0L
        radioWasPlaying = false
        _state.update {
            it.copy(
                song = song.toSong(),
                durationMs = song.durationMs,
                positionMs = ListenMoeController.positionMs(),
                isLoading = false,
                error = null,
            )
        }
    }

    private fun leaveRadio() {
        if (!radioActive) return
        radioActive = false
        radioOffsetMs = 0L
        radioWasPlaying = false
        ListenMoeController.exit()
        _state.update { it.copy(radio = false) }
    }

    private fun radioPlaceholder(station: ListenMoeStation) = Song(
        id = "listenmoe:${station.key}:loading",
        name = "LISTEN.moe ${station.shortLabel}",
        artists = listOf("正在连接"),
        album = station.label,
        picId = "",
        lyricId = "",
        source = ListenMoeSong.SOURCE,
    )

    private suspend fun prepareAndPlay(songs: List<Song>, index: Int, startPositionMs: Long = 0L) {
        val br = currentBr
        val p = player ?: return
        queue = songs
        bufferWatchSongHasPlayed = false
        errorRetryCount = 0
        val items = songs.map { it.toMediaItem(br) }
        val duration = songs[index].durationMs
        val start = when {
            startPositionMs <= 0L -> 0L
            duration > 5_000L -> startPositionMs.coerceIn(0L, duration - 3_000L)
            else -> startPositionMs.coerceAtLeast(0L)
        }
        p.setMediaItems(items, index, start)
        applyMode(p, _state.value.mode)
        p.prepare()
        play()
        sync()
    }

    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) pause() else play()
    }

    private val fadeSteps = 15
    private val fadeStepMs = 20L
    private var fadeJob: Job? = null

    private fun audioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    fun applyAudioFocus() {
        AudioFocusMonitor.setEnabled(MusicLibrary.settings.value.audioFocus)
    }

    fun play() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        val target = MusicLibrary.settings.value.volume
        fadeJob?.cancel()
        uiPausePending = false
        sync()
        if (!MusicLibrary.settings.value.audioFade) {
            p.volume = target
            p.play()
            return
        }
        p.volume = 0f
        p.play()
        fadeJob = scope.launch {
            for (i in 1..fadeSteps) {
                delay(fadeStepMs)
                p.volume = target * i / fadeSteps
            }
            p.volume = target
        }
    }

    fun pause() {
        val p = player ?: return
        val target = MusicLibrary.settings.value.volume
        fadeJob?.cancel()
        // 按键 UI 立即响应：先置标志并同步一次，图标立刻切到播放态；
        // 音频淡出仍按原 fadeSteps/fadeStepMs 走，p.pause() 时机不变。
        uiPausePending = true
        sync()
        if (!MusicLibrary.settings.value.audioFade) {
            uiPausePending = false
            p.pause()
            return
        }
        val start = p.volume
        fadeJob = scope.launch {
            for (i in 1..fadeSteps) {
                delay(fadeStepMs)
                p.volume = start * (1f - i.toFloat() / fadeSteps)
            }
            p.pause()
            p.volume = target
            uiPausePending = false
            sync()
        }
    }

    fun next() {
        if (radioActive) return
        val p = player ?: return
        if (queue.isEmpty()) return
        when (_state.value.mode) {
            PlayMode.SHUFFLE -> p.seekToNextMediaItem()
            else -> {
                val idx = p.currentMediaItemIndex.coerceAtLeast(0)
                val target = if (idx < queue.lastIndex) idx + 1 else 0
                markExternalSeek(0L)
                p.seekTo(target, 0L)
            }
        }
        p.play()
        sync()
    }

    fun playAt(index: Int) {
        if (radioActive) return
        val p = player ?: return
        if (index !in queue.indices) return
        markExternalSeek(0L)
        p.seekTo(index, 0L)
        p.play()
        sync()
    }

    fun previous() {
        if (radioActive) return
        val p = player ?: return
        if (queue.isEmpty()) return
        if (_state.value.mode == PlayMode.SHUFFLE) {
            p.seekToPreviousMediaItem()
            sync()
            return
        }
        if (p.currentPosition > 3000L) {
            markExternalSeek(0L)
            p.seekTo(0L)
        } else {
            val idx = p.currentMediaItemIndex
            val target = if (idx > 0) idx - 1 else queue.lastIndex
            if (target in queue.indices) p.seekTo(target, 0L) else p.seekTo(0L)
        }
        p.play()
        sync()
    }

    fun seekTo(positionMs: Long) {
        if (radioActive) return
        markExternalSeek(positionMs)
        player?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun cyclePlayMode() {
        if (radioActive) return
        val next = when (_state.value.mode) {
            PlayMode.ORDER -> PlayMode.SHUFFLE
            PlayMode.SHUFFLE -> PlayMode.REPEAT_ONE
            PlayMode.REPEAT_ONE -> PlayMode.ORDER
        }
        _state.update { it.copy(mode = next) }
        player?.let { applyMode(it, next) }
    }

    private fun applyMode(p: Player, mode: PlayMode) {
        p.shuffleModeEnabled = mode == PlayMode.SHUFFLE
        p.repeatMode = if (mode == PlayMode.REPEAT_ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
    }

    fun setVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        fadeJob?.cancel()
        uiPausePending = false
        player?.volume = v
        _state.update { it.copy(volume = v) }
    }

    fun setPlaybackSpeed(speed: Float) {
        player?.playbackParameters = PlaybackParameters(speed)
    }

    fun reloadCurrent() {
        if (radioActive) return
        val p = player ?: return
        val idx = p.currentMediaItemIndex
        val song = queue.getOrNull(idx) ?: return
        val pos = p.currentPosition
        p.replaceMediaItem(idx, song.toMediaItem(currentBr))
        p.seekTo(idx, pos)
        sync()
    }

    fun playNext(song: Song) {
        if (radioActive) return
        val p = player ?: return
        if (queue.isEmpty()) {
            playSongs(listOf(song), 0)
            return
        }
        val insertAt = (p.currentMediaItemIndex + 1).coerceIn(0, queue.size)
        queue = queue.toMutableList().apply { add(insertAt, song) }
        p.addMediaItem(insertAt, song.toMediaItem(currentBr))
        _state.update { it.copy(queue = queue) }
    }

    fun addToQueue(song: Song) {
        if (radioActive) return
        val p = player ?: return
        if (queue.isEmpty()) {
            playSongs(listOf(song), 0)
            return
        }
        queue = queue + song
        p.addMediaItem(song.toMediaItem(currentBr))
        _state.update { it.copy(queue = queue) }
    }

    fun removeFromQueue(songId: String) {
        if (radioActive) return
        val p = player ?: return
        val index = queue.indexOfFirst { it.id == songId }
        if (index < 0) return
        queue = queue.toMutableList().apply { removeAt(index) }
        p.removeMediaItem(index)
        _state.update { it.copy(queue = queue) }
        sync()
    }

    fun moveInQueue(from: Int, to: Int) {
        if (radioActive) return
        val p = player ?: return
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val list = queue.toMutableList()
        val song = list.removeAt(from)
        list.add(to, song)
        queue = list
        p.moveMediaItem(from, to)
        _state.update { it.copy(queue = queue) }
        sync()
    }

    fun removeByLocalUri(uris: Set<String>) {
        val p = player ?: return
        if (uris.isEmpty() || queue.isEmpty()) return
        val matched: (Song) -> Boolean = { it.isLocal && it.localUri in uris }

        val removeIndexes = queue.mapIndexedNotNull { i, s -> if (matched(s)) i else null }
        if (removeIndexes.isEmpty()) return

        for (i in removeIndexes.sortedDescending()) {
            runCatching { p.removeMediaItem(i) }
        }
        queue = queue.filterNot(matched)
        if (queue.isEmpty()) {
            clearQueue()
            return
        }
        _state.update { it.copy(queue = queue) }
        sync()
    }

    fun clearQueue() {
        val p = player ?: return
        leaveRadio()
        queue = emptyList()
        MusicLibrary.clearSession()
        bufferWatchSongHasPlayed = false
        errorRetryCount = 0
        p.clearMediaItems()
        p.stop()
        _state.value = PlaybackUiState(mode = _state.value.mode)
        lyricLoadJob?.cancel()
        liveLyricLines = emptyList()
        liveLyricSongId = ""
        lastPublishedTitle = null
    }

    fun refreshLiveLyric() {
        loadLiveLyrics(_state.value.song)
    }

    private fun loadLiveLyrics(song: Song?) {
        lyricLoadJob?.cancel()
        liveLyricLines = emptyList()
        _playBarLyric.value = ""
        lastPublishedTitle = null
        liveLyricSongId = song?.id.orEmpty()
        if (song == null) return

        if (song.source == ListenMoeSong.SOURCE) {
            _playBarLyric.value = ""
            return
        }

        val settings = MusicLibrary.settings.value

        if (song.isLocal || song.isCloud) {
            if (!settings.liveLyric && !settings.playBarLyrics) {
                publishTitle(song.name)
                return
            }

            lyricLoadJob = scope.launch {
                val result = withContext(Dispatchers.IO) {
                    if (song.isLocal) {
                        LocalLyrics.read(HyperApp.instance, song)
                    } else {
                        CloudTags.lyric(HyperApp.instance, song.remotePath)
                    }
                }
                liveLyricLines = result?.let { buildLyrics(it.lyric, it.translation) } ?: emptyList()
                publishCurrentLyric()
            }
            return
        }

        if (!settings.liveLyric && !settings.playBarLyrics) {
            publishTitle(song.name)
            return
        }
        lyricLoadJob = scope.launch {
            val result = runCatching { StreamApi.fullLyric(song) }.getOrNull()
            liveLyricLines = result?.let { buildLyrics(it.lyric, null) } ?: emptyList()
            publishCurrentLyric()
        }
    }

    private fun publishCurrentLyric() {
        val p = player ?: return
        val song = _state.value.song ?: return
        val index = currentLineIndex(liveLyricLines, p.currentPosition)
        val line = liveLyricLines.getOrNull(index)?.text.orEmpty()
        if (_playBarLyric.value != line) _playBarLyric.value = line
        if (!MusicLibrary.settings.value.liveLyric) return
        publishTitle(line.takeIf { it.isNotBlank() } ?: song.name)
    }

    private fun publishTitle(title: String?) {
        if (title == lastPublishedTitle) return
        lastPublishedTitle = title
        val p = player ?: return
        val index = p.currentMediaItemIndex
        val item = p.currentMediaItem ?: return
        val song = queue.getOrNull(index) ?: return
        val metadata = item.mediaMetadata.buildUpon()
            .setTitle(title ?: song.name)
            .build()
        p.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
    }

    fun currentSong(): Song? = _state.value.song

    private fun Song.toMediaItem(br: Int): MediaItem {

        val song = if (isCloud) {
            CloudTags.read(HyperApp.instance, remotePath)?.let { CloudTags.apply(this, it) } ?: this
        } else {
            this
        }
        val uri: String = when {
            song.isCloud -> WebDavApi.streamUrl(song)
            song.isLocal -> song.localUri
            else -> StreamApi.streamEndpoint(song.id, if (song.isBili) 999 else br, song.source)
        }
        val artwork: Uri? = when {
            song.cover.isBlank() -> if (song.isLocal) {
                null
            } else {
                ArtworkProvider.artworkUri(song, CoverSize.LARGE.request)
            }
            song.cover.startsWith("file://") || song.cover.startsWith("content://") ->
                runCatching { Uri.parse(song.cover) }.getOrNull()
            song.cover.startsWith("/") ->
                runCatching { Uri.fromFile(java.io.File(song.cover)) }.getOrNull()
            else -> ArtworkProvider.artworkUri(song, CoverSize.LARGE.request)
        }
        return MediaItem.Builder()
            .setMediaId(song.id)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.name)
                    .setArtist(song.artistText)
                    .setAlbumTitle(song.albumText)
                    .apply { artwork?.let { setArtworkUri(it) } }
                    .build()
            )
            .build()
    }
}
