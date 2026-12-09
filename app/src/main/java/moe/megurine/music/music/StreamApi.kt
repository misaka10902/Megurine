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

/*
 * ============================================================================
 *  本文件是整个在线音乐链路的唯一入口，按职责分成四块：
 *
 *  1. CoverUrls   —— 封面地址（升 https / 按尺寸取图），不发请求
 *  2. SongMatch   —— 跨音源匹配引擎（歌名 + 歌手 + 专辑 三向评分）
 *  3. NeteaseApi  —— 网易云官方接口：歌手/专辑搜索、歌手页/专辑页、歌单榜单、
 *                    分享链接匹配、歌词兜底
 *  4. SourceApi   —— MusicFree 音源：搜索、取链、歌词、评论
 *  5. StreamApi   —— 对外门面：搜索编排、智能选源、取流缓存、分享、封面
 *
 *  约定（必须遵守，否则又会退化成屎山）：
 *  - 歌曲元数据 / 播放链接 / 歌词 / 评论 一律来自 MusicFree 音源；
 *  - 网易云只做「歌手/专辑搜索与页面信息」「分享链接匹配」「无歌词时的歌词兜底」；
 *  - 换源匹配的基准永远是列表条目的元数据，绝不使用上一轮匹配结果；
 *  - 任何兜底都必须有明确上限，禁止「全音源轮询 + 多查询穷举」。
 * ============================================================================
 */

// ----------------------------------------------------------------------------
// 1. 封面地址
// ----------------------------------------------------------------------------

private object CoverUrls {

