package moe.megurine.music.music.api
import android.net.Uri
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.megurine.music.music.plugin.MusicFreePlatforms
import org.json.JSONArray
import org.json.JSONObject

internal object MetadataApi {
    private const val CONNECT_MS = 8_000
    private const val READ_MS = 12_000

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private const val KG_SALT = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"

    private const val MIGU_SINGLE_ALBUM = "2"

    private const val MAX_CACHE = 256

    data class ArtistHit(
        val id: String,
        val mid: String,
        val name: String,
        val avatar: String,
        val songCount: Int = 0,
        val albumCount: Int = 0,
    )

    data class ArtistProfile(
        val id: String,
        val mid: String,
        val name: String,
        val avatar: String,
        val brief: String,
        val songCount: Int,
        val albumCount: Int,
    )

    data class ArtistSong(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val albumId: String = "",
        val albumMid: String = "",
        val cover: String = "",
        val durationMs: Long = 0L,
        val raw: JSONObject? = null,
    )

    private val miguDurations = ConcurrentHashMap<String, Map<String, Long>>()

    private val profiles = ConcurrentHashMap<String, ArtistProfile>()
    private val artistSongsCache = ConcurrentHashMap<String, Pair<List<ArtistSong>, Boolean>>()
    private val qqCounts = ConcurrentHashMap<String, Int>()
    private val qqAlbumCounts = ConcurrentHashMap<String, Map<String, Int>>()
    private val albumSizeCache = ConcurrentHashMap<String, Map<String, Int>>()
    private val hits = ConcurrentHashMap<String, List<ArtistHit>>()
    private val covers = ConcurrentHashMap<String, String>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    fun supports(platform: String?): Boolean = platform in setOf(
        MusicFreePlatforms.NETEASE,
        MusicFreePlatforms.QQ,
        MusicFreePlatforms.KUGOU,
        MusicFreePlatforms.KUWO,
        MusicFreePlatforms.MIGU,
    )

    private suspend fun <T> once(key: String, block: suspend () -> T?): T? {
        if (locks.size > MAX_CACHE) locks.clear()
        val lock = locks.computeIfAbsent(key) { Mutex() }
        return lock.withLock { block() }
    }

    suspend fun searchArtists(
        platform: String,
        keyword: String,
        limit: Int = 10,
    ): List<ArtistHit> = withContext(Dispatchers.IO) {
        val word = keyword.trim()
        if (word.isBlank() || !supports(platform)) return@withContext emptyList()
        val cap = limit.coerceIn(1, 30)
        val key = "$platform\u0001$word\u0001$cap"
        hits[key]?.let { return@withContext it }
        val result = once(key) {
            val list = when (platform) {
                MusicFreePlatforms.NETEASE -> neteaseArtists(word, cap)
                MusicFreePlatforms.QQ -> qqArtists(word, cap)
                MusicFreePlatforms.KUGOU -> kugouArtists(word, cap)
                MusicFreePlatforms.KUWO -> kuwoArtists(word, cap)
                MusicFreePlatforms.MIGU -> miguArtists(word, cap)
                else -> emptyList()
            }
            list.takeIf { it.isNotEmpty() }
        }.orEmpty()
        if (result.isNotEmpty()) {
            if (hits.size > MAX_CACHE) hits.clear()
            hits[key] = result
        }
        result
    }

