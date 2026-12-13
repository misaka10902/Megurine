package moe.megurine.music.music

import androidx.compose.runtime.mutableStateMapOf
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 专辑封面优化：只做一件事——歌曲自带封面时直接用，缺失时向当前音源查同名专辑补图。
 * 不再回源网易云，也不参与播放链路。
 */
internal object AlbumCoverOptimizer {
    private const val MAX_ENTRIES = 64
    private const val MAX_MISSES = 128

    private val covers = mutableStateMapOf<String, String>()
    private val misses = ConcurrentHashMap.newKeySet<String>()

    fun coverFor(song: Song): String? {
        if (!song.isMusicFree || song.id.isBlank()) return null
        return covers[song.id]
    }

    fun clear() {
        if (covers.isNotEmpty()) covers.clear()
        misses.clear()
    }

    suspend fun ensure(song: Song) {
        if (!song.isMusicFree || !MusicLibrary.settings.value.albumOptimize) return
        if (song.cover.isNotBlank()) return
        if (covers.containsKey(song.id) || misses.contains(song.id)) return
        val album = song.album.trim()
        if (album.isEmpty()) return
        val cover = withContext(Dispatchers.IO) {
            runCatching {
                val id = StreamApi.resolveAlbumId(album, song.artistText) ?: return@runCatching ""
                StreamApi.albumInfo(id, album)?.cover.orEmpty()
            }.getOrDefault("")
        }
        if (cover.isBlank()) {
            if (misses.size >= MAX_MISSES) misses.clear()
            misses.add(song.id)
            return
        }
        if (covers.size >= MAX_ENTRIES) covers.clear()
        covers[song.id] = cover
    }
}
