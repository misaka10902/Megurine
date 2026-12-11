package moe.megurine.music.music

import android.net.Uri
import android.util.Base64
import java.io.File
import java.math.BigInteger
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.megurine.music.HyperApp
import org.json.JSONArray
import org.json.JSONObject

private object CoverUrls {
    fun isHttp(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    fun isLocal(url: String): Boolean =
        url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/")

    fun secure(url: String): String {
        if (url.startsWith("//")) return "https:$url"
        if (url.startsWith("http://", ignoreCase = true) && isNeteaseImageHost(url)) {
            return "https://" + url.substring(7)
        }
        return url
    }

    fun hasOwnSizing(url: String): Boolean =
        url.contains("param=", ignoreCase = true) ||
            url.contains("imageView=", ignoreCase = true) ||
            url.contains("thumbnail=", ignoreCase = true)

    fun fromSource(raw: String): String = when {
        raw.isBlank() -> ""
        raw.startsWith("//") -> "https:$raw"
        isHttp(raw) -> secure(raw)
        else -> raw
    }

    fun sized(url: String, size: Int): String {
        if (url.isBlank()) return ""
        if (isLocal(url) || !isHttp(url)) return url
        val secureUrl = secure(url)
        if (hasOwnSizing(secureUrl)) return secureUrl
        val separator = if (secureUrl.contains("?")) "&" else "?"
        return "$secureUrl${separator}param=${size}y$size"
    }

    fun plainFallback(url: String): String {
        if (url.isBlank() || !isHttp(url)) return ""
        val secureUrl = secure(url)
        if (!isNeteaseImageHost(secureUrl)) return ""
        return secureUrl.substringBefore('?')
    }

    private fun isNeteaseImageHost(url: String): Boolean {
        val start = url.indexOf("://")
        if (start <= 0) return false
        val rest = url.substring(start + 3)
        val end = rest.indexOf('/').let { if (it < 0) rest.length else it }
        val host = rest.substring(0, end).substringBefore(':').lowercase()
        return host == "music.126.net" || host.endsWith(".music.126.net")
    }
}

private object HanFold {
    private val cache = ConcurrentHashMap<String, String>()

    private val transliterator: android.icu.text.Transliterator? = runCatching {
        android.icu.text.Transliterator.getInstance("Traditional-Simplified")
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

    fun fold(text: String): String {
        if (text.isEmpty()) return text
        cache[text]?.let { return it }
        val base = transliterator?.let { engine ->
            runCatching { synchronized(engine) { engine.transliterate(text) } }.getOrDefault(text)
        } ?: text
        val mapped = if (base.any { it in JAPANESE }) {
            buildString(base.length) { for (ch in base) append(JAPANESE[ch] ?: ch) }
        } else {
            base
        }
        if (cache.size > 8192) cache.clear()
        cache[text] = mapped
        return mapped
    }
}

internal object SongMatch {
    const val THRESHOLD = 0.80f

    private const val TITLE_GATE = 0.70f

    private const val ARTIST_GATE = 0.55f

    private const val DURATION_FAR_MS = 15_000L

    private val DERIVATIVE_MARKERS = listOf(
        "翻唱", "翻自", "翻录", "伴奏", "offvocal", "off vocal", "instrumental", "karaoke",
        "ok版", "cover", "covered", "tribute", "remix", "nightcore",
        "女声版", "男声版", "童声版", "抖音", "铃声", "串烧", "降调", "升调",
        "慢摇", "电音", "dj版",
    )

    class Target(
        val title: String,
        val artists: List<String>,
        val album: String = "",
        val durationMs: Long = 0L,
    )

    fun targetOf(song: Song): Target =
        Target(song.name, song.artists, song.album, song.durationMs)

    fun targetOf(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
    ): Target = Target(title, splitArtists(artist), album, durationMs)

    private val ARTIST_SEPARATORS = Regex("""[/／、,，;；]|[&＆]""")

    fun splitArtists(raw: String): List<String> =
        raw.split(ARTIST_SEPARATORS)
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "未知艺术家" }
            .distinct()

    fun score(target: Target, song: Song): Float =
        score(target, song.name, song.artists, song.album, song.durationMs)

    fun score(
        target: Target,
        title: String,
        artists: List<String>,
        album: String,
        durationMs: Long = 0L,
    ): Float {
        val titleKey = normalize(target.title)
        if (titleKey.isEmpty()) return 0f

        if (isDerivative(target.title, title) || isDerivative(target.album, album)) return 0f
        val titleScore = similarity(titleKey, normalize(title))
        if (titleScore < TITLE_GATE) return 0f

        val artistKeys = target.artists.map { normalize(it) }.filter { it.isNotEmpty() }
        val artistScore = if (artistKeys.isEmpty()) 1f else artistMatch(artistKeys, artists)
        if (artistKeys.isNotEmpty() && artistScore < ARTIST_GATE) return 0f

        val albumKey = albumKeyOf(target.album)
        val albumScore = if (albumKey.isEmpty()) -1f else albumMatch(albumKey, album)

        if (target.durationMs > 0L && durationMs > 0L &&
            kotlin.math.abs(target.durationMs - durationMs) > DURATION_FAR_MS
        ) return 0f

        val total = when {
            artistKeys.isEmpty() -> titleScore * 0.9f

            albumScore < 0f -> titleScore * 0.55f + artistScore * 0.45f
            else -> titleScore * 0.50f + artistScore * 0.35f + albumScore * 0.15f
        }
        return total.coerceIn(0f, 1f)
    }

    fun pick(target: Target, songs: List<Song>, minScore: Float = THRESHOLD): Song? {
        var best: Song? = null
        var bestScore = 0f
        for (song in songs) {
            val value = score(target, song)
            if (value > bestScore) {
                bestScore = value
                best = song
            }
        }
        return best.takeIf { bestScore >= minScore }
    }

    private val BRACKETS = Regex("""[（(][^）)]*[）)]|[\[【][^\]】]*[\]】]""")

    private val NOISE = listOf(
        "feat", "ft", "instrumental", "karaoke", "explicit", "remix", "cover",
        "live", "version", "伴奏", "官方版", "正式版", "豪华版", "升级版", "翻唱",
        "纯音乐", "现场版", "版",
    )

    fun normalize(raw: String): String {
        if (raw.isEmpty()) return ""
        var text = BRACKETS.replace(raw.lowercase(), "")

        text = HanFold.fold(text)
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val c = if (ch.code in 0xFF01..0xFF5E) Char(ch.code - 0xFEE0) else ch
            if (c.isLetterOrDigit()) sb.append(c)
        }
        text = sb.toString()
        var trimmed = true
        while (trimmed) {
            trimmed = false
            for (word in NOISE) {
                if (text.length > word.length && text.endsWith(word)) {
                    text = text.dropLast(word.length)
                    trimmed = true
                }
            }
        }
        return text
    }

    private fun albumKeyOf(album: String): String {
        val text = album.trim()
        if (text.isEmpty() || text.startsWith("未知")) return ""
        return normalize(text)
    }

    fun similarity(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f
        val short = if (a.length <= b.length) a else b
        val long = if (a.length <= b.length) b else a
        if (long.contains(short)) return 0.75f + 0.25f * short.length / long.length
        val pool = long.toCharArray()
        var common = 0
        for (ch in short) {
            for (i in pool.indices) {
                if (pool[i] == ch) {
                    pool[i] = ' '
                    common++
                    break
                }
            }
        }
        return 0.6f * common / long.length
    }

    private fun artistMatch(targetKeys: List<String>, candidates: List<String>): Float {
        if (targetKeys.isEmpty()) return 1f
        if (candidates.isEmpty()) return 0f
        val keys = candidates.map { normalize(it) }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) return 0f
        val scores = targetKeys.map { targetKey -> keys.maxOf { artistNameScore(it, targetKey) } }

        if (scores.first() < 0.88f) return 0f
        if (scores.all { it > 0f }) return scores.average().toFloat()

        return 0.70f
    }

    private fun artistNameScore(key: String, targetKey: String): Float {
        if (key == targetKey) return 1f
        if (key.contains(targetKey) && isAliasResidue(key, targetKey)) return 0.92f
        if (targetKey.contains(key) && isAliasResidue(targetKey, key)) return 0.90f
        return 0f
    }

    private fun isAliasResidue(longer: String, shorter: String): Boolean {
        val index = longer.indexOf(shorter)
        if (index < 0) return false
        val residue = longer.removeRange(index, index + shorter.length)
        if (residue.isEmpty()) return true
        return residue.all { it.code < 128 }
    }

    private fun isDerivative(targetText: String, candidateText: String): Boolean {
        if (candidateText.isEmpty()) return false
        val target = targetText.lowercase()
        val candidate = candidateText.lowercase()
        for (marker in DERIVATIVE_MARKERS) {
            if (candidate.contains(marker) && !target.contains(marker)) return true
        }
        return false
    }

    private fun albumMatch(targetKey: String, album: String): Float {
        val key = albumKeyOf(album)
        if (key.isEmpty()) return -1f
        return similarity(targetKey, key)
    }
}

private object NeteaseApi {
    private const val BASE = "https://music.163.com"

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    private const val NONCE = "0CoJUm6Qyw8W8jud"
    private const val PUB_KEY = "010001"
    private const val MODULUS =
        "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d" +
            "2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46" +
            "bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"
    private const val IV = "0102030405060708"
    private const val SECRET_ALPHABET = "012345679abcdef"

    private fun fakeIp(): String = "113.108.${Random.nextInt(256)}.${Random.nextInt(256)}"

    private fun randomSecret(size: Int): String =
        (0 until size).map { SECRET_ALPHABET[Random.nextInt(SECRET_ALPHABET.length)] }.joinToString("")

    private fun visitorCookie(): String {
        val nuid = (0 until 32).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")
        return "os=pc; appver=2.9.7; mode=31; _ntes_nuid=$nuid; " +
            "_ntes_nnid3=$nuid,${System.currentTimeMillis()}; NMTID=0;"
    }

