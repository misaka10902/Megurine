package moe.megurine.music.music.api

import moe.megurine.music.music.Song
import moe.megurine.music.music.plugin.MusicFreePlugin
import moe.megurine.music.music.plugin.MusicFreePluginStore
import moe.megurine.music.music.plugin.MusicFreeRuntime

internal object SongMatcher {
    private const val SIMILAR_CANDIDATES = 2
    private const val SIMILAR_MATCH_DISTANCE_RATIO = 0.5
    private const val MATCH_TEXT_MAX_LENGTH = 256
    private val SPACE = Regex("""\s+""")

    fun switchTitle(song: Song): String = song.name.trim()

    fun matchArtist(song: Song): String = song.artists.joinToString(" / ")

    private fun normalizeMatchText(value: String): String =
        value.lowercase().replace(SPACE, "")

    private fun minDistance(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        var prev = IntArray(n + 1) { it }
        for (i in 1..m) {
            val cur = IntArray(n + 1)
            cur[0] = i
            for (j in 1..n) {
                val del = prev[j] + 1
                val ins = cur[j - 1] + 1
                val sub = prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(del, ins, sub)
            }
            prev = cur
        }
        return prev[n]
    }

    private fun matchDistanceRatio(a: String, b: String): Double {
        val maxLength = maxOf(a.length, b.length)
        if (maxLength == 0) return 1.0
        if (a == b) return 0.0
        if (maxLength > MATCH_TEXT_MAX_LENGTH) return 1.0
        return minDistance(a, b).toDouble() / maxLength
    }

    fun pickSimilar(
        targetTitle: String,
        targetArtist: String,
        candidates: List<Song>,
    ): Song? {
        val targetMatchTitle = normalizeMatchText(targetTitle.trim())
        if (targetMatchTitle.isEmpty()) return null
        val targetArtistNorm = normalizeMatchText(targetArtist)
        val targetOriginalTitle = normalizeMatchText(targetTitle)
        var best: Song? = null
        var bestTier = Int.MAX_VALUE
        var bestScore = Double.MAX_VALUE
        for (candidate in candidates) {
            val candidateTitle = normalizeMatchText(candidate.name)
            val candidateArtist = normalizeMatchText(matchArtist(candidate))
            val titleRatio = matchDistanceRatio(candidateTitle, targetMatchTitle)
            val artistRatio = matchDistanceRatio(candidateArtist, targetArtistNorm)
            val tier = when {
                titleRatio == 0.0 && candidateArtist == targetArtistNorm -> 0
                targetOriginalTitle.isNotEmpty() && targetArtistNorm.isNotEmpty() &&
                    candidateTitle == targetOriginalTitle && candidateArtist == targetArtistNorm -> 1
                titleRatio == 0.0 -> continue
                titleRatio <= SIMILAR_MATCH_DISTANCE_RATIO -> 3
                else -> continue
            }
            val score = titleRatio + artistRatio
            if (tier < bestTier || (tier == bestTier && score < bestScore)) {
                best = candidate
                bestTier = tier
                bestScore = score
            }
        }
        return best
    }

    private suspend fun searchCandidates(plugin: MusicFreePlugin, title: String): List<Song> {
        val query = title.trim()
        if (query.isEmpty()) return emptyList()
        return SourceApi.search(plugin, query, "music", 1)
            .take(SIMILAR_CANDIDATES)
            .mapNotNull { SourceApi.songFrom(it, plugin) }
    }

    suspend fun matchInPlugin(plugin: MusicFreePlugin, title: String, artist: String): Song? {
        if (title.isBlank()) return null
        return pickSimilar(title, artist, searchCandidates(plugin, title))
    }

    suspend fun artistMatchNames(platform: String, artistName: String): Set<String> {
        val base = artistName.trim()
        if (base.isBlank()) return emptySet()
        val names = LinkedHashSet<String>()
        names += base
        if (MetadataApi.supports(platform)) {
            MetadataApi.searchArtists(platform, base, 5)
                .filter { SongText.sameTitle(it.name, base) }
                .forEach { names += it.name }
        }
        return names
    }

    fun belongsToArtist(field: String, platform: String, names: Set<String>): Boolean {
        if (names.isEmpty()) return true
        if (field.isBlank()) return false
        val targets = names.map { SongText.fold(it) }.filter { it.isNotEmpty() }.toSet()
        if (targets.isEmpty()) return true
        val parts = (SongText.splitArtists(field, platform) + SongText.splitArtists(field, "")).distinct()
        if (parts.any { part -> SongText.fold(part) in targets }) return true
        val foldedField = SongText.fold(field)
        if (foldedField.isEmpty()) return false
        return targets.any { target ->
            foldedField == target ||
                foldedField.startsWith(target) ||
                foldedField.endsWith(target) ||
                (target.length >= 3 && target.any { it.code > 0x2E7F } && foldedField.contains(target))
        }
    }

    suspend fun rematchSong(song: Song): Song? {
        if (!song.isOnline) return null
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val title = switchTitle(song)
        val artist = matchArtist(song)
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hit = matchInPlugin(plugin, title, artist) ?: continue
            StreamPlugins.setActivePlugin(plugin.id)
            return hit
        }
        return null
    }

    suspend fun matchInPlugin(pluginId: String, song: Song): Song? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val target = SourceApi.enabled(pluginId) ?: return null
        return matchInPlugin(target, switchTitle(song), matchArtist(song))
    }

    suspend fun findCoverCandidates(song: Song): List<StreamApi.CoverCandidate> {
        val baseName = song.name
            .replace(Regex("""[（(【\[].*?[）)】\]]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { song.name.trim() }
        if (baseName.isBlank()) return emptyList()
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val preferred = ArrayList<StreamApi.CoverCandidate>()
        val fallback = ArrayList<StreamApi.CoverCandidate>()
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hits = SourceApi.songs(plugin, baseName, 1)
            val titled = hits.filter { hit ->
                SongText.sameTitle(
                    hit.name.replace(Regex("""[（(【\[].*?[）)】\]]"""), " ").trim(),
                    baseName,
                ) && hit.cover.isNotBlank()
            }
            val matched = titled.firstOrNull { SongText.shareArtist(it.artists, song.artists) }
                ?: titled.firstOrNull()
                ?: continue
            val candidate = StreamApi.CoverCandidate(matched, plugin)
            if (SongText.shareArtist(matched.artists, song.artists)) {
                preferred += candidate
            } else {
                fallback += candidate
            }
        }
        return (preferred + fallback).distinctBy { it.song.cover }
    }

    suspend fun matchInEnabledSources(
        title: String,
        artist: String,
    ): Song? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        if (title.isBlank()) return null
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hit = matchInPlugin(plugin, title, artist) ?: continue
            StreamPlugins.setActivePlugin(plugin.id)
            return hit
        }
        return null
    }

    fun adoptSourceMetadata(song: Song, matched: Song): Song {
        if (!song.isMusicFree) return song
        return song.copy(
            name = matched.name.ifBlank { song.name },
            artists = matched.artists.ifEmpty { song.artists },
            album = matched.album.ifBlank { song.album },
            cover = matched.cover.ifBlank { song.cover },
            source = matched.source,
            lyricId = matched.lyricId.ifBlank { matched.id },
            artistIds = matched.artistIds,
            albumId = matched.albumId,
        )
    }
}
