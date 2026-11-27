package moe.megurine.music.music

import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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

object GdApi {

    internal const val SOURCE = "netease"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private fun base(): String = MusicLibrary.settings.value.apiBase

    suspend fun search(keyword: String, count: Int = 30, page: Int = 1): List<Song> {
        if (keyword.isBlank()) return emptyList()
        val official = runCatching { MusicApi.search(keyword, count, page) }
            .getOrDefault(emptyList())
        val list = official.ifEmpty { nativeSearch(keyword, count, page) }
        return SearchRank.rank(list.distinctBy { it.id }, keyword)
    }

    suspend fun searchBilibili(
        keyword: String,
        count: Int = 30,
        page: Int = 1,
    ): List<Song> {
        val settings = MusicLibrary.settings.value
        if (!settings.biliEnabled) return emptyList()
        val kw = keyword.trim()
        if (kw.isBlank()) return emptyList()
        val suffix = settings.biliKeywords.trim()
        return BiliApi.search(if (suffix.isEmpty()) kw else "$kw $suffix", count, page)
    }

    suspend fun searchArtists(keyword: String, limit: Int = 20): List<SearchArtist> =
        MusicApi.searchArtists(keyword, limit)

    suspend fun searchAlbums(keyword: String, limit: Int = 20): List<SearchAlbum> =
        MusicApi.searchAlbums(keyword, limit)

    fun streamEndpoint(id: String, br: Int, source: String = SOURCE): String =
        "${base()}?types=url&source=$source&id=$id&br=$br"

    suspend fun resolveArtistId(artistName: String): String {
        val name = artistName.trim()
        if (name.isBlank()) return ""
        return runCatching { MusicApi.resolveArtistId(name) }.getOrDefault("")
    }

    suspend fun artistSongsById(
        artistId: String,
        artistName: String = "",
        count: Int = 30,
        page: Int = 1,
    ): List<Song> {
        return runCatching {
            MusicApi.artistSongsById(artistId, artistName, (page - 1) * count, count)
        }.getOrDefault(emptyList())
    }

    suspend fun albumSongs(
        albumName: String,
        count: Int = 30,
        page: Int = 1,
        artistName: String = "",
    ): List<Song> {
        val keyword = albumName.trim()
        if (keyword.isBlank()) return emptyList()
        val artist = artistName.trim()
        val target = MusicApi.normalizeName(keyword)

        runCatching {
            val albumId = MusicApi.searchAlbumId(keyword, artist)
            if (albumId != null) MusicApi.albumDetail(albumId) else emptyList()
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }

        if (artist.isNotEmpty() && !artist.startsWith("未知")) {
            val aTarget = MusicApi.normalizeName(artist)
            val combined = search("$artist $keyword", count, page)
            val matched = combined.filter { MusicApi.similarity(target, MusicApi.normalizeName(it.album)) >= 0.6f }
            if (matched.isNotEmpty()) {
                val ranked = matched.sortedByDescending { s ->
                    s.artists.maxOfOrNull { MusicApi.similarity(aTarget, MusicApi.normalizeName(it)) } ?: 0f
                }
                return ranked
            }
        }

        val all = search(keyword, count, page)
        val filtered = all.filter { MusicApi.similarity(target, MusicApi.normalizeName(it.album)) >= 0.6f }
        return filtered.ifEmpty { all }
    }

    suspend fun resolveStream(song: Song, br: Int): StreamInfo? =
        if (song.isBili) BiliApi.resolveAudioUrl(song.id)?.let { StreamInfo(it) }
        else nativeResolveUrl(song.id, br, song.source)

    // 歌词内存缓存：切歌反复切换同一批歌曲时，命中即同步返回，消除网络等待造成的“加载慢”。
    // 播放页（produceState）与播放条（loadLiveLyrics）共用同一份缓存，避免对同一首歌重复请求。
    private val lyricCache = ConcurrentHashMap<String, LyricResult>()

    /** 同步读取已缓存歌词；未缓存返回 null。用于切歌瞬间立即显示，不闪“暂无歌词”。 */
    fun cachedLyric(song: Song): LyricResult? = lyricCache[song.id]

    /** 清空歌词内存缓存，供「清理缓存」统一调用。 */
    internal fun clearLyricCache() {
        lyricCache.clear()
    }

    suspend fun fullLyric(song: Song): LyricResult? {
        if (song.isBili) {
            return if (MusicLibrary.settings.value.biliLyrics) BiliApi.lyric(song.name) else null
        }
        if (song.lyricId.isBlank()) return null
        lyricCache[song.id]?.let { return it }
        val result = runCatching { MusicApi.fullLyric(song.lyricId) }.getOrNull()
            ?: nativeFullLyric(song.lyricId, song.source)
        if (result != null) {
            if (lyricCache.size > 64) lyricCache.clear()
            lyricCache[song.id] = result
        }
        return result
    }

    fun picUrl(picId: String, size: Int = 300, source: String = SOURCE): String {
        if (picId.isBlank()) return ""
        if (source == BiliApi.SOURCE) return BiliApi.coverUrl(picId)
        if (picId.startsWith("http")) return picId.replaceFirst("http://", "https://")
        if (picId.startsWith("//")) return "https:$picId"
        return "${base()}?types=pic&source=$source&id=$picId&size=$size"
    }

    suspend fun artistAvatar(name: String, artistId: String = ""): String =
        MusicApi.artistAvatar(name, artistId)

