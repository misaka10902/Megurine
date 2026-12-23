package moe.megurine.music.music.api
import android.icu.text.Transliterator
import androidx.compose.runtime.mutableStateMapOf
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import moe.megurine.music.music.Song
import moe.megurine.music.music.plugin.MusicFreePlatforms
import moe.megurine.music.music.plugin.MusicFreePlugin
import moe.megurine.music.music.store.CoverOverrideStore
import org.json.JSONArray
import org.json.JSONObject

internal object SongText {
    private val UNICODE_ESCAPE = Regex("""\\+u([0-9a-fA-F]{4})""")

    fun decode(raw: String): String {
        if (!raw.contains("\\u", ignoreCase = true)) return raw
        return UNICODE_ESCAPE.replace(raw) { match ->
            val code = match.groupValues[1].toInt(16)
            if (code in 0x20..0x7E) code.toChar().toString() else match.value
        }
    }

    private val NETEASE_AMP = Regex("""(?<! )&(?! )""")
    private val NETEASE_AMP_WIDE = Regex("""(?<! )＆(?! )""")

    private val COMMA_SPACE = Regex("""(?<!\s),(?=\s)""")

    private val SLASH = Regex("""[/／]""")

    private val LEGACY = Regex("""[/／、,，;；]""")

    private val KUGOU_SEP = Regex("""[、,，]""")

    fun splitArtists(raw: String, platform: String = ""): List<String> {
        val text = decode(raw).trim()
        if (text.isEmpty()) return emptyList()
        val parts = when (platform) {
            MusicFreePlatforms.NETEASE -> text
                .split(NETEASE_AMP)
                .flatMap { it.split(NETEASE_AMP_WIDE) }
            MusicFreePlatforms.QQ -> text.split(COMMA_SPACE)
            MusicFreePlatforms.KUWO -> text
                .split(NETEASE_AMP)
                .flatMap { it.split(NETEASE_AMP_WIDE) }
                .flatMap { it.split(COMMA_SPACE) }
            MusicFreePlatforms.KUGOU -> text.split(KUGOU_SEP)
            MusicFreePlatforms.MIGU,
            MusicFreePlatforms.QISHUI -> text.split(SLASH)
            "" -> text.split(LEGACY)
            else -> text.split(SLASH)
        }
        return parts.map { it.trim() }
            .filter { it.isNotEmpty() && it != "未知艺术家" }
            .distinct()
    }

    private val transliterator: Transliterator? = runCatching {
        Transliterator.getInstance("Traditional-Simplified")
    }.getOrNull()

    private val JAPANESE = mapOf(
        '沢' to '泽', '択' to '择', '訳' to '译', '駅' to '驿', '広' to '广', '拡' to '扩',
        '鉱' to '矿', '辺' to '边', '変' to '变', '円' to '圆', '芸' to '艺', '児' to '儿',
        '歳' to '岁', '桜' to '樱', '竜' to '龙', '黒' to '黑', '徳' to '德', '恵' to '惠',
        '絵' to '绘', '穂' to '穗', '歩' to '步', '渉' to '涉', '焼' to '烧', '縁' to '缘',
        '総' to '总', '蔵' to '藏', '臓' to '脏', '賛' to '赞', '摂' to '摄', '蛍' to '萤',
        '仮' to '假', '価' to '价', '舗' to '铺', '穏' to '稳', '隠' to '隐', '楽' to '乐',
        '薬' to '药', '様' to '样', '頼' to '赖', '瀬' to '濑', '渋' to '涩', '醸' to '酿',
        '隣' to '邻', '塁' to '垒', '亜' to '亚', '悪' to '恶', '圧' to '压', '囲' to '围',
        '稲' to '稻', '栄' to '荣', '営' to '营', '衛' to '卫', '駆' to '驱', '勲' to '勋',
        '薫' to '薰', '掲' to '揭', '継' to '继', '慶' to '庆', '鶏' to '鸡', '撃' to '击',
        '頚' to '颈', '県' to '县', '倹' to '俭', '剣' to '剑', '険' to '险', '圏' to '圈',
        '検' to '检', '権' to '权', '顕' to '显', '験' to '验', '厳' to '严', '効' to '效',
        '済' to '济', '砕' to '碎', '斎' to '斋', '剤' to '剂', '殺' to '杀', '雑' to '杂',
        '桟' to '栈', '糸' to '丝', '歯' to '齿', '実' to '实', '釈' to '释', '収' to '收',
        '従' to '从', '獣' to '兽', '縦' to '纵', '粛' to '肃', '処' to '处', '奨' to '奖',
        '浄' to '净', '壌' to '壤', '譲' to '让', '醤' to '酱', '穣' to '穰', '錬' to '炼',
        '顚' to '颠', '嚢' to '囊', '掴' to '掴', '栃' to '栃',
    )

    private val foldCache = ConcurrentHashMap<String, String>()

    private fun normalizeHan(text: String): String {
        if (text.isEmpty()) return text
        foldCache[text]?.let { return it }
        val base = transliterator?.let { engine ->
            runCatching { synchronized(engine) { engine.transliterate(text) } }.getOrDefault(text)
        } ?: text
        val mapped = if (base.any { it in JAPANESE }) {
            buildString(base.length) { for (ch in base) append(JAPANESE[ch] ?: ch) }
        } else {
            base
        }
        if (foldCache.size > 8192) foldCache.clear()
        foldCache[text] = mapped
        return mapped
    }

