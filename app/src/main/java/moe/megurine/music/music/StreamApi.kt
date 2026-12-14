package moe.megurine.music.music

import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.megurine.music.HyperApp
import org.json.JSONArray
import org.json.JSONObject

/**
 * 在线音源入口。
 *
 * 边界：搜索/取流/歌词/评论/歌单/榜单走插件；歌手资料与专辑封面走 MetadataApi；
 * 歌手作品与专辑详情在 MetadataSolver；分享在 ShareApi。
 */

/** MusicFree 插件调用与数据映射。 */
internal class MediaSource(
    val url: String,
    val size: Long,
    val headers: Map<String, String>,
)

internal object SourceApi {
    private val items = ConcurrentHashMap<String, String>()

    private fun keyOf(pluginId: String, songId: String) = "$pluginId\u0001$songId"

    fun textOf(item: JSONObject, vararg keys: String): String {
        for (key in keys) {
            when (val value = item.opt(key)) {
                is String -> if (value.isNotBlank()) return SongText.decode(value)
                is Number -> return value.toString()
            }
        }
        return ""
    }

    fun asObject(raw: String?): JSONObject? =
        raw?.takeIf { it.trimStart().startsWith("{") }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }

    suspend fun call(plugin: MusicFreePlugin, method: String, vararg args: Any?): JSONObject? =
        asObject(MusicFreeRuntime.call(plugin.id, method, *args))

    /** getTopLists 直接返回数组，和返回对象的那些方法分开解析。 */
    suspend fun callArray(plugin: MusicFreePlugin, method: String, vararg args: Any?): JSONArray? {
        val raw = MusicFreeRuntime.call(plugin.id, method, *args) ?: return null
        return raw.takeIf { it.trimStart().startsWith("[") }
            ?.let { runCatching { JSONArray(it) }.getOrNull() }
    }

    fun rememberItem(plugin: MusicFreePlugin, item: JSONObject) {
        val id = textOf(item, "id")
        if (id.isBlank()) return
        if (items.size > 3000) items.clear()
        val raw = item.toString()
        items[keyOf(plugin.id, id)] = raw
        val albumId = textOf(item, "albumId", "albumid", "albumID", "albumMID")
        if (albumId.isNotBlank()) items[keyOf(plugin.id, "album:" + albumId)] = raw
        val albumMid = textOf(item, "albumMid", "albummid", "albumMID")
        if (albumMid.isNotBlank()) items[keyOf(plugin.id, "album:" + albumMid)] = raw
    }

    /** 只有原始 JSON 落盘过（推荐歌单缓存）时才用得到。 */
    fun rememberRaw(plugin: MusicFreePlugin, raw: String) {
        val item = asObject(raw) ?: return
        rememberItem(plugin, item)
    }

    fun cachedItem(pluginId: String, songId: String): JSONObject? =
        items[keyOf(pluginId, songId)]?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun itemFor(id: String, plugin: MusicFreePlugin, title: String = "", artist: String = ""): JSONObject {
        val item = cachedItem(plugin.id, id) ?: JSONObject()
        if (item.optString("id").isBlank()) item.put("id", id)
        if (item.optString("title").isBlank() && title.isNotBlank()) item.put("title", title)
        if (item.optString("artist").isBlank() && artist.isNotBlank()) item.put("artist", artist)
        return item
    }

    fun clear() = items.clear()

    fun enabled(pluginId: String): MusicFreePlugin? =
        MusicFreePluginStore.enabledPlugins().firstOrNull { it.id == pluginId }

    fun platformOf(source: String?): String =
        MusicFreeRuntime.parseSource(source.orEmpty())?.first.orEmpty()

    private fun durationOf(item: JSONObject): Long {
        val raw = textOf(item, "duration")
        if (raw.isBlank()) return 0L
        if (raw.contains(":")) {
            var ms = 0L
            for (part in raw.split(":")) ms = ms * 60 + (part.toLongOrNull() ?: 0L)
            return ms * 1000L
        }
        val value = raw.toLongOrNull() ?: return 0L
        return if (value in 1..10_000) value * 1000L else value
    }

    fun songFrom(item: JSONObject, plugin: MusicFreePlugin): Song? {
        val id = textOf(item, "id")
        if (id.isBlank()) return null
        val platform = MusicFreePlatforms.normalize(textOf(item, "platform").ifBlank { plugin.name })
        val artist = textOf(item, "artist")
        val artists = SongText.splitArtists(artist, platform)
        val artwork = textOf(item, "artwork", "coverImg")
        rememberItem(plugin, item)
        return Song(
            id = id,
            name = textOf(item, "title").ifBlank { "未知歌曲" },
            artists = artists.ifEmpty { listOf("未知艺术家") },
            album = textOf(item, "album"),
            picId = "",
            lyricId = id,
            durationMs = durationOf(item),
            source = MusicFreeRuntime.sourceOf(plugin.id, platform),
            cover = CoverUrls.fromSource(artwork),
            artistIds = listOfNotNull(
                textOf(item, "artistId", "singerId", "singerMID", "artistMid")
                    .takeIf { it.isNotBlank() },
            ),
            popularity = textOf(item, "playCount").toIntOrNull() ?: 0,
            // QQ 的专辑字段是全小写 albumid / albummid，必须一起匹配，否则专辑页恒空。
            albumId = textOf(item, "albumId", "albumid", "albumID", "albumMID"),
            albumMid = textOf(item, "albumMid", "albummid", "albumMID"),
            songMid = textOf(item, "songmid", "songMid", "mid"),
        )
    }

    suspend fun search(plugin: MusicFreePlugin, keyword: String, type: String, page: Int): List<JSONObject> {
        val kw = keyword.trim()
        if (kw.isBlank()) return emptyList()
        val obj = call(plugin, "search", kw, page, type) ?: return emptyList()
        val arr = obj.optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            // 歌单/专辑/歌手详情都靠条目内部字段（`_ssrc`/`_asrc`/`_rsrc`），
            // 搜索结果直接进详情页时必须能拿到整条原始数据。
            rememberItem(plugin, item)
            item
        }
    }

    suspend fun songs(plugin: MusicFreePlugin, keyword: String, page: Int): List<Song> =
        search(plugin, keyword, "music", page).mapNotNull { songFrom(it, plugin) }.distinctBy { it.id }

    suspend fun media(plugin: MusicFreePlugin, item: JSONObject, br: Int): MediaSource? {
        val obj = call(plugin, "getMediaSource", item, qualityOf(br)) ?: return null
        val url = textOf(obj, "url").trim()
        if (!CoverUrls.isHttp(url)) return null
        val headers = LinkedHashMap<String, String>()
        obj.optJSONObject("headers")?.let { node ->
            val names = node.names()
            if (names != null) {
                for (i in 0 until names.length()) {
                    val key = names.optString(i)
                    val value = node.optString(key)
                    if (key.isNotBlank() && value.isNotBlank()) headers[key] = value
                }
            }
        }
        return MediaSource(url, textOf(obj, "size").toLongOrNull() ?: 0L, headers)
    }

    fun qualityOf(br: Int): String = when {
        br <= 0 -> "high"
        br <= 128 -> "low"
        br <= 192 -> "standard"
        br <= 320 -> "high"
        else -> "super"
    }

    suspend fun lyric(plugin: MusicFreePlugin, item: JSONObject): LyricResult? {
        val obj = call(plugin, "getLyric", item) ?: return null
        val lyric = textOf(obj, "rawLrc")
        if (lyric.isBlank()) return null
        return LyricResult(
            lyric = lyric,
            translation = textOf(obj, "translation"),
            roman = textOf(obj, "romanization"),
        )
    }

    suspend fun comments(plugin: MusicFreePlugin, item: JSONObject, page: Int): CommentPage {
        val obj = call(plugin, "getMusicComments", item, page) ?: return CommentPage(endReached = true)
        val arr = obj.optJSONArray("data")
            ?: obj.optJSONArray("comments")
            ?: return CommentPage(endReached = true)
        val out = ArrayList<SongComment>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val content = textOf(c, "comment")
            if (content.isBlank()) continue
            val user = c.optJSONObject("user")
            val time = normalizeTime(c.optLong("createAt", 0L))
            out += SongComment(
                userName = textOf(c, "nickName")
                    .ifBlank { user?.let { textOf(it, "nickname") }.orEmpty() }
                    .ifBlank { "匿名用户" },
                content = content,
                timeMs = time,
                dateText = if (time <= 0L) "" else SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(time)),
                likedCount = c.optInt("like", 0),
                commentId = textOf(c, "id").toLongOrNull() ?: 0L,
                isHot = c.optBoolean("isHot", false),
                location = textOf(c, "location"),
            )
        }
        val end = obj.optBoolean("isEnd", out.isEmpty())
        return CommentPage(comments = out, cursor = page.toLong(), endReached = end)
    }

    private fun normalizeTime(raw: Long): Long =
        if (raw in 1..9_999_999_999L) raw * 1000L else raw
}

