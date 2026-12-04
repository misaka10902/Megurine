package moe.megurine.music.music

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.IOException
import java.io.File
import kotlinx.coroutines.runBlocking
import moe.megurine.music.HyperApp

object MediaCache {

    private const val DIR_NAME = AppCache.MEDIA_DIR

    private const val MAX_BYTES = AppCache.MAX_BYTES

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    @Volatile private var cache: SimpleCache? = null
    @Volatile private var appContext: Context? = null

    private fun ensureContext(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    @Synchronized
    private fun cache(context: Context): SimpleCache {
        cache?.let { return it }
        val dir = File(context.applicationContext.cacheDir, DIR_NAME)
        val created = SimpleCache(
            dir,
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext),
        )
        cache = created
        return created
    }

    fun dataSourceFactory(context: Context): DataSource.Factory {
        ensureContext(context)
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val biliHttp = DefaultHttpDataSource.Factory()
            .setUserAgent(StreamApi.BILI_UA)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to StreamApi.BILI_REFERER,
                    "Cookie" to StreamApi.BILI_COOKIE,
                ),
            )
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val webdavHttp = DefaultHttpDataSource.Factory()
            .setUserAgent(UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(30_000)

        val upstream = DefaultDataSource.Factory(
            context.applicationContext,
            GdStreamDataSource.Factory(http, biliHttp, webdavHttp),
        )

        val cached = CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return LocalAwareDataSource.Factory(context.applicationContext, cached, upstream)
    }

    fun usageBytes(context: Context): Long {
        ensureContext(context)
        return runCatching { cache(context).cacheSpace }.getOrDefault(0L)
    }

    fun removeByLocalUris(context: Context, uris: Collection<String>) {
        if (uris.isEmpty()) return
        ensureContext(context)
        val _ = runCatching {
            val c = cache(context)
            c.keys.toList().forEach { key ->
                if (key in uris) c.removeResource(key)
            }
        }
    }

    fun clear(context: Context) {
        ensureContext(context)

        val _ = runCatching {
            val c = cache(context)
            c.keys.toList().forEach { key -> c.removeResource(key) }
        }
        clearSuspects(context)
        StreamApi.clearStreamCache()
    }



    fun removeVirtualKey(context: Context, key: String) {
        ensureContext(context)
        val _ = runCatching {
            val c = cache(context)
            // Cache.removeResource 是 void，只能靠「键还在不在」判断有没有删掉。
            c.removeResource(key)
            if (key in c.keys) {
                // 登记时用的键与这里传来的写法可能不同（编码 / 参数顺序），取一次标准形式再试。
                val normalized = cacheKeyOf(key)
                if (normalized != key) c.removeResource(normalized)
            }
            if (key in c.keys || cacheKeyOf(key) in c.keys) {
                // 还是没命中：按键里的 id / br / source 兜底找同一条流的所有缓存段。
                val target = Uri.parse(key)
                val id = target.getQueryParameter("id") ?: return@runCatching
                val br = target.getQueryParameter("br")
                val source = target.getQueryParameter("source")
                c.keys.toList().forEach { candidate ->
                    val parsed = runCatching { Uri.parse(candidate) }.getOrNull() ?: return@forEach
                    if (parsed.getQueryParameter("id") == id &&
                        parsed.getQueryParameter("br") == br &&
                        parsed.getQueryParameter("source") == source
                    ) {
                        c.removeResource(candidate)
                    }
                }
            }
        }
    }

    // 同一首曲子解析到的文件被换掉（码率回退、CDN 转码、接口没给 size）时，缓存里
    // 同键的旧字节会被当成新文件解码：可解码格式（MP3/FLAC）会一路重同步跳着播，
    // 尾部则直接读不到数据，表现为「中途跳段 + 后半段无声」。除了按 size 变化清段，
    // 还要把这些流记成「可疑」，后续直接走直连，绝不再拿缓存去猜。

    private const val SUSPECT_PREFS = "stream_suspect"
    private const val SUSPECT_KEY = "keys"

    @Volatile private var suspectKeys: MutableSet<String>? = null

    private fun suspectSet(context: Context): MutableSet<String> {
        suspectKeys?.let { return it }
        synchronized(this) {
            suspectKeys?.let { return it }
            val stored = context.applicationContext
                .getSharedPreferences(SUSPECT_PREFS, Context.MODE_PRIVATE)
                .getStringSet(SUSPECT_KEY, null)
                .orEmpty()
            val set = HashSet(stored)
            suspectKeys = set
            return set
        }
    }

    private fun persistSuspects(context: Context, set: MutableSet<String>) {
        val _ = runCatching {
            context.applicationContext
                .getSharedPreferences(SUSPECT_PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(SUSPECT_KEY, HashSet(set)).apply()
        }
    }

    private fun cacheKeyOf(uri: String): String =
        runCatching { Uri.parse(uri).toString() }.getOrDefault(uri)

    /** 把这条流标记为「缓存不可信」，之后的读取全部直连上游。 */
    fun markSuspect(context: Context, uri: String) {
        ensureContext(context)
        val set = suspectSet(context)
        synchronized(this) {
            if (set.add(cacheKeyOf(uri))) persistSuspects(context, set)
        }
    }

    /** 重新解析到「原本要的那份文件」时解除标记，恢复走缓存。 */
    fun clearSuspect(context: Context, uri: String) {
        ensureContext(context)
        val set = suspectSet(context)
        synchronized(this) {
            if (set.remove(cacheKeyOf(uri))) persistSuspects(context, set)
        }
    }

    fun isSuspect(context: Context, uri: String): Boolean =
        suspectSet(context).contains(cacheKeyOf(uri))

    private fun clearSuspects(context: Context) {
        synchronized(this) {
            suspectKeys = HashSet()
            val _ = runCatching {
                context.applicationContext
                    .getSharedPreferences(SUSPECT_PREFS, Context.MODE_PRIVATE)
                    .edit().clear().apply()
            }
        }
    }

    private class GdStreamDataSource(
        private val upstreamFactory: DataSource.Factory,
        private val biliFactory: DataSource.Factory,
        private val webdavFactory: DataSource.Factory,
    ) : DataSource {

        private var delegate: DataSource? = null
        private var listener: TransferListener? = null
        // 本次 open 若走「虚拟流 → 真实地址」路径，read() 里据此检测上游提前断流。
        private var streamId: String? = null
        private var streamBr: Int = 0
        private var streamSource: String = StreamApi.NETEASE
        private var bytesRemainingCheck: Long = C.LENGTH_UNSET.toLong()

        override fun addTransferListener(listener: TransferListener) {
            this.listener = listener
            delegate?.addTransferListener(listener)
        }

        private fun attach(dataSource: DataSource): DataSource {
            listener?.let { dataSource.addTransferListener(it) }
            delegate = dataSource
            return dataSource
        }

        override fun open(dataSpec: DataSpec): Long {
            streamId = null
            bytesRemainingCheck = C.LENGTH_UNSET.toLong()
            val uri = dataSpec.uri
            if (WebDavApi.isCloudUrl(uri.toString())) {
                val headers = WebDavApi.authorizationHeader()
                    ?.let { mapOf("Authorization" to it) }.orEmpty()
                return attach(webdavFactory.createDataSource())
                    .open(dataSpec.buildUpon().setHttpRequestHeaders(headers).build())
            }
            if (!uri.toString().contains("types=url", ignoreCase = true)) {
                return attach(upstreamFactory.createDataSource()).open(dataSpec)
            }
            val id = uri.getQueryParameter("id")
            val br = uri.getQueryParameter("br")?.toIntOrNull() ?: 320
            val source = uri.getQueryParameter("source") ?: StreamApi.NETEASE
            if (id.isNullOrBlank()) {
                return attach(upstreamFactory.createDataSource()).open(dataSpec)
            }

            fun factoryFor(src: String): DataSource.Factory =
                if (src == StreamApi.BILI_SOURCE) biliFactory else upstreamFactory

            fun totalAudioSize(ds: DataSource): Long {
                val headers = ds.responseHeaders
                for ((k, v) in headers) {
                    if (k.equals("Content-Range", ignoreCase = true)) {
                        // "bytes 100-999/12345" → 取总大小
                        val total = v.firstOrNull()?.substringAfterLast('/')
                            ?.trim()?.toLongOrNull()
                        if (total != null && total > 0L) return total
                    }
                }
                return headers.entries
                    .firstOrNull { it.key.equals("Content-Length", ignoreCase = true) }
                    ?.value?.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            }

            fun openResolved(real: String, src: String): Long {
                val ds = attach(factoryFor(src).createDataSource())
                val opened = ds.open(dataSpec.buildUpon().setUri(Uri.parse(real)).build())
                // 上游偶尔忽略 Range、把整包长度当成本次可读长度返回。
                // 直接透传会让 CacheDataSource 按「整文件」登记一段缓存，尾部留下永远读不到的
                // 空洞，表现为中途跳段、结尾无声。这里按请求的 span 长度收敛一次。
                val length = if (opened >= 0L && dataSpec.length >= 0L) {
                    minOf(opened, dataSpec.length)
                } else {
                    opened
                }
                val type = ds.responseHeaders.entries
                    .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                    ?.value?.firstOrNull().orEmpty()
                if (type.contains("text/html", true) || type.contains("application/json", true)) {
                    ds.close()
                    delegate = null
                    throw IOException("非音频响应: $type")
                }
                // 校验 1：真实文件的 Content-Length / Content-Range 总大小与历史记录不一致，
                // 说明同一个缓存键背后已经是另一份文件（转码 / 码率回退 / CDN 更换），
                // 缓存里的旧字节解码出来就是「中途跳段 + 后半段无声」。清段、标记可疑后抛错，
                // 外层 catch 会重新解析拿新地址；重试时已绕过缓存，用新文件从头读。
                val total = totalAudioSize(ds)
                if (total > 0L) {
                    val stored = StreamApi.storedStreamSizeFor(id, br, source)
                    if (stored != total) StreamApi.rememberStreamSize(id, br, source, total)
                    if (stored > 0L && stored != total) {
                        ds.close()
                        delegate = null
                        MediaCache.removeVirtualKey(HyperApp.instance, uri.toString())
                        MediaCache.markSuspect(HyperApp.instance, uri.toString())
                        StreamApi.invalidateStreamUrl(id, br, source)
                        throw IOException("上游文件已更换: $stored -> $total")
                    }
                }
                // 校验 1b：缓存索引里记录的文件总长度与真实大小不一致（上次会话被截断时
                // 留下的「幽灵长度」），CacheDataSource 会按这个假长度封顶，歌曲提前被判成
                // 「播完」，正好是跳到末尾 / 无声走完的表现。把坏长度修掉，标记可疑改走直连。
                if (total > 0L && dataSpec.length == C.LENGTH_UNSET.toLong()) {
                    val cacheKey = uri.toString()
                    val indexed = runCatching {
                        ContentMetadata.getContentLength(
                            cache(HyperApp.instance).getContentMetadata(cacheKey),
                        )
                    }.getOrDefault(C.LENGTH_UNSET.toLong())
                    if (indexed != C.LENGTH_UNSET.toLong() && indexed != total) {
                        val _ = runCatching {
                            val mutations = ContentMetadataMutations()
                            mutations.remove(ContentMetadata.KEY_CONTENT_LENGTH)
                            cache(HyperApp.instance)
                                .applyContentMetadataMutations(cacheKey, mutations)
                        }
                        MediaCache.markSuspect(HyperApp.instance, cacheKey)
                    }
                }
                // 校验 2：记下本次承诺要读的长度，read() 里发现提前 EOF 就报错，
                // 不让 CacheDataSource 把截断当成「资源自然结束」静默吞掉。
                if (length > 0L) {
                    streamId = id
                    streamBr = br
                    streamSource = source
                    bytesRemainingCheck = length
                }
                return length
            }

            val real = resolveBlocking(id, br, source)
            if (real.isNullOrBlank()) {
                return attach(upstreamFactory.createDataSource()).open(dataSpec)
            }
            return try {
                openResolved(real, source)
            } catch (e: Exception) {
                StreamApi.invalidateStreamUrl(id, br, source)
                val fresh = resolveBlocking(id, br, source)
                if (fresh.isNullOrBlank()) throw e
                openResolved(fresh, source)
            }
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val result = delegate?.read(buffer, offset, length)
                ?: throw IOException("DataSource 尚未打开")
            if (bytesRemainingCheck != C.LENGTH_UNSET.toLong()) {
                if (result == C.RESULT_END_OF_INPUT) {
                    // 上游在承诺长度之前就断了。若不报错，CacheDataSource 会把这次截断
                    // 当成资源自然结束提交缓存 / 通知播放器「播完了」，用户听到的就是
                    // 「听一半跳到最后，无声走完进度条」。抛错让加载策略重试（重新解析地址）。
                    val id = streamId
                    if (id != null) StreamApi.invalidateStreamUrl(id, streamBr, streamSource)
                    throw IOException("上游提前断流，还差 $bytesRemainingCheck 字节")
                }
                bytesRemainingCheck -= result
                if (bytesRemainingCheck <= 0L) bytesRemainingCheck = C.LENGTH_UNSET.toLong()
            }
            return result
        }

        override fun getUri(): Uri = delegate?.uri ?: Uri.EMPTY

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            delegate?.close()
            delegate = null
        }

        class Factory(
            private val upstreamFactory: DataSource.Factory,
            private val biliFactory: DataSource.Factory,
            private val webdavFactory: DataSource.Factory,
        ) : DataSource.Factory {
            override fun createDataSource(): DataSource =
                GdStreamDataSource(upstreamFactory, biliFactory, webdavFactory)
        }
    }

    private class LocalAwareDataSource(
        private val context: Context,
        private val cachedFactory: DataSource.Factory,
        private val directFactory: DataSource.Factory,
    ) : DataSource {

        private var delegate: DataSource? = null
        private var transferListener: TransferListener? = null

        override fun addTransferListener(listener: TransferListener) {
            transferListener = listener
            delegate?.addTransferListener(listener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme?.lowercase()
            val host = dataSpec.uri.host.orEmpty()
            val liveStream = host.equals("listen.moe", ignoreCase = true) ||
                host.endsWith(".listen.moe", ignoreCase = true)

            val offlineCloud = MusicLibrary.settings.value.webdavCacheWhileListening &&
                WebDavApi.isCloudUrl(dataSpec.uri.toString())
            // 被标记为可疑的流直接绕过缓存：拿可能串味的旧字节去解码，比多耗点流量糟得多。
            val suspect = MediaCache.isSuspect(context, dataSpec.uri.toString())
            val factory = if (scheme == "file" || scheme == "content" || liveStream || offlineCloud || suspect) {
                directFactory
            } else {
                cachedFactory
            }
            val ds = factory.createDataSource()
            transferListener?.let { ds.addTransferListener(it) }
            delegate = ds
            return ds.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length)
                ?: throw IOException("DataSource 尚未打开")

        override fun getUri(): Uri = delegate?.uri ?: Uri.EMPTY

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            delegate?.close()
            delegate = null
        }

        class Factory(
            private val context: Context,
            private val cachedFactory: DataSource.Factory,
            private val directFactory: DataSource.Factory,
        ) : DataSource.Factory {
            override fun createDataSource(): DataSource =
                LocalAwareDataSource(context, cachedFactory, directFactory)
        }
    }

    private fun resolveBlocking(id: String, br: Int, source: String = StreamApi.NETEASE): String? {
        StreamApi.cachedStreamUrl(id, br, source)?.let { return it }
        return runBlocking {
            runCatching { StreamApi.resolveStreamUrl(id, br, source, force = true) }.getOrNull()
        }
    }
}
