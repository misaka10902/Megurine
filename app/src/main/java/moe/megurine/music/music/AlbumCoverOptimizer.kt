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

    fun coverFor(songId: String): String? {
        if (songId.isBlank()) return null
        return covers[songId]
    }

    fun clear() {
        if (covers.isNotEmpty()) covers.clear()
        misses.clear()
    }

    suspend fun ensure(song: Song) {
        val album = song.album.trim()
        if (album.isEmpty()) return
        if (covers.containsKey(song.id) || misses.contains(song.id)) return
        val cover = withContext(Dispatchers.IO) {
            runCatching { StreamApi.albumCoverByWeapi(album) }.getOrNull()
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
