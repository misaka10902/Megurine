package moe.megurine.music.music.api

import kotlin.math.abs
import moe.megurine.music.music.Song
import moe.megurine.music.music.plugin.MusicFreePlatforms
import moe.megurine.music.music.plugin.MusicFreePlugin
import moe.megurine.music.music.plugin.MusicFreePluginStore
import moe.megurine.music.music.plugin.MusicFreeRuntime

internal object SongMatcher {
    private const val MATCH_DURATION_TOLERANCE_MS = 3000L

    fun switchTitle(song: Song): String = SongText.stripTrailingChineseBrackets(song.name)

    fun durationClose(left: Long, right: Long): Boolean =
        left <= 0L || right <= 0L || abs(left - right) <= MATCH_DURATION_TOLERANCE_MS

    fun pickMatched(
        candidates: List<Song>,
        title: String,
        artists: List<String>,
        durationMs: Long,
    ): Song? {
        val normTitle = SongText.stripTrailingChineseBrackets(title)
        val named = candidates.filter { SongText.sameTitle(switchTitle(it), normTitle) }
        if (named.isEmpty()) return null
        val artistHit = named.filter { SongText.shareArtist(it.artists, artists) }
        if (artistHit.isNotEmpty()) {
            return artistHit.firstOrNull { durationClose(it.durationMs, durationMs) }
        }
        if (named.size != 1) return null
        return named.first().takeIf { durationClose(it.durationMs, durationMs) }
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

    suspend fun matchCandidates(
        target: MusicFreePlugin,
        title: String,
        artist: String,
    ): List<Song> {
        if (title.isBlank()) return emptyList()
        val merged = LinkedHashMap<String, Song>()
        SourceApi.songs(target, title, 1).forEach { merged.putIfAbsent(it.id, it) }
        if (artist.isNotBlank()) {
            SourceApi.songs(target, "$title $artist", 1).forEach { merged.putIfAbsent(it.id, it) }
        }
        return merged.values.toList()
    }

    suspend fun matchIn(
        plugin: MusicFreePlugin,
        title: String,
        artist: String,
        artists: List<String> = SongText.splitArtists(artist),
        durationMs: Long = 0L,
    ): Song? = pickMatched(matchCandidates(plugin, title, artist), title, artists, durationMs)

    fun handshakePlugins(platformKey: String): List<MusicFreePlugin> {
        MusicFreePluginStore.load()
        val enabled = MusicFreePluginStore.enabledPlugins()
        if (enabled.isEmpty()) return emptyList()
        val key = MusicFreePlatforms.normalize(platformKey)
        if (key == MusicFreePlatforms.OTHER) return enabled
        val samePlatform = enabled.filter { MusicFreePlatforms.normalize(it.name) == key }
        if (samePlatform.isEmpty()) return enabled
        return samePlatform + enabled.filterNot { it in samePlatform }
    }

    private fun splitArtists(song: Song): List<String> =
        song.artists.flatMap { SongText.splitArtists(it, song.platformKey) }
            .ifEmpty { SongText.splitArtists(song.artistText, song.platformKey) }

    suspend fun rematchSong(song: Song): Song? {
        if (!song.isMusicFree) return null
        val title = switchTitle(song)
        if (title.isBlank()) return null
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val artists = splitArtists(song)
        for (plugin in handshakePlugins(song.platformKey)) {
            val hit = matchIn(plugin, title, song.artistText, artists, song.durationMs) ?: continue
            StreamPlugins.setActivePlugin(plugin.id)
            return hit
        }
        return null
    }

    suspend fun matchInPlugin(pluginId: String, song: Song): Song? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val target = SourceApi.enabled(pluginId) ?: return null
        return matchIn(target, switchTitle(song), song.artistText, splitArtists(song), song.durationMs)
    }

    suspend fun findCoverCandidates(song: Song): List<StreamApi.CoverCandidate> {
        val baseName = SongText.stripBrackets(song.name)
        if (baseName.isBlank()) return emptyList()
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val preferred = ArrayList<StreamApi.CoverCandidate>()
        val fallback = ArrayList<StreamApi.CoverCandidate>()
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hits = SourceApi.songs(plugin, baseName, 1)
            val titled = hits.filter { hit ->
                SongText.sameTitle(SongText.stripBrackets(hit.name), baseName) && hit.cover.isNotBlank()
            }
            val artistMatched = titled.firstOrNull { SongText.shareArtist(it.artists, song.artists) }
            val matched = artistMatched ?: titled.firstOrNull() ?: continue
            val candidate = StreamApi.CoverCandidate(matched, plugin)
            if (artistMatched != null) {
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
        durationMs: Long = 0L,
        artists: List<String> = SongText.splitArtists(artist),
    ): Song? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hit = matchIn(plugin, title, artist, artists, durationMs) ?: continue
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