    private fun neteaseArtists(keyword: String, limit: Int): List<ArtistHit> {
        val url = "https://music.163.com/api/search/get?s=" + Uri.encode(keyword) +
            "&type=100&limit=$limit&offset=0"
        val root = json(url, mapOf("Referer" to "https://music.163.com/")) ?: return emptyList()
        val arr = root.optJSONObject("result")?.optJSONArray("artists") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = text(item, "id")
            val name = text(item, "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            ArtistHit(
                id = id,
                mid = "",
                name = name,
                avatar = text(item, "picUrl"),
                songCount = item.optInt("musicSize", 0),
                albumCount = item.optInt("albumSize", 0),
            )
        }
    }

    private fun qqArtists(keyword: String, limit: Int): List<ArtistHit> {
        val url = "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?key=" +
            Uri.encode(keyword) + "&format=json"
        val root = json(url, mapOf("Referer" to "https://y.qq.com/")) ?: return emptyList()
        val arr = root.optJSONObject("data")
            ?.optJSONObject("singer")
            ?.optJSONArray("itemlist")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = text(item, "id")
            val mid = text(item, "mid")
            val name = text(item, "name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            ArtistHit(
                id = id,
                mid = mid,
                name = name,
                avatar = if (mid.isBlank()) "" else "https://y.gtimg.cn/music/photo_new/T001R1200x1200M000$mid.jpg",
            )
        }.take(limit)
    }

    private fun kugouArtists(keyword: String, limit: Int): List<ArtistHit> {
        val url = "http://mobilecdn.kugou.com/api/v3/search/singer?keyword=" +
            Uri.encode(keyword) + "&page=1&pagesize=$limit&plat=0&version=8000"
        val root = json(url) ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = text(item, "singerid")
            val name = text(item, "singername")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            ArtistHit(
                id = id,
                mid = "",
                name = name,
                avatar = "",
                songCount = item.optInt("songcount", item.optInt("song_count", 0)),
                albumCount = item.optInt("albumcount", item.optInt("album_count", 0)),
            )
        }
    }

    private fun kuwoArtists(keyword: String, limit: Int): List<ArtistHit> {
        val blocks = kuwoArtistBlocks(keyword, limit.coerceIn(1, 30))
        return blocks.mapNotNull { block ->
            val id = field(block, "ARTISTID")
            val name = field(block, "ARTIST")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            ArtistHit(
                id = id,
                mid = "",
                name = name,
                avatar = kuwoPicture(block),
                songCount = field(block, "SONGNUM").toIntOrNull() ?: 0,
                albumCount = field(block, "ALBUMNUM").toIntOrNull() ?: 0,
            )
        }.take(limit)
    }

    private fun miguArtists(keyword: String, limit: Int): List<ArtistHit> {
        val url = "https://app.c.nf.migu.cn/bmw/search/singer/v2.0?pageNo=1&text=" +
            Uri.encode(keyword)
        val root = json(url) ?: return emptyList()
        val items = root.optJSONObject("data")?.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val singer = items.optJSONObject(i)?.optJSONObject("singer") ?: return@mapNotNull null
            val id = text(singer, "singerId")
            val name = text(singer, "singer")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            ArtistHit(
                id = id,
                mid = "",
                name = name,
                avatar = miguTopImage(singer.optJSONArray("imgs")),
                songCount = singer.optInt("songNum", 0),
                albumCount = singer.optInt("albumNum", 0),
            )
        }.take(limit)
    }

    private fun miguTopImage(items: JSONArray?): String {
        if (items == null) return ""
        var best = ""
        var bestRank = -1
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val img = text(item, "img")
            if (img.isBlank()) continue
            val rank = text(item, "imgSizeType").toIntOrNull() ?: -1
            if (rank <= bestRank) continue
            bestRank = rank
            best = img
        }
        return best
    }

    private fun kuwoArtistBlocks(keyword: String, limit: Int): List<String> {
        val url = "http://search.kuwo.cn/r.s?client=kt&all=" + Uri.encode(keyword) +
            "&pn=0&rn=$limit&ft=artist&rformat=json&encoding=utf8"
        val raw = HttpClient.text(url, CONNECT_MS, READ_MS, mapOf("User-Agent" to UA))
            ?: return emptyList()
        return lenientArray(raw, "abslist")
    }

    private fun kuwoPicture(block: String): String {
        val full = field(block, "hts_PICPATH")
        if (full.isNotBlank()) return full
        val base = field(block, "BASEPICPATH")
        val path = field(block, "PICPATH")
        if (path.isBlank()) return ""
        if (base.isBlank()) return path
        return base + path
    }

    suspend fun enrichArtists(platform: String, list: List<ArtistHit>): List<ArtistHit> =
        withContext(Dispatchers.IO) {
            when (platform) {
                MusicFreePlatforms.KUGOU -> fillKugou(list)
                MusicFreePlatforms.QQ -> fillQq(list)
                else -> list
            }
        }

    private suspend fun fillKugou(list: List<ArtistHit>): List<ArtistHit> {
        val pending = list.filter { it.songCount <= 0 || it.avatar.isBlank() }
        if (pending.isEmpty()) return list
        val filled = ConcurrentHashMap<String, ArtistProfile>()
        coroutineScope {
            val gate = Semaphore(4)
            pending.forEach { hit ->
                launch {
                    gate.withPermit {
                        val profile = kugouProfile(hit.id) ?: return@withPermit
                        filled[hit.id] = profile
                    }
                }
            }
        }
        if (filled.isEmpty()) return list
        return list.map { hit ->
            val profile = filled[hit.id]
            if (profile == null) {
                hit
            } else {
                hit.copy(
                    songCount = if (hit.songCount > 0) hit.songCount else profile.songCount,
                    albumCount = if (hit.albumCount > 0) hit.albumCount else profile.albumCount,
                    avatar = hit.avatar.ifBlank { profile.avatar },
                )
            }
        }
    }

    private suspend fun fillQq(list: List<ArtistHit>): List<ArtistHit> {
        val counts = qqArtistCounts(list.map { it.mid })
        if (counts.isEmpty()) return list
        return list.map { hit ->
            hit.copy(songCount = hit.songCount.takeIf { it > 0 } ?: counts[hit.mid] ?: 0)
        }
    }

    suspend fun qqArtistCounts(mids: List<String>): Map<String, Int> = withContext(Dispatchers.IO) {
        val wanted = mids.filter { it.isNotBlank() }.distinct()
        if (wanted.isEmpty()) return@withContext emptyMap()
        val out = ConcurrentHashMap<String, Int>()
        for (mid in wanted) qqCounts[mid]?.let { out[mid] = it }
        val missing = wanted.filterNot { out.containsKey(it) }
        if (missing.isNotEmpty()) {
            coroutineScope {
                val gate = Semaphore(4)
                missing.forEach { mid ->
                    launch {
                        gate.withPermit {
                            val total = qqSingerSongCount(mid)
                            if (total > 0) {
                                if (qqCounts.size > MAX_CACHE) qqCounts.clear()
                                qqCounts[mid] = total
                                out[mid] = total
                            }
                        }
                    }
                }
            }
        }
        out.toMap()
    }

    suspend fun qqAlbumCounts(keyword: String, limit: Int = 30): Map<String, Int> =
        withContext(Dispatchers.IO) {
            val word = keyword.trim()
            if (word.isBlank()) return@withContext emptyMap()
            qqAlbumCounts[word]?.let { return@withContext it }
            val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=" +
                limit.coerceIn(1, 30) + "&w=" + Uri.encode(word) + "&t=8&format=json"
            val root = json(url, mapOf("Referer" to "https://y.qq.com/")) ?: return@withContext emptyMap()
            val arr = root.optJSONObject("data")
                ?.optJSONObject("album")
                ?.optJSONArray("list")
                ?: return@withContext emptyMap()
            val map = LinkedHashMap<String, Int>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val mid = text(item, "albumMID")
                if (mid.isBlank()) continue
                map[mid] = item.optInt("song_count", 0)
            }
            if (map.isNotEmpty()) {
                if (qqAlbumCounts.size > MAX_CACHE) qqAlbumCounts.clear()
                qqAlbumCounts[word] = map
            }
            map
        }

    suspend fun artistProfile(
        platform: String,
        id: String,
        mid: String = "",
        name: String = "",
    ): ArtistProfile? = withContext(Dispatchers.IO) {
        if (!supports(platform) || id.isBlank()) return@withContext null
        val key = "$platform\u0001$id\u0001$mid\u0001${name.trim().lowercase()}"
        profiles[key]?.let { return@withContext it }
        val profile = once(key) {
            when (platform) {
                MusicFreePlatforms.NETEASE -> neteaseProfile(id)
                MusicFreePlatforms.QQ -> qqProfile(id, mid)
                MusicFreePlatforms.KUGOU -> kugouProfile(id)
                MusicFreePlatforms.KUWO -> kuwoProfile(id, name)
                MusicFreePlatforms.MIGU -> miguProfile(id)
                else -> null
            }
        } ?: return@withContext null
        if (profiles.size > MAX_CACHE) profiles.clear()
        profiles[key] = profile
        profile
    }

    private fun neteaseProfile(id: String): ArtistProfile? {
        val url = "https://music.163.com/api/v1/artist/$id?ext=true&top=0&id=$id"
        val root = json(url, mapOf("Referer" to "https://music.163.com/")) ?: return null
        val artist = root.optJSONObject("artist") ?: return null
        return ArtistProfile(
            id = id,
            mid = "",
            name = text(artist, "name"),
            avatar = text(artist, "picUrl", "img1v1Url"),
            brief = text(artist, "briefDesc"),
            songCount = artist.optInt("musicSize", 0),
            albumCount = artist.optInt("albumSize", 0),
        )
    }

    private fun qqProfile(id: String, mid: String): ArtistProfile? {
        if (mid.isBlank()) return null
        val payload = JSONObject()
            .put("comm", JSONObject().put("ct", 24).put("qq", "0"))
            .put(
                "req_0",
                JSONObject()
                    .put("module", "music.musichallSinger.SingerInfoInter")
                    .put("method", "GetSingerDetail")
                    .put(
                        "param",
                        JSONObject()
                            .put("singer_mids", JSONArray().put(mid))
                            .put("ex_singer", 1)
                            .put("wiki_singer", 1)
                            .put("group_singer", 1),
                    ),
            )
        val root = json(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Uri.encode(payload.toString()),
            mapOf("Referer" to "https://y.qq.com/"),
        ) ?: return null
        val singer = root.optJSONObject("req_0")
            ?.optJSONObject("data")
            ?.optJSONArray("singer_list")
            ?.optJSONObject(0)
            ?: return null
        val basic = singer.optJSONObject("basic_info") ?: return null
        val ex = singer.optJSONObject("ex_info")
        val resolvedMid = text(basic, "singer_mid").ifBlank { mid }
        return ArtistProfile(
            id = text(basic, "singer_id").ifBlank { id },
            mid = resolvedMid,
            name = text(basic, "name"),
            avatar = if (resolvedMid.isBlank()) "" else
                "https://y.gtimg.cn/music/photo_new/T001R1200x1200M000$resolvedMid.jpg",
            brief = ex?.let { text(it, "desc") }.orEmpty(),
            songCount = qqSingerSongCount(resolvedMid),
            albumCount = qqSingerAlbumCount(resolvedMid),
        )
    }

    private fun qqSingerSongCount(mid: String): Int {
        if (mid.isBlank()) return 0
        val payload = JSONObject()
            .put("comm", JSONObject().put("ct", 24).put("qq", "0"))
            .put(
                "req_0",
                JSONObject()
                    .put("module", "musichall.song_list_server")
                    .put("method", "GetSingerSongList")
                    .put(
                        "param",
                        JSONObject()
                            .put("singerMid", mid)
                            .put("begin", 0)
                            .put("num", 1)
                            .put("order", 1),
                    ),
            )
        val root = json(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Uri.encode(payload.toString()),
            mapOf("Referer" to "https://y.qq.com/"),
        ) ?: return 0
        return root.optJSONObject("req_0")
            ?.optJSONObject("data")
            ?.optInt("totalNum", 0) ?: 0
    }

    private fun qqSingerAlbumCount(mid: String): Int {
        if (mid.isBlank()) return 0
        val payload = JSONObject()
            .put("comm", JSONObject().put("ct", 24).put("qq", "0"))
            .put(
                "req_0",
                JSONObject()
                    .put("module", "music.musichallAlbum.AlbumListServer")
                    .put("method", "GetAlbumList")
                    .put(
                        "param",
                        JSONObject()
                            .put("singerMid", mid)
                            .put("page", 0)
                            .put("num", 1),
                    ),
            )
        val root = json(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Uri.encode(payload.toString()),
            mapOf("Referer" to "https://y.qq.com/"),
        ) ?: return 0
        return root.optJSONObject("req_0")
            ?.optJSONObject("data")
            ?.optInt("total", 0) ?: 0
    }

    suspend fun neteaseAlbumSizes(artistId: String, limit: Int = 50): Map<String, Int> =
        withContext(Dispatchers.IO) {
            if (artistId.isBlank()) return@withContext emptyMap()
            albumSizeCache[artistId]?.let { return@withContext it }
            val url = "https://music.163.com/api/artist/albums/$artistId?limit=" +
                limit.coerceIn(1, 50) + "&offset=0"
            val root = json(url, mapOf("Referer" to "https://music.163.com/"))
                ?: return@withContext emptyMap()
            val arr = root.optJSONArray("hotAlbums") ?: return@withContext emptyMap()
            val map = LinkedHashMap<String, Int>()
            for (i in 0 until arr.length()) {
                val album = arr.optJSONObject(i) ?: continue
                val id = text(album, "id")
                if (id.isBlank()) continue
                val size = album.optInt("size", 0)
                if (size > 0) map[id] = size
            }
            if (map.isNotEmpty()) {
                if (albumSizeCache.size > MAX_CACHE) albumSizeCache.clear()
                albumSizeCache[artistId] = map
            }
            map
        }

    private fun kugouProfile(id: String): ArtistProfile? {        val params = sortedMapOf("singerid" to id, "plat" to "0", "version" to "8000")
        val query = params.entries.joinToString("&") { "${it.key}=${it.value}" }
        val sign = md5(KG_SALT + query + KG_SALT)
        val url = "http://mobilecdn.kugou.com/api/v3/singer/info?$query&signature=$sign"
        val root = json(url) ?: return null
        val data = root.optJSONObject("data") ?: return null
        val avatar = text(data, "imgurl").replace("{size}", "1200")
        return ArtistProfile(
            id = id,
            mid = "",
            name = text(data, "singername"),
            avatar = avatar,
            brief = text(data, "profile", "intro"),
            songCount = data.optInt("songcount", 0),
            albumCount = data.optInt("albumcount", 0),
        )
    }

    private fun kuwoProfile(id: String, name: String): ArtistProfile? {
        val word = name.trim()
        if (word.isBlank()) return null
        val block = kuwoArtistBlocks(word, 20).firstOrNull { field(it, "ARTISTID") == id }
            ?: return null
        return ArtistProfile(
            id = id,
            mid = "",
            name = field(block, "ARTIST").ifBlank { word },
            avatar = kuwoPicture(block),
            brief = kuwoBrief(field(block, "desc")),
            songCount = field(block, "SONGNUM").toIntOrNull() ?: 0,
            albumCount = field(block, "ALBUMNUM").toIntOrNull() ?: 0,
        )
    }

    private fun kuwoBrief(raw: String): String = raw
        .replace("\\n", "\n")
        .replace("\n;", "\n")
        .replace("\r", "")
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

    suspend fun artistSongs(
        platform: String,
        artistId: String,
        artistMid: String = "",
        artistName: String = "",
        page: Int = 1,
        limit: Int = 30,
    ): Pair<List<ArtistSong>, Boolean> = withContext(Dispatchers.IO) {
        if (!supports(platform)) return@withContext emptyList<ArtistSong>() to false
        val pageIndex = page.coerceAtLeast(1)
        val size = limit.coerceIn(1, 50)
        var id = artistId.trim().substringAfterLast("~")
        var mid = artistMid.trim().substringAfterLast("~")
        val name = artistName.trim()
        if (platform == MusicFreePlatforms.QQ && mid.isBlank() && name.isNotBlank()) {
            val hits = searchArtists(platform, name, 8)
            val hit = hits.firstOrNull { id.isNotBlank() && it.id == id }
                ?: hits.firstOrNull { SongText.sameTitle(it.name, name) }
                ?: hits.firstOrNull()
            if (hit != null) {
                mid = hit.mid
                if (id.isBlank()) id = hit.id
            }
        }
        if (platform != MusicFreePlatforms.QQ && id.isBlank() && name.isNotBlank()) {
            val hits = searchArtists(platform, name, 8)
            val hit = hits.firstOrNull { SongText.sameTitle(it.name, name) } ?: hits.firstOrNull()
            if (hit != null) id = hit.id
        }
        if (platform == MusicFreePlatforms.QQ) {
            if (mid.isBlank()) return@withContext emptyList<ArtistSong>() to false
        } else if (id.isBlank()) {
            return@withContext emptyList<ArtistSong>() to false
        }
        val key = "$platform\u0001$id\u0001$mid\u0001$pageIndex\u0001$size"
        artistSongsCache[key]?.let { return@withContext it }
        val result = once("artistSongs:$key") {
            val pair = when (platform) {
                MusicFreePlatforms.NETEASE -> neteaseArtistSongs(id, pageIndex, size)
                MusicFreePlatforms.QQ -> qqArtistSongs(mid, pageIndex, size)
                MusicFreePlatforms.KUGOU -> kugouArtistSongs(id, pageIndex, size, name)
                MusicFreePlatforms.KUWO -> kuwoArtistSongs(id, pageIndex, size)
                MusicFreePlatforms.MIGU -> miguArtistSongs(id, pageIndex, size)
                else -> emptyList<ArtistSong>() to false
            }
            pair.takeIf { it.first.isNotEmpty() }
        } ?: (emptyList<ArtistSong>() to false)
        if (result.first.isNotEmpty()) {
            if (artistSongsCache.size > MAX_CACHE) artistSongsCache.clear()
            artistSongsCache[key] = result
        }
        result
    }

    private fun neteaseArtistSongs(id: String, page: Int, limit: Int): Pair<List<ArtistSong>, Boolean> {
        val offset = (page - 1) * limit
        val url = "https://music.163.com/api/v1/artist/songs?id=$id&limit=$limit&offset=$offset&order=hot"
        val root = json(url, mapOf("Referer" to "https://music.163.com/"))
            ?: return emptyList<ArtistSong>() to false
        val arr = root.optJSONArray("songs") ?: return emptyList<ArtistSong>() to false
        val songs = (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val songId = text(item, "id")
            if (songId.isBlank()) return@mapNotNull null
            val album = item.optJSONObject("album")
            val artists = item.optJSONArray("artists")?.let { list ->
                (0 until list.length()).mapNotNull { j ->
                    val artist = list.optJSONObject(j) ?: return@mapNotNull null
                    text(artist, "name").takeIf { it.isNotBlank() }
                }
            }.orEmpty()
            ArtistSong(
                id = songId,
                title = text(item, "name"),
                artist = artists.joinToString("&"),
                album = album?.let { text(it, "name") }.orEmpty(),
                albumId = album?.let { text(it, "id") }.orEmpty(),
                cover = album?.let { text(it, "picUrl", "blurPicUrl") }.orEmpty(),
                durationMs = item.optLong("duration", 0L),
                raw = item,
            )
        }.distinctBy { it.id }
        val hasMore = songs.isNotEmpty() && root.optBoolean("more", false)
        return songs to hasMore
    }

    private fun qqArtistSongs(mid: String, page: Int, limit: Int): Pair<List<ArtistSong>, Boolean> {
        val begin = (page - 1) * limit
        val payload = JSONObject()
            .put("comm", JSONObject().put("ct", 24).put("qq", "0"))
            .put(
                "req_0",
                JSONObject()
                    .put("module", "musichall.song_list_server")
                    .put("method", "GetSingerSongList")
                    .put(
                        "param",
                        JSONObject()
                            .put("singerMid", mid)
                            .put("begin", begin)
                            .put("num", limit)
                            .put("order", 1),
                    ),
            )
        val root = json(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Uri.encode(payload.toString()),
            mapOf("Referer" to "https://y.qq.com/"),
        ) ?: return emptyList<ArtistSong>() to false
        val data = root.optJSONObject("req_0")?.optJSONObject("data")
            ?: return emptyList<ArtistSong>() to false
        val arr = data.optJSONArray("songList") ?: return emptyList<ArtistSong>() to false
        val songs = (0 until arr.length()).mapNotNull { i ->
            val info = arr.optJSONObject(i)?.optJSONObject("songInfo") ?: return@mapNotNull null
            val songMid = text(info, "mid")
            if (songMid.isBlank()) return@mapNotNull null
            val album = info.optJSONObject("album")
            val albumName = album?.let { text(it, "name", "title") }.orEmpty()
            val albumMid = album?.let { text(it, "mid") }.orEmpty()
            val albumId = album?.let { text(it, "id") }.orEmpty()
            val artists = info.optJSONArray("singer")?.let { list ->
                (0 until list.length()).mapNotNull { j ->
                    val singer = list.optJSONObject(j) ?: return@mapNotNull null
                    text(singer, "name").takeIf { it.isNotBlank() }
                }
            }.orEmpty()
            val cover = if (albumMid.isBlank()) {
                ""
            } else {
                "https://y.gtimg.cn/music/photo_new/T002R1200x1200M000$albumMid.jpg"
            }
            ArtistSong(
                id = songMid,
                title = text(info, "name").ifBlank { text(info, "title") },
                artist = artists.joinToString(", "),
                album = albumName,
                albumId = albumId,
                albumMid = albumMid,
                cover = cover,
                durationMs = info.optLong("interval", 0L) * 1000L,
                raw = info,
            )
        }.distinctBy { it.id }
        val total = data.optInt("totalNum", 0)
        val hasMore = songs.isNotEmpty() &&
            if (total > 0) begin + songs.size < total else songs.size >= limit
        return songs to hasMore
    }

    private fun kuwoArtistSongs(id: String, page: Int, limit: Int): Pair<List<ArtistSong>, Boolean> {
        val url = "https://search.kuwo.cn/r.s?pn=${page - 1}&rn=$limit&artistid=$id&stype=artist2music" +
            "&sortby=0&alflac=1&show_copyright_off=1&pcmp4=1&encoding=utf8&plat=pc" +
            "&thost=search.kuwo.cn&vipver=MUSIC_9.1.1.2_BCS2&devid=38668888&newver=1&pcjson=1"
        val root = json(url, mapOf("Referer" to "https://www.kuwo.cn/"))
            ?: return emptyList<ArtistSong>() to false
        val arr = root.optJSONArray("musiclist") ?: return emptyList<ArtistSong>() to false
        val songs = (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val rid = text(item, "musicrid", "rid")
            if (rid.isBlank()) return@mapNotNull null
            val short = text(item, "web_albumpic_short")
            val cover = if (short.isBlank()) {
                ""
            } else {
                "https://img1.kuwo.cn/star/albumcover/800/" + short.substringAfter("/")
            }
            ArtistSong(
                id = rid,
                title = text(item, "name"),
                artist = text(item, "artist"),
                album = text(item, "album"),
                albumId = text(item, "albumid"),
                cover = cover,
                durationMs = text(item, "duration").toLongOrNull()?.times(1000L) ?: 0L,
                raw = item,
            )
        }.distinctBy { it.id }
        val total = text(root, "total").toIntOrNull() ?: 0
        val offset = (page - 1) * limit
        val hasMore = songs.isNotEmpty() &&
            if (total > 0) offset + songs.size < total else songs.size >= limit
        return songs to hasMore
    }

    private suspend fun kugouArtistSongs(
        id: String,
        page: Int,
        limit: Int,
        artistName: String,
    ): Pair<List<ArtistSong>, Boolean> {
        val url = "http://mobilecdn.kugou.com/api/v3/singer/song?singerid=$id" +
            "&page=$page&pagesize=$limit&plat=0&version=8000"
        val root = json(url) ?: return emptyList<ArtistSong>() to false
        val data = root.optJSONObject("data") ?: return emptyList<ArtistSong>() to false
        val arr = data.optJSONArray("info") ?: return emptyList<ArtistSong>() to false
        val songs = (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val hash = text(item, "hash").uppercase()
            if (hash.isBlank()) return@mapNotNull null
            val filename = text(item, "filename")
            val cut = filename.indexOf(" - ")
            val rawTitle = if (cut > 0) filename.substring(cut + 3).trim() else filename
            val artist = if (cut > 0) filename.substring(0, cut).trim() else artistName
            val trans = item.optJSONObject("trans_param")
            val suffix = trans?.let { text(it, "songname_suffix") }.orEmpty()
            val title = if (suffix.isNotBlank() && rawTitle.endsWith(suffix)) {
                rawTitle.removeSuffix(suffix).trim()
            } else {
                rawTitle
            }
            val rawCover = trans?.let { text(it, "union_cover") }.orEmpty()
            val cover = if (rawCover.isBlank()) "" else rawCover.replace("{size}", "800")
            ArtistSong(
                id = hash,
                title = title,
                artist = artist,
                album = text(item, "album_name"),
                albumId = text(item, "album_id"),
                cover = cover,
                durationMs = item.optLong("duration", 0L) * 1000L,
                raw = item,
            )
        }.distinctBy { it.id }
        val filled = songs.map { song ->
            if (song.cover.isNotBlank() || song.albumId.isBlank()) {
                song
            } else {
                val cover = albumCover(MusicFreePlatforms.KUGOU, song.albumId)
                if (cover.isBlank()) song else song.copy(cover = cover)
            }
        }
        val total = data.optInt("total", 0)
        val offset = (page - 1) * limit
        val hasMore = filled.isNotEmpty() &&
            if (total > 0) offset + filled.size < total else filled.size >= limit
        return filled to hasMore
    }

    private fun miguArtistSongs(id: String, page: Int, limit: Int): Pair<List<ArtistSong>, Boolean> {
        val url = "https://app.c.nf.migu.cn/bmw/singer/song/v1.0?pageNo=$page&singerId=$id&type=1"
        val root = json(url) ?: return emptyList<ArtistSong>() to false
        val blocks = root.optJSONObject("data")?.optJSONArray("contents")
            ?: return emptyList<ArtistSong>() to false
        val out = ArrayList<ArtistSong>()
        for (i in 0 until blocks.length()) {
            val rows = blocks.optJSONObject(i)?.optJSONArray("contents") ?: continue
            for (j in 0 until rows.length()) {
                val entry = rows.optJSONObject(j) ?: continue
                val song = entry.optJSONObject("songItem") ?: continue
                val contentId = text(song, "contentId").ifBlank { text(entry, "resId") }
                if (contentId.isBlank()) continue
                val title = text(song, "songName").ifBlank { text(entry, "txt") }
                val singers = song.optJSONArray("singerList")?.let { list ->
                    (0 until list.length()).mapNotNull { k ->
                        val singer = list.optJSONObject(k) ?: return@mapNotNull null
                        text(singer, "name").takeIf { it.isNotBlank() }
                    }
                }.orEmpty()
                val artist = singers.joinToString("/").ifBlank { text(entry, "txt2") }
                val img = text(song, "img1", "img3", "img2").ifBlank { text(entry, "img") }
                val cover = when {
                    img.startsWith("http://", true) || img.startsWith("https://", true) -> img
                    img.startsWith("//") -> "https:$img"
                    img.startsWith("/") -> "https://d.musicapp.migu.cn$img"
                    else -> ""
                }
                out += ArtistSong(
                    id = contentId,
                    title = title,
                    artist = artist,
                    album = text(song, "album").ifBlank { text(entry, "txt3") },
                    albumId = text(song, "albumId"),
                    cover = cover,
                    durationMs = song.optLong("duration", 0L) * 1000L,
                    raw = song,
                )
            }
        }
        val songs = out.distinctBy { it.id }
        return songs to false
    }

    private fun miguProfile(id: String): ArtistProfile? {
        val url = "https://app.c.nf.migu.cn/bmw/singer/info/v1.0?singerId=$id"
        val root = json(url) ?: return null
        val blocks = root.optJSONObject("data")?.optJSONArray("contents") ?: return null
        var name = ""
        var avatar = ""
        var songCount = 0
        var albumCount = 0
        for (i in 0 until blocks.length()) {
            val block = blocks.optJSONObject(i) ?: continue
            val rows = block.optJSONArray("contents") ?: continue
            when (block.optString("view")) {
                "ZJ-SingerDetail-Scroll" -> {
                    val item = rows.optJSONObject(0) ?: continue
                    name = text(item, "txt")
                    avatar = text(item, "img3", "img2", "img")
                }
                "ZJ-Tab-Scroll" -> {
                    for (j in 0 until rows.length()) {
                        val tab = rows.optJSONObject(j) ?: continue
                        val count = text(tab, "txt2").toIntOrNull() ?: 0
                        when (text(tab, "action")) {
                            "song" -> songCount = count
                            "album" -> albumCount = count
                        }
                    }
                }
            }
        }
        if (name.isBlank()) return null
        return ArtistProfile(
            id = id,
            mid = "",
            name = name,
            avatar = avatar,
            brief = miguBrief(id),
            songCount = songCount,
            albumCount = albumCount,
        )
    }

    private fun miguBrief(id: String): String {
        val url = "https://app.c.nf.migu.cn/bmw/singer/index/v1.0?singerId=$id"
        val root = json(url) ?: return ""
        val blocks = root.optJSONObject("data")?.optJSONArray("contents") ?: return ""
        for (i in 0 until blocks.length()) {
            val block = blocks.optJSONObject(i) ?: continue
            if (block.optString("view") != "ZJ-Singer-Intro-Scroll") continue
            val first = block.optJSONArray("contents")?.optJSONObject(0) ?: continue
            return text(first, "txt2")
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
        }
        return ""
    }

    suspend fun albumCover(platform: String, albumId: String, albumMid: String = ""): String =
        withContext(Dispatchers.IO) {
            if (albumId.isBlank() || !supports(platform)) return@withContext ""
            val key = "$platform\u0001$albumId\u0001$albumMid"
            covers[key]?.let { return@withContext it }
            val cover = once("cover:$key") {
                when (platform) {
                    MusicFreePlatforms.NETEASE -> neteaseAlbumCover(albumId)
                    MusicFreePlatforms.QQ -> if (albumMid.isBlank()) "" else
                        "https://y.gtimg.cn/music/photo_new/T002R1200x1200M000$albumMid.jpg"
                    MusicFreePlatforms.KUGOU -> kugouAlbumCover(albumId)
                    MusicFreePlatforms.MIGU -> miguAlbumCover(albumId)
                    else -> ""
                }?.takeIf { it.isNotBlank() }
            } ?: return@withContext ""
            if (covers.size > MAX_CACHE) covers.clear()
            covers[key] = cover
            cover
        }

    private fun neteaseAlbumCover(albumId: String): String? {
        val url = "https://music.163.com/api/v1/album/$albumId"
        val root = json(url, mapOf("Referer" to "https://music.163.com/")) ?: return null
        root.optJSONObject("album")?.let { album ->
            text(album, "picUrl").takeIf { it.isNotBlank() }?.let { return it }
        }
        val songs = root.optJSONArray("songs") ?: return null
        for (i in 0 until songs.length()) {
            val al = songs.optJSONObject(i)?.optJSONObject("al") ?: continue
            val pic = text(al, "picUrl")
            if (pic.isNotBlank()) return pic
        }
        return null
    }

    private fun kugouAlbumCover(albumId: String): String? {
        val url = "http://mobilecdn.kugou.com/api/v3/album/info?albumid=$albumId&plat=0&version=8000"
        val root = json(url) ?: return null
        val data = root.optJSONObject("data") ?: return null
        return text(data, "imgurl").replace("{size}", "1200").takeIf { it.isNotBlank() }
    }

    private fun miguAlbumCover(albumId: String): String? {
        if (albumId == MIGU_SINGLE_ALBUM) return null
        val url = "https://app.c.nf.migu.cn/MIGUM3.0/resource/album/v2.0?albumId=$albumId"
        val root = json(url) ?: return null
        val items = root.optJSONObject("data")?.optJSONArray("imgItems") ?: return null
        return miguTopImage(items).takeIf { it.isNotBlank() }
    }

    private fun parseMiguDuration(raw: String): Long {
        if (raw.isBlank()) return 0L
        raw.toLongOrNull()?.let { return it }
        val parts = raw.split(':')
        val total = when (parts.size) {
            3 -> (parts[0].toLongOrNull() ?: 0L) * 3600L +
                (parts[1].toLongOrNull() ?: 0L) * 60L +
                (parts[2].toLongOrNull() ?: 0L)
            2 -> (parts[0].toLongOrNull() ?: 0L) * 60L + (parts[1].toLongOrNull() ?: 0L)
            else -> 0L
        }
        return total
    }

    suspend fun miguAlbumDurations(albumId: String): Map<String, Long> = withContext(Dispatchers.IO) {
        if (albumId.isBlank()) return@withContext emptyMap<String, Long>()
        miguDurations[albumId]?.let { return@withContext it }
        val out = HashMap<String, Long>()
        for (page in 1..8) {
            val url = "https://app.c.nf.migu.cn/MIGUM3.0/resource/album/song/v2.0" +
                "?albumId=$albumId&pageNo=$page"
            val data = json(url)?.optJSONObject("data") ?: break
            val list = data.optJSONArray("songList") ?: break
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val id = text(item, "contentId").ifBlank { text(item, "songId") }
                val seconds = parseMiguDuration(text(item, "duration", "length"))
                if (id.isNotBlank() && seconds > 0L) out[id] = seconds * 1000L
            }
            if (!data.optBoolean("hasNext", false)) break
        }
        if (out.isNotEmpty() && miguDurations.size < MAX_CACHE) miguDurations[albumId] = out
        out
    }

    private fun shareNumericId(platform: String, id: String): String? =
        id.trim()
            .removePrefix("${platform}_")
            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) }

    fun shareLink(platform: String, id: String, mid: String = ""): String? = when (platform) {
        MusicFreePlatforms.NETEASE ->
            shareNumericId(platform, id)?.let { "https://music.163.com/song?id=$it" }
        MusicFreePlatforms.QQ -> {
            val songMid = mid.trim().removePrefix("qq_").ifBlank { id.trim().removePrefix("qq_") }
            songMid.takeIf { it.isNotEmpty() && it.all(Char::isLetterOrDigit) }
                ?.let { "https://y.qq.com/n/ryqq/songDetail/$it" }
        }
        MusicFreePlatforms.KUWO ->
            shareNumericId(platform, id)?.let { "https://www.kuwo.cn/play_detail/$it" }
        MusicFreePlatforms.QISHUI ->
            shareNumericId(platform, id)?.let { "https://music.douyin.com/qishui/share/track?track_id=$it" }
        else -> null
    }

    fun clear() {
        profiles.clear()
        artistSongsCache.clear()
        hits.clear()
        qqCounts.clear()
        qqAlbumCounts.clear()
        albumSizeCache.clear()
        miguDurations.clear()
        covers.clear()
        locks.clear()
    }

    private fun json(url: String, headers: Map<String, String> = emptyMap()): JSONObject? {
        val raw = HttpClient.text(
            url, CONNECT_MS, READ_MS,
            headers + ("User-Agent" to UA) + ("Accept" to "application/json, text/plain, */*"),
        ) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun text(node: JSONObject, vararg keys: String): String {
        for (key in keys) {
            when (val value = node.opt(key)) {
                is String -> if (value.isNotBlank()) return value
                is Number -> return value.toString()
            }
        }
        return ""
    }

    private fun lenientArray(raw: String, key: String): List<String> {
        val keyAt = raw.indexOf("'$key':")
        if (keyAt < 0) return emptyList()
        val open = raw.indexOf('[', keyAt)
        if (open < 0) return emptyList()
        val out = ArrayList<String>()
        var depth = 0
        var start = -1
        var quoted = false
        for (i in open + 1 until raw.length) {
            val ch = raw[i]
            if (quoted) {
                if (ch == '\'') quoted = false
                continue
            }
            when (ch) {
                '\'' -> quoted = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && start >= 0) {
                        out += raw.substring(start, i + 1)
                        start = -1
                    }
                }
                ']' -> if (depth == 0) return out
            }
        }
        return out
    }

    private fun field(block: String, key: String): String {
        val match = Regex("""'$key'\s*:\s*'([^']*)'""").find(block) ?: return ""
        return unescape(match.groupValues[1])
    }

    private fun unescape(raw: String): String = raw
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .let { SongText.decode(it) }

    private fun md5(raw: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