    private fun aesEncrypt(text: String, key: String): String {
        val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
            javax.crypto.spec.IvParameterSpec(IV.toByteArray(Charsets.UTF_8)),
        )
        return Base64.encodeToString(cipher.doFinal(text.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun rsaEncrypt(secKey: String): String {
        val m = BigInteger(1, secKey.reversed().toByteArray(Charsets.UTF_8))
        val e = BigInteger(PUB_KEY, 16)
        val n = BigInteger(MODULUS, 16)
        return m.modPow(e, n).toString(16).padStart(256, '0')
    }

    private fun weapi(data: JSONObject): String {
        val secKey = randomSecret(16)
        val enc1 = aesEncrypt(data.toString(), NONCE)
        val enc2 = aesEncrypt(enc1, secKey)
        return "params=" + URLEncoder.encode(enc2, "UTF-8") + "&encSecKey=" + rsaEncrypt(secKey)
    }

    private fun post(url: String, body: String, timeoutMs: Int = 12_000): String? =
        HttpClient.post(
            url, body, timeoutMs, timeoutMs,
            mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "User-Agent" to UA,
                "Referer" to "$BASE/",
                "Origin" to BASE,
                "X-Real-IP" to fakeIp(),
                "X-Forwarded-For" to fakeIp(),
                "Cookie" to visitorCookie(),
                "Accept" to "application/json, text/plain, */*",
            ),
        )

    private fun getJson(url: String, timeoutMs: Int = 15_000): String? =
        HttpClient.text(
            url, timeoutMs, timeoutMs,
            mapOf(
                "User-Agent" to UA,
                "Referer" to "$BASE/",
                "Cookie" to visitorCookie(),
                "Accept" to "application/json, text/plain, */*",
            ),
        )

    private fun weapiPost(path: String, data: JSONObject, timeoutMs: Int = 15_000): JSONObject? {
        val raw = post("$BASE$path", weapi(data), timeoutMs) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun apiGet(
        path: String,
        params: Map<String, String> = emptyMap(),
        timeoutMs: Int = 15_000,
    ): JSONObject? {
        val query = params.entries.joinToString("&") { (k, v) ->
            k + "=" + URLEncoder.encode(v, "UTF-8")
        }
        val url = if (query.isEmpty()) "$BASE$path" else "$BASE$path?$query"
        val raw = getJson(url, timeoutMs) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun officialSearchRaw(type: Int, keyword: String, offset: Int, limit: Int): String? {
        val query = listOf(
            "s" to keyword,
            "type" to type.toString(),
            "offset" to offset.coerceAtLeast(0).toString(),
            "limit" to limit.toString(),
        ).joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val viaGet = getJson("$BASE/api/search/get?$query")
        if (viaGet != null && viaGet.trimStart().startsWith("{")) return viaGet
        return post("$BASE/api/search/pc", query)
    }

    suspend fun searchArtists(keyword: String, limit: Int = 20): List<StreamApi.SearchArtist> =
        withContext(Dispatchers.IO) {
            val kw = keyword.trim()
            if (kw.isBlank()) return@withContext emptyList()
            val raw = officialSearchRaw(100, kw, 0, limit) ?: return@withContext emptyList()
            parseArtists(raw, kw)
        }

    private fun parseArtists(raw: String, keyword: String): List<StreamApi.SearchArtist> =
        runCatching {
            val target = SongMatch.normalize(keyword)
            val result = JSONObject(raw).optJSONObject("result") ?: return@runCatching emptyList()
            val arr = result.optJSONArray("artists") ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val a = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = a.optString("id").ifBlank { return@mapNotNull null }
                StreamApi.SearchArtist(
                    id = id,
                    name = a.optString("name").ifBlank { return@mapNotNull null },
                    avatar = CoverUrls.secure(a.optString("picUrl").orEmpty()),
                    songCount = a.optInt("musicSize", 0),
                )
            }.sortedWith(
                compareByDescending<StreamApi.SearchArtist> {
                    target.isNotEmpty() && SongMatch.normalize(it.name) == target
                }.thenByDescending { it.songCount },
            ).distinctBy { it.id }
        }.getOrDefault(emptyList())

    suspend fun searchAlbums(keyword: String, limit: Int = 20): List<StreamApi.SearchAlbum> =
        withContext(Dispatchers.IO) {
            val kw = keyword.trim()
            if (kw.isBlank()) return@withContext emptyList()
            val raw = officialSearchRaw(10, kw, 0, limit) ?: return@withContext emptyList()
            parseAlbums(raw)
        }

    suspend fun searchSongs(keyword: String, limit: Int = 50): List<Song> =
        withContext(Dispatchers.IO) {
            val kw = keyword.trim()
            if (kw.isBlank()) return@withContext emptyList()
            val raw = officialSearchRaw(1, kw, 0, limit) ?: return@withContext emptyList()
            runCatching {
                val songs = JSONObject(raw).optJSONObject("result")?.optJSONArray("songs")
                    ?: return@runCatching emptyList()
                parseSongArray(songs)
            }.getOrDefault(emptyList())
        }

    private fun parseAlbums(raw: String): List<StreamApi.SearchAlbum> = runCatching {
        val result = JSONObject(raw).optJSONObject("result") ?: return@runCatching emptyList()
        val arr = result.optJSONArray("albums") ?: return@runCatching emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val a = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = a.optString("id").ifBlank { return@mapNotNull null }
            val name = a.optString("name").ifBlank { return@mapNotNull null }
            StreamApi.SearchAlbum(
                id = id,
                name = name,
                artist = albumArtistText(a),
                cover = CoverUrls.secure(a.optString("picUrl").orEmpty()),
                size = a.optInt("size", 0),
            )
        }
    }.getOrDefault(emptyList())

    private val artistIdCache = ConcurrentHashMap<String, String>()
    private val artistInfoCache = ConcurrentHashMap<String, StreamApi.ArtistInfo>()
    private val artistIntroCache = ConcurrentHashMap<String, StreamApi.ArtistInfoIntro>()

    suspend fun resolveArtistId(name: String): String = withContext(Dispatchers.IO) {
        val target = SongMatch.normalize(name)
        if (target.isEmpty()) return@withContext ""
        artistIdCache[target]?.let { return@withContext it }
        val raw = officialSearchRaw(100, name.trim(), 0, 20) ?: return@withContext ""
        runCatching {
            val arr = JSONObject(raw).optJSONObject("result")?.optJSONArray("artists")
                ?: return@runCatching ""
            var id = ""
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val candidateId = a.optString("id").ifBlank {
                    a.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty()
                }
                if (candidateId.isBlank()) continue
                val candidate = SongMatch.normalize(a.optString("name"))
                if (candidate.isEmpty()) continue
                val same = candidate == target ||
                    (candidate.length >= 3 && target.length >= 3 &&
                        (candidate.startsWith(target) || target.startsWith(candidate)))
                if (!same) continue
                id = candidateId
                if (candidate == target) break
            }
            id
        }.getOrDefault("").also { if (it.isNotBlank()) artistIdCache[target] = it }
    }

    suspend fun artistInfo(artistId: String, artistName: String = ""): StreamApi.ArtistInfo? =
        withContext(Dispatchers.IO) {
            val id = artistId.ifBlank { resolveArtistId(artistName) }
            if (id.isBlank()) return@withContext artistFallback(artistName)
            artistInfoCache[id]?.let { return@withContext it }
            val root = apiGet("/api/v1/artist/$id", timeoutMs = 18_000)
                ?: weapiPost("/weapi/v1/artist/$id", JSONObject(), timeoutMs = 18_000)
            val artist = root?.optJSONObject("artist")
            if (artist == null) return@withContext artistFallback(artistName, id)
            val hot = root.optJSONArray("hotSongs")
            StreamApi.ArtistInfo(
                id = id,
                name = artist.optString("name").ifBlank { artistName },
                avatar = CoverUrls.secure(artist.optString("picUrl").orEmpty()),
                brief = artist.optString("briefDesc").orEmpty(),
                songCount = artist.optInt("musicSize", hot?.length() ?: 0),
                albumCount = artist.optInt("albumSize", 0),
                hotSongs = parseSongArray(hot),
            ).also {
                if (artistInfoCache.size > 32) artistInfoCache.clear()
                artistInfoCache[id] = it
            }
        }

    private fun artistFallback(artistName: String, knownId: String = ""): StreamApi.ArtistInfo? {
        val target = SongMatch.normalize(artistName)
        if (target.isEmpty()) return null
        val hit = runCatching { parseArtistsRaw(artistName) }.getOrDefault(emptyList())
            .firstOrNull { SongMatch.normalize(it.name) == target }
            ?: return if (knownId.isNotBlank() && artistName.isNotBlank()) {
                StreamApi.ArtistInfo(id = knownId, name = artistName, avatar = "")
            } else {
                null
            }
        return StreamApi.ArtistInfo(
            id = hit.id,
            name = hit.name,
            avatar = hit.avatar,
            songCount = hit.songCount,
            hotSongs = emptyList(),
        )
    }

    private fun parseArtistsRaw(keyword: String): List<StreamApi.SearchArtist> {
        val raw = officialSearchRaw(100, keyword.trim(), 0, 30) ?: return emptyList()
        return parseArtists(raw, keyword)
    }

    suspend fun artistSongs(
        artistId: String,
        offset: Int,
        limit: Int = 100,
    ): Pair<List<Song>, Boolean> = withContext(Dispatchers.IO) {
        if (artistId.isBlank()) return@withContext emptyList<Song>() to false
        val page = requestArtistSongs(artistId, offset, limit)
            ?: return@withContext emptyList<Song>() to false
        val nextOffset = offset + page.songs.size
        page.songs to (page.more || (page.total > 0 && nextOffset < page.total))
    }

    private class ArtistSongPage(val songs: List<Song>, val more: Boolean, val total: Int)

    private fun requestArtistSongs(artistId: String, offset: Int, limit: Int): ArtistSongPage? {
        val params = mapOf(
            "id" to artistId,
            "limit" to limit.toString(),
            "offset" to offset.toString(),
            "order" to "hot",
            "total" to "true",
        )
        val root = apiGet("/api/v1/artist/songs", params, timeoutMs = 18_000) ?: weapiPost(
            "/weapi/v1/artist/songs",
            JSONObject()
                .put("id", artistId)
                .put("limit", limit)
                .put("offset", offset)
                .put("order", "hot")
                .put("total", true),
            timeoutMs = 18_000,
        ) ?: return null
        return ArtistSongPage(
            songs = parseSongArray(root.optJSONArray("songs")),
            more = root.optBoolean("more", false),
            total = root.optInt("total", 0),
        )
    }

    suspend fun artistAlbums(
        artistId: String,
        offset: Int,
        limit: Int = 30,
    ): Pair<List<StreamApi.ArtistAlbum>, Boolean> = withContext(Dispatchers.IO) {
        if (artistId.isBlank()) return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val params = mapOf(
            "limit" to limit.toString(),
            "offset" to offset.toString(),
            "total" to "true",
        )
        val root = apiGet("/api/artist/albums/$artistId", params, timeoutMs = 18_000)
            ?: weapiPost(
                "/weapi/artist/albums/$artistId",
                JSONObject().put("limit", limit).put("offset", offset).put("total", true),
                timeoutMs = 18_000,
            ) ?: return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val arr = root.optJSONArray("hotAlbums")
            ?: return@withContext emptyList<StreamApi.ArtistAlbum>() to false
        val list = (0 until arr.length()).mapNotNull { i ->
            val a = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = a.optString("id").ifBlank { return@mapNotNull null }
            val name = a.optString("name").ifBlank { return@mapNotNull null }
            val time = a.optLong("publishTime", 0L)
            StreamApi.ArtistAlbum(
                id = id,
                name = name,
                cover = CoverUrls.secure(a.optString("picUrl").orEmpty()),
                year = if (time > 0) {
                    SimpleDateFormat("yyyy", Locale.getDefault()).format(Date(time))
                } else {
                    ""
                },
                size = a.optInt("size", 0),
                artist = a.optJSONObject("artist")?.optString("name").orEmpty(),
            )
        }.distinctBy { it.id }
        list to root.optBoolean("more", false)
    }