object StreamApi {
    const val NETEASE = "netease"

    const val AUTO_SOURCE = "mfauto"

    private const val RANKING_ID = "#ranking"

    private const val TOP_PREFIX = "#top:"

    private const val MATCH_DURATION_TOLERANCE_MS = 3000L

    data class SearchArtist(
        val id: String,
        val name: String,
        val avatar: String,
        val songCount: Int = 0,
        val mid: String = "",
    )

    data class SearchAlbum(
        val id: String,
        val name: String,
        val artist: String,
        val cover: String,
        val size: Int = 0,
        val mid: String = "",
    )

    data class SearchPlaylist(
        val id: String,
        val name: String,
        val creator: String,
        val trackCount: Int,
        val cover: String = "",
    )

    data class OnlinePlaylistInfo(
        val name: String,
        val cover: String,
        val songs: List<Song>,
    )

    data class ImportedPlaylist(
        val name: String,
        val songs: List<Song>,
        val cover: String = "",
    )

    data class TrendItem(
        val id: String,
        val name: String,
        val cover: String,
        val trackCount: Int = 0,
        val digest: String = "",
    )

    data class DiscoverTab(
        val id: String,
        val title: String,
        val digest: String = "",
    )

    data class ArtistInfo(
        val id: String,
        val name: String,
        val avatar: String,
        val brief: String = "",
        val songCount: Int = 0,
        val albumCount: Int = 0,
        val hotSongs: List<Song> = emptyList(),
        val hasMoreSongs: Boolean = false,
    )

    data class ArtistAlbum(
        val id: String,
        val name: String,
        val cover: String,
        val year: String,
        val size: Int,
        val artist: String,
        val mid: String = "",
    )

    data class AlbumInfo(
        val id: String,
        val name: String,
        val cover: String,
        val artist: String,
        val publishDate: String,
        val songs: List<Song>,
        val description: String = "",
        val mid: String = "",
    )

    // ---------------------------------------------------------------- 当前音源

    @Volatile
    private var activePluginId: String = ""

    /** 记录「当前音源」：最近一次搜索或播放命中的插件，歌手页/专辑页据此取数。 */
    fun setActivePlugin(pluginId: String) {
        if (pluginId.isNotBlank()) activePluginId = pluginId
    }

    fun primaryPlugin(): MusicFreePlugin? = MusicFreePluginStore.enabledPlugins().firstOrNull()

    fun activePlugin(): MusicFreePlugin? {
        MusicFreePluginStore.load()
        val enabled = MusicFreePluginStore.enabledPlugins()
        return enabled.firstOrNull { it.id == activePluginId } ?: enabled.firstOrNull()
    }

    /**
     * 严格选源：只返回设置里选定的那个。没选或已被删除就返回 null，
     * 由界面提示用户去选，不静默切到别的音源。
     */
    fun selectedSearchPlugin(): MusicFreePlugin? {
        val enabled = MusicFreePluginStore.enabledPlugins()
        if (enabled.isEmpty()) return null
        val preferred = MusicLibrary.settings.value.searchPluginId
        if (preferred.isBlank()) return null
        return enabled.firstOrNull { it.id == preferred }
    }

