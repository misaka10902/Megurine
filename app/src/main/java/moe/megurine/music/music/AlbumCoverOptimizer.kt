package moe.megurine.music.music

import androidx.compose.runtime.mutableStateMapOf
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        // 仅对 MusicFree 在线音源生效；本地、云端、电台保持原有封面。
        if (!song.isMusicFree) return
        val album = song.album.trim()
        if (album.isEmpty()) return
        if (covers.containsKey(song.id) || misses.contains(song.id)) return
        val cover = withContext(Dispatchers.IO) {
            runCatching { StreamApi.albumCoverByWeapi(album, song.artistText) }.getOrNull()
        }
        if (cover.isNullOrBlank()) {
            if (misses.size >= MAX_MISSES) misses.clear()
            misses.add(song.id)
            return
        }
        if (covers.size >= MAX_ENTRIES) covers.clear()
        covers[song.id] = cover
    }
}