    suspend fun artistIntro(artistId: String): StreamApi.ArtistInfoIntro = withContext(Dispatchers.IO) {
        if (artistId.isBlank()) return@withContext StreamApi.ArtistInfoIntro()
        artistIntroCache[artistId]?.let { return@withContext it }
        val root = getJson("$BASE/api/artist/introduction?id=$artistId", timeoutMs = 18_000)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: weapiPost(
                "/weapi/artist/introduction",
                JSONObject().put("id", artistId),
                timeoutMs = 18_000,
            ) ?: return@withContext StreamApi.ArtistInfoIntro()
        val brief = root.optString("briefDesc").orEmpty()
        val arr = root.optJSONArray("introduction")
        val sections = if (arr == null) {
            emptyList()
        } else {
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val text = o.optString("txt").trim()
                if (text.isEmpty()) return@mapNotNull null
                StreamApi.ArtistInfoSection(o.optString("ti").trim(), text)
            }
        }
        StreamApi.ArtistInfoIntro(brief = brief, sections = sections).also {
            if (artistIntroCache.size > 32) artistIntroCache.clear()
            artistIntroCache[artistId] = it
        }
    }

    private val albumIdCache = ConcurrentHashMap<String, String>()
    private val albumInfoCache = ConcurrentHashMap<String, StreamApi.AlbumInfo>()

    private class AlbumCandidate(val id: String, val artist: String)

    suspend fun resolveAlbumId(albumName: String, artistName: String = ""): String? =
        withContext(Dispatchers.IO) {
            val name = foldNumerals(SongMatch.normalize(albumName))
            if (name.isEmpty()) return@withContext null
            val artists = trackArtists(artistName)
            val cacheKey = name + "|" + artists.sorted().joinToString("+")
            albumIdCache[cacheKey]?.let { return@withContext it }
            val candidates = albumCandidates(albumName, name, artistName)
            val picked = pickAlbum(candidates, artists)?.id ?: return@withContext null
            if (albumIdCache.size > 64) albumIdCache.clear()
            albumIdCache[cacheKey] = picked
            picked
        }

    private fun trackArtists(raw: String): List<String> =
        SongMatch.splitArtists(raw)
            .map { SongMatch.normalize(it) }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun pickAlbum(candidates: List<AlbumCandidate>, targets: List<String>): AlbumCandidate? {
        if (candidates.isEmpty()) return null
        if (targets.isEmpty() || targets.all(::isVariousArtists)) return candidates.first()
        val compilations = ArrayList<AlbumCandidate>()
        for (candidate in candidates) {
            val albumArtists = trackArtists(candidate.artist).filterNot(::isVariousArtists)
            if (albumArtists.isEmpty()) {
                compilations += candidate
                continue
            }
            if (artistHit(targets, albumArtists)) return candidate
        }
        return compilations.firstOrNull()
    }

    private fun isVariousArtists(value: String): Boolean =
        value == "va" || value == "variousartists" || value.startsWith("群星") ||
            value.contains("variousartist")

    private fun artistHit(targets: List<String>, albumArtists: List<String>): Boolean {
        for (target in targets) {
            for (albumArtist in albumArtists) {
                if (target == albumArtist) return true
                if (target.length >= 2 && albumArtist.length >= 2 &&
                    (target.contains(albumArtist) || albumArtist.contains(target))
                ) {
                    return true
                }
            }
        }
        return false
    }

    private suspend fun albumCandidates(
        albumName: String,
        normalized: String,
        artistName: String,
    ): List<AlbumCandidate> {
        val name = albumName.trim()
        if (name.isEmpty()) return emptyList()
        val lead = SongMatch.splitArtists(artistName).firstOrNull()?.trim().orEmpty()
        if (lead.isNotEmpty()) {
            val scoped = searchAlbums("$name $lead", normalized)
            if (scoped.isNotEmpty()) return scoped
        }
        return searchAlbums(name, normalized)
    }

    private suspend fun searchAlbums(keyword: String, normalized: String): List<AlbumCandidate> {
        val fromWeapi = runCatching { weapiAlbums(keyword, normalized) }.getOrNull().orEmpty()
        if (fromWeapi.isNotEmpty()) return fromWeapi
        return runCatching { officialAlbums(keyword, normalized) }.getOrNull().orEmpty()
    }

    private fun weapiAlbums(keyword: String, normalized: String): List<AlbumCandidate> {
        val root = weapiPost(
            "/weapi/cloudsearch/get/web",
            JSONObject()
                .put("s", keyword.trim())
                .put("type", 10)
                .put("limit", 30)
                .put("offset", 0)
                .put("total", true)
                .put("csrf_token", ""),
            timeoutMs = 15_000,
        ) ?: return emptyList()
        val arr = root.optJSONObject("result")?.optJSONArray("albums") ?: return emptyList()
        return albumCandidatesOf(arr, normalized)
    }

    private suspend fun officialAlbums(keyword: String, normalized: String): List<AlbumCandidate> {
        val raw = officialSearchRaw(10, keyword.trim(), 0, 30) ?: return emptyList()
        val arr = runCatching {
            JSONObject(raw).optJSONObject("result")?.optJSONArray("albums")
        }.getOrNull() ?: return emptyList()
        return albumCandidatesOf(arr, normalized)
    }

    private fun albumCandidatesOf(arr: JSONArray, normalized: String): List<AlbumCandidate> {
        val out = ArrayList<AlbumCandidate>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val id = a.optString("id").ifBlank {
                a.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty()
            }
            if (id.isEmpty() || out.any { it.id == id }) continue
            if (foldNumerals(SongMatch.normalize(a.optString("name"))) != normalized) continue
            out += AlbumCandidate(id, albumArtistOf(a))
        }
        return out
    }

    private fun albumArtistOf(a: JSONObject): String {
        val names = ArrayList<String>()
        a.optJSONObject("artist")?.optString("name")?.takeIf { it.isNotBlank() }?.let { names += it }
        val arr = a.optJSONArray("artists")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let { names += it }
            }
        }
        return names.distinct().joinToString(" / ")
    }

    private val cnDigits = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九")

    private fun foldNumerals(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = raw
        for (i in cnDigits.indices) {
            out = out.replace(cnDigits[i] + "十", (i + 2).toString() + "0")
        }
        for (i in cnDigits.indices) {
            out = out.replace("十" + cnDigits[i], "1" + (i + 1))
        }
        out = out.replace("十", "10")
        for (i in cnDigits.indices) {
            out = out.replace(cnDigits[i], (i + 1).toString())
        }
        return out.replace("零", "0").replace("〇", "0")
    }

    suspend fun albumInfo(albumId: String): StreamApi.AlbumInfo? = withContext(Dispatchers.IO) {
        if (albumId.isBlank()) return@withContext null
        albumInfoCache[albumId]?.let { return@withContext it }
        val root = apiGet("/api/v1/album/$albumId", timeoutMs = 18_000)
            ?: weapiPost("/weapi/v1/album/$albumId", JSONObject(), timeoutMs = 18_000)
            ?: return@withContext null
        val album = root.optJSONObject("album") ?: return@withContext null
        StreamApi.AlbumInfo(
            id = albumId,
            name = album.optString("name"),
            cover = CoverUrls.secure(album.optString("picUrl").orEmpty()),
            artist = album.optJSONArray("artists")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name") }
                    .filter { it.isNotBlank() }
                    .joinToString(" / ")
            }.orEmpty(),
            publishDate = formatDate(album.optLong("publishTime", 0L)),
            songs = parseSongArray(root.optJSONArray("songs")),
            description = album.optString("description").ifBlank { album.optString("briefDesc") }.trim(),
        ).also {
            if (albumInfoCache.size > 32) albumInfoCache.clear()
            albumInfoCache[albumId] = it
        }
    }

    suspend fun albumCoverByWeapi(albumName: String, artistName: String = ""): String? =
        withContext(Dispatchers.IO) {
            val id = resolveAlbumId(albumName, artistName) ?: return@withContext null
            albumInfo(id)?.cover?.takeIf { it.isNotBlank() }
        }

    suspend fun songDetail(songId: String): Song? = withContext(Dispatchers.IO) {
        if (songId.isBlank()) return@withContext null
        val single = JSONArray().put(JSONObject().put("id", songId))
        val root = getJson(
            "$BASE/api/v3/song/detail?c=" + URLEncoder.encode(single.toString(), "UTF-8"),
        )?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: weapiPost("/weapi/v3/song/detail", JSONObject().put("c", single))
            ?: return@withContext null
        parseTrackObject(root.optJSONArray("songs")?.optJSONObject(0))
    }

    suspend fun songCovers(ids: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val valid = ids.filter { it.isNotBlank() }.distinct().take(100)
        if (valid.isEmpty()) return@withContext emptyMap()
        val array = JSONArray()
        valid.forEach { array.put(it) }
        val root = getJson("$BASE/api/song/detail?ids=" + URLEncoder.encode(array.toString(), "UTF-8"))
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return@withContext emptyMap()
        val songs = root.optJSONArray("songs") ?: return@withContext emptyMap()
        buildMap {
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val id = s.optString("id").ifBlank {
                    s.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty()
                }
                if (id.isBlank()) continue
                val cover = CoverUrls.secure(s.optJSONObject("album")?.optString("picUrl").orEmpty())
                if (cover.isNotBlank()) put(id, cover)
            }
        }
    }

    private val playlistTracksCache = ConcurrentHashMap<String, StreamApi.OnlinePlaylistInfo>()
    private val playlistFirstCoverCache = ConcurrentHashMap<String, String>()

    suspend fun searchPlaylists(
        keyword: String,
        limit: Int = 30,
        offset: Int = 0,
    ): List<StreamApi.SearchPlaylist> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isBlank()) return@withContext emptyList()
        val raw = officialSearchRaw(1000, kw, offset, limit) ?: return@withContext emptyList()
        runCatching {
            val result = JSONObject(raw).optJSONObject("result")
                ?: return@runCatching emptyList<StreamApi.SearchPlaylist>()
            val arr = result.optJSONArray("playlists")
                ?: return@runCatching emptyList<StreamApi.SearchPlaylist>()
            (0 until arr.length()).mapNotNull { i ->
                val p = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = p.optString("id").ifBlank {
                    p.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty()
                }
                if (id.isBlank()) return@mapNotNull null
                StreamApi.SearchPlaylist(
                    id = id,
                    name = p.optString("name").ifBlank { "未知歌单" },
                    creator = p.optJSONObject("creator")?.optString("nickname").orEmpty(),
                    trackCount = p.optInt("trackCount", 0),
                    cover = CoverUrls.secure(
                        p.optString("coverImgUrl").ifBlank { p.optString("picUrl") },
                    ),
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun playlistTracks(id: String): StreamApi.OnlinePlaylistInfo =
        withContext(Dispatchers.IO) {
            val pid = id.trim()
            if (pid.isBlank()) return@withContext StreamApi.OnlinePlaylistInfo("", "", emptyList())
            playlistTracksCache[pid]?.let { return@withContext it }
            val url = "$BASE/api/v6/playlist/detail?id=" + URLEncoder.encode(pid, "UTF-8") + "&n=1000"
            val raw = getJson(url, 20_000)
                ?: return@withContext StreamApi.OnlinePlaylistInfo("", "", emptyList())
            runCatching {
                val playlist = JSONObject(raw).optJSONObject("playlist")
                    ?: return@runCatching StreamApi.OnlinePlaylistInfo("", "", emptyList())
                StreamApi.OnlinePlaylistInfo(
                    name = playlist.optString("name"),
                    cover = CoverUrls.secure(
                        playlist.optString("coverImgUrl").ifBlank { playlist.optString("picUrl") },
                    ),
                    songs = parseSongArray(playlist.optJSONArray("tracks")),
                ).also { info ->
                    if (info.songs.isNotEmpty()) {
                        if (playlistTracksCache.size >= 8) playlistTracksCache.clear()
                        playlistTracksCache[pid] = info
                    }
                }
            }.getOrDefault(StreamApi.OnlinePlaylistInfo("", "", emptyList()))
        }

    suspend fun playlistName(id: String): String = withContext(Dispatchers.IO) {
        val pid = id.trim()
        if (pid.isBlank()) return@withContext ""
        val url = "$BASE/api/v6/playlist/detail?id=" + URLEncoder.encode(pid, "UTF-8") + "&n=1"
        val raw = getJson(url, 10_000) ?: return@withContext ""
        runCatching {
            JSONObject(raw).optJSONObject("playlist")?.optString("name").orEmpty()
        }.getOrDefault("")
    }

    suspend fun playlistFirstCover(playlistId: String): String {
        val pid = playlistId.trim()
        if (pid.isBlank()) return ""
        playlistFirstCoverCache[pid]?.let { return it }
        val info = playlistTracks(pid)
        val cover = info.cover.ifBlank { info.songs.firstOrNull()?.cover.orEmpty() }
        if (cover.isNotBlank()) playlistFirstCoverCache[pid] = cover
        return cover
    }

    private val trendCache = ConcurrentHashMap<String, List<StreamApi.TrendItem>>()

    private fun parseTrendArray(array: JSONArray?): List<StreamApi.TrendItem> {
        if (array == null) return emptyList()
        val result = mutableListOf<StreamApi.TrendItem>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank {
                item.optString("coverImgId").ifBlank { item.optString("albumId") }
            }
            if (id.isBlank()) continue
            val name = item.optString("name").ifBlank { item.optString("title") }
            if (name.isBlank()) continue
            val cover = CoverUrls.secure(
                item.optString("coverImgUrl").ifBlank {
                    item.optString("coverUrl").ifBlank { item.optString("picUrl") }
                },
            )
            val count = when {
                item.has("trackCount") -> item.optInt("trackCount", 0)
                item.has("trackNumber") -> item.optInt("trackNumber", 0)
                item.has("tracks") -> item.optJSONArray("tracks")?.length() ?: 0
                else -> 0
            }
            result += StreamApi.TrendItem(id = id, name = name, cover = cover, trackCount = count)
        }
        return result
    }

    suspend fun chartBoards(
        offset: Int = 0,
        limit: Int = 30,
        cat: String = "官方",
    ): List<StreamApi.TrendItem> =
        withContext(Dispatchers.IO) {
            val cacheKey = if (cat == "官方") "recommend" else cat
            if (offset == 0) {
                trendCache[cacheKey]?.let { return@withContext it }
            }
            val disk = if (offset == 0) TrendStore.load(cacheKey) else emptyList()
            val root = weapiPost(
                "/weapi/playlist/list",
                JSONObject()
                    .put("cat", cat)
                    .put("order", "hot")
                    .put("limit", limit)
                    .put("offset", offset)
                    .put("total", true),
                timeoutMs = 18_000,
            )
            val parsed = if (root != null) parseTrendArray(root.optJSONArray("playlists")) else emptyList()
            val result = if (offset == 0) {
                if (parsed.isNotEmpty()) parsed else disk
            } else {
                parsed
            }
            if (offset == 0 && parsed.isNotEmpty()) {
                trendCache[cacheKey] = parsed
                TrendStore.save(cacheKey, parsed)
            } else if (offset == 0 && disk.isNotEmpty()) {
                trendCache[cacheKey] = disk
            }
            result
        }

    suspend fun rankingBoards(): List<StreamApi.TrendItem> = withContext(Dispatchers.IO) {
        trendCache["ranking"]?.let { return@withContext it }
        val disk = TrendStore.load("ranking")
        val root = weapiPost("/weapi/toplist/detail", JSONObject(), timeoutMs = 18_000)
        val parsed = if (root != null) parseTrendArray(root.optJSONArray("list")) else emptyList()
        val result = if (parsed.isNotEmpty()) parsed else disk
        if (parsed.isNotEmpty()) {
            trendCache["ranking"] = parsed
            TrendStore.save("ranking", parsed)
        } else if (disk.isNotEmpty()) {
            trendCache["ranking"] = disk
        }
        result
    }

    internal sealed interface ShareMatch {
        data class Found(val id: String) : ShareMatch
        data object Missing : ShareMatch
        data object Failed : ShareMatch
    }

    internal suspend fun findShareMatch(target: SongMatch.Target): ShareMatch =
        withContext(Dispatchers.IO) {
            if (target.title.isBlank()) return@withContext ShareMatch.Missing
            val queries = ArrayList<String>(2)
            val artist = target.artists.firstOrNull().orEmpty()
            if (artist.isNotBlank()) queries += "$artist ${target.title}"
            queries += target.title
            for (query in queries) {
                val raw = officialSearchRaw(1, query, 0, 10) ?: return@withContext ShareMatch.Failed
                val pool = runCatching { parseSearchSongs(raw) }.getOrDefault(emptyList())
                if (pool.isEmpty()) continue
                SongMatch.pick(target, pool)?.let { return@withContext ShareMatch.Found(it.id) }

                break
            }
            ShareMatch.Missing
        }

    private fun albumArtistText(a: JSONObject): String {
        val single = a.optJSONObject("artist")?.optString("name").orEmpty()
        if (single.isNotBlank()) return single
        val artists = a.optJSONArray("artists") ?: return ""
        return buildString {
            for (k in 0 until artists.length()) {
                val name = artists.optJSONObject(k)?.optString("name")
                    ?.takeIf { it.isNotBlank() } ?: continue
                if (isNotEmpty()) append(" / ")
                append(name)
            }
        }
    }

    private fun parseSearchSongs(raw: String): List<Song> = runCatching {
        val result = JSONObject(raw).optJSONObject("result") ?: return@runCatching emptyList<Song>()
        val arr = result.optJSONArray("songs") ?: return@runCatching emptyList<Song>()
        (0 until arr.length()).mapNotNull { i -> parseSearchSong(arr.optJSONObject(i)) }
            .distinctBy { it.id }
    }.getOrDefault(emptyList())

    private fun parseSearchSong(s: JSONObject?): Song? {
        if (s == null) return null
        val id = s.optString("id").ifBlank { return null }
        val artistsArr = s.optJSONArray("artists")
        val pairs = if (artistsArr == null) {
            emptyList()
        } else {
            (0 until artistsArr.length()).mapNotNull { k ->
                val a = artistsArr.optJSONObject(k) ?: return@mapNotNull null
                val name = a.optString("name").ifBlank { return@mapNotNull null }
                name to a.optString("id")
            }
        }
        val album = s.optJSONObject("album")
        val cover = CoverUrls.secure(album?.optString("picUrl").orEmpty())
        return Song(
            id = id,
            name = s.optString("name").ifBlank { "未知歌曲" },
            artists = pairs.map { it.first },
            album = album?.optString("name").orEmpty(),
            picId = cover,
            lyricId = id,
            durationMs = s.optLong("duration", 0L),
            source = StreamApi.NETEASE,
            cover = cover,
            artistIds = pairs.map { it.second },
            popularity = s.optDouble("popularity", 0.0).toInt(),
            albumId = album?.optString("id").orEmpty(),
        )
    }

    private fun parseSongArray(arr: JSONArray?): List<Song> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i -> parseTrackObject(arr.optJSONObject(i)) }
            .distinctBy { it.id }
    }

    private fun parseTrackObject(s: JSONObject?): Song? {
        if (s == null) return null
        val id = s.optString("id").ifBlank {
            s.optLong("id", 0L).takeIf { it > 0 }?.toString().orEmpty()
        }
        if (id.isBlank()) return null
        val ar = s.optJSONArray("ar") ?: s.optJSONArray("artists")
        val pairs = if (ar == null) {
            emptyList()
        } else {
            (0 until ar.length()).mapNotNull { k ->
                val a = ar.optJSONObject(k) ?: return@mapNotNull null
                val name = a.optString("name").ifBlank { return@mapNotNull null }
                name to a.optString("id")
            }
        }
        val al = s.optJSONObject("al") ?: s.optJSONObject("album")
        val cover = CoverUrls.secure(al?.optString("picUrl").orEmpty()).ifBlank {
            val picId = al?.optLong("picId", 0L) ?: 0L
            if (picId > 0L) StreamApi.picUrl(picId.toString(), CoverSize.SMALL.request) else ""
        }
        return Song(
            id = id,
            name = s.optString("name").ifBlank { "未知歌曲" },
            artists = pairs.map { it.first },
            album = al?.optString("name").orEmpty(),
            picId = cover,
            lyricId = id,
            durationMs = s.optLong("dt", 0L).takeIf { it > 0 } ?: s.optLong("duration", 0L),
            source = StreamApi.NETEASE,
            cover = cover,
            artistIds = pairs.map { it.second },
            popularity = s.optDouble("popularity", 0.0).toInt(),
            albumId = al?.optString("id").orEmpty(),
        )
    }

    private fun formatDate(timeMs: Long): String =
        if (timeMs <= 0L) "" else SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(timeMs))

    fun clear() {
        artistIdCache.clear()
        albumIdCache.clear()
        artistInfoCache.clear()
        albumInfoCache.clear()
        artistIntroCache.clear()
        playlistTracksCache.clear()
        playlistFirstCoverCache.clear()
        trendCache.clear()
    }
}

