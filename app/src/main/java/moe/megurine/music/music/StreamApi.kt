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
 * 在线音源唯一入口。
 *
 * 全链路只认 MusicFree 音源：搜索、取流、歌词、评论、歌手、专辑、歌单、榜单全部由插件提供。
 * 唯一的例外是超级岛分享——它需要一个网易云歌曲链接，因此保留「同名歌曲定位」这一条查询。
 */

private object CoverUrls {
    fun isHttp(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    /** 本地文件与本地抽图走原样 URI，交给 CoverLoader 读盘；只有网络图才做协议补全。 */
    private fun isLocal(url: String): Boolean =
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

internal object SongText {
    private val SEPARATORS = Regex("""[/／、,，;；]""")
    private val AMP = Regex("""[&＆]""")

    /** 多歌手分隔。`&` 只在 QQ 音源上生效，其余场景按斜杠/顿号/逗号/分号拆。 */
    fun splitArtists(raw: String, platform: String = ""): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        val parts = if (platform == MusicFreePlatforms.QQ) {
            text.split(SEPARATORS).flatMap { it.split(AMP) }
        } else {
            text.split(SEPARATORS)
        }
        return parts.map { it.trim() }
            .filter { it.isNotEmpty() && it != "未知艺术家" }
            .distinct()
    }

    private fun fold(raw: String): String {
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

/** 超级岛分享：网易云同名歌曲定位。 */
private object ShareApi {
    private const val BASE = "https://music.163.com"

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val ids = ConcurrentHashMap<String, String>()
    private val misses = ConcurrentHashMap.newKeySet<String>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    fun cached(songId: String): String? = ids[songId]?.takeIf { it.isNotBlank() }

    suspend fun resolve(song: Song): String? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.isRadio) return@withContext null
        if (song.source == StreamApi.NETEASE) return@withContext song.id.takeIf { it.isNotEmpty() }
        cached(song.id)?.let { return@withContext it }
        if (song.id in misses) return@withContext null
        if (locks.size > 256) locks.clear()
        val lock = locks.computeIfAbsent(song.id) { Mutex() }
        lock.withLock {
            cached(song.id)?.let { return@withLock it }
            if (song.id in misses) return@withLock null
            val found = search(song.name, song.artists)
            if (found == null) {
                if (misses.size > 512) misses.clear()
                misses.add(song.id)
                return@withLock null
            }
            if (ids.size > 1024) ids.clear()
            ids[song.id] = found
            found
        }
    }

    private fun search(title: String, artists: List<String>): String? {
        if (title.isBlank()) return null
        val keyword = artists.firstOrNull()?.takeIf { it.isNotBlank() }?.let { "$it $title" } ?: title
        val url = "$BASE/api/search/get?s=" + Uri.encode(keyword) +
            "&type=1&offset=0&limit=10"
        val raw = HttpClient.text(
            url, 10_000, 10_000,
            mapOf(
                "User-Agent" to UA,
                "Referer" to "$BASE/",
                "Accept" to "application/json, text/plain, */*",
            ),
        ) ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return null
        for (i in 0 until songs.length()) {
            val item = songs.optJSONObject(i) ?: continue
            if (!SongText.sameTitle(title, item.optString("name"))) continue
            val singer = item.optJSONArray("artists")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name") }
            }.orEmpty()
            if (artists.isNotEmpty() && singer.isNotEmpty() &&
                singer.none { candidate -> artists.any { SongText.sameTitle(it, candidate) } }
            ) {
                continue
            }
            val id = item.optString("id").ifBlank {
                item.optLong("id", 0L).takeIf { it > 0L }?.toString().orEmpty()
            }
            if (id.isNotBlank()) return id
        }
        return null
    }
}

/** MusicFree 插件调用与数据映射。 */
private class MediaSource(
    val url: String,
    val size: Long,
    val headers: Map<String, String>,
)

private object SourceApi {
    private val items = ConcurrentHashMap<String, String>()

    private fun keyOf(pluginId: String, songId: String) = "$pluginId\u0001$songId"