    fun fold(raw: String): String {
        val normalized = normalizeHan(raw)
        val sb = StringBuilder(normalized.length)
        for (ch in normalized) {
            val c = if (ch.code in 0xFF01..0xFF5E) Char(ch.code - 0xFEE0) else ch
            if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    private val TRAILING_BRACKET = Regex("""[\s\u3000\u00A0]*[（(\[【]([^（()）\[【\]】]*)[）)\]】][\s\u3000\u00A0]*$""")
    private val CJK_TEXT = Regex("""[\u4e00-\u9fff]""")

    fun stripTrailingChineseBrackets(raw: String): String {
        var text = raw.trim()
        while (true) {
            val match = TRAILING_BRACKET.find(text) ?: break
            if (!CJK_TEXT.containsMatchIn(match.groupValues[1])) break
            val next = text.substring(0, match.range.first).trim()
            if (next.isEmpty()) break
            text = next
        }
        return text
    }

    fun sameTitle(left: String, right: String): Boolean {
        val a = fold(left)
        return a.isNotEmpty() && a == fold(right)
    }

    fun shareArtist(left: List<String>, right: List<String>): Boolean {
        val a = left.map { fold(it) }.filter { it.isNotEmpty() }.toSet()
        val b = right.map { fold(it) }.filter { it.isNotEmpty() }.toSet()
        if (a.isEmpty() || b.isEmpty()) return true
        return a.any { it in b }
    }
}

internal data class SongKey(
    val platform: String,
    val pluginId: String,
    val songId: String,
) {
    override fun toString(): String = "$platform|$pluginId|$songId"

    companion object {
        fun of(song: Song): SongKey {
            val entry = StreamApi.entrySong(song)
            return SongKey(
                platform = entry.platformKey,
                pluginId = StreamApi.entryPluginId(song),
                songId = entry.id,
            )
        }
    }
}

internal fun epochMillis(raw: String): Long {
    val value = raw.toLongOrNull() ?: return 0L
    if (value <= 0L) return 0L
    return if (value < 100_000_000_000L) value * 1000L else value
}

internal object CoverUrls {
    fun isHttp(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    fun isLocal(url: String): Boolean =
        url.startsWith("file://") || url.startsWith("content://") ||
            url.startsWith("localart:") || url.startsWith("/")

    fun fromSource(raw: String): String = when {
        raw.isBlank() -> ""
        raw.startsWith("//") -> "https:$raw"
        isHttp(raw) -> raw
        else -> ""
    }

    fun of(raw: String): String = when {
        raw.isBlank() -> ""
        isLocal(raw) -> raw
        else -> fromSource(raw)
    }
}

internal object CoverResolver {
    const val THUMB = 150
    const val DETAIL = 1200

    private val QQ_SIZES = intArrayOf(150, 300, 500, 800, 1200)

    private val official = mutableStateMapOf<String, String>()
    private val misses = ConcurrentHashMap.newKeySet<String>()

    fun forSong(song: Song, size: Int): String {
        val override = CoverOverrideStore.get(song)
        if (override.isNotBlank()) return CoverUrls.fromSource(override)
        val entry = StreamApi.entrySong(song)
        val key = SongKey.of(song).toString()
        val platform = entry.platformKey
        val base = official[key]
        if (!base.isNullOrBlank()) return rewrite(platform, base, size)
        return rewrite(platform, entry.cover, size)
    }

    fun forUrl(url: String, size: Int): String {
        val raw = CoverUrls.of(url)
        if (raw.isBlank() || CoverUrls.isLocal(raw) || !CoverUrls.isHttp(raw)) return raw
        val host = runCatching { URI(raw).host.orEmpty() }.getOrDefault("")
        val platform = when {
            host.contains("126.net") || host.contains("163.com") -> MusicFreePlatforms.NETEASE
            host.contains("gtimg.cn") || host.contains("qq.com") -> MusicFreePlatforms.QQ
            host.contains("kugou.com") -> MusicFreePlatforms.KUGOU
            host.contains("kuwo.cn") || host.contains("kuwo.com") -> MusicFreePlatforms.KUWO
            else -> ""
        }
        return if (platform.isBlank()) raw else rewrite(platform, raw, size)
    }

    fun forArtist(platform: String, url: String, size: Int): String =
        rewrite(platform, url, size, artist = true)

    suspend fun warm(song: Song) {
        if (!song.isOnline) return
        val entry = StreamApi.entrySong(song)
        val platform = entry.platformKey
        if (!MetadataApi.supports(platform)) return
        if (entry.albumId.isBlank() && entry.albumMid.isBlank()) return
        val key = SongKey.of(song).toString()
        if (official.containsKey(key) || key in misses) return
        val cover = withContext(Dispatchers.IO) {
            runCatching {
                MetadataApi.albumCover(platform, entry.albumId, entry.albumMid)
            }.getOrDefault("")
        }
        if (cover.isBlank()) {
            if (misses.size > 512) misses.clear()
            misses.add(key)
            return
        }
        if (official.size > 256) official.clear()
        official[key] = cover
    }

    fun clear() {
        if (official.isNotEmpty()) official.clear()
        misses.clear()
    }

    private fun rewrite(
        platform: String,
        raw: String,
        size: Int,
        artist: Boolean = false,
    ): String {
        val url = CoverUrls.of(raw)
        if (url.isBlank() || CoverUrls.isLocal(url)) return url
        val want = coerce(size, platform, artist)
        return when (platform) {
            MusicFreePlatforms.NETEASE -> netease(url, want)
            MusicFreePlatforms.QQ -> qq(url, want)
            MusicFreePlatforms.KUGOU -> segment(url, want, "stdmusic", "softhead")
            MusicFreePlatforms.KUWO -> segment(url, want, "albumcover", "starheads")
            else -> url
        }
    }

    private fun coerce(size: Int, platform: String, artist: Boolean): Int {
        val target = size.coerceIn(64, 1200)
        val cap = when (platform) {
            MusicFreePlatforms.NETEASE -> if (artist) 1200 else 800
            else -> 1200
        }
        return target.coerceAtMost(cap)
    }

    private fun netease(url: String, size: Int): String {
        val thumb = Regex("""thumbnail=\d+y\d+""")
        if (thumb.containsMatchIn(url)) return thumb.replace(url, "thumbnail=${size}y$size")
        val param = Regex("""(?<=[?&])param=\d+y\d+""")
        if (param.containsMatchIn(url)) return param.replace(url, "param=${size}y$size")
        val joiner = if (url.contains('?')) '&' else '?'
        return "$url${joiner}param=${size}y$size"
    }

    private fun qq(url: String, size: Int): String {
        val match = Regex("""T00([12])R(\d+)x(\d+)""").find(url) ?: return url
        val picked = QQ_SIZES.firstOrNull { it >= size } ?: 1200
        return url.replaceRange(
            match.range.first,
            match.range.last + 1,
            "T00${match.groupValues[1]}R${picked}x$picked",
        )
    }

    private fun segment(url: String, size: Int, vararg roots: String): String {
        for (root in roots) {
            val pattern = Regex("""(?<=/$root/)\d+""")
            if (pattern.containsMatchIn(url)) return pattern.replace(url, size.toString())
        }
        return url
    }
}

internal object ShareApi {
    private val cache = ConcurrentHashMap<String, String>()

    fun supports(song: Song): Boolean = link(song) != null

    fun link(song: Song): String? {
        if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) return null
        if (!song.isMusicFree && !song.isAutoSource) return null
        val entry = StreamApi.entrySong(song)
        val key = SongKey.of(song).toString()
        cache[key]?.let { return it }
        val built = MetadataApi.shareLink(entry.platformKey, entry.id, entry.songMid) ?: return null
        if (cache.size > 512) cache.clear()
        cache[key] = built
        return built
    }

    fun clear() = cache.clear()
}

internal object SourceArtist {
    private const val OFFICIAL_SONG_PAGE_SIZE = 30

    private class Handle(val id: String, val mid: String, val name: String)

    private val handles = ConcurrentHashMap<String, Handle>()
    private val artistItems = ConcurrentHashMap<String, JSONObject>()
    private val officialArtists = ConcurrentHashMap.newKeySet<String>()

    private fun platformOf(plugin: MusicFreePlugin): String =
        MusicFreePlatforms.normalize(plugin.name)

    private fun idKey(pluginId: String, artistId: String) = "$pluginId\u0001id\u0001$artistId"

    private fun nameKey(pluginId: String, name: String) =
        "$pluginId\u0001name\u0001${name.trim().lowercase()}"

    private fun handleKey(pluginId: String, artistId: String, name: String) =
        "$pluginId\u0001${artistId.ifBlank { name.trim().lowercase() }}"

    private fun cachedItem(pluginId: String, artistId: String, name: String): JSONObject? {
        if (pluginId.isBlank()) return null
        if (artistId.isNotBlank()) artistItems[idKey(pluginId, artistId)]?.let { return it }
        if (name.isNotBlank()) artistItems[nameKey(pluginId, name)]?.let { return it }
        return null
    }

    private fun rememberItem(pluginId: String, item: JSONObject) {
        if (pluginId.isBlank()) return
        if (artistItems.size > 256) artistItems.clear()
        val id = SourceApi.textOf(item, "id")
        val name = SourceApi.textOf(item, "name", "title")
        if (id.isNotBlank()) artistItems[idKey(pluginId, id)] = item
        if (name.isNotBlank()) artistItems[nameKey(pluginId, name)] = item
    }

    private suspend fun resolvePluginArtist(
        plugin: MusicFreePlugin,
        name: String,
    ): JSONObject? {
        val clean = name.trim()
        if (clean.isBlank()) return null
        cachedItem(plugin.id, "", clean)?.let { return it }
        val hits = runCatching { SourceApi.search(plugin, clean, "artist", 1) }
            .getOrDefault(emptyList())
            .filter {
                val hitName = SourceApi.textOf(it, "name", "title")
                SourceApi.textOf(it, "id").isNotBlank() &&
                    (SongText.sameTitle(hitName, clean) ||
                        SongText.sameTitle(artistStem(hitName), artistStem(clean)))
            }
        val item = hits.maxByOrNull { SourceApi.textOf(it, "worksNum").toIntOrNull() ?: 0 } ?: return null
        rememberItem(plugin.id, item)
        return item
    }

    suspend fun info(
        artistId: String,
        artistName: String = "",
        pluginId: String = "",
    ): StreamApi.ArtistInfo? = withContext(Dispatchers.IO) {
        val target = StreamApi.resolvePlugin(pluginId) ?: return@withContext null
        val platform = platformOf(target)
        val name = artistName.trim()
        val cached = cachedItem(target.id, artistId, name)
        val official = MetadataApi.supports(platform)

        var handle: Handle? = null
        var item = cached
        var profile: MetadataApi.ArtistProfile? = null
        if (official) {
            var id = artistId.ifBlank { cached?.let { SourceApi.textOf(it, "id") }.orEmpty() }
            var mid = cached?.let { SourceApi.textOf(it, "singerMID", "mid") }.orEmpty()
            if (id.isBlank() || (platform == MusicFreePlatforms.QQ && mid.isBlank())) {
                if (name.isNotBlank()) {
                    val hits = MetadataApi.searchArtists(platform, name, 8)
                    val hit = if (id.isNotBlank()) {
                        hits.firstOrNull { it.id == id } ?: pickByName(hits, name)
                    } else {
                        pickByName(hits, name)
                    }
                    if (hit != null) {
                        id = id.ifBlank { hit.id }
                        mid = mid.ifBlank { hit.mid }
                    }
                }
            }
            if (id.isNotBlank()) handle = Handle(id, mid, name.ifBlank { blankName(cached) })
        }
        if (handle == null) {
            val resolved = cached ?: if (name.isNotBlank()) resolvePluginArtist(target, name) else null
            item = resolved ?: item
            val id = artistId.ifBlank { resolved?.let { SourceApi.textOf(it, "id") }.orEmpty() }
            if (id.isNotBlank()) handle = Handle(id, "", name.ifBlank { blankName(resolved) })
        }
        var play = handle ?: return@withContext null

        if (item == null && name.isNotBlank()) {
            item = runCatching { resolvePluginArtist(target, name) }.getOrNull()
                ?: runCatching { resolvePluginArtist(target, artistStem(name)) }.getOrNull()
                ?: item
        }

        rememberHandle(target.id, play)
        val payload = payload(play, item, platform)
        val needMidFromProfile = official && platform == MusicFreePlatforms.QQ && play.mid.isBlank()
        val profileJob = if (official && !needMidFromProfile) {
            async(Dispatchers.IO) {
                MetadataApi.artistProfile(platform, play.id, play.mid, play.name)
            }
        } else null
        val worksJob = if (!needMidFromProfile) {
            async(Dispatchers.IO) { works(target, payload, 1, "music") }
        } else null
        if (needMidFromProfile) {
            profile = MetadataApi.artistProfile(platform, play.id, play.mid, play.name)
            val midFromProfile = profile?.mid.orEmpty()
            if (midFromProfile.isNotBlank()) {
                play = Handle(play.id, midFromProfile, play.name)
                rememberHandle(target.id, play)
            }
        }
        val (songs, more) = worksJob?.await()
            ?: works(target, payload(play, item, platform), 1, "music")
        profile = profileJob?.await() ?: profile
        val worksNum = SourceApi.textOf(payload, "worksNum").toIntOrNull() ?: songs.size
        val albumNum = SourceApi.textOf(payload, "albumNum").toIntOrNull() ?: 0
        val pluginAvatar = SourceApi.textOf(payload, "avatar", "artwork")

        StreamApi.ArtistInfo(
            id = play.id,
            name = profile?.name?.takeIf { it.isNotBlank() } ?: play.name
                .ifBlank { SourceApi.textOf(payload, "name", "title") },
            avatar = profile?.avatar?.takeIf { it.isNotBlank() } ?: pluginAvatar,
            brief = profile?.brief?.takeIf { it.isNotBlank() }
                ?: SourceApi.textOf(payload, "description"),
            songCount = profile?.songCount?.takeIf { it > 0 } ?: worksNum,
            albumCount = profile?.albumCount?.takeIf { it > 0 } ?: albumNum,
            hotSongs = songs,
            hasMoreSongs = more,
        )
    }

    private fun pickByName(hits: List<MetadataApi.ArtistHit>, name: String): MetadataApi.ArtistHit? {
        val same = hits.filter { SongText.sameTitle(it.name, name) }
        if (same.isNotEmpty()) return same.maxByOrNull { it.songCount } ?: same.first()
        val stem = artistStem(name)
        if (stem.isBlank()) return null
        val loose = hits.filter { SongText.sameTitle(artistStem(it.name), stem) }
        return loose.maxByOrNull { it.songCount } ?: loose.firstOrNull()
    }

    private fun blankName(item: JSONObject?): String =
        item?.let { SourceApi.textOf(it, "name", "title") }.orEmpty()

    private fun artistStem(raw: String): String =
        raw.substringBefore("&").substringBefore("＆").trim()

    private fun rememberHandle(pluginId: String, handle: Handle) {
        if (handles.size > 256) handles.clear()
        handles[handleKey(pluginId, handle.id, handle.name)] = handle
    }

    private fun handleFor(pluginId: String, artistId: String, name: String): Handle? {
        handles[handleKey(pluginId, artistId, name)]?.let { return it }
        if (artistId.isBlank() && name.isBlank()) return null
        val item = cachedItem(pluginId, artistId, name) ?: return null
        val id = artistId.ifBlank { SourceApi.textOf(item, "id") }
        if (id.isBlank()) return null
        val handle = Handle(id, SourceApi.textOf(item, "singerMID", "mid"), name.ifBlank { blankName(item) })
        rememberHandle(pluginId, handle)
        return handle
    }

    private fun payload(handle: Handle, meta: JSONObject?, platform: String): JSONObject {
        val out = JSONObject()
        if (meta != null) {
            val keys = meta.names()
            if (keys != null) {
                for (i in 0 until keys.length()) {
                    val key = keys.optString(i)
                    if (key.isNotBlank()) out.put(key, meta.opt(key))
                }
            }
        }
        out.put("id", handle.id)
        if (SourceApi.textOf(out, "artistId").isBlank()) out.put("artistId", handle.id)
        if (handle.mid.isNotBlank()) {
            out.put("singerMID", handle.mid)
            out.put("artistMid", handle.mid)
        }
        if (handle.name.isNotBlank()) {
            if (SourceApi.textOf(out, "name").isBlank()) out.put("name", handle.name)
            if (SourceApi.textOf(out, "title").isBlank()) out.put("title", handle.name)
        }
        ensureArtistSource(out, platform, handle)
        return out
    }

    private fun ensureArtistSource(out: JSONObject, platform: String, handle: Handle) {
        if (out.has("_rsrc") || out.has("_arsrc")) return
        if (platform.isBlank()) return
        val rawId = handle.id.substringAfterLast("~")
        if (rawId.isBlank()) return
        val inner = when (platform) {
            MusicFreePlatforms.NETEASE -> JSONObject().put("id", rawId)
            MusicFreePlatforms.KUGOU -> JSONObject()
                .put("singerid", rawId)
                .put("singername", handle.name)
            MusicFreePlatforms.KUWO -> JSONObject().put("artistid", rawId)
            MusicFreePlatforms.QQ -> JSONObject()
                .put("singerMID", handle.mid.ifBlank { rawId })
                .put("singerId", rawId)
                .put("name", handle.name)
            else -> return
        }
        val key = if (platform == MusicFreePlatforms.KUWO) "_arsrc" else "_rsrc"
        out.put(key, JSONObject().put(platform, inner))
    }

    private suspend fun pluginWorks(
        plugin: MusicFreePlugin,
        payload: JSONObject,
        page: Int,
        type: String,
    ): Pair<List<Song>, Boolean> {
        val root = runCatching { SourceApi.call(plugin, "getArtistWorks", payload, page, type) }
            .getOrNull() ?: return emptyList<Song>() to false
        val list = root.optJSONArray("data") ?: return emptyList<Song>() to false
        val songs = (0 until list.length()).mapNotNull { i ->
            list.optJSONObject(i)?.let { SourceApi.songFrom(it, plugin) }
        }.distinctBy { it.id }
        return songs to !root.optBoolean("isEnd", false)
    }

    private fun hasCompleteInfo(song: Song): Boolean =
        song.name.isNotBlank() && song.name != "未知歌曲" &&
            song.artists.isNotEmpty() &&
            song.artists.none { it.isBlank() || it == "未知艺术家" } &&
            song.album.isNotBlank() &&
            song.cover.isNotBlank() &&
            song.durationMs > 0L

    private fun officialItem(
        platform: String,
        song: MetadataApi.ArtistSong,
        artistId: String,
        artistMid: String,
    ): JSONObject {
        val item = JSONObject()
        item.put("id", "${platform}_${song.id}")
        item.put("platform", platform)
        item.put("title", song.title)
        item.put("artist", song.artist)
        item.put("album", song.album)
        if (song.durationMs > 0L) item.put("duration", song.durationMs / 1000L)
        if (song.cover.isNotBlank()) {
            item.put("artwork", song.cover)
            item.put("coverImg", song.cover)
        }
        if (song.albumId.isNotBlank()) item.put("albumId", song.albumId)
        if (song.albumMid.isNotBlank()) {
            item.put("albumMid", song.albumMid)
            item.put("albumMID", song.albumMid)
        }
        if (artistId.isNotBlank()) item.put("artistId", artistId)
        if (artistMid.isNotBlank()) {
            item.put("singerMID", artistMid)
            item.put("artistMid", artistMid)
        }
        val raw = song.raw
        when (platform) {
            MusicFreePlatforms.QQ -> {
                item.put("songmid", song.id)
                item.put("mid", song.id)
                item.put(
                    "_src",
                    JSONObject().put("qq", JSONObject().put("mid", song.id).put("songmid", song.id)),
                )
                item.put("_srcOrder", JSONArray().put("qq"))
            }
            MusicFreePlatforms.NETEASE -> {
                item.put("_src", JSONObject().put("netease", JSONObject().put("id", song.id)))
                item.put("_srcOrder", JSONArray().put("netease"))
            }
            MusicFreePlatforms.KUWO -> {
                val kuwo = JSONObject().put("rid", song.id)
                raw?.let {
                    val minfo = SourceApi.textOf(it, "N_MINFO")
                    if (minfo.isNotBlank()) kuwo.put("N_MINFO", minfo)
                }
                item.put("_src", JSONObject().put("kuwo", kuwo))
                item.put("_srcOrder", JSONArray().put("kuwo"))
            }
            MusicFreePlatforms.KUGOU -> {
                val hash = song.id.uppercase()
                val hash320 = raw?.let { SourceApi.textOf(it, "320hash") }.orEmpty().uppercase()
                val hashSq = raw?.let { SourceApi.textOf(it, "sqhash") }.orEmpty().uppercase()
                val hashHigh = raw?.let { SourceApi.textOf(it, "hash_high") }.orEmpty().uppercase()
                val mvHash = raw?.let { SourceApi.textOf(it, "mvhash") }.orEmpty().uppercase()
                val size128 = raw?.optLong("filesize", 0L) ?: 0L
                val size320 = raw?.optLong("320filesize", 0L) ?: 0L
                val sizeSq = raw?.optLong("sqfilesize", 0L) ?: 0L
                val sizeHigh = raw?.optLong("filesize_high", 0L) ?: 0L
                val mixSongId = raw?.let {
                    SourceApi.textOf(it, "album_audio_id").ifBlank { SourceApi.textOf(it, "audio_id") }
                }.orEmpty()
                val kugou = JSONObject().put("hash", hash)
                if (hash320.isNotBlank()) kugou.put("hash320", hash320)
                if (hashSq.isNotBlank()) kugou.put("hashSq", hashSq)
                if (mixSongId.isNotBlank()) kugou.put("mixsongid", mixSongId)
                if (mvHash.isNotBlank()) kugou.put("mvHash", mvHash)
                if (size128 > 0L) kugou.put("size128", size128)
                if (size320 > 0L) kugou.put("size320", size320)
                if (sizeSq > 0L) kugou.put("sizeSq", sizeSq)
                kugou.put("alias", "")
                item.put("_src", JSONObject().put("kugou", kugou))
                item.put("_srcOrder", JSONArray().put("kugou"))
                if (mvHash.isNotBlank()) {
                    item.put("mvHash", mvHash)
                    item.put("mv", mvHash)
                }
                val qualities = JSONObject()
                if (size128 > 0L) {
                    qualities.put("128k", JSONObject().put("size", size128).put("bitrate", 128).put("hash", hash))
                }
                if (hash320.isNotBlank() && size320 > 0L) {
                    qualities.put("320k", JSONObject().put("size", size320).put("bitrate", 320).put("hash", hash320))
                }
                if (hashSq.isNotBlank() && sizeSq > 0L) {
                    qualities.put("flac", JSONObject().put("size", sizeSq).put("hash", hashSq))
                }
                if (hashHigh.isNotBlank() && sizeHigh > 0L) {
                    qualities.put("hires", JSONObject().put("size", sizeHigh).put("hash", hashHigh))
                }
                if (qualities.length() > 0) item.put("qualities", qualities)
            }
            MusicFreePlatforms.MIGU -> {
                val migu = JSONObject().put("contentId", song.id)
                raw?.let {
                    val copyrightId = SourceApi.textOf(it, "copyrightId")
                    if (copyrightId.isNotBlank()) migu.put("copyrightId", copyrightId)
                    val lyricUrl = SourceApi.textOf(it, "lrcUrl", "lyricUrl")
                    if (lyricUrl.isNotBlank()) migu.put("lyricUrl", lyricUrl)
                    val mrcUrl = SourceApi.textOf(it, "mrcUrl")
                    if (mrcUrl.isNotBlank()) migu.put("mrcUrl", mrcUrl)
                }
                item.put("_src", JSONObject().put("migu", migu))
                item.put("_srcOrder", JSONArray().put("migu"))
            }
        }
        return item
    }

    private suspend fun officialWorks(
        plugin: MusicFreePlugin,
        platform: String,
        artistId: String,
        artistMid: String,
        artistName: String,
        page: Int,
    ): Pair<List<Song>, Boolean> {
        val (items, more) = MetadataApi.artistSongs(
            platform, artistId, artistMid, artistName, page, OFFICIAL_SONG_PAGE_SIZE,
        )
        if (items.isEmpty()) return emptyList<Song>() to false
        val songs = items.mapNotNull { song ->
            val item = officialItem(platform, song, artistId, artistMid)
            SourceApi.songFrom(item, plugin)
        }.distinctBy { it.id }
        return songs to (more && songs.isNotEmpty())
    }

    private suspend fun works(
        plugin: MusicFreePlugin,
        payload: JSONObject,
        page: Int,
        type: String,
    ): Pair<List<Song>, Boolean> {
        val platform = platformOf(plugin)
        if (type != "music" || !MetadataApi.supports(platform)) {
            return pluginWorks(plugin, payload, page, type)
        }
        val artistId = SourceApi.textOf(payload, "artistId", "id").substringAfterLast("~").trim()
        val artistMid = SourceApi.textOf(payload, "singerMID", "artistMid", "mid")
            .substringAfterLast("~").trim()
        val artistName = SourceApi.textOf(payload, "name", "title").trim()
        val key = "${plugin.id}\u0001$platform\u0001${artistId.ifBlank { artistName.lowercase() }}"
        if (key in officialArtists) {
            val official = officialWorks(plugin, platform, artistId, artistMid, artistName, page)
            return if (official.first.isEmpty()) emptyList<Song>() to false else official
        }
        val (songs, more) = pluginWorks(plugin, payload, page, type)
        if (songs.isNotEmpty() && songs.all(::hasCompleteInfo)) return songs to more
        val official = officialWorks(plugin, platform, artistId, artistMid, artistName, page)
        if (official.first.isNotEmpty()) {
            officialArtists.add(key)
            return official
        }
        return songs to more
    }

    suspend fun songs(
        artistId: String,
        page: Int,
        pluginId: String = "",
        artistName: String = "",
    ): Pair<List<Song>, Boolean> = withContext(Dispatchers.IO) {
        if (artistId.isBlank()) return@withContext emptyList<Song>() to false
        val target = StreamApi.resolvePlugin(pluginId) ?: return@withContext emptyList<Song>() to false
        val handle = handleFor(target.id, artistId, artistName)
            ?: Handle(artistId, "", artistName)
        works(
            target,
            payload(handle, cachedItem(target.id, artistId, artistName), platformOf(target)),
            page.coerceAtLeast(1),
            "music",
        )
    }

    suspend fun albums(
        artistId: String,
        page: Int,
        pluginId: String = "",
        artistName: String = "",
    ): Pair<List<StreamApi.ArtistAlbum>, Boolean> = withContext(Dispatchers.IO) {
        if (artistId.isBlank()) return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val target = StreamApi.resolvePlugin(pluginId) ?: return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val platform = MusicFreePlatforms.normalize(target.name)
        val handle = handleFor(target.id, artistId, artistName)
            ?: Handle(artistId, "", artistName)
        val countJob = async(Dispatchers.IO) { runCatching { albumSongCounts(platform, handle) }.getOrDefault(emptyMap()) }
        val root = runCatching {
            SourceApi.call(
                target,
                "getArtistWorks",
                payload(handle, cachedItem(target.id, artistId, artistName), platform),
                page.coerceAtLeast(1),
                "album",
            )
        }.getOrNull() ?: return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val list = root.optJSONArray("data") ?: return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val counts = countJob.await()
        val albums = (0 until list.length()).mapNotNull { i ->
            val album = list.optJSONObject(i) ?: return@mapNotNull null
            val id = SourceApi.textOf(album, "id", "albumID")
            val mid = SourceApi.textOf(album, "albumMID", "albumMid", "albummid")
            val name = SourceApi.textOf(album, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            val created = epochMillis(SourceApi.textOf(album, "createAt"))
            SourceAlbum.rememberItem(target.id, id, album)
            val artwork = SourceApi.textOf(album, "artwork", "coverImg")
            val cover = CoverUrls.fromSource(
                artwork.ifBlank {
                    if (platform == MusicFreePlatforms.QQ && mid.isNotBlank()) {
                        "https://y.gtimg.cn/music/photo_new/T002R1200x1200M000$mid.jpg"
                    } else {
                        ""
                    }
                },
            )
            StreamApi.ArtistAlbum(
                id = id,
                name = name,
                cover = cover,
                year = if (created > 0L) {
                    SimpleDateFormat("yyyy", Locale.getDefault()).format(Date(created))
                } else {
                    ""
                },
                size = SourceApi.textOf(album, "worksNum").toIntOrNull()
                    ?: counts[id] ?: counts[mid] ?: 0,
                artist = SourceApi.textOf(album, "artist"),
                mid = mid,
            )
        }.distinctBy { it.id }
        albums to !root.optBoolean("isEnd", false)
    }

    private suspend fun albumSongCounts(platform: String, handle: Handle): Map<String, Int> =
        when (platform) {
            MusicFreePlatforms.NETEASE -> MetadataApi.neteaseAlbumSizes(handle.id)
            MusicFreePlatforms.QQ -> MetadataApi.qqAlbumCounts(handle.name, 30)
            else -> emptyMap()
        }

    suspend fun avatar(name: String, artistId: String = "", pluginId: String = ""): String {        val entry = info(artistId, name, pluginId) ?: return ""
        return entry.avatar
    }

    fun clear() {
        handles.clear()
        artistItems.clear()
        officialArtists.clear()
    }
}

internal object SourceAlbum {
    private val metas = ConcurrentHashMap<String, JSONObject>()

    private fun isSongLike(item: JSONObject?): Boolean {
        if (item == null) return false
        return item.has("duration") || item.has("durationMs") || item.has("_formats") ||
            item.has("songmid") || item.has("songMid") || item.has("rid")
    }

    fun rememberItem(pluginId: String, albumId: String, item: JSONObject) {
        if (pluginId.isBlank() || albumId.isBlank()) return
        if (isSongLike(item)) return
        if (metas.size > 512) metas.clear()
        metas["$pluginId\u0001$albumId"] = item
    }

    private fun cachedMeta(pluginId: String, albumId: String): JSONObject? =
        metas["$pluginId\u0001$albumId"]

    private fun textOf(item: JSONObject?, vararg keys: String): String {
        if (item == null) return ""
        for (key in keys) {
            when (val value = item.opt(key)) {
                is String -> if (value.isNotBlank()) return value
                is Number -> return value.toString()
            }
        }
        return ""
    }

    private fun isUsableOfficialAlbum(item: JSONObject?): Boolean {
        if (item == null) return false
        if (isSongLike(item)) return false
        return textOf(item, "title", "name", "artist", "artwork", "coverImg", "description").isNotBlank()
    }

    fun payload(meta: JSONObject?, albumId: String, albumMid: String, platform: String = ""): JSONObject {
        val out = JSONObject()
        if (meta != null) {
            val keys = meta.names()
            if (keys != null) {
                for (i in 0 until keys.length()) {
                    val key = keys.optString(i)
                    if (key.isNotBlank()) out.put(key, meta.opt(key))
                }
            }
        }
        val numericId = albumId.ifBlank { albumMid }
        out.put("id", numericId)
        if (albumId.isNotBlank()) out.put("albumId", albumId)
        if (albumMid.isNotBlank()) {
            out.put("albummid", albumMid)
            out.put("albumMID", albumMid)
        }
        ensureAlbumSource(out, platform, albumId, albumMid)
        return out
    }

    private fun ensureAlbumSource(
        out: JSONObject,
        platform: String,
        albumId: String,
        albumMid: String,
    ) {
        if (platform.isBlank()) return
        val mid = albumMid.substringAfterLast("~")
        val rawId = albumId.substringAfterLast("~").ifBlank { mid }
        if (rawId.isBlank()) return
        val existing = out.optJSONObject("_asrc")
        if (existing != null && existing.has(platform)) return
        val inner = when (platform) {
            MusicFreePlatforms.NETEASE -> JSONObject().put("id", rawId)
            MusicFreePlatforms.KUGOU -> JSONObject().put("albumid", rawId)
            MusicFreePlatforms.KUWO -> JSONObject().put("albumid", rawId)
            MusicFreePlatforms.QQ -> JSONObject()
                .put("mid", mid.ifBlank { rawId })
                .put("albumID", rawId)
            else -> return
        }
        val target = existing ?: JSONObject()
        target.put(platform, inner)
        out.put("_asrc", target)
    }

    private fun cachedMetaFor(pluginId: String, albumId: String, albumMid: String): JSONObject? {
        val ids = listOf(albumId, albumMid)
            .map { it.substringAfterLast("~").trim() }
            .filter { it.isNotBlank() }
            .distinct()
        for (key in ids) {
            cachedMeta(pluginId, key)?.let { return it }
        }
        return null
    }

    private fun albumArtistFallback(songs: List<Song>): String {
        val perSong = songs.map { song ->
            song.artists.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }.filter { it.isNotEmpty() }
        if (perSong.isEmpty()) return ""
        val first = perSong.first()
        if (perSong.all { it.toSet() == first.toSet() }) return first.joinToString(" / ")
        val all = perSong.flatten().distinct()
        return when (all.size) {
            0 -> ""
            1 -> all.first()
            else -> "Various Artists"
        }
    }

    private suspend fun resolveAlbumItem(
        plugin: MusicFreePlugin,
        platform: String,
        albumName: String,
        artistName: String,
    ): JSONObject? {
        val name = albumName.trim()
        if (name.isBlank()) return null
        val keywords = if (artistName.isBlank()) listOf(name) else listOf("$name $artistName", name)
        val artists = SongText.splitArtists(artistName, platform)
        for (keyword in keywords) {
            val hits = runCatching { SourceApi.search(plugin, keyword, "album", 1) }
                .getOrDefault(emptyList())
            val same = hits.filter {
                SourceApi.textOf(it, "id").isNotBlank() &&
                    SongText.sameTitle(SourceApi.textOf(it, "title", "name"), name)
            }
            if (same.isEmpty()) continue
            val pick = same.firstOrNull { hit ->
                artists.isNotEmpty() &&
                    SongText.shareArtist(
                        SongText.splitArtists(SourceApi.textOf(hit, "artist"), platform),
                        artists,
                    )
            } ?: same.first()
            val id = SourceApi.textOf(pick, "id")
            if (id.isBlank()) continue
            rememberItem(plugin.id, id, pick)
            return pick
        }
        return null
    }

    private suspend fun albumSongsByName(
        plugin: MusicFreePlugin,
        albumName: String,
        artistName: String,
    ): List<Song> {
        val keywords = if (artistName.isBlank()) listOf(albumName) else listOf("$albumName $artistName", albumName)
        for (keyword in keywords) {
            val hits = runCatching { SourceApi.search(plugin, keyword, "music", 1) }
                .getOrDefault(emptyList())
            val out = hits.mapNotNull { item ->
                if (!SongText.sameTitle(SourceApi.textOf(item, "album"), albumName)) return@mapNotNull null
                SourceApi.songFrom(item, plugin)
            }.distinctBy { it.id }
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    suspend fun info(
        albumId: String,
        albumMid: String = "",
        pluginId: String = "",
        albumName: String = "",
        artistName: String = "",
    ): StreamApi.AlbumInfo? = withContext(Dispatchers.IO) {
        val target = StreamApi.resolvePlugin(pluginId) ?: return@withContext null
        val platform = MusicFreePlatforms.normalize(target.name)
        var id = albumId
        var mid = albumMid
        var meta = cachedMetaFor(target.id, id, mid)
        if (meta != null && mid.isBlank()) {
            mid = textOf(meta, "albumMID", "albumMid", "albummid")
        }
        val missingId = id.isBlank() && mid.isBlank()
        if (albumName.isNotBlank() &&
            (missingId || meta == null || (platform == MusicFreePlatforms.QQ && mid.isBlank()))
        ) {
            val found = resolveAlbumItem(target, platform, albumName, artistName)
            if (found != null) {
                if (meta == null) meta = found
                val foundId = SourceApi.textOf(found, "id")
                val foundMid = SourceApi.textOf(found, "albumMID", "albumMid", "albummid")
                if (missingId && foundId.isNotBlank()) {
                    id = foundId
                }
                if (mid.isBlank() && foundMid.isNotBlank()) mid = foundMid
                if (id.isBlank() && foundMid.isNotBlank()) id = foundId.ifBlank { foundMid }
            }
        }
        if (id.isBlank() && mid.isBlank() && albumName.isBlank()) return@withContext null

        val rawId = id.substringAfterLast("~")
        val rawMid = mid.substringAfterLast("~")
        val songs = ArrayList<Song>()
        var official: JSONObject? = null
        if (id.isNotBlank() || mid.isNotBlank()) {
            val payload = payload(meta, id, mid, platform)
            for (page in 1..8) {
                val root = runCatching { SourceApi.call(target, "getAlbumInfo", payload, page) }
                    .getOrNull() ?: break
                if (official == null) {
                    val albumItem = root.optJSONObject("albumItem")
                    if (isUsableOfficialAlbum(albumItem)) official = albumItem
                }
                val list = root.optJSONArray("musicList") ?: break
                for (i in 0 until list.length()) {
                    list.optJSONObject(i)?.let { SourceApi.songFrom(it, target) }?.let { songs += it }
                }
                if (root.optBoolean("isEnd", true)) break
            }
        }
        if (official != null) {
            val officialId = textOf(official, "id")
            val keys = listOf(rawId, rawMid, officialId, officialId.substringAfterLast("~"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
            for (key in keys) rememberItem(target.id, key, official)
        }
        var distinct = songs.distinctBy { it.id }
        if (distinct.isEmpty() && albumName.isNotBlank()) {
            distinct = albumSongsByName(target, albumName, artistName)
        }
        if (distinct.isEmpty() && official == null && meta == null) return@withContext null

        val created = epochMillis(
            textOf(official, "createAt", "publishTime", "pubTime", "date")
                .ifBlank { textOf(meta, "createAt", "publishTime", "pubTime", "date") },
        )
        if (platform == MusicFreePlatforms.MIGU && distinct.any { it.durationMs <= 0L }) {
            val durations = runCatching { MetadataApi.miguAlbumDurations(rawId) }
                .getOrDefault(emptyMap())
            if (durations.isNotEmpty()) {
                distinct = distinct.map { song ->
                    val filled = durations[song.id] ?: 0L
                    if (song.durationMs <= 0L && filled > 0L) {
                        song.copy(durationMs = filled)
                    } else {
                        song
                    }
                }
            }
        }
        val officialCover = CoverUrls.fromSource(textOf(official, "artwork", "coverImg"))
        val metaCover = CoverUrls.fromSource(textOf(meta, "artwork", "coverImg"))
        val sourceCover = officialCover.ifBlank { metaCover }
        val officialCoverJob = if (sourceCover.isBlank()) {
            async(Dispatchers.IO) {
                runCatching { MetadataApi.albumCover(platform, rawId, rawMid) }.getOrDefault("")
            }
        } else null
        val songCover = distinct.asSequence().map { it.cover }.firstOrNull { it.isNotBlank() }.orEmpty()
        val cover = sourceCover.ifBlank { officialCoverJob?.await().orEmpty() }.ifBlank { songCover }

        StreamApi.AlbumInfo(
            id = rawId.ifBlank { rawMid },
            name = textOf(official, "title", "name", "albumName")
                .ifBlank { textOf(meta, "title", "name", "albumName") },
            cover = cover,
            artist = textOf(official, "artist", "singer", "author")
                .ifBlank { textOf(meta, "artist", "singer", "author") }
                .ifBlank { albumArtistFallback(distinct) },
            publishDate = if (created > 0L) {
                SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(created))
            } else {
                ""
            },
            songs = distinct,
            description = textOf(official, "description", "intro", "desc")
                .ifBlank { textOf(meta, "description", "intro", "desc") },
        )
    }
}