private const val LYRIC_PROVIDER_SOURCE = "lyricprovider"

private object LyricProviderApi {
    private const val SEARCH_URL = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp"
    private const val LYRIC_URL = "https://c.y.qq.com/qqmusic/fcgi-bin/lyric_download.fcg"

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val headers = mapOf(
        "User-Agent" to USER_AGENT,
        "Referer" to "https://y.qq.com/",
        "Accept" to "*/*",
    )

    suspend fun lyric(song: Song, wordByWord: Boolean): LyricResult? =
        withContext(Dispatchers.IO) {
            val target = SongMatch.targetOf(song)
            val keyword = listOf(target.title, target.artists.firstOrNull().orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (keyword.isBlank()) return@withContext null

            val hit = searchCandidates(keyword)
                ?.let { SongMatch.pick(target, it) }
                ?: return@withContext null
            val xml = download(hit.id) ?: return@withContext null
            val content = decryptBlock(xml, "content") ?: return@withContext null
            val lines = QrcLyric.parse(content)

            val lyric = when {
                lines.isNotEmpty() -> if (wordByWord) QrcLyric.enhancedLrc(lines) else QrcLyric.plainLrc(lines)
                else -> content.takeIf { it.contains('[') }?.let(QrcLyric::normalizeLrc)
            } ?: return@withContext null

            LyricResult(
                lyric = lyric,
                translation = decryptBlock(xml, "contentts")?.let(QrcLyric::toLrc).orEmpty(),
                roman = decryptBlock(xml, "contentroma")?.let { block ->
                    val romaLines = QrcLyric.parse(block)
                    if (romaLines.isNotEmpty()) QrcLyric.enhancedLrc(romaLines) else QrcLyric.normalizeLrc(block)
                }.orEmpty(),
            )
        }

    private fun searchCandidates(keyword: String): List<Song>? {
        val url = SEARCH_URL + "?format=json&n=10&cr=1&p=1&w=" +
            URLEncoder.encode(keyword, "UTF-8")
            val raw = HttpClient.text(url, headers = headers) ?: return null

            val start = raw.indexOf('{')
            if (start < 0) return null
            val root = runCatching { JSONObject(raw.substring(start)) }.getOrNull() ?: return null
        val list = root.optJSONObject("data")
            ?.optJSONObject("song")
            ?.optJSONArray("list")
            ?: return null

        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optLong("songid", 0L).takeIf { it > 0L } ?: return@mapNotNull null
            val name = item.optString("songname").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val singers = item.optJSONArray("singer")
            val artists = (0 until (singers?.length() ?: 0)).mapNotNull { i ->
                singers?.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
            }
            Song(
                id = id.toString(),
                name = name,
                artists = artists,
                album = item.optString("albumname"),
                picId = "",
                lyricId = "",
                durationMs = item.optInt("interval", 0) * 1000L,
                source = LYRIC_PROVIDER_SOURCE,
            )
        }
    }

    private fun download(musicId: String): String? = HttpClient.post(
        LYRIC_URL,
        "version=15&miniversion=100&lrctype=4&musicid=" + URLEncoder.encode(musicId, "UTF-8"),
        headers = headers + ("Content-Type" to "application/x-www-form-urlencoded"),
    )

    private fun decryptBlock(xml: String, tag: String): String? {
        val match = Regex("<$tag[^>]*>.*?<!\\[CDATA\\[(.*?)]]>", RegexOption.DOT_MATCHES_ALL)
            .find(xml) ?: return null
        val body = match.groupValues[1].trim()
        if (body.isEmpty()) return null

        if (body.contains('[')) return body
        return runCatching { QrcCodec.decrypt(body) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: body.takeIf { it.contains('[') }
    }
}

private object SourceApi {
    private val items = ConcurrentHashMap<String, String>()

    private fun keyOf(pluginId: String, songId: String) = "$pluginId\u0001$songId"

    fun rememberItem(plugin: MusicFreePlugin, item: JSONObject, songId: String = "") {
        val id = songId.ifBlank { textOf(item, "id", "songId", "musicId", "hash", "mid") }
        if (id.isBlank()) return
        if (items.size > 3000) items.clear()
        items[keyOf(plugin.id, id)] = item.toString()
    }

    fun cachedItem(pluginId: String, songId: String): JSONObject? =
        items[keyOf(pluginId, songId)]?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun itemFor(
        id: String,
        plugin: MusicFreePlugin,
        platform: String,
        title: String = "",
        artist: String = "",
        album: String = "",
    ): JSONObject {
        val item = cachedItem(plugin.id, id) ?: JSONObject()
        if (item.optString("id").isBlank()) item.put("id", id)
        if (item.optString("title").isBlank() && title.isNotBlank()) item.put("title", title)
        if (item.optString("artist").isBlank() && artist.isNotBlank()) item.put("artist", artist)
        if (item.optString("album").isBlank() && album.isNotBlank()) item.put("album", album)
        if (item.optString("platform").isBlank()) item.put("platform", platform)
        return item
    }

    suspend fun ensureLoaded() {
        MusicFreePluginStore.load()
        MusicFreeRuntime.prepare()
    }

    fun enabledPlugin(pluginId: String): MusicFreePlugin? =
        MusicFreePluginStore.enabledPlugins().firstOrNull { it.id == pluginId }

    fun platformOf(source: String?): String =
        MusicFreeRuntime.parseSource(source.orEmpty())?.first.orEmpty()

    private fun asObject(raw: String?): JSONObject? =
        raw?.takeIf { it.trimStart().startsWith("{") }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun textOf(item: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = item.opt(key)
            if (value is String && value.isNotBlank()) return value
            if (value is Number) return value.toString()
        }
        return ""
    }