    fun textOf(item: JSONObject, vararg keys: String): String {
        for (key in keys) {
            when (val value = item.opt(key)) {
                is String -> if (value.isNotBlank()) return value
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

    fun rememberItem(plugin: MusicFreePlugin, item: JSONObject) {
        val id = textOf(item, "id")
        if (id.isBlank()) return
        if (items.size > 3000) items.clear()
        items[keyOf(plugin.id, id)] = item.toString()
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
                textOf(item, "artistId", "singerMID", "artistMid", "singerId")
                    .takeIf { it.isNotBlank() },
            ),
            popularity = textOf(item, "playCount").toIntOrNull() ?: 0,
            albumId = textOf(item, "albumId", "albumMID"),
        )
    }

    suspend fun search(plugin: MusicFreePlugin, keyword: String, type: String, page: Int): List<JSONObject> {
        val kw = keyword.trim()
        if (kw.isBlank()) return emptyList()
        val obj = call(plugin, "search", kw, page, type) ?: return emptyList()
        val arr = obj.optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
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

    private const val NETEASE_SONG_URL = "https://music.163.com/song?id="

    private const val MATCH_DURATION_TOLERANCE_MS = 3000L

    data class SearchArtist(
        val id: String,
        val name: String,
        val avatar: String,
        val songCount: Int = 0,
    )

    data class SearchAlbum(
        val id: String,
        val name: String,
        val artist: String,
        val cover: String,
        val size: Int = 0,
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
    )

    data class AlbumInfo(
        val id: String,
        val name: String,
        val cover: String,
        val artist: String,
        val publishDate: String,
        val songs: List<Song>,
        val description: String = "",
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

    fun selectedSearchPlugin(): MusicFreePlugin? {
        val enabled = MusicFreePluginStore.enabledPlugins()
        if (enabled.isEmpty()) return null
        val preferred = MusicLibrary.settings.value.searchPluginId
        return enabled.firstOrNull { it.id == preferred } ?: enabled.first()
    }

    private suspend fun plugin(pluginId: String = ""): MusicFreePlugin? {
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

    suspend fun searchEnabledSources(
        keyword: String,
        limit: Int = 20,
        useSourceCover: Boolean = true,
    ): List<Song> {
        if (keyword.isBlank()) return emptyList()
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        for (candidate in MusicFreePluginStore.enabledPlugins()) {
            val songs = SourceApi.songs(candidate, keyword, 1)
            if (songs.isNotEmpty()) {
                setActivePlugin(candidate.id)
                return if (useSourceCover) songs.take(limit) else songs.take(limit).map { it.copy(cover = "") }
            }
        }
        return emptyList()
    }

    suspend fun searchArtists(keyword: String, limit: Int = 20): List<SearchArtist> {
        val target = selectedSearchPlugin() ?: return emptyList()
        return SourceApi.search(target, keyword, "artist", 1).take(limit).mapNotNull { item ->
            val id = SourceApi.textOf(item, "id")
            val name = SourceApi.textOf(item, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            SearchArtist(
                id = id,
                name = name,
                avatar = CoverUrls.fromSource(SourceApi.textOf(item, "avatar", "artwork")),
                songCount = SourceApi.textOf(item, "worksNum").toIntOrNull() ?: 0,
            )
        }
    }

    suspend fun searchAlbums(keyword: String, limit: Int = 20): List<SearchAlbum> {
        val target = selectedSearchPlugin() ?: return emptyList()
        return SourceApi.search(target, keyword, "album", 1).take(limit).mapNotNull { item ->
            val id = SourceApi.textOf(item, "id")
            val name = SourceApi.textOf(item, "title", "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            SearchAlbum(
                id = id,
                name = name,
                artist = SourceApi.textOf(item, "artist"),
                cover = CoverUrls.fromSource(SourceApi.textOf(item, "artwork", "coverImg")),
                size = SourceApi.textOf(item, "worksNum").toIntOrNull() ?: 0,
            )
        }
    }

    suspend fun searchPlaylists(
        keyword: String,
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

    /** 进程内只允许联网刷一次，避免来回切页时反复拉几十个分类。 */
    @Volatile
    private var boardRefreshDone = false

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
    suspend fun recommendBoards(): List<TrendItem> = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext emptyList()
        boardPoolCache[target.id]?.let { return@withContext it }
        readBoardCache(target.id)?.let {
            boardPoolCache[target.id] = it
            return@withContext it
        }
        fetchBoardPool(target)
    }

    /**
     * 打开应用时联网刷一次推荐池；同一进程内再调用直接走缓存，
     * 下拉刷新之外的入口不会自己触发联网。
     */
    suspend fun refreshBoardsOnLaunch(): List<TrendItem> = withContext(Dispatchers.IO) {
        val target = primaryPlugin() ?: return@withContext emptyList()
        if (boardRefreshDone) {
            return@withContext boardPoolCache[target.id] ?: readBoardCache(target.id).orEmpty()
        }
        boardRefreshDone = true
        val fresh = fetchBoardPool(target)
        if (fresh.isNotEmpty()) return@withContext fresh
        // 这次没拉到就允许下次再试，别让首页一直空着。
        boardRefreshDone = false
        boardPoolCache[target.id] ?: readBoardCache(target.id).orEmpty()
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
                        sheetItems(root.optJSONArray("data")).forEach { pool[it.id] = it }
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

    private suspend fun readBoardCache(sourceId: String): List<TrendItem>? =
        withContext(Dispatchers.IO) {
            boardDiskLock.withLock {
                runCatching {
                    val file = boardCacheFile()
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
                            trackCount = item.optInt("trackCount"),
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
                    items.forEach {
                        arr.put(
                            JSONObject()
                                .put("id", it.id)
                                .put("name", it.name)
                                .put("cover", it.cover)
                                .put("trackCount", it.trackCount)
                        )
                    }
                    val root = JSONObject()
                        .put("sourceId", sourceId)
                        .put("savedAt", System.currentTimeMillis())
                        .put("items", arr)
                    boardCacheFile().writeText(root.toString())
                }
            }
        }
    }

    private fun sheetItems(arr: JSONArray?): List<TrendItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = SourceApi.textOf(item, "id")
            val title = SourceApi.textOf(item, "title")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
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
        for (page in 1..pages) {
            val root = SourceApi.call(plugin, "getMusicSheetInfo", JSONObject().put("id", id), page)
                ?: break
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
            val root = SourceApi.call(plugin, "getTopListDetail", JSONObject().put("id", id), page)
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

    // ---------------------------------------------------------------- 歌手

    private val artistItems = ConcurrentHashMap<String, JSONObject>()

    private fun artistIdKey(pluginId: String, artistId: String) = "$pluginId\u0001id\u0001$artistId"

    private fun artistNameKey(pluginId: String, name: String) =
        "$pluginId\u0001name\u0001${name.trim().lowercase()}"

    private fun cachedArtistItem(pluginId: String, artistId: String, name: String): JSONObject? {
        if (pluginId.isBlank()) return null
        if (artistId.isNotBlank()) artistItems[artistIdKey(pluginId, artistId)]?.let { return it }
        if (name.isNotBlank()) artistItems[artistNameKey(pluginId, name)]?.let { return it }
        return null
    }

    private fun rememberArtistItem(pluginId: String, item: JSONObject) {
        if (pluginId.isBlank()) return
        if (artistItems.size > 256) artistItems.clear()
        val id = SourceApi.textOf(item, "id")
        val name = SourceApi.textOf(item, "name", "title")
        if (id.isNotBlank()) artistItems[artistIdKey(pluginId, id)] = item
        if (name.isNotBlank()) artistItems[artistNameKey(pluginId, name)] = item
    }

    suspend fun resolveArtistItem(pluginId: String, name: String): JSONObject? =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isBlank()) return@withContext null
            MusicFreePluginStore.load()
            MusicFreeRuntime.prepare()
            val target = SourceApi.enabled(pluginId) ?: return@withContext null
            cachedArtistItem(target.id, "", clean)?.let { return@withContext it }
            val hits = SourceApi.search(target, clean, "artist", 1).filter {
                SongText.sameTitle(SourceApi.textOf(it, "name", "title"), clean)
            }
            if (hits.size != 1) return@withContext null
            val item = hits.first()
            if (SourceApi.textOf(item, "id").isBlank()) return@withContext null
            rememberArtistItem(target.id, item)
            item
        }

    private fun artistPayload(item: JSONObject?, id: String, name: String): JSONObject {
        val out = JSONObject()
        item?.let { source ->
            val keys = source.names()
            if (keys != null) {
                for (i in 0 until keys.length()) {
                    val key = keys.optString(i)
                    if (key.isNotBlank()) out.put(key, source.opt(key))
                }
            }
        }
        val resolved = id.ifBlank { SourceApi.textOf(out, "id") }
        if (resolved.isNotBlank()) {
            if (SourceApi.textOf(out, "id").isBlank()) out.put("id", resolved)
            if (SourceApi.textOf(out, "artistId").isBlank()) out.put("artistId", resolved)
            if (SourceApi.textOf(out, "singerMID").isBlank()) out.put("singerMID", resolved)
        }
        if (name.isNotBlank()) {
            if (SourceApi.textOf(out, "name").isBlank()) out.put("name", name)
            if (SourceApi.textOf(out, "title").isBlank()) out.put("title", name)
        }
        return out
    }

    suspend fun artistInfo(
        artistId: String,
        artistName: String = "",
        pluginId: String = "",
    ): ArtistInfo? =
        withContext(Dispatchers.IO) {
            val target = (if (pluginId.isNotBlank()) SourceApi.enabled(pluginId) else plugin())
                ?: return@withContext null
            val name = artistName.trim()
            val cached = cachedArtistItem(target.id, artistId, name)
            val resolved = cached ?: if (name.isNotBlank()) resolveArtistItem(target.id, name) else null
            val id = artistId.ifBlank { SourceApi.textOf(resolved ?: JSONObject(), "id") }
            if (id.isBlank()) return@withContext null
            val item = artistPayload(resolved, id, name)
            val (songs, more) = artistWorks(target, item, 1)
            val total = SourceApi.textOf(item, "worksNum").toIntOrNull() ?: songs.size
            setActivePlugin(target.id)
            ArtistInfo(
                id = id,
                name = SourceApi.textOf(item, "name", "title").ifBlank { name },
                avatar = CoverUrls.fromSource(SourceApi.textOf(item, "avatar", "artwork")),
                brief = SourceApi.textOf(item, "description"),
                songCount = total,
                albumCount = SourceApi.textOf(item, "albumNum").toIntOrNull() ?: 0,
                hotSongs = songs,
                hasMoreSongs = more,
            )
        }

    private suspend fun artistWorks(
        plugin: MusicFreePlugin,
        item: JSONObject,
        page: Int,
        type: String = "music",
    ): Pair<List<Song>, Boolean> {
        val root = SourceApi.call(plugin, "getArtistWorks", item, page, type) ?: return emptyList<Song>() to false
        val list = root.optJSONArray("data") ?: return emptyList<Song>() to false
        val songs = (0 until list.length()).mapNotNull { i ->
            list.optJSONObject(i)?.let { SourceApi.songFrom(it, plugin) }
        }.distinctBy { it.id }
        return songs to !root.optBoolean("isEnd", false)
    }

    suspend fun artistSongs(
        artistId: String,
        page: Int,
        pluginId: String = "",
    ): Pair<List<Song>, Boolean> =
        withContext(Dispatchers.IO) {
            if (artistId.isBlank()) return@withContext emptyList<Song>() to false
            val target = (if (pluginId.isNotBlank()) SourceApi.enabled(pluginId) else plugin())
                ?: return@withContext emptyList<Song>() to false
            val item = artistPayload(cachedArtistItem(target.id, artistId, ""), artistId, "")
            artistWorks(target, item, page.coerceAtLeast(1))
        }

    suspend fun artistAlbums(
        artistId: String,
        page: Int,
        pluginId: String = "",
    ): Pair<List<ArtistAlbum>, Boolean> =
        withContext(Dispatchers.IO) {
            if (artistId.isBlank()) return@withContext emptyList<ArtistAlbum>() to false
            val target = (if (pluginId.isNotBlank()) SourceApi.enabled(pluginId) else plugin())
                ?: return@withContext emptyList<ArtistAlbum>() to false
            val item = artistPayload(cachedArtistItem(target.id, artistId, ""), artistId, "")
            val root = SourceApi.call(target, "getArtistWorks", item, page.coerceAtLeast(1), "album")
                ?: return@withContext emptyList<ArtistAlbum>() to false
            val list = root.optJSONArray("data") ?: return@withContext emptyList<ArtistAlbum>() to false
            val albums = (0 until list.length()).mapNotNull { i ->
                val album = list.optJSONObject(i) ?: return@mapNotNull null
                val id = SourceApi.textOf(album, "id", "albumMID")
                val name = SourceApi.textOf(album, "title")
                if (id.isBlank() || name.isBlank()) return@mapNotNull null
                val created = SourceApi.textOf(album, "createAt").toLongOrNull() ?: 0L
                ArtistAlbum(
                    id = id,
                    name = name,
                    cover = CoverUrls.fromSource(SourceApi.textOf(album, "artwork", "coverImg")),
                    year = if (created > 0L) {
                        SimpleDateFormat("yyyy", Locale.getDefault()).format(Date(created))
                    } else {
                        ""
                    },
                    size = SourceApi.textOf(album, "worksNum").toIntOrNull() ?: 0,
                    artist = SourceApi.textOf(album, "artist"),
                )
            }.distinctBy { it.id }
            albums to !root.optBoolean("isEnd", false)
        }

    private val artistAvatarCache = ConcurrentHashMap<String, String>()

    suspend fun artistAvatar(name: String, artistId: String = "", pluginId: String = ""): String {
        val target = (if (pluginId.isNotBlank()) SourceApi.enabled(pluginId) else plugin()) ?: return ""
        val key = "${target.id}@$artistId@${name.trim().lowercase()}"
        artistAvatarCache[key]?.let { return it }
        val url = artistInfo(artistId, name, target.id)?.avatar.orEmpty()
        if (url.isNotBlank()) artistAvatarCache[key] = url
        return url
    }

    // ---------------------------------------------------------------- 专辑

    private fun albumPayload(meta: JSONObject?, albumId: String): JSONObject {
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
        if (SourceApi.textOf(out, "id").isBlank()) out.put("id", albumId)
        if (SourceApi.textOf(out, "albumId").isBlank()) out.put("albumId", albumId)
        if (SourceApi.textOf(out, "albumMID").isBlank()) out.put("albumMID", albumId)
        return out
    }

    suspend fun albumInfo(albumId: String, pluginId: String = ""): AlbumInfo? =
        withContext(Dispatchers.IO) {
            if (albumId.isBlank()) return@withContext null
            val target = (if (pluginId.isNotBlank()) SourceApi.enabled(pluginId) else plugin())
                ?: return@withContext null
            val meta = SourceApi.cachedItem(target.id, albumId)

            val songs = ArrayList<Song>()
            for (page in 1..8) {
                val root = SourceApi.call(target, "getAlbumInfo", albumPayload(meta, albumId), page)
                    ?: break
                val list = root.optJSONArray("musicList") ?: break
                for (i in 0 until list.length()) {
                    list.optJSONObject(i)?.let { SourceApi.songFrom(it, target) }?.let { songs += it }
                }
                if (root.optBoolean("isEnd", true)) break
            }
            val distinct = songs.distinctBy { it.id }
            if (distinct.isEmpty() && meta == null) return@withContext null

            val created = meta?.let { SourceApi.textOf(it, "createAt").toLongOrNull() } ?: 0L
            val artist = meta?.let { SourceApi.textOf(it, "artist") }.orEmpty()
                .ifBlank { distinct.firstOrNull()?.artistText.orEmpty() }
            AlbumInfo(
                id = albumId,
                name = meta?.let { SourceApi.textOf(it, "title") }.orEmpty()
                    .ifBlank { distinct.firstOrNull()?.album.orEmpty() },
                cover = meta?.let { CoverUrls.fromSource(SourceApi.textOf(it, "artwork", "coverImg")) }
                    .orEmpty().ifBlank { distinct.firstOrNull()?.cover.orEmpty() },
                artist = artist,
                publishDate = if (created > 0L) {
                    SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(created))
                } else {
                    ""
                },
                songs = distinct,
                description = meta?.let { SourceApi.textOf(it, "description") }.orEmpty(),
            )
        }

    // ---------------------------------------------------------------- 播放地址

    private class AutoState(var order: List<String>, var index: Int)

    private class SourceOverride(val pluginId: String, val matched: Song)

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
        var index = autoStates[key]?.index ?: 0
        if (index !in order.indices) index = 0

        var tried = 0
        var cursor = index
        while (cursor < order.size && tried < limit) {
            val pluginId = order[cursor]
            cursor++
            tried++
            val hit = pick(pluginId, title, artist, br) ?: continue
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
    ): String? = withContext(Dispatchers.IO) {
        if (id.isBlank()) return@withContext null
        if (!force) cachedStreamUrl(id, br, source)?.let { return@withContext it }
        val pluginId = sourceOverrides[id]?.pluginId
            ?: MusicFreeRuntime.parseSource(source)?.second
            ?: return@withContext null
        val target = SourceApi.enabled(pluginId) ?: return@withContext null
        val itemId = sourceOverrides[id]?.matched?.id ?: id
        val item = SourceApi.itemFor(itemId, target)
        val media = SourceApi.media(target, item, br) ?: return@withContext null
        rememberResolved(id, br, source, media)
        media.url
    }

    suspend fun resolveStream(song: Song, br: Int, force: Boolean = false): StreamInfo? {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return null
        if (song.isMusicFree) {
            resolveStreamUrl(song.id, br, song.source, force)?.let { return StreamInfo(it) }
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

    suspend fun fallbackPlaybackSource(song: Song, br: Int): Boolean = withContext(Dispatchers.IO) {
        if (!song.isOnline) return@withContext false
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
        val order = MusicFreePluginStore.enabledPlugins().map { it.id }
        if (order.isEmpty()) return@withContext false
        val current = streamPluginId(song).orEmpty()
        val from = order.indexOf(current)
        val chain = if (from < 0) order else order.drop(from + 1) + order.take(from)
        for (pluginId in chain) {
            val hit = pick(pluginId, song.name, song.artistText, br, song.durationMs) ?: continue
            val (media, matched) = hit
            sourceOverrides[song.id] = SourceOverride(pluginId, matched)
            streamPlugins[song.id] = pluginId
            streamItemIds[song.id] = matched.id
            actualPlatforms[song.id] = matched.platformKey.ifBlank { pluginId }
            rememberResolved(song.id, br, song.source, media)
            setActivePlugin(pluginId)
            return@withContext true
        }
        false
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
    ): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("musicfree.local")
            .appendPath("api.php")
            .appendQueryParameter("types", "url")
            .appendQueryParameter("source", source)
            .appendQueryParameter("id", id)
            .appendQueryParameter("br", br.toString())
        if (source == AUTO_SOURCE) {
            builder.appendQueryParameter("title", title)
            builder.appendQueryParameter("artist", artist)
            builder.appendQueryParameter("album", album)
            preferredPlugins[id]?.let { builder.appendQueryParameter("sp", it) }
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

    /**
     * 歌词身份：同一首歌换源后必须跟着换歌词，所以键里要带真正在用的音源与条目 id，
     * 只按 song.id 记就会一直读到上一个音源那份。
     */
    fun lyricTag(song: Song): String {
        if (song.isLocal || song.isCloud || song.isRadio) return song.lyricId.ifBlank { song.id }
        val plugin = streamPluginId(song).orEmpty()
        val item = streamItemIds[song.id] ?: song.lyricId.ifBlank { song.id }
        return if (plugin.isBlank()) item else "$plugin@$item"
    }

    fun cachedLyric(song: Song): LyricResult? = lyricCache[lyricTag(song)]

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

    private fun commentPlugin(song: Song): String? {
        sourceOverrides[song.id]?.pluginId?.let { if (SourceApi.enabled(it) != null) return it }
        MusicFreeRuntime.parseSource(song.source)?.second?.let { if (SourceApi.enabled(it) != null) return it }
        streamPlugins[song.id]?.let { if (SourceApi.enabled(it) != null) return it }
        commentPlugins[song.id]?.let { if (SourceApi.enabled(it) != null) return it }
        return null
    }

    // ---------------------------------------------------------------- 封面

    fun coverUrl(song: Song, size: Int = 300): String =
        CoverUrls.of(song.cover.ifBlank { song.picId })

    fun sizedCover(url: String, size: Int = 300): String = CoverUrls.of(url)

    // ---------------------------------------------------------------- 分享

    private val shareUrlCache = ConcurrentHashMap<String, String>()

    fun cachedShareUrl(songId: String): String? = shareUrlCache[songId]?.takeIf { it.isNotBlank() }

    fun neteaseSongId(song: Song): String? {
        if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) return null
        if (song.source == NETEASE) return song.id
        if (song.platformKey != MusicFreePlatforms.NETEASE) return null
        return song.id.takeIf { id -> id.all { it.isDigit() } }
    }

    suspend fun warmShareUrl(song: Song): String? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return@withContext null
        cachedShareUrl(song.id)?.let { return@withContext it }
        val id = neteaseSongId(song) ?: ShareApi.resolve(song) ?: return@withContext null
        val link = NETEASE_SONG_URL + id
        if (shareUrlCache.size > 1024) shareUrlCache.clear()
        shareUrlCache[song.id] = link
        link
    }

    // ---------------------------------------------------------------- 清理

    fun clearCaches() {
        SourceApi.clear()
        artistItems.clear()
        artistAvatarCache.clear()
        commentPlugins.clear()
        commentSeen.clear()
        tabCache.clear()
        boardPoolCache.clear()
        boardRefreshDone = false
        val _ = runCatching { boardCacheFile().delete() }
        clearLyricCache()
        clearStreamCache()
    }
}