    fun isHttp(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    fun isLocal(url: String): Boolean =
        url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/")

    /** 网易云搜索接口下发 http 封面，歌手/专辑接口下发 https；统一升到 https。 */
    fun secure(url: String): String {
        if (url.startsWith("//")) return "https:$url"
        if (url.startsWith("http://", ignoreCase = true) && isNeteaseImageHost(url)) {
            return "https://" + url.substring(7)
        }
        return url
    }

    /**
     * 封面地址是否已自带尺寸参数。
     *
     * 官方接口用 `param=300y300`，音源脚本下发的是它自己的 `imageView/thumbnail` 形式。
     * 两套规则不能叠加：给 `?imageView=1&thumbnail=500y500&type=jpg` 再补一个 `param`
     * 会落到另一条缩图分支，部分 CDN 节点直接不给图。
     */
    fun hasOwnSizing(url: String): Boolean =
        url.contains("param=", ignoreCase = true) ||
            url.contains("imageView=", ignoreCase = true) ||
            url.contains("thumbnail=", ignoreCase = true)

    /**
     * 音源（MusicFree）下发的封面：只做协议升级，原样保留脚本给的尺寸参数。
     * 尺寸由脚本自己决定，宿主不再掺官方那套 `param`。
     */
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

    /** 兜底基址：去掉查询串后的网易图床地址，别的图床返回空串（不要乱拼 param）。 */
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

// ----------------------------------------------------------------------------
// 2. 匹配引擎
// ----------------------------------------------------------------------------

/**
 * 汉字归一：网易云习惯用繁体 / 日本汉字标注日语歌手，其他平台多用简体，
 * 直接逐字比较会把「米津玄師」和「米津玄师」判成两个人。
 * 先用 ICU 的繁→简转写，再补一层日本新字体（中文繁简体系里没有对应字形）的映射。
 */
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


/**
 * 换源、分享链接、歌手页/专辑页歌曲、歌单导入四处共用同一套评分。
 * 只看「歌名 + 歌手 + 专辑」，时长仅作微调；不看 id（各平台 id 体系完全不同）。
 */
internal object SongMatch {

    const val THRESHOLD = 0.80f

    /** 歌名本身必须先过线，否则加权也救不回来。 */
    private const val TITLE_GATE = 0.70f

    /** 歌手必须可辨认，避免「同名不同人」被当成同一首。 */
    private const val ARTIST_GATE = 0.55f

    private const val DURATION_FAR_MS = 15_000L

    /** 「不是原版录音」的标记词：匹配基准里没有、候选里出现，就拒收该候选。 */
    private val DERIVATIVE_MARKERS = listOf(
        "翻唱", "翻自", "翻录", "伴奏", "offvocal", "off vocal", "instrumental", "karaoke",
        "ok版", "cover", "covered", "tribute", "remix", "nightcore",
        "女声版", "男声版", "童声版", "抖音", "铃声", "串烧", "降调", "升调",
        "慢摇", "电音", "dj版",
    )

    /**
     * 匹配基准。必须取自**列表条目**的元数据（歌手页/专辑页即网易云下发的那条），
     * 绝不能用上一个音源匹配出来的歌曲，否则会一路污染下去（多米诺骨牌）。
     */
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

    /**
     * 「A / B」「A、B」「A&B」这类歌手串拆成独立歌手，逐位参与比对
     * （括号说明在归一化时统一去掉）。
     *
     * 音源普遍把合唱写成「A&B」或「A & B」，两种密度都要认，否则整串会被当成一位歌手：
     * 列表只显示成一个名字，点进去也查不到人。
     */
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
        // 翻唱 / 伴奏 / 改编这类条目在原版元数据里不会出现：候选带上一律拒收，
        // 否则「歌名 + 歌手」都撞上（翻唱者常被平台登记成原唱）时就会选到翻唱版。
        if (isDerivative(target.title, title) || isDerivative(target.album, album)) return 0f
        val titleScore = similarity(titleKey, normalize(title))
        if (titleScore < TITLE_GATE) return 0f

        val artistKeys = target.artists.map { normalize(it) }.filter { it.isNotEmpty() }
        val artistScore = if (artistKeys.isEmpty()) 1f else artistMatch(artistKeys, artists)
        if (artistKeys.isNotEmpty() && artistScore < ARTIST_GATE) return 0f

        val albumKey = albumKeyOf(target.album)
        val albumScore = if (albumKey.isEmpty()) -1f else albumMatch(albumKey, album)

        // 时长差过大直接拒收，不再做加减分微调：同一首歌的时长可以差几秒，
        // 但差出 15 秒基本就是同名不同版，交给分数微调只会放进来翻唱/现场版。
        if (target.durationMs > 0L && durationMs > 0L &&
            kotlin.math.abs(target.durationMs - durationMs) > DURATION_FAR_MS
        ) return 0f

        val total = when {
            // 歌手缺失（异常数据）：只能靠歌名，要求接近完全一致
            artistKeys.isEmpty() -> titleScore * 0.9f
            // 专辑缺失或不可靠（各平台译名不同）：权重让给歌名与歌手
            albumScore < 0f -> titleScore * 0.55f + artistScore * 0.45f
            else -> titleScore * 0.50f + artistScore * 0.35f + albumScore * 0.15f
        }
        return total.coerceIn(0f, 1f)
    }

    /** 在候选集里取分数最高的一条，达不到阈值就返回 null。 */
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

    // ------------------------------------------------------------------
    // 文本处理
    // ------------------------------------------------------------------

    private val BRACKETS = Regex("""[（(][^）)]*[）)]|[\[【][^\]】]*[\]】]""")

    private val NOISE = listOf(
        "feat", "ft", "instrumental", "karaoke", "explicit", "remix", "cover",
        "live", "version", "伴奏", "官方版", "正式版", "豪华版", "升级版", "翻唱",
        "纯音乐", "现场版", "版",
    )

    /**
     * 归一化：小写、全角转半角、去掉括号说明、只保留字母与数字、去掉尾部噪声词。
     * 归一化结果只用于比对，不参与展示。
     */
    fun normalize(raw: String): String {
        if (raw.isEmpty()) return ""
        var text = BRACKETS.replace(raw.lowercase(), "")
        // 繁体 / 日本汉字先折成简体，再逐字比较（网易云与其它平台的写法差异主要在这里）。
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

    /**
     * 歌手比对：只认「归一化后完全一致」或「差异只剩拉丁别名」两种。
     *
     * 旧实现用相似度兜底，导致「李荣浩的粉丝」这类搬运/翻唱号（包含原唱名）
     * 也能拿到高分，于是选到翻唱版。现在这类带中文后缀的名字直接判为不匹配。
     */
    private fun artistMatch(targetKeys: List<String>, candidates: List<String>): Float {
        if (targetKeys.isEmpty()) return 1f
        if (candidates.isEmpty()) return 0f
        val keys = candidates.map { normalize(it) }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) return 0f
        val scores = targetKeys.map { targetKey -> keys.maxOf { artistNameScore(it, targetKey) } }
        // 主唱都认不出来，就没有可信度。
        if (scores.first() < 0.88f) return 0f
        if (scores.all { it > 0f }) return scores.average().toFloat()
        // 平台只登记了主唱（合作曲常见）：主唱完全对上时给降权分，仍可过闸。
        return 0.70f
    }

    private fun artistNameScore(key: String, targetKey: String): Float {
        if (key == targetKey) return 1f
        if (key.contains(targetKey) && isAliasResidue(key, targetKey)) return 0.92f
        if (targetKey.contains(key) && isAliasResidue(targetKey, key)) return 0.90f
        return 0f
    }

    /** 长名字去掉短名字后剩下的部分只能是拉丁字母/数字（"G.E.M. 邓紫棋" 这种别名写法）。 */
    private fun isAliasResidue(longer: String, shorter: String): Boolean {
        val index = longer.indexOf(shorter)
        if (index < 0) return false
        val residue = longer.removeRange(index, index + shorter.length)
        if (residue.isEmpty()) return true
        return residue.all { it.code < 128 }
    }

    /**
     * 非原版条目判定：候选的歌名/专辑里出现「翻唱、伴奏、cover」等标记，
     * 而匹配基准（原版元数据）里没有，就认为不是同一版录音。
     */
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

// ----------------------------------------------------------------------------
// 3. 网易云官方接口
// ----------------------------------------------------------------------------

/**
 * 整个应用里唯一允许出现的网易云链路，只负责：
 * 1. 歌手 / 专辑搜索；2. 歌手页、专辑页信息展示（含曲目列表）；
 * 3. 分享链接匹配；4. 歌词兜底。
 * 歌单搜索 / 榜单在页面改版前临时保留。
 */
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

    // ------------------------------------------------------------------
    // 请求基础设施
    // ------------------------------------------------------------------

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

    // ------------------------------------------------------------------
    // 歌手 / 专辑搜索
    // ------------------------------------------------------------------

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
            )
        }
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------
    // 歌手页
    // ------------------------------------------------------------------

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

    // ------------------------------------------------------------------
    // 专辑页
    // ------------------------------------------------------------------

    private val albumIdCache = ConcurrentHashMap<String, String>()
    private val albumInfoCache = ConcurrentHashMap<String, StreamApi.AlbumInfo>()

    suspend fun resolveAlbumId(albumName: String, artistName: String = ""): String? =
        withContext(Dispatchers.IO) {
            val name = foldNumerals(SongMatch.normalize(albumName))
            if (name.isEmpty()) return@withContext null
            val artist = SongMatch.normalize(artistName)
            val cacheKey = name + "@" + artist
            albumIdCache[cacheKey]?.let { return@withContext it }
            // 一次搜索搞定：专辑名严格相等（中文数字折算），有歌手时再要求歌手命中。
            // 不再翻歌手专辑列表、不再用低相似度兜底，避免同名专辑串到别人名下。
            val keyword = if (artistName.isBlank()) {
                albumName.trim()
            } else {
                "${artistName.trim()} ${albumName.trim()}"
            }
            val raw = officialSearchRaw(10, keyword, 0, 30) ?: return@withContext null
            val id = runCatching {
                val arr = JSONObject(raw).optJSONObject("result")?.optJSONArray("albums")
                    ?: return@runCatching null
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    val candidateId = a.optString("id").ifBlank { continue }
                    val candidate = foldNumerals(SongMatch.normalize(a.optString("name")))
                    if (candidate != name) continue
                    if (artist.isNotEmpty() && albumArtists(a).none { it == artist }) continue
                    return@runCatching candidateId
                }
                null
            }.getOrNull()
            id.also { if (it != null) albumIdCache[cacheKey] = it }
        }

    private val cnDigits = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九")

    /** 中文数字折算为阿拉伯数字，用于专辑名比对（十一月的萧邦 → 11月的萧邦）。 */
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
        ).also {
            if (albumInfoCache.size > 32) albumInfoCache.clear()
            albumInfoCache[albumId] = it
        }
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

    // ------------------------------------------------------------------
    // 歌单（改版前临时保留）/ 榜单
    // ------------------------------------------------------------------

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

    /** 只需要歌单标题时不拉取整份 tracks，避免导入链接被 1000 首解析拖慢。 */
    suspend fun playlistName(id: String): String = withContext(Dispatchers.IO) {
        val pid = id.trim()
        if (pid.isBlank()) return@withContext ""
        val url = "$BASE/api/v6/playlist/detail?id=" + URLEncoder.encode(pid, "UTF-8") + "&n=1"
        val raw = getJson(url, 10_000) ?: return@withContext ""
        runCatching {
            JSONObject(raw).optJSONObject("playlist")?.optString("name").orEmpty()
        }.getOrDefault("")
    }

    /** 歌单搜索结果缺封面时补一张（已缓存，只在封面为空时调用）。 */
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
            // 每个分类各存一份：发现页 20 个分类互不覆盖，回到已看过的分类直接用缓存。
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

    // ------------------------------------------------------------------
    // 分享链接匹配
    // ------------------------------------------------------------------

    /** 分享链接匹配结果：必须区分"没有同名歌曲"与"请求失败"，两者不能共用 miss 缓存。 */
    internal sealed interface ShareMatch {
        data class Found(val id: String) : ShareMatch
        data object Missing : ShareMatch
        data object Failed : ShareMatch
    }

    /**
     * 分享链接匹配：拿标题 + 歌手在网易云找同一首歌。
     * 网络失败返回 [ShareMatch.Failed]，调用方不能像"没有同名歌曲"那样长期缓存，
     * 否则一次请求抖动就会让这首歌在半小时内都拿不到分享链接（超级岛时有时无的主因之一）。
     */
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
                // 已经有结果但都对不上，说明命名差异太大，换查询也基本无望，省掉一次请求
                break
            }
            ShareMatch.Missing
        }

    // ------------------------------------------------------------------
    // 解析
    // ------------------------------------------------------------------

    private fun albumArtists(a: JSONObject): List<String> {
        val out = ArrayList<String>()
        a.optJSONObject("artist")?.optString("name")?.let {
            if (it.isNotBlank()) out += SongMatch.normalize(it)
        }
        val artists = a.optJSONArray("artists")
        if (artists != null) {
            for (k in 0 until artists.length()) {
                artists.optJSONObject(k)?.optString("name")?.let {
                    if (it.isNotBlank()) out += SongMatch.normalize(it)
                }
            }
        }
        return out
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
        val cover = CoverUrls.secure(al?.optString("picUrl").orEmpty())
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

// ------------------------------------------------------------------
// 歌词优化：按同名歌曲匹配算法找到 QQ 音乐曲目，取 QRC 逐字歌词
// ------------------------------------------------------------------

private const val LYRIC_PROVIDER_SOURCE = "lyricprovider"

/**
 * 歌词源。曲库搜索 → 同名匹配（复用 [SongMatch]）→ QRC 下载解密 → 增强 LRC。
 *
 * 全部是公开的 HTTPS 接口，不需要登录态与签名，只需要 `Referer: y.qq.com`；
 * 时间轴是逐字绝对毫秒，因此能直接喂给 [buildLyrics] 的 `<>` 解析。
 */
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

    /** 搜索结果用于匹配，命中一条就够：取前 10 条交给 [SongMatch] 打分。 */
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
            // 部分曲目没有逐字 QRC，只给普通 LRC，这种原样使用。
            val lyric = when {
                lines.isNotEmpty() -> if (wordByWord) QrcLyric.enhancedLrc(lines) else QrcLyric.plainLrc(lines)
                else -> content.takeIf { it.contains('[') }
            } ?: return@withContext null

            LyricResult(
                lyric = lyric,
                translation = decryptBlock(xml, "contentts")?.let(QrcLyric::toLrc).orEmpty(),
                roman = decryptBlock(xml, "contentroma")?.let(QrcLyric::toLrc).orEmpty(),
            )
        }

    private fun searchCandidates(keyword: String): List<Song>? {
        val url = SEARCH_URL + "?format=json&n=10&cr=1&p=1&w=" +
            URLEncoder.encode(keyword, "UTF-8")
            val raw = HttpClient.text(url, headers = headers) ?: return null
            // 响应偶尔带 callback 包装，从第一个 '{' 开始才是 JSON。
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

    /** 取 `<tag><![CDATA[...]]>` 块并解密；缺失或解不开都返回 null。 */
    private fun decryptBlock(xml: String, tag: String): String? {
        val match = Regex("<$tag[^>]*>.*?<!\\[CDATA\\[(.*?)]]>", RegexOption.DOT_MATCHES_ALL)
            .find(xml) ?: return null
        val body = match.groupValues[1].trim()
        if (body.isEmpty()) return null
        // content 是加密的十六进制，contentts / contentroma 直接给明文 LRC。
        if (body.contains('[')) return body
        return runCatching { QrcCodec.decrypt(body) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: body.takeIf { it.contains('[') }
    }
}

// ----------------------------------------------------------------------------
// 4. MusicFree 音源
// ----------------------------------------------------------------------------

/**
 * MusicFree 音源客户端：搜索、取链、歌词、评论。
 *
 * 只保留「一次搜索 + 最多一次补充查询」的匹配策略，禁止全音源穷举。
 */
private object SourceApi {

    /** `插件ID \\u0001 条目ID` → 插件原始条目 JSON（取链/评论要完整条目）。 */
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

    /** 组装可交给插件调用的条目：优先复用搜索缓存，缺字段再用歌曲信息补齐。 */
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

    /** 只有「已启用」的音源才可用；被移除或停用的音源视为不可用（交给重新匹配流程）。 */
    fun enabledPlugin(pluginId: String): MusicFreePlugin? =
        MusicFreePluginStore.enabledPlugins().firstOrNull { it.id == pluginId }

    fun platformOf(source: String?): String =
        MusicFreeRuntime.parseSource(source.orEmpty())?.first.orEmpty()

    // ------------------------------------------------------------------
    // 搜索
    // ------------------------------------------------------------------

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
        // 用 LinkedHashMap 保持顺序，同时让 names 与 ids 严格一一对应：
        // 「A&B」拆出来的第二位歌手没有自己的平台 ID，回落成名字，避免索引错位。
        val slots = LinkedHashMap<String, String>()
        val array = item.optJSONArray("artists")
        if (array != null) {
            for (i in 0 until array.length()) {
                val artist = array.optJSONObject(i)
                // 少数音源直接给字符串数组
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

    /**
     * 在单个音源里按元数据匹配同一首歌。
     *
     * 查询最多两次：先「歌名 + 首位歌手」，没结果再「歌名 + 专辑」。
     * 命中 0.95 以上立即停止，避免继续消耗请求。
     */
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

    // ------------------------------------------------------------------
    // 取链 / 歌词 / 评论
    // ------------------------------------------------------------------

    /** 四档音质与 MusicFree 插件的 supportedQualities 对应。 */
    private val QUALITY_ORDER = listOf("low", "standard", "high", "super")

    fun qualityOf(br: Int): String = when {
        br <= 0 -> "high"
        br <= 128 -> "low"
        br <= 192 -> "standard"
        br <= 320 -> "high"
        else -> "super"
    }

    /**
     * 取播放地址。最多三次：目标音质 → high → standard。
     * 插件忽略 quality 时会返回同一地址，按 URL 去重避免重复请求。
     */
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
            // 极少数插件会把封面/落地页塞进 url，直接排除而不是缓存成可用播放链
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
            // 有的插件给秒级时间戳，统一成毫秒再格式化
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
        // 只有插件明确到底、或整页没有任何条目才算到底。
        // 各插件每页条数不统一（20/40 都用），按固定 pageSize 推断会让第一页就直接判「到底」。
        val endReached = comments.isEmpty() || explicitEnd(obj) == true
        CommentPage(comments = comments, cursor = page.toLong(), endReached = endReached)
    }

    /**
     * 评论数组：各插件的外壳并不统一——`{data:[...]}`、`{data:{comments:[...]}}`、
     * `{result:{list:[...]}}` 都存在。只认顶层三个键会让后面那种整页丢光，
     * 所以按广度优先往里找两层，遇到空数组就当作「这一页确实没有」直接收工。
     */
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

    /** 插件是否明确表示没有下一页：`isEnd` 反向为 `hasMore`，两者都会被部分插件漏给。 */
    private fun explicitEnd(obj: JSONObject): Boolean? {
        jsonBoolean(obj, "isEnd", "is_end", "end", "isLast", "is_last")?.let { return it }
        jsonBoolean(obj, "hasMore", "has_more", "hasNext", "has_next", "hasnext")?.let { return !it }
        // 有些插件把状态塞进 data/result 里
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

    /**
     * 评论 id：QQ / 汽水给的是长字符串，`toLongOrNull()` 会把它变成 0，
     * 之后所有评论都挤在同一个 key 上（分页去重会把整页判成"重复"）。
     * 数字 id 原样用，字符串 id 走 64 位多项式散列，同曲内足够区分。
     */
    private fun commentIdOf(c: JSONObject): Long {
        val raw = textOf(c, "id", "commentId", "comment_id", "cmtid", "commentid")
        raw.toLongOrNull()?.let { return it }
        if (raw.isBlank()) return 0L
        var hash = 1125899906842597L
        for (ch in raw) hash = 31L * hash + ch.code
        return hash
    }

    /** 评论数组可能落在这些键上（第一层是外壳，第二层是 data 里的明细）。 */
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

// ----------------------------------------------------------------------------
// 5. 对外门面
// ----------------------------------------------------------------------------

/**
 * 在线音乐的唯一入口。
 *
 * 分层：
 * - 歌曲搜索 / 歌单搜索 → 选定音源（歌单在页面改版前仍走网易云）；
 * - 歌手 / 专辑搜索与页面 → 网易云；
 * - 元数据 / 取链 / 歌词 / 评论 → 音源；
 * - 分享链接 → 网易云匹配，结果缓存复用给歌词兜底。
 */
object StreamApi {

    /** 网易云元数据来源标记：只用于歌手页/专辑页/歌单页的曲目与分享匹配。 */
    const val NETEASE = "netease"

    /** 智能选源标记：元数据来自网易云，播放时按音源顺序匹配取链。 */
    const val AUTO_SOURCE = "mfauto"

    private const val SOURCE_ENDPOINT = "https://musicfree.local/api.php"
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
    )

    // ------------------------------------------------------------------
    // 搜索：歌曲走音源，歌手/专辑走网易云，歌单改版前走网易云
    // ------------------------------------------------------------------

    /** 当前搜索使用的音源：优先用户选择，失效时退回第一个已开启的音源。 */
    fun selectedSearchPlugin(): MusicFreePlugin? {
        val enabled = MusicFreePluginStore.enabledPlugins()
        if (enabled.isEmpty()) return null
        val preferred = MusicLibrary.settings.value.searchPluginId
        return enabled.firstOrNull { it.id == preferred } ?: enabled.first()
    }

    /**
     * 歌曲搜索：顺序、字段、分页全部按音源自己的搜索结果来，不再二次排序或补封面。
     */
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

    /** 链接导入的歌单平台只按域名判定，不猜内容。 */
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

    /**
     * 酷狗分享链接里的 gcid 是短码，插件只认数字 specialid；
     * 分享页用移动端 UA 访问会在 HTML 里内嵌 `specialid":3372652`。
     */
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
            // QQ 的 importMusicSheet 能自己解析链接，但 getMusicSheetInfo 只认数字歌单 ID
            MusicFreePlatforms.QQ -> playlistIdFromUrl(url).ifBlank { url }
            MusicFreePlatforms.KUGOU -> resolveKugouSpecialId(url) ?: url
            MusicFreePlatforms.MIGU ->
                Regex("""[?&]playlistId=(\d+)""").find(url)?.groupValues?.getOrNull(1)
                    ?: Regex("""/playlist/(\d+)""").find(url)?.groupValues?.getOrNull(1)
                    ?: url
            else -> url
        }

    /** 各类分享链接里可用于 getMusicSheetInfo 的歌单 ID。 */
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

    /** 音源拿不到标题时的最后一档：读分享页的 og:title / <title>。 */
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

    /**
     * 歌单标题：网易云走官方详情接口，其它平台走音源 getMusicSheetInfo，
     * 都没有才退回分享页 title。最多两次音源查询，避免导入被兜底拖住。
     */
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

    /**
     * 取一次音源的歌单详情：标题和封面都在返回的 sheetItem / playlist / info 里，
     * 不能只看 importMusicSheet 的歌曲数组（那里没有歌单封面）。
     */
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

    /** 歌单封面：各家插件可能放在 sheetItem / playlist / info 下，键名也不统一。 */
    private fun coverFromSheetJson(obj: JSONObject): String {
        val keys = arrayOf("artwork", "coverImg", "cover", "pic", "imgurl", "imgUrl")
        SourceApi.textOf(obj, *keys).takeIf { it.isNotBlank() }?.let { return it }
        for (key in listOf("sheetItem", "playlist", "info")) {
            val nested = obj.optJSONObject(key) ?: continue
            SourceApi.textOf(nested, *keys).takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    /**
     * 链接导入：只走 MusicFree 插件的 `importMusicSheet`，按域名选中对应厂商的已启用音源。
     * 条目直接由插件原始 JSON 转成固定音源歌曲（mf@平台@插件ID），不经过网易云匹配。
     */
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

    /** 按音源顺序搜索，命中即止（猜你想听 / 电台兜底）。 */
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

    /** 在指定音源里按「歌名 + 歌手 + 专辑」匹配同一首歌。 */
    suspend fun matchInPlugin(pluginId: String, song: Song): Song? {
        SourceApi.ensureLoaded()
        val plugin = SourceApi.enabledPlugin(pluginId) ?: return null
        return SourceApi.match(plugin, SongMatch.targetOf(song))
    }

    /**
     * 按音源顺序逐个匹配（电台切到在线音源）。
     * 元数据只用作匹配基准，不会被结果反向覆盖。
     * `useSourceCover` 必须为 true：电台曲目的封面来自电台，切过来要保留音源封面。
     */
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

    suspend fun searchPlaylists(
        keyword: String,
        limit: Int = 30,
        offset: Int = 0,
    ): List<SearchPlaylist> = NeteaseApi.searchPlaylists(keyword, limit, offset)

    // ------------------------------------------------------------------
    // 歌手页 / 专辑页（网易云信息）
    // ------------------------------------------------------------------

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

    suspend fun songDetail(songId: String): Song? = NeteaseApi.songDetail(songId)

    suspend fun playlistTracks(id: String): OnlinePlaylistInfo = NeteaseApi.playlistTracks(id)

    suspend fun playlistFirstCover(playlistId: String): String =
        NeteaseApi.playlistFirstCover(playlistId)

    suspend fun chartBoards(
        offset: Int = 0,
        limit: Int = 30,
        cat: String = "官方",
    ): List<TrendItem> = NeteaseApi.chartBoards(offset, limit, cat)

    suspend fun rankingBoards(): List<TrendItem> = NeteaseApi.rankingBoards()

    // ------------------------------------------------------------------
    // 歌词：歌词优化开启时全链路（播放/实时/下载写词）优先 weapi，失败回落音源
    // ------------------------------------------------------------------

    // schema 3 起歌词源改为 LyricProvider（QQ QRC），旧缓存里的网易 LRC 必须失效。
    // schema 4 起解析 QQ 的明文译文块（contentts），此前缓存里的译文是空的。
    private const val LYRIC_CACHE_SCHEMA = 4
    private val lyricCache = ConcurrentHashMap<String, LyricResult>()

    fun cachedLyric(song: Song): LyricResult? = lyricCache[song.id]

    /** 换源后旧音源的歌词作废，避免内存缓存把上一家的歌词直接命中。 */
    fun dropLyricCache(songId: String) {
        if (songId.isNotBlank()) lyricCache.remove(songId)
    }

    /** 本地/云端歌词读出来后放入统一内存缓存，切歌回来可首帧命中（与在线歌词同款）。 */
    fun cacheLyric(song: Song, result: LyricResult) {
        putLyricMemory(song, result)
    }

    suspend fun fullLyric(song: Song): LyricResult? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud) return@withContext null
        cachedLyric(song)?.let { return@withContext it }
        readLyricDisk(song)?.let {
            putLyricMemory(song, it)
            return@withContext it
        }
        // 歌词优化开启：全局在线歌曲（播放、实时歌词、下载写词）统一优先 LyricProvider 的
        // QRC 歌词，匹配不到才回落到当前 MusicFree 音源；关闭时保持原来的音源歌词链路。
        val optimized = if (MusicLibrary.settings.value.lyricOptimize) {
            val wordByWord = MusicLibrary.settings.value.lyricWordByWord
            runCatching { LyricProviderApi.lyric(song, wordByWord) }.getOrNull()
        } else {
            null
        }
        if (optimized != null && optimized.lyric.isNotBlank()) {
            putLyricMemory(song, optimized)
            writeLyricDisk(song, optimized)
            return@withContext optimized
        }
        val fetched = sourceLyric(song) ?: return@withContext null
        putLyricMemory(song, fetched)
        writeLyricDisk(song, fetched)
        fetched
    }

    private suspend fun sourceLyric(song: Song): LyricResult? {
        // 只走歌曲当前音源（与评论共用同一套音源判定）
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

    // ------------------------------------------------------------------
    // 评论：只用歌曲当前所属的那一个音源（不跨源、不兜底）
    // ------------------------------------------------------------------

    /** 歌曲 → 已确认有评论的插件，保证翻页落在同一个音源上。 */
    private val commentPlugins = ConcurrentHashMap<String, String>()

    /** 歌曲 → 已经取到过的评论 id：用来识别「插件忽略 page、反复返回同一页」。 */
    private val commentSeen = ConcurrentHashMap<String, MutableSet<Long>>()

    suspend fun comments(song: Song, page: Int): CommentPage =
        withContext(Dispatchers.IO) {
            if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) {
                return@withContext CommentPage(endReached = true)
            }
            SourceApi.ensureLoaded()
            val safePage = page.coerceAtLeast(1)
            // 评论只认这首歌自己的音源，解析不出来就当没有评论，不跨源兜底。
            val plugin = commentPlugin(song) ?: return@withContext CommentPage(endReached = true)
            val item = sourceItem(plugin, song) ?: return@withContext CommentPage(endReached = true)
            val result = SourceApi.comments(plugin, item, safePage)
                ?: return@withContext CommentPage(endReached = true)
            if (safePage <= 1) {
                // 只留最近几十首的"已见集合"，别让它随播放历史无限长
                if (commentSeen.size > 64) commentSeen.clear()
                commentSeen[song.id] = HashSet()
                if (result.comments.isEmpty()) return@withContext CommentPage(endReached = true)
                commentPlugins[song.id] = plugin.id
                result.comments.forEach { commentSeen[song.id]?.add(it.commentId) }
                return@withContext result
            }
            // 咪咕这类插件把 page 写死成首页：每页都返回同一批评论，去重后一条新内容都没有。
            // 此时继续翻页只会转圈，必须当作到底。
            val seen = commentSeen.getOrPut(song.id) { HashSet() }
            val fresh = result.comments.count { seen.add(it.commentId) }
            val endReached = result.endReached || fresh == 0
            if (!endReached) commentPlugins[song.id] = plugin.id
            result.copy(endReached = endReached)
        }

    /**
     * 评论所属音源：只认这首歌自己的归属（手动换源 → 取链实际命中 → 直接来源），
     * 解析不出来就没有评论，不再拿"智能选源顺序里的第一个"顶替。
     */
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

    /**
     * 歌曲当前的音源，只取一个：
     * 直接来源 → 用户显式选择 → 取链实际命中 → 曾经取过评论的 → 智能选源顺序首位。
     */
    private fun currentSourcePlugin(song: Song): MusicFreePlugin? {
        // 手动换过音源：歌词/评论必须跟着覆盖项走，
        // 否则 song.source 里的旧插件会把上一家的歌词继续喂回来。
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

    /**
     * 交给插件取歌词/评论的条目：优先取链/搜索时缓存下来的完整条目；
     * 没有缓存时在这个音源里做一次匹配（只此一次，命中后同样进缓存）。
     */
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

    // ------------------------------------------------------------------
    // 封面
    // ------------------------------------------------------------------

    fun picUrl(picId: String, size: Int = 300, source: String = NETEASE): String {
        if (picId.isBlank()) return ""
        // picId 现在只承载真实封面地址；历史遗留的裸 ID 不再做反查（那要额外一次搜索）
        return if (CoverUrls.isHttp(picId)) CoverUrls.sized(picId, size) else ""
    }

    fun coverUrl(song: Song, size: Int = 300): String {
        val cover = song.cover.ifBlank { song.picId }
        if (cover.isBlank()) return ""
        // 音源（含自动选源）的封面由脚本自己的接口下发，与官方网易接口的 `param` 规则分开：
        // 前者原样透传，后者才补尺寸。
        if (song.isMusicFree || song.isAutoSource) return CoverUrls.fromSource(cover)
        return CoverUrls.sized(cover, size)
    }

    /** 供通知栏/封面缓存判断：该地址是否已由音源自己带好尺寸参数。 */
    fun coverHasOwnSizing(url: String): Boolean = CoverUrls.hasOwnSizing(url)

    /** 封面兜底：丢掉音源自带的尺寸参数，改走官方 `param` 形式；非网易图床不兜底。 */
    fun plainCoverFallback(url: String, size: Int): String {
        val base = CoverUrls.plainFallback(url)
        if (base.isBlank()) return ""
        return "$base?param=${size}y$size"
    }

    fun sizedCover(url: String, size: Int = 300): String = CoverUrls.sized(url, size)

    /** 兼容旧调用：只接受真实地址，不再按元数据反查网易云封面。 */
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

    // ------------------------------------------------------------------
    // 分享链接：网易云匹配，结果缓存复用
    // ------------------------------------------------------------------

    private val neteaseMatchIds = ConcurrentHashMap<String, String>()
    private val neteaseMatchMisses = ConcurrentHashMap<String, Long>()
    private val neteaseMatchErrors = ConcurrentHashMap<String, Long>()
    private val neteaseMatchLocks = ConcurrentHashMap<String, Mutex>()
    private val shareUrlCache = ConcurrentHashMap<String, String>()

    /** 确实没有同名歌曲：30 分钟内不再搜，避免每次通知重建都发一次请求。 */
    private const val MATCH_MISS_TTL_MS = 30 * 60 * 1000L

    /** 请求失败：只挡 1 分钟，网络恢复后能很快补上分享链接。 */
    private const val MATCH_ERROR_TTL_MS = 60 * 1000L

    fun cachedShareUrl(songId: String): String? = shareUrlCache[songId]?.takeIf { it.isNotBlank() }

    /**
     * 歌曲 ID 本身就是网易云歌曲 ID 时返回它。
     * 只有两类成立：网易云元数据歌曲（source=netease），以及平台确实是网易云的音源歌曲。
     * 其它平台（QQ/酷狗/酷我/咪咕/B站/汽水…）的 id 拼成 music.163.com/song?id= 是无效链接，
     * 必须走搜索匹配，不能像以前那样对所有"智能选源"歌曲无条件当成网易云 ID。
     */
    fun neteaseSongId(song: Song): String? {
        if (song.isLocal || song.isCloud || song.isRadio || song.id.isBlank()) return null
        if (song.source == NETEASE) return song.id
        if (!song.isMusicFree && !song.isAutoSource) return null
        if (song.platformKey != MusicFreePlatforms.NETEASE) return null
        return song.id.takeIf { id -> id.all { it.isDigit() } }
    }

    /** 网易云元数据歌曲直接用自己的 ID；音源歌曲需要一次匹配，结果长期缓存。 */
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
                    // 不能当成"没有同名歌曲"缓存半小时，否则一次网络抖动就让超级岛长时间没有分享链接。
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

    /**
     * 预热分享链接。通知栏/超级岛在通知线程同步读取缓存，所以必须在播放开始时准备好。
     * 同一首歌并发调用只会真正解析一次。
     */
    suspend fun warmShareUrl(song: Song): String? = withContext(Dispatchers.IO) {
        if (song.isLocal || song.isCloud || song.id.isBlank()) return@withContext null
        cachedShareUrl(song.id)?.let { return@withContext it }
        val id = neteaseMatchId(song) ?: return@withContext null
        val link = NETEASE_SONG_URL + id
        if (shareUrlCache.size > 1024) shareUrlCache.clear()
        shareUrlCache[song.id] = link
        link
    }

    // ------------------------------------------------------------------
    // 智能选源：歌手页 / 专辑页 / 在线歌单页
    // ------------------------------------------------------------------

    private class AutoState(var order: List<String>, var index: Int)

    private val autoStates = ConcurrentHashMap<String, AutoState>()

    /** 歌曲 → 本页默认音源顺序（歌手页/专辑页/在线歌单页点击播放时写入）。 */
    private val pinnedOrders = ConcurrentHashMap<String, List<String>>()

    /** 歌曲 → 用户在「切换音源」面板里显式选择的音源，优先级最高。 */
    private val preferredPlugins = ConcurrentHashMap<String, String>()

    /** 匹配失败缓存：`插件ID@歌曲ID` → 时间戳，避免同一首歌反复在全音源里搜。 */
    private val matchMisses = ConcurrentHashMap<String, Long>()

    private const val MATCH_MISS_TTL_LOCAL_MS = 20 * 60 * 1000L

    /** 智能选源实际命中的平台，供列表/更多选项的音源标签显示。 */
    private val actualPlatforms = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** 智能选源实际取链命中的插件，供「切换音源」面板标注当前音源。 */
    private val streamPlugins = ConcurrentHashMap<String, String>()

    /** 歌曲 → 命中插件里的条目 ID（与歌曲 ID 不同平台，评论/歌词要按这个取条目）。 */
    private val streamItemIds = ConcurrentHashMap<String, String>()

    /**
     * 用户在「切换音源」面板里为**直接来源歌曲**选定的新音源。
     * 这类歌曲的 `source` 固定为自己的音源，只有这里能让取链改走别的音源。
     */
    private class SourceOverride(val pluginId: String, val itemId: String, val platform: String)

    private val sourceOverrides = ConcurrentHashMap<String, SourceOverride>()

    fun actualPlatform(songId: String): String = actualPlatforms[songId].orEmpty()

    /** 换源后实际使用的平台（没有换过源时为空）。 */
    fun overridePlatform(songId: String): String = sourceOverrides[songId]?.platform.orEmpty()

    /** 当前播放歌曲实际取链命中的音源插件；直接由某音源搜到的歌曲直接读 source。 */
    fun streamPluginId(song: Song): String? {
        sourceOverrides[song.id]?.let { return it.pluginId }
        MusicFreeRuntime.parseSource(song.source)?.second?.takeIf { it.isNotBlank() }
            ?.let { return it }
        if (!song.isAutoSource) return null
        return streamPlugins[song.id]
    }

    fun asAuto(song: Song): Song =
        if (song.isLocal || song.isCloud || song.id.isBlank()) song else song.copy(source = AUTO_SOURCE)

    /** 该歌曲的来源音源是否已不可用（插件被移除或停用）。 */
    fun needsSourceRematch(song: Song): Boolean {
        if (!song.isMusicFree) return false
        val pluginId = MusicFreeRuntime.parseSource(song.source)?.second ?: return true
        return SourceApi.enabledPlugin(pluginId) == null
    }

    /** 为歌曲在已启用音源里重新匹配一个可播放来源（收藏页 / 本地歌单的「重新匹配」）。 */
    suspend fun rematchSong(song: Song): Song? {
        if (!song.isOnline) return null
        SourceApi.ensureLoaded()
        val target = SongMatch.targetOf(song)
        val plugins = MusicFreePluginStore.enabledPlugins()
        // 原先的音源优先试一次，失败再按顺序找下一个
        val origin = MusicFreeRuntime.parseSource(song.source)?.second
        val ordered = plugins.sortedBy { if (it.id == origin) 0 else 1 }
        for (plugin in ordered) {
            val match = SourceApi.match(plugin, target)
            if (match != null) return match
        }
        return null
    }

    /**
     * 用户在「切换音源」面板显式选定音源：先改取链，再按需同步元数据。
     *
     * 智能选源歌曲靠 `preferredPlugins` 排到顺序最前；
     * 直接来源歌曲（`source = mf@平台@插件`）的 `source` 不会变，
     * 因此额外记一条覆盖项，取链/歌词/评论都改用新音源里已匹配到的条目。
     */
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
            // 智能选源歌曲换了音源：旧音源命中的条目作废，等新音源取链时重新记录。
            streamPlugins.remove(songId)
            streamItemIds.remove(songId)
            actualPlatforms.remove(songId)
        }
        autoStates.keys.removeIf { it.startsWith("$songId@") }
        matchMisses.keys.removeIf { it.endsWith("@$songId") }
        // 换了音源，上一家音源「有评论」的判定与已见集合一并作废
        commentPlugins.remove(songId)
        commentSeen.remove(songId)
        invalidateSongStream(songId)
    }

    /**
     * 换源后把「直接来自音源」的歌曲元数据替换成新音源条目的：
     * 歌名 / 歌手 / 专辑 / 封面 / 歌词来源 / 平台标签一起走。
     *
     * 网易云官方接口给元数据的歌曲（歌手页、专辑页、在线歌单页）**不在此列**：
     * 它们的歌名歌手以官方数据为准，换源只换播放链路。
     * 时长保留原值，避免进度条在换源瞬间跳一下（实际时长以播放器解码为准）。
     */
    fun adoptSourceMetadata(song: Song, matched: Song): Song {
        if (!song.isMusicFree) return song
        return song.copy(
            name = matched.name.ifBlank { song.name },
            artists = matched.artists.ifEmpty { song.artists },
            album = matched.album.ifBlank { song.album },
            cover = matched.cover.ifBlank { song.cover },
            // 歌词按条目取，换成新条目的 id 后磁盘缓存 key（source + lyricId）也随之变化
            lyricId = matched.lyricId.ifBlank { matched.id },
            artistIds = matched.artistIds,
            albumId = matched.albumId,
        )
    }

    /**
     * 歌手页/专辑页/在线歌单页点击歌曲：从「在线音源」设置里的首个音源开始轮询。
     * 只重置轮询位置与平台归属，不改歌曲本身的元数据。
     */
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

    /**
     * 智能选源取链。`limit` 限制本次最多尝试多少个音源（预取只试第一个）。
     */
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

    /** 记录一次「这个音源没有这首歌／取不到链」，短时间内不再重复尝试。 */
    private fun rememberMatchMiss(pluginId: String, songId: String) {
        if (matchMisses.size > 2048) matchMisses.clear()
        matchMisses["$pluginId@$songId"] = System.currentTimeMillis()
    }

    /**
     * 播放失败时按「在线音源」里的排序换到下一个音源取链。
     *
     * 起点是这首歌当前实际命中的音源，依次往后找，走到末尾再绕回它前面，
     * 因此「列表里所有音源都取不到链」才返回 false。命中后立刻把覆盖项、
     * 条目 ID 与取链缓存一起改写，下一次 prepare 直接走缓存，不用二次匹配。
     */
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

    // ------------------------------------------------------------------
    // 取流缓存 / 虚拟 URI
    // ------------------------------------------------------------------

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
            // 换过源就让虚拟 URL 变一次，避免磁盘缓存把旧音源的数据当成新音源。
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

    /** 音源排序变更后丢弃旧的轮询状态，下一次取链从新顺序的首个音源开始。 */
    fun invalidateAutoOrder() {
        autoStates.clear()
        pinnedOrders.clear()
        matchMisses.clear()
    }

    /** 直接来源歌曲的取链：默认只认它自己的音源；用户显式换过源时改走覆盖项。 */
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
            // 新音源取不到链时仍按原音源播放，别让用户点了换源就直接没声音。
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
        // 直接来源歌曲固定用自己的音源；智能选源歌曲才走匹配链
        if (song.isMusicFree) {
            resolveStreamUrl(song.id, br, song.source, force)?.let { return StreamInfo(it) }
            return null
        }
        val url = resolveAutoStreamUrl(
            song.id, br, song.name, song.artistText, song.album, force,
        ) ?: return null
        return StreamInfo(url)
    }

    /**
     * 预取下一首。智能选源只试第一个音源（失败留给真正播放时再兜底），
     * 避免一次预取把整个音源列表扫一遍。
     */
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

    // ------------------------------------------------------------------
    // 匹配工具（歌单导入等复用同一套算法）
    // ------------------------------------------------------------------

    fun bestMatch(candidates: List<Song>, title: String, artist: String, album: String = ""): Song? =
        SongMatch.pick(SongMatch.targetOf(title, artist, album), candidates)

    fun similarity(a: String, b: String): Float = SongMatch.similarity(a, b)

    // ------------------------------------------------------------------
    // 清理
    // ------------------------------------------------------------------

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