    private fun artistsOf(item: JSONObject): Pair<List<String>, List<String>> {
        val slots = LinkedHashMap<String, String>()
        val array = item.optJSONArray("artists")
        if (array != null) {
            for (i in 0 until array.length()) {
                val artist = array.optJSONObject(i)

                val rawName = if (artist != null) {
                    textOf(artist, "name", "artist", "title")
                } else {
                    array.optString(i).trim()
                }
                if (rawName.isBlank()) continue
                val rawId = artist?.let { textOf(it, "id", "artistId", "mid") }.orEmpty()
                SongMatch.splitArtists(rawName).forEachIndexed { index, part ->
                    slots[part] = if (index == 0) rawId.ifBlank { part } else part
                }
            }
        }
        if (slots.isEmpty()) {
            val single = textOf(item, "artist", "artistName", "singer")
            SongMatch.splitArtists(single).forEach { slots[it] = it }
        }
        return slots.keys.toList() to slots.values.toList()
    }

    private fun durationOf(item: JSONObject): Long {
        val raw = textOf(item, "duration", "durationMs", "length", "time")
        return when {
            raw.contains(":") -> {
                var ms = 0L
                for (part in raw.split(":")) ms = ms * 60 + (part.toLongOrNull() ?: 0L)
                ms * 1000L
            }
            else -> raw.toLongOrNull()?.let { if (it in 1..10_000) it * 1000L else it } ?: 0L
        }
    }

    fun songFromItem(
        item: JSONObject,
        plugin: MusicFreePlugin,
        platform: String = "",
        useSourceCover: Boolean = true,
    ): Song? {
        val id = textOf(item, "id", "songId", "musicId", "hash", "mid")
        if (id.isBlank()) return null
        val name = textOf(item, "title", "name", "songName").ifBlank { "未知歌曲" }
        val (names, ids) = artistsOf(item)
        val album = textOf(item, "album", "albumName")
        val platformName = platform.ifBlank {
            textOf(item, "platform", "source").ifBlank { plugin.name }
        }
        val rawCover = textOf(item, "artwork", "cover", "pic", "img", "picUrl", "coverUrl")
        val cover = when {
            !useSourceCover -> ""
            rawCover.startsWith("//") -> "https:$rawCover"
            CoverUrls.isHttp(rawCover) -> CoverUrls.secure(rawCover)
            else -> ""
        }
        rememberItem(plugin, item, id)
        return Song(
            id = id,
            name = name,
            artists = names,
            album = album,
            picId = "",
            lyricId = id,
            durationMs = durationOf(item),
            source = MusicFreeRuntime.sourceOf(plugin.id, platformName),
            cover = cover,
            artistIds = ids,
            popularity = textOf(item, "popularity", "hot", "playCount").toIntOrNull() ?: 0,
            albumId = textOf(item, "albumId", "album_id"),
        )
    }

    suspend fun songs(
        plugin: MusicFreePlugin,
        keyword: String,
        page: Int = 1,
        useSourceCover: Boolean = true,
    ): List<Song> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isBlank()) return@withContext emptyList()
        val obj = asObject(
            runCatching { MusicFreeRuntime.call(plugin.id, "search", kw, page, "music") }.getOrNull(),
        ) ?: return@withContext emptyList()
        val arr = obj.optJSONArray("data") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { item ->
                songFromItem(item, plugin, useSourceCover = useSourceCover)
            }
        }.distinctBy { it.id }
    }

    suspend fun match(plugin: MusicFreePlugin, target: SongMatch.Target): Song? {
        if (target.title.isBlank()) return null
        val queries = LinkedHashSet<String>()
        val artist = target.artists.firstOrNull().orEmpty()
        queries += if (artist.isBlank()) target.title else "${target.title} $artist"
        if (target.album.isNotBlank()) queries += "${target.title} ${target.album}"

        var best: Song? = null
        var bestScore = 0f
        for (query in queries) {
            val candidates = songs(plugin, query, 1, useSourceCover = true)
            if (candidates.isEmpty()) continue
            for (candidate in candidates) {
                val value = SongMatch.score(target, candidate)
                if (value > bestScore) {
                    bestScore = value
                    best = candidate
                }
            }
            if (bestScore >= 0.95f) break
        }
        return best.takeIf { bestScore >= SongMatch.THRESHOLD }
    }

    fun qualityOf(br: Int): String = when {
        br <= 0 -> "high"
        br <= 128 -> "low"
        br <= 192 -> "standard"
        br <= 320 -> "high"
        else -> "super"
    }

    suspend fun media(plugin: MusicFreePlugin, item: JSONObject, br: Int): Pair<String, Long>? {
        val requested = qualityOf(br)
        val ladder = buildList {
            add(requested)
            add("high")
            add("standard")
        }.distinct()
        val seen = HashSet<String>()
        for (quality in ladder) {
            val obj = asObject(MusicFreeRuntime.call(plugin.id, "getMediaSource", item, quality))
                ?: continue
            val url = textOf(obj, "url", "sourceUrl", "mediaUrl").trim()
            if (url.isBlank() || !seen.add(url)) continue
            val lower = url.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) continue

            if (lower.endsWith(".html") || lower.contains("/404")) continue
            val size = textOf(obj, "size", "fileSize").toLongOrNull() ?: 0L
            return url to size
        }
        return null
    }

    suspend fun lyric(plugin: MusicFreePlugin, item: JSONObject): LyricResult? =
        withContext(Dispatchers.IO) {
            val obj = asObject(MusicFreeRuntime.call(plugin.id, "getLyric", item))
                ?: return@withContext null
            val lyric = textOf(obj, "rawLrc", "lrc", "lyric")
            if (lyric.isBlank()) return@withContext null
            LyricResult(
                lyric = lyric,
                translation = textOf(obj, "translation", "tlyric"),
                roman = textOf(obj, "romanization", "romalrc"),
            )
        }

    suspend fun comments(
        plugin: MusicFreePlugin,
        item: JSONObject,
        page: Int,
    ): CommentPage? = withContext(Dispatchers.IO) {
        val obj = asObject(MusicFreeRuntime.call(plugin.id, "getMusicComments", item, page))
            ?: return@withContext null
        val arr = commentArray(obj) ?: return@withContext CommentPage(endReached = true)
        val comments = ArrayList<SongComment>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val content = textOf(c, "comment", "content", "text", "message", "body", "reply")
            if (content.isBlank()) continue
            val user = c.optJSONObject("user") ?: c.optJSONObject("userInfo")
            val nick = textOf(c, "nickName", "nickname", "userName", "user_name", "nick")
                .ifBlank {
                    user?.let { textOf(it, "nickname", "nickName", "name", "userName") }.orEmpty()
                }
            val rawTime = longOf(
                c,
                "createAt", "createdAt", "create_at", "createTime", "create_time",
                "time", "timestamp", "date",
            )

            val time = if (rawTime in 1..9_999_999_999L) rawTime * 1000L else rawTime
            comments += SongComment(
                userName = nick.ifBlank { "匿名用户" },
                content = content,
                timeMs = time,
                dateText = formatDate(time),
                likedCount = longOf(c, "like", "likedCount", "liked", "likeCount", "praise").toInt(),
                commentId = commentIdOf(c),
                isHot = jsonBoolean(c, "isHot", "is_hot", "hot") == true,
                location = textOf(c, "location", "ipLocation", "ip_location", "ip"),
            )
        }

        val endReached = comments.isEmpty() || explicitEnd(obj) == true
        CommentPage(comments = comments, cursor = page.toLong(), endReached = endReached)
    }

    private fun commentArray(root: JSONObject): JSONArray? {
        val queue = ArrayDeque<JSONObject>()
        queue.add(root)
        var emptyHit = false
        var visited = 0
        while (queue.isNotEmpty() && visited < 8) {
            val node = queue.removeFirst()
            visited++
            for (key in COMMENT_KEYS) {
                val arr = node.optJSONArray(key) ?: continue
                if (arr.length() > 0) return arr
                emptyHit = true
            }
            for (key in COMMENT_KEYS) {
                node.optJSONObject(key)?.let { queue.add(it) }
            }
        }
        return if (emptyHit) JSONArray() else null
    }

    private fun explicitEnd(obj: JSONObject): Boolean? {
        jsonBoolean(obj, "isEnd", "is_end", "end", "isLast", "is_last")?.let { return it }
        jsonBoolean(obj, "hasMore", "has_more", "hasNext", "has_next", "hasnext")?.let { return !it }

        for (key in COMMENT_KEYS) {
            val inner = obj.optJSONObject(key) ?: continue
            jsonBoolean(inner, "isEnd", "is_end", "end", "isLast", "is_last")?.let { return it }
            jsonBoolean(inner, "hasMore", "has_more", "hasNext", "has_next")?.let { return !it }
        }
        return null
    }

    private fun jsonBoolean(obj: JSONObject, vararg keys: String): Boolean? {
        for (key in keys) {
            if (!obj.has(key)) continue
            when (val value = obj.opt(key)) {
                is Boolean -> return value
                is Number -> return value.toInt() != 0
                is String -> when (value.trim().lowercase()) {
                    "true", "1", "yes", "y" -> return true
                    "false", "0", "no", "n" -> return false
                }
            }
        }
        return null
    }

    private fun longOf(obj: JSONObject, vararg keys: String): Long {
        for (key in keys) {
            if (!obj.has(key)) continue
            when (val value = obj.opt(key)) {
                is Number -> return value.toLong()
                is String -> value.trim().toLongOrNull()?.let { return it }
            }
        }
        return 0L
    }

    private fun commentIdOf(c: JSONObject): Long {
        val raw = textOf(c, "id", "commentId", "comment_id", "cmtid", "commentid")
        raw.toLongOrNull()?.let { return it }
        if (raw.isBlank()) return 0L
        var hash = 1125899906842597L
        for (ch in raw) hash = 31L * hash + ch.code
        return hash
    }

    private val COMMENT_KEYS = arrayOf(
        "data", "comments", "list", "records", "items", "rows", "result",
        "hotComments", "hot_comments", "commentList", "comment_list",
    )

    private fun formatDate(timeMs: Long): String =
        if (timeMs <= 0L) "" else SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(timeMs))

    fun clear() {
        items.clear()
    }
}

object StreamApi {
    const val NETEASE = "netease"

    const val AUTO_SOURCE = "mfauto"

    private const val NETEASE_SONG_URL = "https://music.163.com/song?id="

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

    data class ArtistInfo(
        val id: String,
        val name: String,
        val avatar: String,
        val brief: String = "",
        val songCount: Int = 0,
        val albumCount: Int = 0,
        val hotSongs: List<Song> = emptyList(),
    )

    data class ArtistInfoIntro(
        val brief: String = "",
        val sections: List<ArtistInfoSection> = emptyList(),
    )