    fun coverUrl(song: Song, size: Int = 300): String {
        if (song.cover.isNotBlank()) {
            if (song.cover.startsWith("file://") ||
                song.cover.startsWith("content://") ||
                song.cover.startsWith("/")
            ) return song.cover
            if (song.cover.contains("param=", ignoreCase = true)) return song.cover
            val sep = if (song.cover.contains("?")) "&" else "?"
            return "${song.cover}${sep}param=${size}y${size}"
        }

        if (song.isLocal) return ""
        return picUrl(song.picId, size, song.source)
    }

    fun sizedCover(url: String, size: Int = 300): String {
        if (url.isBlank()) return ""
        if (url.startsWith("file://") ||
            url.startsWith("content://") ||
            url.startsWith("/")
        ) return url
        if (!url.startsWith("http", ignoreCase = true)) return url
        if (url.contains("param=", ignoreCase = true)) return url
        val sep = if (url.contains("?")) "&" else "?"
        return "$url${sep}param=${size}y${size}"
    }

    fun shareUrl(song: Song): String =
        if (song.isBili) BiliApi.pageUrl(song.id)
        else "https://music.163.com/song?id=${song.id}"

    suspend fun comments(song: Song, cursor: Long, pageNo: Int, pageSize: Int): CommentPage =
        if (song.isLocal || song.id.isBlank()) CommentPage()
        else MusicApi.comments(song.id, cursor, pageNo, pageSize)

    internal fun parseSongsJson(body: String): List<Song> = runCatching {
        val arr = JSONArray(body)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            val artistsArr = o.optJSONArray("artist")
            val artists = if (artistsArr == null) emptyList() else
                (0 until artistsArr.length()).mapNotNull { k ->
                    artistsArr.optString(k).ifBlank { null }
                }
            Song(
                id = id,
                name = o.optString("name").ifBlank { "未知歌曲" },
                artists = artists,
                album = o.optString("album"),
                picId = o.optString("pic_id"),
                lyricId = o.optString("lyric_id").ifBlank { id },
                source = o.optString("source", "netease").ifBlank { "netease" },
            )
        }
    }.getOrDefault(emptyList())

    internal suspend fun nativeSearch(keyword: String, count: Int = 30, page: Int = 1): List<Song> =
        withContext(Dispatchers.IO) {
            val url = buildString {
                append(base())
                append("?types=search&source=").append(SOURCE).append("&name=")
                append(URLEncoder.encode(keyword.trim(), "UTF-8"))
                append("&count=").append(count)
                append("&pages=").append(page)
            }
            val body = getWithRetry(url) ?: return@withContext emptyList()
            parseSongsJson(body).map { if (it.source == SOURCE) it else it.copy(source = SOURCE) }
        }

    internal suspend fun nativeResolveUrl(
        id: String,
        br: Int,
        source: String = SOURCE,
        timeoutMs: Int = 20_000,
        retries: Int = 3,
    ): StreamInfo? =
        withContext(Dispatchers.IO) {
            if (source == BiliApi.SOURCE) {
                return@withContext BiliApi.resolveAudioUrl(id)?.let { StreamInfo(it) }
            }
            val url = "${base()}?types=url&source=$source&id=$id&br=$br"
            val body = getWithRetry(url, timeoutMs = timeoutMs, retries = retries)
                ?: return@withContext null
            runCatching {
                val o = JSONObject(body)
                val stream = o.optString("url")
                if (stream.isBlank() || stream == "null") return@runCatching null
                val size = o.optLong("size", 0L)
                val actualBr = o.optInt("br", br).takeIf { it > 0 } ?: br
                val durationMs = if (size > 0) (size * 8L / actualBr) * 1000L else 0L
                StreamInfo(stream, durationMs)
            }.getOrNull()
        }

    internal suspend fun nativeFullLyric(id: String, source: String = SOURCE): LyricResult? = withContext(Dispatchers.IO) {
        if (id.isBlank()) return@withContext null
        val url = "${base()}?types=lyric&source=$source&id=$id"
        val body = getWithRetry(url, timeoutMs = 20_000) ?: return@withContext null
        runCatching {
            val o = JSONObject(body)
            val lyric = o.optString("lyric").orEmpty()
            if (lyric.isBlank()) null else LyricResult(lyric, o.optString("tlyric").orEmpty())
        }.getOrNull()
    }

    internal suspend fun nativePic(picId: String, size: Int = 500, source: String = SOURCE): String? =
        withContext(Dispatchers.IO) {
            if (picId.isBlank()) return@withContext null
            val url = "${base()}?types=pic&source=$source&id=$picId&size=$size"
            val body = getWithRetry(url) ?: return@withContext null
            runCatching { JSONObject(body).optString("url").ifBlank { null } }.getOrNull()
        }

    internal fun getWithRetry(rawUrl: String, timeoutMs: Int = 12_000, retries: Int = 3): String? {
        var last: String? = null
        repeat(retries) { attempt ->
            val body = get(rawUrl, timeoutMs)
            if (body != null) {
                val t = body.trimStart()
                if (t.startsWith("{") || t.startsWith("[")) return body
                last = body
            }
            if (attempt < retries - 1) Thread.sleep((300L * (attempt + 1)))
        }
        return null
    }

    internal fun get(rawUrl: String, timeoutMs: Int = 12_000): String? =
        HttpClient.text(
            rawUrl, timeoutMs, timeoutMs,
            mapOf(
                "User-Agent" to UA,
                "Accept" to "application/json, text/plain, */*",
            ),
        )
}
