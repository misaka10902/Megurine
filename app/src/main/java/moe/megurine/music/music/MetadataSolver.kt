package moe.megurine.music.music

import androidx.compose.runtime.mutableStateMapOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 元数据求解层：所有「不是取流本身」的在线信息都在这里收口。
 *
 * 包含六块：
 * - SongText：按音源拆多歌手
 * - SongKey：缓存键（平台 + 插件 + 条目 id）
 * - ShareApi：分享链接（仅 QQ / 网易 / 酷我 / 汽水）
 * - CoverResolver：封面尺寸
 * - SourceArtist：歌手页（官方资料 + 插件作品）
 * - SourceAlbum：专辑页（插件作品 + 官方封面）
 *
 * 四条铁律：
 * 1. 五家（网易/QQ/酷狗/酷我/咪咕）歌手 id 与官方同源，直传插件，不做同名匹配；
 * 2. 其他音源只用插件，不走任何跨源兜底；
 * 3. 封面只按 albumId/albumMid 取，不做名称匹配；
 * 4. 分享只按原生 id 拼，不做同名搜索。
 */

// ---------------------------------------------------------------------- 多歌手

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

    /** 半角逗号 + 空格；逗号前有空格的不拆（酷我「伍佰 , China Blue」）。 */
    private val COMMA_SPACE = Regex("""(?<!\s),(?=\s)""")

    private val SLASH = Regex("""[/／]""")

    /** 本地文件/云端文件名没有平台信息，保留旧行为，避免把已有标签拆坏。 */
    private val LEGACY = Regex("""[/／、,，;；]""")

    fun splitArtists(raw: String, platform: String = ""): List<String> {
        val text = decode(raw).trim()
        if (text.isEmpty()) return emptyList()
        val parts = when (platform) {
            MusicFreePlatforms.NETEASE -> text
                .split(NETEASE_AMP)
                .flatMap { it.split(NETEASE_AMP_WIDE) }
            MusicFreePlatforms.QQ,
            MusicFreePlatforms.KUGOU,
            MusicFreePlatforms.KUWO -> text.split(COMMA_SPACE)
            MusicFreePlatforms.MIGU,
            MusicFreePlatforms.QISHUI -> text.split(SLASH)
            "" -> text.split(LEGACY)
            else -> text.split(SLASH)
        }
        return parts.map { it.trim() }
            .filter { it.isNotEmpty() && it != "未知艺术家" }
            .distinct()
    }

    fun fold(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val c = if (ch.code in 0xFF01..0xFF5E) Char(ch.code - 0xFEE0) else ch
            if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    /** 同名判定：只做全半角归一与去空白，不做任何模糊相似度。 */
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

// ---------------------------------------------------------------------- 缓存键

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

// ---------------------------------------------------------------------- 封面

/** 上游有的给秒（网易）有的给毫秒（酷我），统一成毫秒再格式化。 */
internal fun epochMillis(raw: String): Long {
    val value = raw.toLongOrNull() ?: return 0L
    if (value <= 0L) return 0L
    return if (value < 100_000_000_000L) value * 1000L else value
}

internal object CoverUrls {
    fun isHttp(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    /** 本地文件与本地抽图走原样 URI，交给 CoverLoader 读盘；只有网络图才做协议补全。 */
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
    const val DOWNLOAD = 1200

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

    fun forArtwork(platform: String, artwork: String, size: Int): String =
        rewrite(platform, artwork, size)

    /** 没有平台信息时按图片域名反推，歌单封面/专辑瓦片都靠这个。 */
    fun forUrl(url: String, size: Int): String {
        val raw = CoverUrls.of(url)
        if (raw.isBlank() || CoverUrls.isLocal(raw) || !CoverUrls.isHttp(raw)) return raw
        val host = runCatching { java.net.URI(raw).host.orEmpty() }.getOrDefault("")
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

    fun cachedOfficial(song: Song): String? = official[SongKey.of(song).toString()]

    /**
     * 播放页/专辑页进页时调一次：按 albumId 取官方原图并缓存。
     * 取不到就保持插件 artwork，不做别的请求。
     */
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

    /** 尺寸改写：QQ 走白名单，网易封顶 800，其余按路径段替换。 */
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
            // 网易专辑图源本身只有 800，歌手头像能到 1200。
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

// ---------------------------------------------------------------------- 分享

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

// ---------------------------------------------------------------------- 歌手

internal object SourceArtist {
    private class Handle(val id: String, val mid: String, val name: String)

    private val handles = ConcurrentHashMap<String, Handle>()
    private val artistItems = ConcurrentHashMap<String, JSONObject>()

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

    /** 只有「无官方接口」的音源才走这一步：同名里取作品数最多的那条。 */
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

    /**
     * 五家：官方搜索/资料 + 插件作品（id 直传，QQ 额外带 singerMID）。
     * 其他：插件 artist 搜索（同名唯一）+ 插件作品。
     */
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

        // 官方分支只拿到数字 id/mid；插件详情仍要靠它自己的条目（`_rsrc`）才有数据源。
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

    /**
     * 名字反查官方 id：只认同名项，多条同名时取作品数最多的那条。
     *
     * 不能要求「同名且唯一」——网易对「王菲」会返回 3 个同名歌手，
     * 唯一性校验会直接判失败，歌手页因此整页空白。也不做模糊匹配或跨平台。
     */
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

    /** 「伍佰 & China Blue」这类带合作者的写法，退化成主名字再比一次。 */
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

    /**
     * padao 这组插件只认它自己写进条目里的内部源字段（`_rsrc` / `_arsrc`），
     * 缺了就直接抛「该条目无可用的歌手详情源」，歌手页因此整页空白。
     * 官方接口只给数字 id/mid，所以这里按平台语义补一份，
     * 平台内部键名以插件真实返回为准：网易 `id`、酷狗 `singerid`、酷我 `artistid`、QQ `singerMID`。
     */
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

    private suspend fun works(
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

    /** 网易/QQ 的插件专辑条目不带宽高，按歌手 id 或专辑名检索补歌曲数。 */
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
    }
}

// ---------------------------------------------------------------------- 专辑

internal object SourceAlbum {
    private val metas = ConcurrentHashMap<String, JSONObject>()

    /** 专辑搜索结果/歌手页专辑条目在这里留一份，进专辑页时才能拿到 albumMID。 */
    fun rememberItem(pluginId: String, albumId: String, item: JSONObject) {
        if (pluginId.isBlank() || albumId.isBlank()) return
        if (metas.size > 512) metas.clear()
        metas["$pluginId\u0001$albumId"] = item
    }

    private fun cachedMeta(pluginId: String, albumId: String): JSONObject? =
        metas["$pluginId\u0001$albumId"]

    /**
     * QQ 的专辑字段全小写（albumid/albummid），插件 getAlbumInfo 只认 albummid；
     * 其余三家认 albumId。这里四种键一起给，且值严格按平台语义分开。
     */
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

    /**
     * 同歌手页：插件 `getAlbumInfo` 需要条目里的 `_asrc`，
     * 只有数字 id 时会返回 null 或抛「该条目无可用的专辑详情源」。
     * 平台内部键名以插件真实返回为准：网易 `id`、酷狗/酷我 `albumid`、QQ `mid`。
     */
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
        val keyId = albumId.ifBlank { albumMid }
        if (keyId.isBlank()) return null
        return cachedMeta(pluginId, keyId)
            ?: SourceApi.cachedItem(pluginId, "album:" + keyId)
            ?: SourceApi.cachedItem(pluginId, keyId)
    }

    /**
     * 歌曲条目只有专辑名、没有专辑 id（酷我这类聚合源都这样），
     * 进专辑页时必须先按「专辑名 + 歌手」搜一次，拿到带 `_asrc` 的完整条目。
     */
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
        if ((meta == null || (id.isBlank() && mid.isBlank())) && albumName.isNotBlank()) {
            val found = resolveAlbumItem(target, platform, albumName, artistName)
            val foundId = found?.let { SourceApi.textOf(it, "id") }.orEmpty()
            if (found != null && foundId.isNotBlank()) {
                meta = found
                id = foundId
                mid = SourceApi.textOf(found, "albumMID", "albumMid", "albummid")
            }
        }
        if (id.isBlank() && mid.isBlank() && albumName.isBlank()) return@withContext null

        val songs = ArrayList<Song>()
        if (id.isNotBlank() || mid.isNotBlank()) {
            val payload = payload(meta, id, mid, platform)
            for (page in 1..8) {
                val root = runCatching { SourceApi.call(target, "getAlbumInfo", payload, page) }
                    .getOrNull() ?: break
                val list = root.optJSONArray("musicList") ?: break
                for (i in 0 until list.length()) {
                    list.optJSONObject(i)?.let { SourceApi.songFrom(it, target) }?.let { songs += it }
                }
                if (root.optBoolean("isEnd", true)) break
            }
        }
        var distinct = songs.distinctBy { it.id }
        if (distinct.isEmpty() && albumName.isNotBlank()) {
            distinct = albumSongsByName(target, albumName, artistName)
            if (distinct.isNotEmpty() && meta == null) {
                meta = SourceApi.cachedItem(target.id, distinct.first().id)
            }
        }
        if (distinct.isEmpty() && meta == null) return@withContext null

        val created = epochMillis(meta?.let { SourceApi.textOf(it, "createAt") }.orEmpty())
        val rawId = id.substringAfterLast("~")
        val rawMid = mid.substringAfterLast("~")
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
        val metaCover = meta?.let { CoverUrls.fromSource(SourceApi.textOf(it, "artwork", "coverImg")) }.orEmpty()
        val officialCoverJob = if (metaCover.isBlank()) {
            async(Dispatchers.IO) {
                runCatching { MetadataApi.albumCover(platform, rawId, rawMid) }.getOrDefault("")
            }
        } else null
        val cover = (officialCoverJob?.await().orEmpty()).ifBlank {
            metaCover.ifBlank { distinct.firstOrNull()?.cover.orEmpty() }
        }

        StreamApi.AlbumInfo(
            id = rawId.ifBlank { rawMid },
            name = meta?.let { SourceApi.textOf(it, "title", "name") }.orEmpty()
                .ifBlank { distinct.firstOrNull()?.album.orEmpty() },
            cover = cover,
            artist = meta?.let { SourceApi.textOf(it, "artist") }.orEmpty()
                .ifBlank { distinct.firstOrNull()?.artistText.orEmpty() },
            publishDate = if (created > 0L) {
                SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(created))
            } else {
                ""
            },
            songs = distinct,
            description = meta?.let { SourceApi.textOf(it, "description") }.orEmpty(),
        )
    }
}