    data class ArtistInfoSection(
        val title: String,
        val text: String,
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

    fun selectedSearchPlugin(): MusicFreePlugin? {
        val enabled = MusicFreePluginStore.enabledPlugins()
        if (enabled.isEmpty()) return null
        val preferred = MusicLibrary.settings.value.searchPluginId
        return enabled.firstOrNull { it.id == preferred } ?: enabled.first()
    }

    suspend fun searchSongs(
        keyword: String,
        count: Int = 30,
        page: Int = 1,
        onPartial: ((List<Song>) -> Unit)? = null,
    ): List<Song> {
        val kw = keyword.trim()
        if (kw.isBlank()) return emptyList()
        SourceApi.ensureLoaded()
        val plugin = selectedSearchPlugin() ?: return emptyList()
        val result = SourceApi.songs(plugin, kw, page).take(count)
        if (result.isNotEmpty()) onPartial?.invoke(result)
        return result
    }

    private fun playlistUrl(raw: String): String =
        Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(raw)?.value ?: raw.trim()

    fun detectPlaylistPlatform(raw: String): String? {
        val u = playlistUrl(raw).lowercase()
        return when {
            u.contains("music.163.com") || u.contains("163cn.tv") ||
                u.contains("y.music.163.com") -> MusicFreePlatforms.NETEASE
            u.contains("y.qq.com") || u.contains("qq.com") -> MusicFreePlatforms.QQ
            u.contains("kugou.com") -> MusicFreePlatforms.KUGOU
            u.contains("kuwo.cn") || u.contains("kuwo.com") -> MusicFreePlatforms.KUWO
            u.contains("migu.cn") -> MusicFreePlatforms.MIGU
            u.contains("qishui.com") || u.contains("douyin.com") ||
                u.contains("qishui") -> MusicFreePlatforms.QISHUI
            else -> null
        }
    }

    private suspend fun resolveKugouSpecialId(url: String): String? {
        val gcid = Regex("""gcid_([A-Za-z0-9]+)""").find(url)?.groupValues?.getOrNull(1)
            ?: return null
        val page = runCatching {
            HttpClient.text(
                "https://www.kugou.com/songlist/gcid_$gcid/",
                15_000,
                15_000,
                mapOf(
                    "User-Agent" to
                        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
                ),
            )
        }.getOrNull() ?: return null
        return Regex("""specialid["']?\s*:\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
            .find(page)?.groupValues?.getOrNull(1)
    }

    private suspend fun normalizePlaylistInput(platform: String, url: String): String =
        when (platform) {
            MusicFreePlatforms.QQ -> playlistIdFromUrl(url).ifBlank { url }
            MusicFreePlatforms.KUGOU -> resolveKugouSpecialId(url) ?: url
            MusicFreePlatforms.MIGU ->
                Regex("""[?&]playlistId=(\d+)""").find(url)?.groupValues?.getOrNull(1)
                    ?: Regex("""/playlist/(\d+)""").find(url)?.groupValues?.getOrNull(1)
                    ?: url
            else -> url
        }

    private fun playlistIdFromUrl(url: String): String =
        Regex("""[?&](?:id|pid|playlistId|specialid)=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
            ?: Regex("""/(?:playlist|songlist|playlistDetail)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
                .find(url)?.groupValues?.getOrNull(1)
            ?: ""

    private fun cleanImportedPlaylistTitle(raw: String): String {
        var title = raw.trim()
        val suffix = Regex(
            """\s*[-–—|]\s*(网易云音乐|QQ音乐|酷狗音乐|酷我音乐|咪咕音乐|汽水音乐|抖音音乐|抖音)$""",
        )
        repeat(2) { title = title.replace(suffix, "").trim() }
        return title
    }

    private fun titleFromSheetJson(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        fun titleOf(o: JSONObject): String = listOf("title", "name")
            .map { o.optString(it) }
            .firstOrNull { it.isNotBlank() && it != "null" }
            .orEmpty()
        for (key in listOf("sheetItem", "playlist", "info")) {
            val nested = obj.optJSONObject(key) ?: continue
            val title = titleOf(nested)
            if (title.isNotBlank()) return cleanImportedPlaylistTitle(title)
        }
        return cleanImportedPlaylistTitle(titleOf(obj))
    }

    private suspend fun playlistPageTitle(url: String): String = withContext(Dispatchers.IO) {
        val html = HttpClient.text(
            url,
            10_000,
            10_000,
            mapOf(
                "User-Agent" to
                    "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
            ),
        ) ?: return@withContext ""
        val head = html.substring(0, minOf(html.length, 200_000)).substringBefore("</head>", "")
        val og = Regex(
            """<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)""",
            RegexOption.IGNORE_CASE,
        ).find(head)?.groupValues?.getOrNull(1)
        val plain = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
            .find(head)?.groupValues?.getOrNull(1)
        val raw = (og ?: plain).orEmpty()
        cleanImportedPlaylistTitle(
            raw.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">"),
        )
    }

    private suspend fun importedPlaylistTitle(
        plugin: MusicFreePlugin,
        platform: String,
        url: String,
        input: String,
    ): String {
        val id = playlistIdFromUrl(url)
        if (platform == MusicFreePlatforms.NETEASE && id.isNotBlank()) {
            val name = runCatching { NeteaseApi.playlistName(id) }.getOrDefault("")
            if (name.isNotBlank()) return cleanImportedPlaylistTitle(name)
        }
        for (candidate in linkedSetOf(input, id).filter { it.isNotBlank() }.take(2)) {
            val sheet = JSONObject().put("id", candidate)
            val raw = withTimeoutOrNull(6_000) {
                runCatching { MusicFreeRuntime.call(plugin.id, "getMusicSheetInfo", sheet, 1) }.getOrNull()
            }
            val title = titleFromSheetJson(raw)
            if (title.isNotBlank()) return title
        }
        return playlistPageTitle(url)
    }

    private suspend fun playlistSheetInfo(
        plugin: MusicFreePlugin,
        url: String,
        input: String,
    ): JSONObject? {
        val id = playlistIdFromUrl(url)
        for (candidate in linkedSetOf(id, input).filter { it.isNotBlank() }.take(2)) {
            val raw = withTimeoutOrNull(6_000) {
                runCatching {
                    MusicFreeRuntime.call(
                        plugin.id,
                        "getMusicSheetInfo",
                        JSONObject().put("id", candidate),
                        1,
                    )
                }.getOrNull()
            } ?: continue
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: continue
            if (coverFromSheetJson(obj).isNotBlank() || titleFromSheetJson(raw).isNotBlank()) return obj
        }
        return null
    }

    private fun coverFromSheetJson(obj: JSONObject): String {
        val keys = arrayOf("artwork", "coverImg", "cover", "pic", "imgurl", "imgUrl")
        SourceApi.textOf(obj, *keys).takeIf { it.isNotBlank() }?.let { return it }
        for (key in listOf("sheetItem", "playlist", "info")) {
            val nested = obj.optJSONObject(key) ?: continue
            SourceApi.textOf(nested, *keys).takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    suspend fun importPlaylistFromLink(raw: String): ImportedPlaylist = withContext(Dispatchers.IO) {
        val url = playlistUrl(raw)
        val platform = detectPlaylistPlatform(url)
            ?: throw IllegalStateException("暂无可用音源，请导入该平台对应的音源")
        SourceApi.ensureLoaded()
        val plugin = MusicFreePluginStore.enabledPlugins().firstOrNull {
            MusicFreePlatforms.normalize(it.name) == platform
        } ?: throw IllegalStateException("暂无可用音源，请导入该平台对应的音源")

        val input = normalizePlaylistInput(platform, url)
        val json = runCatching { MusicFreeRuntime.call(plugin.id, "importMusicSheet", input) }.getOrNull()
            ?: throw IllegalStateException("歌单获取失败，请稍后重试")
        val arr = runCatching { JSONArray(json) }.getOrNull()
            ?: throw IllegalStateException("歌单解析失败")
        val songs = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { SourceApi.songFromItem(it, plugin, platform = platform) }
        }.distinctBy { it.id }
        if (songs.isEmpty()) throw IllegalStateException("歌单为空或获取失败")
        val sheetInfo = playlistSheetInfo(plugin, url, input)
        val name = titleFromSheetJson(sheetInfo?.toString())
            .ifBlank { importedPlaylistTitle(plugin, platform, url, input) }
            .ifBlank { "添加歌单" }
        val cover = sheetInfo?.let { coverFromSheetJson(it) }.orEmpty()
            .ifBlank { songs.firstOrNull()?.cover.orEmpty() }
        ImportedPlaylist(name = name, songs = songs, cover = cover)
    }

    suspend fun searchEnabledSources(
        keyword: String,
        limit: Int = 20,
        useSourceCover: Boolean = true,
    ): List<Song> {
        SourceApi.ensureLoaded()
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val songs = SourceApi.songs(plugin, keyword, 1, useSourceCover)
            if (songs.isNotEmpty()) return songs.take(limit)
        }
        return emptyList()
    }

    suspend fun matchInPlugin(pluginId: String, song: Song): Song? {
        SourceApi.ensureLoaded()
        val plugin = SourceApi.enabledPlugin(pluginId) ?: return null
        return SourceApi.match(plugin, SongMatch.targetOf(song))
    }

    suspend fun matchInEnabledSources(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
    ): Song? {
        SourceApi.ensureLoaded()
        val target = SongMatch.targetOf(title, artist, album, durationMs)
        for (plugin in MusicFreePluginStore.enabledPlugins()) {
            val match = SourceApi.match(plugin, target)
            if (match != null) return match
        }
        return null
    }

    suspend fun searchArtists(keyword: String, limit: Int = 20): List<SearchArtist> =
        NeteaseApi.searchArtists(keyword, limit)

    suspend fun searchAlbums(keyword: String, limit: Int = 20): List<SearchAlbum> =
        NeteaseApi.searchAlbums(keyword, limit)

    suspend fun searchNeteaseSongs(keyword: String, limit: Int = 50): List<Song> =
        NeteaseApi.searchSongs(keyword, limit)

    suspend fun searchPlaylists(
        keyword: String,
        limit: Int = 30,
        offset: Int = 0,
    ): List<SearchPlaylist> = NeteaseApi.searchPlaylists(keyword, limit, offset)

    suspend fun resolveArtistId(name: String): String = NeteaseApi.resolveArtistId(name)

    suspend fun artistInfo(artistId: String, artistName: String = ""): ArtistInfo? =
        NeteaseApi.artistInfo(artistId, artistName)

    suspend fun artistSongs(artistId: String, offset: Int, limit: Int = 100): Pair<List<Song>, Boolean> =
        NeteaseApi.artistSongs(artistId, offset, limit)

    suspend fun artistAlbums(
        artistId: String,
        offset: Int,
        limit: Int = 30,
    ): Pair<List<ArtistAlbum>, Boolean> = NeteaseApi.artistAlbums(artistId, offset, limit)

    suspend fun artistIntro(artistId: String): ArtistInfoIntro = NeteaseApi.artistIntro(artistId)

    suspend fun resolveAlbumId(albumName: String, artistName: String = ""): String? =
        NeteaseApi.resolveAlbumId(albumName, artistName)

    suspend fun albumInfo(albumId: String): AlbumInfo? = NeteaseApi.albumInfo(albumId)

    suspend fun albumCoverByWeapi(albumName: String, artistName: String = ""): String? =
        NeteaseApi.albumCoverByWeapi(albumName, artistName)

    suspend fun songDetail(songId: String): Song? = NeteaseApi.songDetail(songId)

    suspend fun songCovers(ids: List<String>): Map<String, String> = NeteaseApi.songCovers(ids)

    suspend fun playlistTracks(id: String): OnlinePlaylistInfo = NeteaseApi.playlistTracks(id)

    suspend fun playlistFirstCover(playlistId: String): String =
        NeteaseApi.playlistFirstCover(playlistId)

    suspend fun chartBoards(
        offset: Int = 0,
        limit: Int = 30,
        cat: String = "官方",
    ): List<TrendItem> = NeteaseApi.chartBoards(offset, limit, cat)

    suspend fun rankingBoards(): List<TrendItem> = NeteaseApi.rankingBoards()

    private const val LYRIC_CACHE_SCHEMA = 4
    private val lyricCache = ConcurrentHashMap<String, LyricResult>()

    fun cachedLyric(song: Song): LyricResult? = lyricCache[song.id]

    fun dropLyricCache(songId: String) {
        if (songId.isNotBlank()) lyricCache.remove(songId)
    }

    fun cacheLyric(song: Song, result: LyricResult) {
        putLyricMemory(song, result)
    }

    suspend fun fullLyric(song: Song): LyricResult? = withContext(Dispatchers.IO) {
        val loaded = loadLyric(song) ?: return@withContext null
        val unified = unifyTimeline(loaded)
        if (unified !== loaded) {
            putLyricMemory(song, unified)
            writeLyricDisk(song, unified)
        }
        unified
    }

    private fun unifyTimeline(result: LyricResult): LyricResult {
        if (result.lyric.isBlank()) return result
        val lyric = QrcLyric.normalizeLrc(result.lyric)
        if (lyric.isBlank() || !lyric.startsWith("[")) return result
        val translation = QrcLyric.alignTranslation(lyric, result.translation)
        val roman = if (result.roman.isBlank()) "" else QrcLyric.alignRoman(lyric, result.roman)
        if (lyric == result.lyric && translation == result.translation && roman == result.roman) {
            return result
        }
        return LyricResult(lyric, translation, roman)
    }

    private suspend fun loadLyric(song: Song): LyricResult? {
        if (song.isLocal || song.isCloud) return null
        cachedLyric(song)?.let { return it }
        readLyricDisk(song)?.let {
            putLyricMemory(song, it)
            return it
        }

        val optimized = if (MusicLibrary.settings.value.lyricOptimize) {
            val wordByWord = MusicLibrary.settings.value.lyricWordByWord
            runCatching { LyricProviderApi.lyric(song, wordByWord) }.getOrNull()
        } else {
            null
        }
        if (optimized != null && optimized.lyric.isNotBlank()) {
            putLyricMemory(song, optimized)
            writeLyricDisk(song, optimized)
            return optimized
        }
        val fetched = sourceLyric(song) ?: return null
        putLyricMemory(song, fetched)
        writeLyricDisk(song, fetched)
        return fetched
    }

    private suspend fun sourceLyric(song: Song): LyricResult? {
        val plugin = currentSourcePlugin(song) ?: return null
        val item = sourceItem(plugin, song) ?: return null
        return SourceApi.lyric(plugin, item)
    }

    private fun putLyricMemory(song: Song, result: LyricResult) {
        if (lyricCache.size > 64) lyricCache.clear()
        lyricCache[song.id] = result
    }

    private fun lyricDiskDir(): File =
        File(HyperApp.instance.cacheDir, AppCache.LYRIC_DIR)
            .apply { if (!exists()) mkdirs() }

    private fun lyricDiskFile(song: Song): File {
        val key = song.source + "@" + song.lyricId.ifBlank { song.id }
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
        if (obj.optInt("schema", 0) < LYRIC_CACHE_SCHEMA) return null
        val lyric = obj.optString("lyric")
        if (lyric.isBlank()) return null
        val _ = runCatching { file.setLastModified(System.currentTimeMillis()) }
        return LyricResult(lyric, obj.optString("translation"), obj.optString("roman"))
    }

    private fun writeLyricDisk(song: Song, result: LyricResult) {
        val _ = runCatching {
            val obj = JSONObject()
                .put("schema", LYRIC_CACHE_SCHEMA)
                .put("lyric", result.lyric)
                .put("translation", result.translation)
                .put("roman", result.roman)
            lyricDiskFile(song).writeText(obj.toString())
            pruneLyricDisk()
        }
    }

    private fun pruneLyricDisk() {
        val _ = runCatching {
            val files = lyricDiskDir().listFiles()?.sortedBy { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            var count = files.size
            for (f in files) {
                if (count <= 800 && total <= 32L * 1024 * 1024) break
                total -= f.length()
                count -= 1
                f.delete()
            }
        }
    }

    private val commentPlugins = ConcurrentHashMap<String, String>()

    private val commentSeen = ConcurrentHashMap<String, MutableSet<Long>>()

    suspend fun comments(song: Song, page: Int): CommentPage =
        withContext(Dispatchers.IO) {
            if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) {
                return@withContext CommentPage(endReached = true)
            }
            SourceApi.ensureLoaded()
            val safePage = page.coerceAtLeast(1)

            val plugin = commentPlugin(song) ?: return@withContext CommentPage(endReached = true)
            val item = sourceItem(plugin, song) ?: return@withContext CommentPage(endReached = true)
            val result = SourceApi.comments(plugin, item, safePage)
                ?: return@withContext CommentPage(endReached = true)
            if (safePage <= 1) {
                if (commentSeen.size > 64) commentSeen.clear()
                commentSeen[song.id] = HashSet()
                if (result.comments.isEmpty()) return@withContext CommentPage(endReached = true)
                commentPlugins[song.id] = plugin.id
                result.comments.forEach { commentSeen[song.id]?.add(it.commentId) }
                return@withContext result
            }

            val seen = commentSeen.getOrPut(song.id) { HashSet() }
            val fresh = result.comments.count { seen.add(it.commentId) }
            val endReached = result.endReached || fresh == 0
            if (!endReached) commentPlugins[song.id] = plugin.id
            result.copy(endReached = endReached)
        }

    private fun commentPlugin(song: Song): MusicFreePlugin? {
        sourceOverrides[song.id]?.pluginId
            ?.let { MusicFreePluginStore.pluginById(it) }
            ?.let { return it }
        MusicFreeRuntime.parseSource(song.source)?.second
            ?.let { SourceApi.enabledPlugin(it) }
            ?.let { return it }
        streamPlugins[song.id]?.let { MusicFreePluginStore.pluginById(it) }?.let { return it }
        preferredPlugins[song.id]?.let { MusicFreePluginStore.pluginById(it) }?.let { return it }
        commentPlugins[song.id]?.let { MusicFreePluginStore.pluginById(it) }?.let { return it }
        return null
    }

    private fun currentSourcePlugin(song: Song): MusicFreePlugin? {
        sourceOverrides[song.id]?.pluginId
            ?.let { MusicFreePluginStore.pluginById(it) }
            ?.let { return it }
        MusicFreeRuntime.parseSource(song.source)?.second
            ?.let { SourceApi.enabledPlugin(it) }
            ?.let { return it }
        preferredPlugins[song.id]?.let { MusicFreePluginStore.pluginById(it) }?.let { return it }
        streamPlugins[song.id]?.let { MusicFreePluginStore.pluginById(it) }?.let { return it }
        commentPlugins[song.id]?.let { MusicFreePluginStore.pluginById(it) }?.let { return it }
        return autoOrder(song.id).firstOrNull()?.let { MusicFreePluginStore.pluginById(it) }
    }

    private suspend fun sourceItem(plugin: MusicFreePlugin, song: Song): JSONObject? {
        val id = streamItemIds[song.id] ?: song.id
        SourceApi.cachedItem(plugin.id, id)?.let { return it }
        SourceApi.match(plugin, SongMatch.targetOf(song))?.let { matched ->
            SourceApi.cachedItem(plugin.id, matched.id)?.let { return it }
            return SourceApi.itemFor(
                id = matched.id,
                plugin = plugin,
                platform = SourceApi.platformOf(matched.source),
                title = matched.name,
                artist = matched.artistText,
                album = matched.album,
            )
        }
        return SourceApi.itemFor(
            id = id,
            plugin = plugin,
            platform = SourceApi.platformOf(song.source),
            title = song.name,
            artist = song.artistText,
            album = song.album,
        )
    }

    fun picUrl(picId: String, size: Int = 300, source: String = NETEASE): String {
        if (picId.isBlank()) return ""

        return if (CoverUrls.isHttp(picId)) CoverUrls.sized(picId, size) else ""
    }

    fun coverUrl(song: Song, size: Int = 300): String {
        val cover = song.cover.ifBlank { song.picId }
        if (cover.isBlank()) return ""

        if (song.isMusicFree || song.isAutoSource) return CoverUrls.fromSource(cover)
        return CoverUrls.sized(cover, size)
    }

    fun coverHasOwnSizing(url: String): Boolean = CoverUrls.hasOwnSizing(url)

    fun plainCoverFallback(url: String, size: Int): String {
        val base = CoverUrls.plainFallback(url)
        if (base.isBlank()) return ""
        return "$base?param=${size}y$size"
    }

    fun sizedCover(url: String, size: Int = 300): String = CoverUrls.sized(url, size)

    suspend fun nativePic(picId: String, size: Int = 500, source: String = NETEASE): String? =
        withContext(Dispatchers.IO) {
            if (picId.isBlank() || !CoverUrls.isHttp(picId)) return@withContext null
            CoverUrls.sized(picId, size)
        }

    private val artistAvatarCache = ConcurrentHashMap<String, String>()

    suspend fun artistAvatar(name: String, artistId: String = ""): String {
        val key = "$artistId@${name.trim().lowercase()}"
        artistAvatarCache[key]?.let { return it }
        val url = if (artistId.isNotBlank()) {
            artistInfo(artistId, name)?.avatar.orEmpty()
        } else {
            searchArtists(name, 30)
                .firstOrNull { SongMatch.normalize(it.name) == SongMatch.normalize(name) }
                ?.avatar.orEmpty()
        }
        if (url.isNotBlank()) artistAvatarCache[key] = url
        return url
    }

    private val neteaseMatchIds = ConcurrentHashMap<String, String>()
    private val neteaseMatchMisses = ConcurrentHashMap<String, Long>()
    private val neteaseMatchErrors = ConcurrentHashMap<String, Long>()
    private val neteaseMatchLocks = ConcurrentHashMap<String, Mutex>()
    private val shareUrlCache = ConcurrentHashMap<String, String>()

    private const val MATCH_MISS_TTL_MS = 30 * 60 * 1000L

    private const val MATCH_ERROR_TTL_MS = 60 * 1000L

    fun cachedShareUrl(songId: String): String? = shareUrlCache[songId]?.takeIf { it.isNotBlank() }

    fun neteaseSongId(song: Song): String? {
        if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) return null
        if (song.source == NETEASE) return song.id
        if (!song.isMusicFree && !song.isAutoSource) return null
        if (song.platformKey != MusicFreePlatforms.NETEASE) return null
        return song.id.takeIf { id -> id.all { it.isDigit() } }
    }

    private suspend fun neteaseMatchId(song: Song): String? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return@withContext null
        neteaseSongId(song)?.let { return@withContext it }
        neteaseMatchIds[song.id]?.let { return@withContext it }
        if (matchMissFresh(song.id)) return@withContext null
        if (matchErrorFresh(song.id)) return@withContext null
        if (neteaseMatchLocks.size > 256) neteaseMatchLocks.clear()
        val lock = neteaseMatchLocks.computeIfAbsent(song.id) { Mutex() }
        lock.withLock {
            neteaseMatchIds[song.id]?.let { return@withLock it }
            if (matchMissFresh(song.id)) return@withLock null
            if (matchErrorFresh(song.id)) return@withLock null
            when (val matched = NeteaseApi.findShareMatch(SongMatch.targetOf(song))) {
                is NeteaseApi.ShareMatch.Found -> {
                    if (neteaseMatchIds.size > 1024) neteaseMatchIds.clear()
                    neteaseMatchIds[song.id] = matched.id
                    matched.id
                }
                NeteaseApi.ShareMatch.Missing -> {
                    if (neteaseMatchMisses.size > 512) neteaseMatchMisses.clear()
                    neteaseMatchMisses[song.id] = System.currentTimeMillis()
                    null
                }
                NeteaseApi.ShareMatch.Failed -> {
                    if (neteaseMatchErrors.size > 512) neteaseMatchErrors.clear()
                    neteaseMatchErrors[song.id] = System.currentTimeMillis()
                    null
                }
            }
        }
    }

    private fun matchMissFresh(songId: String): Boolean {
        val at = neteaseMatchMisses[songId] ?: return false
        if (System.currentTimeMillis() - at <= MATCH_MISS_TTL_MS) return true
        neteaseMatchMisses.remove(songId)
        return false
    }

    private fun matchErrorFresh(songId: String): Boolean {
        val at = neteaseMatchErrors[songId] ?: return false
        if (System.currentTimeMillis() - at <= MATCH_ERROR_TTL_MS) return true
        neteaseMatchErrors.remove(songId)
        return false
    }

    suspend fun warmShareUrl(song: Song): String? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return@withContext null
        cachedShareUrl(song.id)?.let { return@withContext it }
        val id = neteaseMatchId(song) ?: return@withContext null
        val link = NETEASE_SONG_URL + id
        if (shareUrlCache.size > 1024) shareUrlCache.clear()
        shareUrlCache[song.id] = link
        link
    }

    private class AutoState(var order: List<String>, var index: Int)

    private val autoStates = ConcurrentHashMap<String, AutoState>()

    private val pinnedOrders = ConcurrentHashMap<String, List<String>>()

    private val preferredPlugins = ConcurrentHashMap<String, String>()

    private val matchMisses = ConcurrentHashMap<String, Long>()

    private const val MATCH_MISS_TTL_LOCAL_MS = 20 * 60 * 1000L

    private val actualPlatforms = androidx.compose.runtime.mutableStateMapOf<String, String>()

    private val streamPlugins = ConcurrentHashMap<String, String>()

    private val streamItemIds = ConcurrentHashMap<String, String>()

    private class SourceOverride(val pluginId: String, val itemId: String, val platform: String)

    private val sourceOverrides = ConcurrentHashMap<String, SourceOverride>()

    fun actualPlatform(songId: String): String = actualPlatforms[songId].orEmpty()

    fun overridePlatform(songId: String): String = sourceOverrides[songId]?.platform.orEmpty()

    fun streamPluginId(song: Song): String? {
        sourceOverrides[song.id]?.let { return it.pluginId }
        MusicFreeRuntime.parseSource(song.source)?.second?.takeIf { it.isNotBlank() }
            ?.let { return it }
        if (!song.isAutoSource) return null
        return streamPlugins[song.id]
    }

    fun asAuto(song: Song): Song =
        if (song.isLocal || song.isCloud || song.id.isBlank()) song else song.copy(source = AUTO_SOURCE)

    fun needsSourceRematch(song: Song): Boolean {
        if (!song.isMusicFree) return false
        val pluginId = MusicFreeRuntime.parseSource(song.source)?.second ?: return true
        return SourceApi.enabledPlugin(pluginId) == null
    }

    suspend fun rematchSong(song: Song): Song? {
        if (!song.isOnline) return null
        SourceApi.ensureLoaded()
        val target = SongMatch.targetOf(song)
        val plugins = MusicFreePluginStore.enabledPlugins()

        val origin = MusicFreeRuntime.parseSource(song.source)?.second
        val ordered = plugins.sortedBy { if (it.id == origin) 0 else 1 }
        for (plugin in ordered) {
            val match = SourceApi.match(plugin, target)
            if (match != null) return match
        }
        return null
    }

    fun setPreferredSource(song: Song, pluginId: String, matched: Song? = null) {
        val songId = song.id
        if (songId.isBlank() || pluginId.isBlank()) return
        preferredPlugins[songId] = pluginId
        if (song.isMusicFree && matched != null) {
            val platform = MusicFreeRuntime.parseSource(matched.source)?.first.orEmpty()
            sourceOverrides[songId] = SourceOverride(pluginId, matched.id, platform)
            streamPlugins[songId] = pluginId
            streamItemIds[songId] = matched.id
        } else {
            streamPlugins.remove(songId)
            streamItemIds.remove(songId)
            actualPlatforms.remove(songId)
        }
        autoStates.keys.removeIf { it.startsWith("$songId@") }
        matchMisses.keys.removeIf { it.endsWith("@$songId") }

        commentPlugins.remove(songId)
        commentSeen.remove(songId)
        invalidateSongStream(songId)
    }

    fun adoptSourceMetadata(song: Song, matched: Song): Song {
        if (!song.isMusicFree) return song
        return song.copy(
            name = matched.name.ifBlank { song.name },
            artists = matched.artists.ifEmpty { song.artists },
            album = matched.album.ifBlank { song.album },
            cover = matched.cover.ifBlank { song.cover },

            lyricId = matched.lyricId.ifBlank { matched.id },
            artistIds = matched.artistIds,
            albumId = matched.albumId,
        )
    }

    fun preferFirstAutoSource(songId: String, br: Int) {
        if (songId.isBlank()) return
        val enabled = MusicFreePluginStore.enabledPlugins()
        val primary = MusicFreePluginStore.primaryPlugins()
        val seed = (primary + enabled.filterNot { p -> primary.any { it.id == p.id } })
            .map { it.id }
        if (seed.isNotEmpty()) pinnedOrders[songId] = seed
        preferredPlugins.remove(songId)
        sourceOverrides.remove(songId)
        autoStates.remove(autoKey(songId, br))
        streamPlugins.remove(songId)
        streamItemIds.remove(songId)
        actualPlatforms.remove(songId)
        matchMisses.keys.removeIf { it.endsWith("@$songId") }
        invalidateSongStream(songId)
    }

    private fun autoKey(id: String, br: Int) = "$id@$br"

    private fun autoOrder(songId: String): List<String> {
        val enabled = MusicFreePluginStore.enabledPlugins()
        if (enabled.isEmpty()) return emptyList()
        val ids = enabled.map { it.id }
        val base = pinnedOrders[songId]?.let { seed ->
            val valid = seed.filter { it in ids }
            valid + ids.filterNot { it in valid }
        } ?: ids
        val preferred = preferredPlugins[songId]?.takeIf { it in ids }
        return if (preferred != null) {
            listOf(preferred) + base.filterNot { it == preferred }
        } else {
            base
        }
    }

    private fun localMissFresh(pluginId: String, songId: String): Boolean {
        val at = matchMisses["$pluginId@$songId"] ?: return false
        if (System.currentTimeMillis() - at <= MATCH_MISS_TTL_LOCAL_MS) return true
        matchMisses.remove("$pluginId@$songId")
        return false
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

        SourceApi.ensureLoaded()
        val order = autoOrder(id)
        if (order.isEmpty()) return@withContext null

        val key = autoKey(id, br)
        val state = autoStates[key]
        var index = state?.index ?: 0
        if (index !in order.indices) index = 0
        val target = SongMatch.targetOf(title, artist, album)

        var tried = 0
        var cursor = index
        while (cursor < order.size && tried < limit) {
            val pluginId = order[cursor]
            cursor++
            if (localMissFresh(pluginId, id)) continue
            val plugin = MusicFreePluginStore.pluginById(pluginId) ?: continue
            tried++
            val match = SourceApi.match(plugin, target)
            if (match == null) {
                rememberMatchMiss(pluginId, id)
                continue
            }
            val item = SourceApi.itemFor(
                id = match.id,
                plugin = plugin,
                platform = SourceApi.platformOf(match.source),
                title = match.name,
                artist = match.artistText,
                album = match.album,
            )
            val media = SourceApi.media(plugin, item, br)
            if (media == null) {
                rememberMatchMiss(pluginId, id)
                continue
            }
            autoStates[key] = AutoState(order, cursor - 1)
            actualPlatforms[id] = SourceApi.textOf(item, "platform", "source")
                .ifBlank { plugin.name }
            streamPlugins[id] = plugin.id
            streamItemIds[id] = match.id
            urlCache[urlKey(id, br, AUTO_SOURCE)] = UrlEntry(media.first, System.currentTimeMillis())
            if (media.second > 0L) resolvedSizeCache[urlKey(id, br, AUTO_SOURCE)] = media.second
            return@withContext media.first
        }
        null
    }

    private fun rememberMatchMiss(pluginId: String, songId: String) {
        if (matchMisses.size > 2048) matchMisses.clear()
        matchMisses["$pluginId@$songId"] = System.currentTimeMillis()
    }

    suspend fun fallbackPlaybackSource(song: Song, br: Int): Boolean = withContext(Dispatchers.IO) {
        if (!song.isOnline) return@withContext false
        SourceApi.ensureLoaded()
        val order = MusicFreePluginStore.enabledPlugins().map { it.id }
        if (order.isEmpty()) return@withContext false
        val current = streamPluginId(song).orEmpty()
        val from = order.indexOf(current)
        val chain = if (from < 0) order else order.drop(from + 1) + order.take(from)
        val target = SongMatch.targetOf(song)
        for (pluginId in chain) {
            if (localMissFresh(pluginId, song.id)) continue
            val plugin = MusicFreePluginStore.pluginById(pluginId) ?: continue
            val match = SourceApi.match(plugin, target)
            if (match == null) {
                rememberMatchMiss(pluginId, song.id)
                continue
            }
            val platform = SourceApi.platformOf(match.source)
            val item = SourceApi.itemFor(
                id = match.id,
                plugin = plugin,
                platform = platform,
                title = match.name,
                artist = match.artistText,
                album = match.album,
            )
            val media = SourceApi.media(plugin, item, br)
            if (media == null) {
                rememberMatchMiss(pluginId, song.id)
                continue
            }
            sourceOverrides[song.id] = SourceOverride(plugin.id, match.id, platform)
            streamPlugins[song.id] = plugin.id
            streamItemIds[song.id] = match.id
            actualPlatforms[song.id] = SourceApi.textOf(item, "platform", "source")
                .ifBlank { plugin.name }
            urlCache[urlKey(song.id, br, song.source)] = UrlEntry(media.first, System.currentTimeMillis())
            if (media.second > 0L) resolvedSizeCache[urlKey(song.id, br, song.source)] = media.second
            return@withContext true
        }
        false
    }

    private const val MEM_TTL_DEFAULT_MS = 20 * 60 * 1000L

    private class UrlEntry(val url: String, val at: Long)

    private val urlCache = ConcurrentHashMap<String, UrlEntry>()
    private val resolvedSizeCache = ConcurrentHashMap<String, Long>()

    private fun urlKey(id: String, br: Int, source: String) = "$source@$id@$br"

    fun storedStreamSizeFor(id: String, br: Int, source: String): Long =
        resolvedSizeCache[urlKey(id, br, source)] ?: 0L

    fun rememberStreamSize(id: String, br: Int, source: String, size: Long) {
        if (size <= 0L) return
        resolvedSizeCache[urlKey(id, br, source)] = size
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
        } else {
            sourceOverrides[id]?.let { builder.appendQueryParameter("sp", it.pluginId) }
        }
        return builder.build().toString()
    }

    fun cachedStreamUrl(id: String, br: Int, source: String): String? {
        val key = urlKey(id, br, source)
        val entry = urlCache[key] ?: return null
        if (System.currentTimeMillis() - entry.at >= MEM_TTL_DEFAULT_MS) {
            urlCache.remove(key)
            return null
        }
        return entry.url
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
        matchMisses.clear()
        actualPlatforms.clear()
        streamPlugins.clear()
        streamItemIds.clear()
        sourceOverrides.clear()
    }

    fun invalidateAutoOrder() {
        autoStates.clear()
        pinnedOrders.clear()
        matchMisses.clear()
    }

    suspend fun resolveStreamUrl(
        id: String,
        br: Int,
        source: String,
        force: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        if (id.isBlank()) return@withContext null
        if (!force) cachedStreamUrl(id, br, source)?.let { return@withContext it }
        val override = sourceOverrides[id]
        if (override != null) {
            val target = SourceApi.enabledPlugin(override.pluginId)
            if (target != null) {
                val item = SourceApi.itemFor(override.itemId, target, override.platform)
                val media = SourceApi.media(target, item, br)
                if (media != null) {
                    urlCache[urlKey(id, br, source)] = UrlEntry(media.first, System.currentTimeMillis())
                    if (media.second > 0L) resolvedSizeCache[urlKey(id, br, source)] = media.second
                    return@withContext media.first
                }
            }

        }
        val parsed = MusicFreeRuntime.parseSource(source) ?: return@withContext null
        val plugin = SourceApi.enabledPlugin(parsed.second) ?: return@withContext null
        val item = SourceApi.itemFor(id, plugin, parsed.first)
        val media = SourceApi.media(plugin, item, br) ?: return@withContext null
        urlCache[urlKey(id, br, source)] = UrlEntry(media.first, System.currentTimeMillis())
        if (media.second > 0L) resolvedSizeCache[urlKey(id, br, source)] = media.second
        media.first
    }

    suspend fun resolveStream(song: Song, br: Int, force: Boolean = false): StreamInfo? {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return null

        if (song.isMusicFree) {
            resolveStreamUrl(song.id, br, song.source, force)?.let { return StreamInfo(it) }
            return null
        }
        val url = resolveAutoStreamUrl(
            song.id, br, song.name, song.artistText, song.album, force,
        ) ?: return null
        return StreamInfo(url)
    }

    suspend fun prefetch(song: Song?, br: Int) {
        if (song == null || song.isLocal || song.isCloud || song.id.isBlank()) return
        if (song.isMusicFree) {
            if (cachedStreamUrl(song.id, br, song.source) != null) return
            val _ = runCatching { resolveStreamUrl(song.id, br, song.source) }
            return
        }
        if (cachedStreamUrl(song.id, br, AUTO_SOURCE) != null) return
        val _ = runCatching {
            resolveAutoStreamUrl(
                song.id, br, song.name, song.artistText, song.album, limit = 1,
            )
        }
    }

    fun bestMatch(candidates: List<Song>, title: String, artist: String, album: String = ""): Song? =
        SongMatch.pick(SongMatch.targetOf(title, artist, album), candidates)

    fun similarity(a: String, b: String): Float = SongMatch.similarity(a, b)

    fun clearLyricCache() {
        lyricCache.clear()
        val _ = runCatching { AppCache.deleteDir(lyricDiskDir()) }
    }

    fun clearCaches() {
        NeteaseApi.clear()
        SourceApi.clear()
        artistAvatarCache.clear()
        neteaseMatchIds.clear()
        neteaseMatchMisses.clear()
        shareUrlCache.clear()
        commentPlugins.clear()
        commentSeen.clear()
        clearLyricCache()
        clearStreamCache()
    }
}
