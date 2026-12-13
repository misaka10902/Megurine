package moe.megurine.music.music

import androidx.compose.runtime.mutableStateMapOf
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 专辑封面优化：歌曲缺失封面时按专辑 id 向所属音源取图，不做任何名称匹配。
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
        val entry = StreamApi.entrySong(song)
        if (entry.albumId.isBlank()) return
        val pluginId = StreamApi.entryPluginId(song)
        val cover = withContext(Dispatchers.IO) {
            runCatching {
                StreamApi.albumInfo(entry.albumId, pluginId)?.cover.orEmpty()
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