    internal suspend fun resolvePlugin(pluginId: String): MusicFreePlugin? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        return if (pluginId.isBlank()) activePlugin() else SourceApi.enabled(pluginId)
    }

    // ---------------------------------------------------------------- 搜索

    suspend fun searchSongs(
        keyword: String,
        count: Int = 30,
        page: Int = 1,
        onPartial: ((List<Song>) -> Unit)? = null,
    ): List<Song> {
        if (keyword.isBlank()) return emptyList()
        val target = selectedSearchPlugin() ?: return emptyList()
        setActivePlugin(target.id)
        val result = SourceApi.songs(target, keyword, page).take(count)
        if (result.isNotEmpty()) onPartial?.invoke(result)
        return result
    }

    /**
     * 歌手搜索：四家用官方结果（id/mid/头像都来自上游），其余音源走插件。
     * 不做「官方没搜到就回插件找」这类兜底。
     */
    suspend fun searchArtists(keyword: String, limit: Int = 20): List<SearchArtist> {
        val target = selectedSearchPlugin() ?: return emptyList()
        val platform = MusicFreePlatforms.normalize(target.name)
        if (MetadataApi.supports(platform)) {
            // 酷狗/QQ 的搜索结果本身没有作品数，这里按 id 补齐后再映射。
            val hits = MetadataApi.enrichArtists(platform, MetadataApi.searchArtists(platform, keyword, limit))
            return hits.map { hit ->
                SearchArtist(
                    id = hit.id,
                    name = hit.name,
                    avatar = CoverResolver.forArtist(platform, hit.avatar, CoverResolver.DETAIL),
                    songCount = hit.songCount,
                    mid = hit.mid,
                )
            }
        }
        return SourceApi.search(target, keyword, "artist", 1).take(limit).mapNotNull { item ->
            val id = SourceApi.textOf(item, "id")
            val name = SourceApi.textOf(item, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            SearchArtist(
                id = id,
                name = name,
                avatar = CoverUrls.fromSource(SourceApi.textOf(item, "avatar", "artwork")),
                songCount = SourceApi.textOf(item, "worksNum").toIntOrNull() ?: 0,
                mid = SourceApi.textOf(item, "singerMID", "mid"),
            )
        }
    }

    suspend fun searchAlbums(keyword: String, limit: Int = 20): List<SearchAlbum> {
        val target = selectedSearchPlugin() ?: return emptyList()
        val platform = MusicFreePlatforms.normalize(target.name)
        val items = SourceApi.search(target, keyword, "album", 1).take(limit)
        // QQ 搜索条目没有 worksNum，官方专辑搜索一次带回全部 song_count，按 albumMID 对回去。
        val qqCounts = if (platform == MusicFreePlatforms.QQ) {
            MetadataApi.qqAlbumCounts(keyword, limit)
        } else {
            emptyMap()
        }
        return items.mapNotNull { item ->
            val id = SourceApi.textOf(item, "id")
            val name = SourceApi.textOf(item, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            SourceAlbum.rememberItem(target.id, id, item)
            val mid = SourceApi.textOf(item, "albumMID", "albumMid", "albummid")
            SearchAlbum(
                id = id,
                name = name,
                artist = SourceApi.textOf(item, "artist"),
                cover = CoverUrls.fromSource(SourceApi.textOf(item, "artwork", "coverImg")),
                size = SourceApi.textOf(item, "worksNum").toIntOrNull()
                    ?: qqCounts[mid] ?: 0,
                mid = mid,
            )
        }
    }

    /**
     * 歌手页内搜索：固定用歌手页所属音源，结果按歌手字段收敛到本人。
     * 官方接口只用来补规范名，不做跨源取数。
     */
    suspend fun searchArtistSongs(
        pluginId: String,
        artistName: String,
        keyword: String,
        limit: Int = 50,
    ): List<Song> {
        val word = keyword.trim()
        if (word.isBlank()) return emptyList()
        val target = resolvePlugin(pluginId) ?: return emptyList()
        val platform = MusicFreePlatforms.normalize(target.name)
        val names = artistMatchNames(platform, artistName)
        val query = "${artistName.trim()} $word".trim()
        val all = SourceApi.songs(target, query, 1).take(limit)
        val filtered = all.filter { belongsToArtist(it.artistText, platform, names) }
        return filtered.ifEmpty { all }
    }

    suspend fun searchArtistAlbums(
        pluginId: String,
        artistName: String,
        keyword: String,
        limit: Int = 30,
    ): List<SearchAlbum> {
        val word = keyword.trim()
        if (word.isBlank()) return emptyList()
        val target = resolvePlugin(pluginId) ?: return emptyList()
        val platform = MusicFreePlatforms.normalize(target.name)
        val names = artistMatchNames(platform, artistName)
        val query = "${artistName.trim()} $word".trim()
        val items = SourceApi.search(target, query, "album", 1).take(limit)
        val counts = if (platform == MusicFreePlatforms.QQ) {
            MetadataApi.qqAlbumCounts(query, limit)
        } else {
            emptyMap()
        }
        val mapped = items.mapNotNull { item ->
            val id = SourceApi.textOf(item, "id")
            val name = SourceApi.textOf(item, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            SourceAlbum.rememberItem(target.id, id, item)
            val mid = SourceApi.textOf(item, "albumMID", "albumMid", "albummid")
            SearchAlbum(
                id = id,
                name = name,
                artist = SourceApi.textOf(item, "artist"),
                cover = CoverUrls.fromSource(SourceApi.textOf(item, "artwork", "coverImg")),
                size = SourceApi.textOf(item, "worksNum").toIntOrNull()
                    ?: counts[mid] ?: 0,
                mid = mid,
            )
        }
        val filtered = mapped.filter { belongsToArtist(it.artist, platform, names) }
        return filtered.ifEmpty { mapped }
    }

    private suspend fun artistMatchNames(platform: String, artistName: String): Set<String> {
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

    private fun belongsToArtist(field: String, platform: String, names: Set<String>): Boolean {
        if (names.isEmpty()) return true
        if (field.isBlank()) return true
        return SongText.splitArtists(field, platform)
            .any { part -> names.any { SongText.sameTitle(part, it) } }
    }

    suspend fun platformOfPlugin(pluginId: String): String =
        resolvePlugin(pluginId)?.let { MusicFreePlatforms.normalize(it.name) }.orEmpty()

    suspend fun searchPlaylists(        keyword: String,
        limit: Int = 30,
        offset: Int = 0,
    ): List<SearchPlaylist> {
        val target = selectedSearchPlugin() ?: return emptyList()
        val page = offset / limit.coerceAtLeast(1) + 1
        return SourceApi.search(target, keyword, "sheet", page).take(limit).mapNotNull { item ->
            val id = SourceApi.textOf(item, "id")
            val name = SourceApi.textOf(item, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            SearchPlaylist(
                id = id,
                name = name,
                creator = SourceApi.textOf(item, "artist"),
                trackCount = SourceApi.textOf(item, "worksNum").toIntOrNull() ?: 0,
                cover = CoverUrls.fromSource(SourceApi.textOf(item, "artwork", "coverImg")),
            )
        }
    }

    // ---------------------------------------------------------------- 发现页

    private val tabCache = ConcurrentHashMap<String, List<DiscoverTab>>()

    /** 首页推荐池：内存一份、磁盘一份，重启后先拿磁盘立刻显示。 */
    private val boardPoolCache = ConcurrentHashMap<String, List<TrendItem>>()
    private val boardDiskLock = Mutex()
    private const val BOARD_CACHE_FILE = "recommend_boards.json"
    private const val BOARD_POOL_SIZE = 120

    /** 歌单条目原样留一份：聚合源的 getMusicSheetInfo 只认整条 `_ssrc`，只给 id 必抛错。 */
    private val sheetRawCache = ConcurrentHashMap<String, String>()

    /** 榜单页：进程内每个音源只联网一次，重启后首次进页刷新；离线回同源磁盘缓存。 */
    private val rankingCache = ConcurrentHashMap<String, List<TrendItem>>()
    private const val RANKING_CACHE_FILE = "ranking_boards.json"
    private const val RANKING_LIMIT = 50

    /** 榜单条目原样留一份，进详情时交给插件，避免只给 id 导致插件取不到。 */
    private val topListItems = ConcurrentHashMap<String, JSONObject>()

    suspend fun discoverTabs(): List<DiscoverTab> = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext emptyList()
        tabCache[target.id]?.let { return@withContext it }
        val tabs = ArrayList<DiscoverTab>()
        tabs += DiscoverTab(RANKING_ID, "排行榜")
        val root = SourceApi.call(target, "getRecommendSheetTags") ?: return@withContext tabs
        val groups = root.optJSONArray("data")
        if (groups != null) {
            for (i in 0 until groups.length()) {
                val group = groups.optJSONObject(i) ?: continue
                val list = group.optJSONArray("data") ?: continue
                for (k in 0 until list.length()) {
                    val tag = list.optJSONObject(k) ?: continue
                    val id = SourceApi.textOf(tag, "id")
                    val title = SourceApi.textOf(tag, "title")
                    if (id.isBlank() || title.isBlank()) continue
                    if (tabs.any { it.id == id }) continue
                    tabs += DiscoverTab(id, title, SourceApi.textOf(tag, "digest"))
                }
            }
        }
        tabCache[target.id] = tabs
        tabs
    }

    /**
     * 首页推荐歌单：只读缓存，不联网。首次调用若磁盘有上一轮的池，直接返回。
     */
    /**
     * 首页推荐歌单：内存 → 磁盘 → 只有完全没有缓存时才联网。
     * 冷启动不再自动刷新，重启后看到的就是上一次那批。
     */
    suspend fun recommendBoards(): List<TrendItem> = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext emptyList()
        boardPoolCache[target.id]?.let { return@withContext it }
        readBoardCache(target.id)?.let {
            boardPoolCache[target.id] = it
            return@withContext it
        }
        fetchBoardPool(target)
    }

    /** 手动下拉刷新：强制联网一次并落盘。 */
    suspend fun refreshBoards(): List<TrendItem> = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext emptyList()
        val fresh = fetchBoardPool(target)
        if (fresh.isNotEmpty()) return@withContext fresh
        boardPoolCache[target.id] ?: readBoardCache(target.id).orEmpty()
    }

    /**
     * 榜单页数据源：设置里排第一的启用音源。
     *
     * 无手动刷新：本进程内每个音源只联网一次，重启后第一次进页重新拉一遍；
     * 拉不到才回落到「同一音源」上一次写入的磁盘缓存，不跨源取数。
     */
    suspend fun rankingBoards(limit: Int = RANKING_LIMIT): List<TrendItem> = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext emptyList()
        rankingCache[target.id]?.let { return@withContext it.take(limit) }
        val fresh = fetchRanking(target)
        if (fresh.isNotEmpty()) {
            rankingCache[target.id] = fresh
            writeRankingCache(target.id, fresh)
            return@withContext fresh.take(limit)
        }
        readRankingCache(target.id).orEmpty().take(limit)
    }

    private suspend fun fetchRanking(target: MusicFreePlugin): List<TrendItem> {
        val groups = SourceApi.callArray(target, "getTopLists") ?: return emptyList()
        val out = LinkedHashMap<String, TrendItem>()
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val list = group.optJSONArray("data") ?: continue
            for (k in 0 until list.length()) {
                val item = list.optJSONObject(k) ?: continue
                val rawId = SourceApi.textOf(item, "id")
                val name = SourceApi.textOf(item, "title", "name")
                if (rawId.isBlank() || name.isBlank()) continue
                val id = TOP_PREFIX + rawId
                if (topListItems.size > 256) topListItems.clear()
                topListItems[id] = item
                out[id] = TrendItem(
                    id = id,
                    name = name,
                    cover = CoverUrls.fromSource(SourceApi.textOf(item, "coverImg", "artwork")),
                    digest = SourceApi.textOf(item, "description"),
                )
            }
        }
        return out.values.toList()
    }

    /** 首次添加音源后调用：丢掉旧缓存，下次进首页只刷一次。 */
    fun invalidateBoards() {
        boardPoolCache.clear()
        rankingCache.clear()
        topListItems.clear()
        val _ = runCatching { boardCacheFile().delete() }
        val _ = runCatching { rankingCacheFile().delete() }
    }

    private suspend fun fetchBoardPool(target: MusicFreePlugin): List<TrendItem> {
        val tabs = discoverTabs().filterNot { it.id == RANKING_ID }
        if (tabs.isEmpty()) return emptyList()
        val pool = java.util.Collections.synchronizedMap(LinkedHashMap<String, TrendItem>())
        // 分类动辄几十个，全部并发等于给 WebView 桥同时灌几十个请求，主线程被挤爆。
        val gates = kotlinx.coroutines.sync.Semaphore(4)
        coroutineScope {
            tabs.forEach { tab ->
                launch {
                    gates.withPermit {
                        val tag = JSONObject()
                            .put("id", tab.id)
                            .put("title", tab.title)
                            .put("digest", tab.digest)
                        val root = SourceApi.call(target, "getRecommendSheetsByTag", tag, 1)
                            ?: return@withPermit
                        val data = root.optJSONArray("data")
                        sheetItems(target, data).forEach { pool[it.id] = it }
                        if (data != null) {
                            for (i in 0 until data.length()) {
                                val raw = data.optJSONObject(i) ?: continue
                                val sid = SourceApi.textOf(raw, "id")
                                if (sid.isNotBlank()) sheetRawCache[sid] = raw.toString()
                            }
                        }
                    }
                }
            }
        }
        val all = pool.values.toList()
        if (all.isEmpty()) return emptyList()
        // 顺序只在联网这一刻定下来并落盘，重启后看到的是同一批。
        val picked = all.shuffled().take(BOARD_POOL_SIZE)
        boardPoolCache[target.id] = picked
        writeBoardCache(target.id, picked)
        return picked
    }

    private fun boardCacheFile(): File = File(HyperApp.instance.filesDir, BOARD_CACHE_FILE)

    private fun rankingCacheFile(): File = File(HyperApp.instance.filesDir, RANKING_CACHE_FILE)

    /** 缓存只认同一个音源：换了音源就是没缓存，必须重新拉。 */
    private suspend fun readBoardCache(sourceId: String): List<TrendItem>? =
        withContext(Dispatchers.IO) {
            boardDiskLock.withLock {
                runCatching {
                    val file = boardCacheFile()
                    if (!file.exists()) return@withLock null
                    val root = JSONObject(file.readText())
                    if (root.optString("sourceId") != sourceId) return@withLock null
                    val arr = root.optJSONArray("items") ?: return@withLock null
                    val plugin = SourceApi.enabled(sourceId)
                    val raw = root.optJSONObject("sheetRaw")
                    if (raw != null && plugin != null) {
                        val names = raw.names()
                        if (names != null) {
                            for (i in 0 until names.length()) {
                                val sid = names.optString(i)
                                val json = raw.optString(sid)
                                if (sid.isBlank() || json.isBlank()) continue
                                sheetRawCache[sid] = json
                                SourceApi.rememberRaw(plugin, json)
                            }
                        }
                    }
                    (0 until arr.length()).mapNotNull { i ->
                        val item = arr.optJSONObject(i) ?: return@mapNotNull null
                        val id = item.optString("id")
                        if (id.isBlank()) return@mapNotNull null
                        TrendItem(
                            id = id,
                            name = item.optString("name"),
                            cover = item.optString("cover"),
                                )
                    }.ifEmpty { null }
                }.getOrNull()
            }
        }

    private suspend fun writeBoardCache(sourceId: String, items: List<TrendItem>) {
        withContext(Dispatchers.IO) {
            boardDiskLock.withLock {
                runCatching {
                    val arr = JSONArray()
                    val raw = JSONObject()
                    items.forEach {
                        arr.put(
                            JSONObject()
                                .put("id", it.id)
                                .put("name", it.name)
                                .put("cover", it.cover)
                        )
                        sheetRawCache[it.id]?.let { json -> raw.put(it.id, json) }
                    }
                    val root = JSONObject()
                        .put("sourceId", sourceId)
                        .put("savedAt", System.currentTimeMillis())
                        .put("items", arr)
                        .put("sheetRaw", raw)
                    boardCacheFile().writeText(root.toString())
                }
            }
        }
    }

    private suspend fun readRankingCache(sourceId: String): List<TrendItem>? =
        withContext(Dispatchers.IO) {
            boardDiskLock.withLock {
                runCatching {
                    val file = rankingCacheFile()
                    if (!file.exists()) return@withLock null
                    val root = JSONObject(file.readText())
                    if (root.optString("sourceId") != sourceId) return@withLock null
                    val arr = root.optJSONArray("items") ?: return@withLock null
                    (0 until arr.length()).mapNotNull { i ->
                        val item = arr.optJSONObject(i) ?: return@mapNotNull null
                        val id = item.optString("id")
                        if (id.isBlank()) return@mapNotNull null
                        TrendItem(
                            id = id,
                            name = item.optString("name"),
                            cover = item.optString("cover"),
                                    digest = item.optString("digest"),
                        )
                    }.ifEmpty { null }
                }.getOrNull()
            }
        }

    private suspend fun writeRankingCache(sourceId: String, items: List<TrendItem>) {
        withContext(Dispatchers.IO) {
            boardDiskLock.withLock {
                runCatching {
                    val arr = JSONArray()
                    items.forEach {
                        arr.put(
                            JSONObject()
                                .put("id", it.id)
                                .put("name", it.name)
                                .put("cover", it.cover)
                                .put("digest", it.digest)
                        )
                    }
                    val root = JSONObject()
                        .put("sourceId", sourceId)
                        .put("savedAt", System.currentTimeMillis())
                        .put("items", arr)
                    rankingCacheFile().writeText(root.toString())
                }
            }
        }
    }

    private fun sheetItems(plugin: MusicFreePlugin, arr: JSONArray?): List<TrendItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = SourceApi.textOf(item, "id")
            val title = SourceApi.textOf(item, "title")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            SourceApi.rememberItem(plugin, item)
            TrendItem(
                id = id,
                name = title,
                cover = CoverUrls.fromSource(SourceApi.textOf(item, "artwork", "coverImg")),
                trackCount = SourceApi.textOf(item, "worksNum").toIntOrNull() ?: 0,
            )
        }
    }


    private suspend fun playlistInfo(plugin: MusicFreePlugin, id: String, pages: Int): OnlinePlaylistInfo {
        val songs = ArrayList<Song>()
        var name = ""
        var cover = ""
        sheetRawCache[id]?.let { SourceApi.rememberRaw(plugin, it) }
        val payload = playlistPayload(plugin, id)
        for (page in 1..pages) {
            val root = runCatching { SourceApi.call(plugin, "getMusicSheetInfo", payload, page) }
                .getOrNull() ?: break
            val sheet = root.optJSONObject("sheetItem")
            if (name.isBlank()) name = sheet?.let { SourceApi.textOf(it, "title") }.orEmpty()
            if (cover.isBlank()) {
                cover = sheet?.let { SourceApi.textOf(it, "artwork", "coverImg") }.orEmpty()
            }
            val list = root.optJSONArray("musicList") ?: break
            for (i in 0 until list.length()) {
                val song = list.optJSONObject(i)?.let { SourceApi.songFrom(it, plugin) } ?: continue
                songs += song
            }
            if (root.optBoolean("isEnd", true)) break
        }
        val distinct = songs.distinctBy { it.id }
        return OnlinePlaylistInfo(
            name = name,
            cover = CoverUrls.fromSource(cover).ifBlank { distinct.firstOrNull()?.cover.orEmpty() },
            songs = distinct,
        )
    }

    /**
     * 插件 `getMusicSheetInfo` 只认条目里的 `_ssrc`；从搜索结果、榜单或重启后的列表进来时
     * 手里只有 `<platform>~pl~<raw>`，这里按平台语义补一份，避免整页空白。
     */
    private fun playlistPayload(plugin: MusicFreePlugin, id: String): JSONObject {
        val payload = SourceApi.itemFor(id, plugin)
        val platform = SourceApi.textOf(payload, "platform").ifBlank {
            id.substringBefore("~").takeIf { it.isNotBlank() && it != id }
                ?: MusicFreePlatforms.normalize(plugin.name)
        }
        if (SourceApi.textOf(payload, "platform").isBlank()) payload.put("platform", platform)
        if (!payload.has("_ssrc")) {
            val raw = id.substringAfterLast("~")
            if (raw.isNotBlank() && platform.isNotBlank()) {
                payload.put("_ssrc", JSONObject().put(platform, JSONObject().put("listId", raw)))
            }
        }
        return payload
    }

    suspend fun playlistTracks(id: String): OnlinePlaylistInfo = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext OnlinePlaylistInfo("", "", emptyList())
        if (id.startsWith(TOP_PREFIX)) {
            return@withContext topListInfo(target, id.removePrefix(TOP_PREFIX), 6)
        }
        playlistInfo(target, id, 8)
    }

    /** 排行榜详情走 getTopListDetail，与普通歌单接口不同。 */
    private suspend fun topListInfo(
        plugin: MusicFreePlugin,
        id: String,
        pages: Int,
    ): OnlinePlaylistInfo {
        val songs = ArrayList<Song>()
        for (page in 1..pages) {
            val payload = topListItems["$TOP_PREFIX$id"]?.let { runCatching { JSONObject(it.toString()) }.getOrNull() }
                ?: JSONObject().put("id", id)
            val root = SourceApi.call(plugin, "getTopListDetail", payload, page)
                ?: break
            val list = root.optJSONArray("musicList") ?: break
            for (i in 0 until list.length()) {
                list.optJSONObject(i)?.let { SourceApi.songFrom(it, plugin) }?.let { songs += it }
            }
            if (root.optBoolean("isEnd", true)) break
        }
        val distinct = songs.distinctBy { it.id }
        return OnlinePlaylistInfo("", distinct.firstOrNull()?.cover.orEmpty(), distinct)
    }

    suspend fun playlistFirstCover(playlistId: String): String =
        playlistTracks(playlistId).cover

    fun detectPlaylistPlatform(raw: String): String? {
        val u = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(raw)?.value
            ?: raw.trim()
        val lower = u.lowercase()
        return when {
            lower.contains("music.163.com") || lower.contains("163cn.tv") -> MusicFreePlatforms.NETEASE
            lower.contains("y.qq.com") || lower.contains("qq.com") -> MusicFreePlatforms.QQ
            lower.contains("kugou.com") -> MusicFreePlatforms.KUGOU
            lower.contains("kuwo.cn") || lower.contains("kuwo.com") -> MusicFreePlatforms.KUWO
            lower.contains("migu.cn") -> MusicFreePlatforms.MIGU
            lower.contains("qishui.com") || lower.contains("douyin.com") -> MusicFreePlatforms.QISHUI
            else -> null
        }
    }

    private fun playlistIdFromUrl(url: String): String =
        Regex("""[?&](?:id|pid|playlistId|specialid)=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1).orEmpty()

    suspend fun importPlaylistFromLink(raw: String): ImportedPlaylist = withContext(Dispatchers.IO) {
        val platform = detectPlaylistPlatform(raw)
            ?: throw IllegalStateException("暂无可用音源，请导入该平台对应的音源")
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val target = MusicFreePluginStore.enabledPlugins().firstOrNull {
            MusicFreePlatforms.normalize(it.name) == platform
        } ?: throw IllegalStateException("暂无可用音源，请导入该平台对应的音源")

        val url = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(raw)?.value ?: raw.trim()
        val input = playlistIdFromUrl(url).ifBlank { url }
        val json = MusicFreeRuntime.call(target.id, "importMusicSheet", input)
            ?: throw IllegalStateException("歌单获取失败，请稍后重试")
        val arr = runCatching { JSONArray(json) }.getOrNull()
            ?: throw IllegalStateException("歌单解析失败")
        val songs = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { SourceApi.songFrom(it, target) }
        }.distinctBy { it.id }
        if (songs.isEmpty()) throw IllegalStateException("歌单为空或获取失败")
        val sheet = playlistInfo(target, input, 1)
        ImportedPlaylist(
            name = sheet.name.ifBlank { "添加歌单" },
            songs = songs,
            cover = sheet.cover,
        )
    }

    // ---------------------------------------------------------------- 歌手 / 专辑

    suspend fun artistInfo(
        artistId: String,
        artistName: String = "",
        pluginId: String = "",
    ): ArtistInfo? = SourceArtist.info(artistId, artistName, pluginId)

    suspend fun artistSongs(
        artistId: String,
        page: Int,
        pluginId: String = "",
        artistName: String = "",
    ): Pair<List<Song>, Boolean> = SourceArtist.songs(artistId, page, pluginId, artistName)

    suspend fun artistAlbums(
        artistId: String,
        page: Int,
        pluginId: String = "",
        artistName: String = "",
    ): Pair<List<ArtistAlbum>, Boolean> = SourceArtist.albums(artistId, page, pluginId, artistName)

    suspend fun artistAvatar(name: String, artistId: String = "", pluginId: String = ""): String =
        SourceArtist.avatar(name, artistId, pluginId)

    suspend fun albumInfo(
        albumId: String,
        pluginId: String = "",
        albumMid: String = "",
        albumName: String = "",
        artistName: String = "",
    ): AlbumInfo? = SourceAlbum.info(albumId, albumMid, pluginId, albumName, artistName)

    // ---------------------------------------------------------------- 播放地址

    private class AutoState(var order: List<String>, var index: Int)

    internal class SourceOverride(val pluginId: String, val matched: Song)

    private val autoStates = ConcurrentHashMap<String, AutoState>()
    private val pinnedOrders = ConcurrentHashMap<String, List<String>>()
    private val preferredPlugins = ConcurrentHashMap<String, String>()
    private val misses = ConcurrentHashMap.newKeySet<String>()
    private val actualPlatforms = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private val streamPlugins = ConcurrentHashMap<String, String>()
    private val streamItemIds = ConcurrentHashMap<String, String>()
    private val sourceOverrides = ConcurrentHashMap<String, SourceOverride>()

    private class UrlEntry(val url: String, val at: Long)

    private val urlCache = ConcurrentHashMap<String, UrlEntry>()
    private val headerCache = ConcurrentHashMap<String, Map<String, String>>()
    private val resolvedSizeCache = ConcurrentHashMap<String, Long>()

    private const val URL_TTL_MS = 20 * 60 * 1000L

    private fun rememberResolved(id: String, br: Int, source: String, media: MediaSource) {
        val key = urlKey(id, br, source)
        urlCache[key] = UrlEntry(media.url, System.currentTimeMillis())
        if (media.headers.isNotEmpty()) headerCache[key] = media.headers else headerCache.remove(key)
        if (media.size > 0L) resolvedSizeCache[key] = media.size
    }

    /** 取流地址对应的请求头（部分音源靠 Referer 防盗链）。 */
    fun streamHeaders(id: String, br: Int, source: String): Map<String, String> =
        headerCache[urlKey(id, br, source)].orEmpty()

    private fun urlKey(id: String, br: Int, source: String) = "$source@$id@$br"

    private fun autoKey(id: String, br: Int) = "$id@$br"

    fun actualPlatform(songId: String): String = actualPlatforms[songId].orEmpty()

    /**
     * 播放页/详情弹窗用：这首歌此刻真正在用的音源。
     * 列表（搜索结果等）不走这里，仍然显示歌曲自己来自哪个音源。
     */
    fun playingPlatformKey(song: Song): String =
        actualPlatforms[song.id]?.takeIf { it.isNotBlank() } ?: song.platformKey

    fun playingPlatformLabel(song: Song): String {
        val fallback = streamPluginId(song)
            ?.let { id -> MusicFreePluginStore.pluginById(id)?.name }
            ?.let { name -> MusicFreePlatforms.label(name) }
            .orEmpty()
        return MusicFreePlatforms.label(playingPlatformKey(song), fallback)
    }

    fun overridePlatform(songId: String): String = ""

    fun streamPluginId(song: Song): String? {
        sourceOverrides[song.id]?.let { return it.pluginId }
        MusicFreeRuntime.parseSource(song.source)?.second?.takeIf { it.isNotBlank() }?.let { return it }
        return if (song.isAutoSource) streamPlugins[song.id] else null
    }

    fun entrySong(song: Song): Song = sourceOverrides[song.id]?.matched ?: song

    fun entryPluginId(song: Song): String =
        sourceOverrides[song.id]?.pluginId
            ?: MusicFreeRuntime.parseSource(song.source)?.second.orEmpty()

    fun needsSourceRematch(song: Song): Boolean {
        if (!song.isMusicFree) return false
        val pluginId = MusicFreeRuntime.parseSource(song.source)?.second ?: return true
        return SourceApi.enabled(pluginId) == null
    }

    private fun autoOrder(songId: String): List<String> {
        val enabled = MusicFreePluginStore.enabledPlugins().map { it.id }
        if (enabled.isEmpty()) return emptyList()
        val seed = pinnedOrders[songId]?.filter { it in enabled }.orEmpty()
        val base = seed + enabled.filterNot { it in seed }
        val preferred = preferredPlugins[songId]?.takeIf { it in enabled }
        return if (preferred != null) listOf(preferred) + base.filterNot { it == preferred } else base
    }

    /** 智能换源：按插件顺序取搜索结果第一条，不做任何打分。 */
    private suspend fun pick(
        pluginId: String,
        title: String,
        artist: String,
        br: Int,
        durationMs: Long = 0L,
        probe: Boolean = false,
    ): Pair<MediaSource, Song>? {
        if (misses.contains("$pluginId@$title@$artist")) return null
        val target = SourceApi.enabled(pluginId) ?: return null
        val song = pickMatched(
            candidates = matchCandidates(target, title, artist),
            title = title,
            artists = SongText.splitArtists(artist),
            durationMs = durationMs,
        )
        if (song == null) {
            rememberMiss(pluginId, title, artist)
            return null
        }
        val item = SourceApi.itemFor(song.id, target, song.name, song.artistText)
        val media = SourceApi.media(target, item, br)
        if (media == null) {
            rememberMiss(pluginId, title, artist)
            return null
        }
        if (probe && !withContext(Dispatchers.IO) { HttpClient.probeMedia(media.url, media.headers) }) {
            rememberMiss(pluginId, title, artist)
            return null
        }
        return media to song
    }

    private fun rememberMiss(pluginId: String, title: String, artist: String) {
        if (misses.size > 2048) misses.clear()
        misses.add("$pluginId@$title@$artist")
    }

    suspend fun resolveAutoStreamUrl(
        id: String,
        br: Int,
        title: String,
        artist: String,
        album: String,
        force: Boolean = false,
        limit: Int = Int.MAX_VALUE,
    ): String? = withContext(Dispatchers.IO) {
        if (id.isBlank()) return@withContext null
        if (force) invalidateStreamUrl(id, br, AUTO_SOURCE)
        else cachedStreamUrl(id, br, AUTO_SOURCE)?.let { return@withContext it }

        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val order = autoOrder(id)
        if (order.isEmpty()) return@withContext null

        val key = autoKey(id, br)
        val probe = MusicLibrary.settings.value.fallbackSourceOnFailure
        var index = autoStates[key]?.index ?: 0
        if (index !in order.indices) index = 0

        var tried = 0
        var cursor = index
        while (cursor < order.size && tried < limit) {
            val pluginId = order[cursor]
            cursor++
            tried++
            val hit = pick(pluginId, title, artist, br, probe = probe) ?: continue
            val (media, song) = hit
            autoStates[key] = AutoState(order, cursor - 1)
            streamPlugins[id] = pluginId
            streamItemIds[id] = song.id
            actualPlatforms[id] = song.platformKey.ifBlank { pluginId }
            rememberResolved(id, br, AUTO_SOURCE, media)
            setActivePlugin(pluginId)
            return@withContext media.url
        }
        null
    }

    suspend fun resolveStreamUrl(
        id: String,
        br: Int,
        source: String,
        force: Boolean = false,
        title: String = "",
        artist: String = "",
        preferredPlugin: String = "",
    ): String? = withContext(Dispatchers.IO) {
        if (id.isBlank()) return@withContext null
        if (!force) cachedStreamUrl(id, br, source)?.let { return@withContext it }
        val override = sourceOverrides[id]
        val originalPlugin = MusicFreeRuntime.parseSource(source)?.second
        val preferred = preferredPlugin.takeIf {
            it.isNotBlank() && it != originalPlugin && override == null && SourceApi.enabled(it) != null
        }
        if (preferred != null && title.isNotBlank()) {
            MusicFreePluginStore.load()
            MusicFreeRuntime.prepare()
            val hit = pick(preferred, title, artist, br)
            if (hit != null) {
                val (media, matched) = hit
                sourceOverrides[id] = SourceOverride(preferred, matched)
                streamPlugins[id] = preferred
                streamItemIds[id] = matched.id
                actualPlatforms[id] = matched.platformKey.ifBlank { preferred }
                rememberResolved(id, br, source, media)
                setActivePlugin(preferred)
                return@withContext media.url
            }
        }
        val pluginId = override?.pluginId
            ?: originalPlugin
            ?: return@withContext null
        val target = SourceApi.enabled(pluginId) ?: return@withContext null
        val itemId = override?.matched?.id ?: id
        val item = SourceApi.itemFor(itemId, target)
        val media = SourceApi.media(target, item, br) ?: return@withContext null
        rememberResolved(id, br, source, media)
        media.url
    }

    suspend fun resolveStream(song: Song, br: Int, force: Boolean = false): StreamInfo? {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return null
        if (song.isMusicFree) {
            resolveStreamUrl(song.id, br, song.source, force, song.name, song.artistText)
                ?.let { return StreamInfo(it) }
            return null
        }
        val url = resolveAutoStreamUrl(song.id, br, song.name, song.artistText, song.album, force)
            ?: return null
        return StreamInfo(url)
    }

    suspend fun prefetch(song: Song?, br: Int) {
        if (song == null || song.isLocal || song.isCloud || song.id.isBlank()) return
        if (song.isMusicFree) {
            if (cachedStreamUrl(song.id, br, song.source) == null) {
                val _ = runCatching { resolveStreamUrl(song.id, br, song.source) }
            }
            return
        }
        if (cachedStreamUrl(song.id, br, AUTO_SOURCE) == null) {
            val _ = runCatching {
                resolveAutoStreamUrl(song.id, br, song.name, song.artistText, song.album, limit = 1)
            }
        }
    }

    suspend fun rematchSong(song: Song): Song? {
        if (!song.isOnline) return null
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hit = pickMatched(
                candidates = matchCandidates(plugin, song.name, song.artistText),
                title = song.name,
                artists = song.artists,
                durationMs = song.durationMs,
            ) ?: continue
            setActivePlugin(plugin.id)
            return hit
        }
        return null
    }

    /**
     * 播放失败自动换源：返回匹配到的歌曲本体，由调用方走与手动换源相同的
     * applySourceSwitch，保证播放页、bottomsheet、评论一起更新。
     */
    suspend fun fallbackPlaybackSource(song: Song, br: Int): Song? = withContext(Dispatchers.IO) {
        if (!song.isOnline) return@withContext null
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val order = MusicFreePluginStore.enabledPlugins().map { it.id }
        if (order.isEmpty()) return@withContext null
        val current = streamPluginId(song).orEmpty()
        val from = order.indexOf(current)
        val chain = if (from < 0) order else order.drop(from + 1) + order.take(from)
        for (pluginId in chain) {
            val hit = pick(pluginId, song.name, song.artistText, br, song.durationMs, probe = true) ?: continue
            val (media, matched) = hit
            sourceOverrides[song.id] = SourceOverride(pluginId, matched)
            streamPlugins[song.id] = pluginId
            streamItemIds[song.id] = matched.id
            actualPlatforms[song.id] = matched.platformKey.ifBlank { pluginId }
            rememberResolved(song.id, br, song.source, media)
            setActivePlugin(pluginId)
            return@withContext matched
        }
        null
    }

    private suspend fun matchCandidates(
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

    private fun durationClose(left: Long, right: Long): Boolean =
        left <= 0L || right <= 0L || kotlin.math.abs(left - right) <= MATCH_DURATION_TOLERANCE_MS

    private fun pickMatched(
        candidates: List<Song>,
        title: String,
        artists: List<String>,
        durationMs: Long,
    ): Song? {
        val named = candidates.filter { SongText.sameTitle(it.name, title) }
        if (named.isEmpty()) return null
        val artistHit = named.filter { SongText.shareArtist(it.artists, artists) }
        if (artistHit.isNotEmpty()) {
            return artistHit.firstOrNull { durationClose(it.durationMs, durationMs) }
        }
        if (named.size != 1) return null
        return named.first().takeIf { durationClose(it.durationMs, durationMs) }
    }

    suspend fun matchInPlugin(pluginId: String, song: Song): Song? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val target = SourceApi.enabled(pluginId) ?: return null
        return pickMatched(
            candidates = matchCandidates(target, song.name, song.artistText),
            title = song.name,
            artists = song.artists,
            durationMs = song.durationMs,
        )
    }

    data class CoverCandidate(
        val song: Song,
        val plugin: MusicFreePlugin,
    )

    suspend fun findCoverCandidates(song: Song): List<CoverCandidate> = withContext(Dispatchers.IO) {
        val baseName = song.name
            .replace(Regex("""[（(【\[].*?[）)】\]]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { song.name.trim() }
        if (baseName.isBlank()) return@withContext emptyList()
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val preferred = ArrayList<CoverCandidate>()
        val fallback = ArrayList<CoverCandidate>()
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
            val candidate = CoverCandidate(matched, plugin)
            if (SongText.shareArtist(matched.artists, song.artists)) {
                preferred += candidate
            } else {
                fallback += candidate
            }
        }
        (preferred + fallback).distinctBy { it.song.cover }
    }

    suspend fun matchInEnabledSources(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
    ): Song? {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val artists = SongText.splitArtists(artist)
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val hit = pickMatched(
                candidates = matchCandidates(plugin, title, artist),
                title = title,
                artists = artists,
                durationMs = durationMs,
            ) ?: continue
            setActivePlugin(plugin.id)
            return hit
        }
        return null
    }

    fun setPreferredSource(song: Song, pluginId: String, matched: Song? = null) {
        val songId = song.id
        if (songId.isBlank() || pluginId.isBlank()) return
        preferredPlugins[songId] = pluginId
        if (song.isMusicFree && matched != null) {
            sourceOverrides[songId] = SourceOverride(pluginId, matched)
            streamPlugins[songId] = pluginId
            streamItemIds[songId] = matched.id
            actualPlatforms[songId] = matched.platformKey.ifBlank { pluginId }
        } else {
            streamPlugins.remove(songId)
            streamItemIds.remove(songId)
            actualPlatforms.remove(songId)
        }
        autoStates.keys.removeIf { it.startsWith("$songId@") }
        invalidateSongStream(songId)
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

    fun preferFirstAutoSource(songId: String, br: Int) {
        if (songId.isBlank()) return
        val seed = MusicFreePluginStore.enabledPlugins().map { it.id }
        if (seed.isNotEmpty()) pinnedOrders[songId] = seed
        preferredPlugins.remove(songId)
        sourceOverrides.remove(songId)
        autoStates.remove(autoKey(songId, br))
        streamPlugins.remove(songId)
        streamItemIds.remove(songId)
        actualPlatforms.remove(songId)
        invalidateSongStream(songId)
    }

    fun streamEndpoint(
        id: String,
        br: Int,
        source: String = NETEASE,
        title: String = "",
        artist: String = "",
        album: String = "",
        preferredPlugin: String = "",
    ): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("musicfree.local")
            .appendPath("api.php")
            .appendQueryParameter("types", "url")
            .appendQueryParameter("source", source)
            .appendQueryParameter("id", id)
            .appendQueryParameter("br", br.toString())
        if (title.isNotBlank()) builder.appendQueryParameter("title", title)
        if (artist.isNotBlank()) builder.appendQueryParameter("artist", artist)
        if (album.isNotBlank()) builder.appendQueryParameter("album", album)
        if (source != AUTO_SOURCE && preferredPlugin.isNotBlank()) {
            builder.appendQueryParameter("sp", preferredPlugin)
        }
        return builder.build().toString()
    }

    fun cachedStreamUrl(id: String, br: Int, source: String): String? {
        val key = urlKey(id, br, source)
        val entry = urlCache[key] ?: return null
        if (System.currentTimeMillis() - entry.at >= URL_TTL_MS) {
            urlCache.remove(key)
            return null
        }
        return entry.url
    }

    fun storedStreamSizeFor(id: String, br: Int, source: String): Long =
        resolvedSizeCache[urlKey(id, br, source)] ?: 0L

    fun rememberStreamSize(id: String, br: Int, source: String, size: Long) {
        if (size > 0L) resolvedSizeCache[urlKey(id, br, source)] = size
    }

    fun invalidateStreamUrl(id: String, br: Int, source: String) {
        urlCache.remove(urlKey(id, br, source))
    }

    private fun invalidateSongStream(songId: String) {
        val marker = "@$songId@"
        urlCache.keys.removeIf { it.contains(marker) }
        resolvedSizeCache.keys.removeIf { it.contains(marker) }
    }

    fun clearStreamCache() {
        urlCache.clear()
        resolvedSizeCache.clear()
        autoStates.clear()
        pinnedOrders.clear()
        preferredPlugins.clear()
        misses.clear()
        actualPlatforms.clear()
        streamPlugins.clear()
        streamItemIds.clear()
        sourceOverrides.clear()
    }

    fun invalidateAutoOrder() {
        autoStates.clear()
        pinnedOrders.clear()
        misses.clear()
        // 音源顺序一改，当前这首歌该用哪个源就变了，歌词得跟着重取。
        clearLyricCache()
        PlaybackController.refreshLiveLyric()
    }

    // ---------------------------------------------------------------- 歌词

    private val lyricCache = ConcurrentHashMap<String, LyricResult>()
    private val lyricTags = ConcurrentHashMap<String, String>()
    private val lyricOverrides = ConcurrentHashMap<String, LyricResult>()
    private val lyricOverrideScanned = ConcurrentHashMap.newKeySet<String>()

    /**
     * 歌词身份：同一首歌换源后必须跟着换歌词，所以键里要带真正在用的音源与条目 id，
     * 只按 song.id 记就会一直读到上一个音源那份。
     */
    fun lyricTag(song: Song): String {
        val base = if (song.isLocal || song.isCloud || song.isRadio) {
            song.lyricId.ifBlank { song.id }
        } else {
            val plugin = streamPluginId(song).orEmpty()
            val item = streamItemIds[song.id] ?: song.lyricId.ifBlank { song.id }
            if (plugin.isBlank()) item else "$plugin@$item"
        }
        val override = lyricOverrides[lyricOverrideKey(song)] ?: return base
        return base + "@lyrico" + override.lyric.hashCode()
    }

    fun cachedLyric(song: Song): LyricResult? = lyricOverrideOf(song) ?: lyricCache[lyricTag(song)]

    fun setLyricOverride(song: Song, result: LyricResult) {
        if (song.id.isBlank() || result.lyric.isBlank()) return
        val key = lyricOverrideKey(song)
        lyricOverrides[key] = result
        lyricOverrideScanned.add(key)
        val _ = runCatching {
            val payload = JSONObject()
                .put("lyric", result.lyric)
                .put("translation", result.translation)
                .put("roman", result.roman)
            lyricOverrideFile(song).writeText(payload.toString())
        }
    }

    private fun lyricOverrideKey(song: Song): String = song.source + "@" + song.id

    private fun lyricOverrideDir(): File =
        File(HyperApp.instance.filesDir, "lyric_override").apply { if (!exists()) mkdirs() }

    private fun lyricOverrideFile(song: Song): File {
        val digest = MessageDigest.getInstance("MD5").digest(lyricOverrideKey(song).toByteArray())
        val name = buildString {
            digest.forEach { byte -> append(((byte.toInt() and 0xff) + 0x100).toString(16).substring(1)) }
        }
        return File(lyricOverrideDir(), name)
    }

    private fun lyricOverrideOf(song: Song): LyricResult? {
        if (song.id.isBlank()) return null
        val key = lyricOverrideKey(song)
        lyricOverrides[key]?.let { return it }
        if (!lyricOverrideScanned.add(key)) return null
        val file = lyricOverrideFile(song)
        if (!file.isFile) return null
        val payload = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val lyric = payload.optString("lyric")
        if (lyric.isBlank()) return null
        val result = LyricResult(lyric, payload.optString("translation"), payload.optString("roman"))
        lyricOverrides[key] = result
        return result
    }

    fun dropLyricCache(songId: String) {
        if (songId.isBlank()) return
        lyricTags.remove(songId)?.let { lyricCache.remove(it) }
    }

    fun cacheLyric(song: Song, result: LyricResult) = putLyricMemory(song, result)

    suspend fun fullLyric(song: Song): LyricResult? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.isRadio) return@withContext null
        cachedLyric(song)?.let { return@withContext it }
        readLyricDisk(song)?.let {
            putLyricMemory(song, it)
            return@withContext it
        }
        val pluginId = streamPluginId(song) ?: MusicFreeRuntime.parseSource(song.source)?.second
            ?: return@withContext null
        val target = SourceApi.enabled(pluginId) ?: return@withContext null
        val item = SourceApi.itemFor(streamItemIds[song.id] ?: song.id, target, song.name, song.artistText)
        val fetched = SourceApi.lyric(target, item) ?: return@withContext null
        putLyricMemory(song, fetched)
        writeLyricDisk(song, fetched)
        fetched
    }

    private fun putLyricMemory(song: Song, result: LyricResult) {
        if (lyricCache.size > 64) {
            lyricCache.clear()
            lyricTags.clear()
        }
        lyricCache[lyricTag(song)] = result
        lyricTags[song.id] = lyricTag(song)
    }

    private fun lyricDiskDir(): File =
        File(HyperApp.instance.cacheDir, AppCache.LYRIC_DIR).apply { if (!exists()) mkdirs() }

    private fun lyricDiskFile(song: Song): File {
        val key = song.source + "@" + lyricTag(song)
        val digest = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        val name = buildString {
            digest.forEach { b -> append(((b.toInt() and 0xff) + 0x100).toString(16).substring(1)) }
        }
        return File(lyricDiskDir(), name)
    }

    private fun readLyricDisk(song: Song): LyricResult? {
        val file = lyricDiskFile(song)
        if (!file.isFile || file.length() <= 0L) return null
        val obj = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val lyric = obj.optString("lyric")
        if (lyric.isBlank()) return null
        val _ = runCatching { file.setLastModified(System.currentTimeMillis()) }
        return LyricResult(lyric, obj.optString("translation"), obj.optString("roman"))
    }

    private fun writeLyricDisk(song: Song, result: LyricResult) {
        val _ = runCatching {
            val obj = JSONObject()
                .put("lyric", result.lyric)
                .put("translation", result.translation)
                .put("roman", result.roman)
            lyricDiskFile(song).writeText(obj.toString())
        }
    }

    fun clearLyricCache() {
        lyricCache.clear()
        lyricTags.clear()
        val _ = runCatching { AppCache.deleteDir(lyricDiskDir()) }
    }

    // ---------------------------------------------------------------- 评论

    private val commentPlugins = ConcurrentHashMap<String, String>()
    private val commentSeen = ConcurrentHashMap<String, MutableSet<Long>>()

    suspend fun comments(song: Song, page: Int): CommentPage = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) {
            return@withContext CommentPage(endReached = true)
        }
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val safePage = page.coerceAtLeast(1)
        val pluginId = commentPlugin(song) ?: return@withContext CommentPage(endReached = true)
        val target = SourceApi.enabled(pluginId) ?: return@withContext CommentPage(endReached = true)
        val item = SourceApi.itemFor(streamItemIds[song.id] ?: song.id, target, song.name, song.artistText)
        val result = SourceApi.comments(target, item, safePage)
        if (safePage <= 1) {
            if (commentSeen.size > 64) commentSeen.clear()
            commentSeen[song.id] = HashSet()
            result.comments.forEach { commentSeen[song.id]?.add(it.commentId) }
            if (result.comments.isNotEmpty()) commentPlugins[song.id] = target.id
            return@withContext result
        }
        val seen = commentSeen.getOrPut(song.id) { HashSet() }
        val fresh = result.comments.count { seen.add(it.commentId) }
        result.copy(endReached = result.endReached || fresh == 0)
    }

    /** 评论归属键：换源后必须变化，界面据此重载评论。 */
    fun commentKey(song: Song): String {
        val entry = entrySong(song)
        val pluginId = commentPlugin(song).orEmpty()
        return "${SongKey(entry.platformKey, pluginId, entry.id)}|${song.id}"
    }

    private fun commentPlugin(song: Song): String? {
        sourceOverrides[song.id]?.pluginId?.let { if (SourceApi.enabled(it) != null) return it }
        MusicFreeRuntime.parseSource(song.source)?.second?.let { if (SourceApi.enabled(it) != null) return it }
        streamPlugins[song.id]?.let { if (SourceApi.enabled(it) != null) return it }
        commentPlugins[song.id]?.let { if (SourceApi.enabled(it) != null) return it }
        return null
    }

    // ---------------------------------------------------------------- 封面 / 分享

    fun coverUrl(song: Song, size: Int = CoverResolver.THUMB): String =
        CoverResolver.forSong(song, size)

    fun sizedCover(url: String, size: Int = CoverResolver.THUMB): String =
        CoverResolver.forUrl(url, size)

    suspend fun warmShareUrl(song: Song): String? = ShareApi.link(song)

    // ---------------------------------------------------------------- 清理

    fun clearCaches() {
        SourceApi.clear()
        SourceArtist.clear()
        CoverResolver.clear()
        ShareApi.clear()
        MetadataApi.clear()
        commentPlugins.clear()
        commentSeen.clear()
        tabCache.clear()
        boardPoolCache.clear()
        rankingCache.clear()
        topListItems.clear()
        val _ = runCatching { boardCacheFile().delete() }
        clearLyricCache()
        clearStreamCache()
    }
}
