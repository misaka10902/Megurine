package moe.megurine.music.music
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.megurine.music.ui.utils.rememberSetting
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.OverseasMusic
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

object CoverLoader {

    private const val DISK_MAX_BYTES = 128L * 1024 * 1024

    // 普通封面与「正在展示」的封面各自有一份预算，谁都不能无限吃内存：
    // pinned 之前是无上限的 HashMap，首页几十张歌单/榜单封面会把它撑到上百 MB，
    // 每个 tab 都往里面塞图，最后只能靠 GC 频繁回收，切 tab 就整机卡。
    private val memory = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    private val pinnedCache = object : LruCache<String, ImageBitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    private val resolved = ConcurrentHashMap<String, String>()

    private val locks = ConcurrentHashMap<String, Mutex>()

    // 解码是纯 CPU 活：不留并发上限时，滚动一屏十几张封面会同时开解，
    // CPU 被吃满的同时还会顶出一波内存尖峰，表现就是列表一滚就掉帧。
    // 三条通道够填满一屏，又不会压垮主线程所在的核。
    private val decodeSlots = Semaphore(3)

    private suspend fun decodeLimited(bytes: ByteArray, maxSize: Int): ImageBitmap? {
        decodeSlots.acquire()
        return try {
            withContext(Dispatchers.Default) { decodeBytes(bytes, maxSize) }
        } finally {
            decodeSlots.release()
        }
    }

    fun cached(url: String, maxSize: Int = 720, pinned: Boolean = false): ImageBitmap? =
        if (pinned) pinnedCache.get(key(url, maxSize)) else memory.get(key(url, maxSize))

    fun peekResolved(picId: String, size: Int, source: String = "netease"): String? =
        resolved["$source@$picId@$size"]

    suspend fun load(url: String, maxSize: Int = 720, pinned: Boolean = false): ImageBitmap? {
        if (url.isBlank()) return null
        val k = key(url, maxSize)
        if (pinned) pinnedCache.get(k)?.let { return it }
        memory.get(k)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (locks.size > 1024) locks.clear()
            val mutex = locks.computeIfAbsent(k) { Mutex() }
            mutex.withLock {

                if (pinned) pinnedCache.get(k)?.let { return@withLock it }
                memory.get(k)?.let { return@withLock it }

                val image = readDisk(canonical(url), maxSize) ?: run {
                    val target = resolveApiPic(url) ?: url
                    download(target, canonical(url), maxSize)
                }
                image?.also {
                    if (pinned) pinnedCache.put(k, it) else memory.put(k, it)
                }
            }
        }
    }

    suspend fun pin(url: String, maxSize: Int = CoverSize.MEDIUM.decode): ImageBitmap? =
        load(url, maxSize, pinned = true)

    fun clearPinned() {
        pinnedCache.evictAll()
    }

    fun clearMemory() {
        memory.evictAll()
        pinnedCache.evictAll()
        resolved.clear()
    }

    fun clearDisk() {
        AppCache.deleteDir(diskDir())
    }

    fun trimMemory() {
        // 系统 TRIM 回收时两份预算都要让出来：pinned 里是各页面正在展示的封面，
        // 只清普通缓存等于没释放，回收不了内存就会一直卡在临界点上。
        memory.evictAll()
        pinnedCache.evictAll()
    }

    fun trimResolved() {
        resolved.clear()
    }

    private fun canonical(url: String): String {
        if (!url.contains("types=pic", ignoreCase = true)) return url
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val id = uri.getQueryParameter("id") ?: return url
        val source = uri.getQueryParameter("source") ?: "netease"
        val size = uri.getQueryParameter("size") ?: "300"
        return "pic://" + source + "/" + id + "@" + size
    }

    private fun key(url: String, maxSize: Int): String = canonical(url) + "@" + maxSize

    private suspend fun resolveApiPic(url: String): String? {
        if (!url.contains("types=pic", ignoreCase = true)) return null
        val uri = Uri.parse(url)
        val picId = uri.getQueryParameter("id")
        if (picId.isNullOrBlank()) return null
        val size = uri.getQueryParameter("size")?.toIntOrNull() ?: 300
        val source = uri.getQueryParameter("source") ?: "netease"
        val key = "$source@$picId@$size"
        resolved[key]?.let { return it }

        val real = runCatching { StreamApi.nativePic(picId, size, source) }.getOrNull()
        if (!real.isNullOrBlank()) resolved[key] = real
        return real
    }

    private suspend fun readDisk(cacheKey: String, maxSize: Int): ImageBitmap? {
        val file = diskFile(cacheKey)
        if (!file.isFile || file.length() <= 0L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null

        val _ = runCatching { file.setLastModified(System.currentTimeMillis()) }
        return decodeLimited(bytes, maxSize)
    }

    private suspend fun download(url: String, cacheKey: String, maxSize: Int): ImageBitmap? {

        if (url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/")) {
            return decodeLocal(url, maxSize)
        }
        val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 14)")
        var bytes = HttpClient.imageBytes(url, headers)
        var image = bytes?.let { decodeLimited(it, maxSize) }

        if (image == null) {
            // 音源封面带的是脚本自己的 imageView/thumbnail 参数，个别 CDN 节点会返回空图；
            // 退回官方 param 形式再取一次，避免整条来源的封面全部空白。
            val fallback = StreamApi.plainCoverFallback(url, maxSize)
            if (fallback.isNotBlank() && fallback != url) {
                bytes = HttpClient.imageBytes(fallback, headers)
                image = bytes?.let { decodeLimited(it, maxSize) }
            }
        }
        if (image == null || bytes == null) return null

        writeDisk(cacheKey, bytes)
        pruneDisk()
        return image
    }

    private fun writeDisk(cacheKey: String, bytes: ByteArray) {
        val _ = runCatching {
            val target = diskFile(cacheKey)
            val tmp = java.io.File(target.parentFile, target.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
        }
    }

    private fun diskFile(url: String): java.io.File {
        val dir = diskDir()
        val digest = java.security.MessageDigest.getInstance("MD5").digest(url.toByteArray())
        val name = buildString {
            digest.forEach { b -> append(((b.toInt() and 0xff) + 0x100).toString(16).substring(1)) }
        }
        return java.io.File(dir, name)
    }

    private fun diskDir(): java.io.File =
        java.io.File(moe.megurine.music.HyperApp.instance.cacheDir, AppCache.COVER_DIR)
            .apply { if (!exists()) mkdirs() }

    // 每次下载完都扫一遍缓存目录（listFiles + 排序 + 求和）会把 IO 线程占死，
    // 滚动时连续取图会被自己拖慢；半分钟内做一次就够。
    private val lastPruneAt = java.util.concurrent.atomic.AtomicLong(0L)

    private fun pruneDisk() {
        val now = System.currentTimeMillis()
        val last = lastPruneAt.get()
        if (now - last < 30_000L) return
        if (!lastPruneAt.compareAndSet(last, now)) return
        val _ = runCatching {
            val files = diskDir().listFiles()?.sortedBy { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            var count = files.size
            for (f in files) {
                if (count <= 384 && total <= DISK_MAX_BYTES) break
                total -= f.length()
                count -= 1
                f.delete()
            }
        }
    }

    private suspend fun decodeLocal(url: String, maxSize: Int): ImageBitmap? {
        val bytes = runCatching {
            val app = moe.megurine.music.HyperApp.instance
            when {
                url.startsWith("content://") ->
                    app.contentResolver.openInputStream(Uri.parse(url))?.use { it.readBytes() }
                url.startsWith("file://") ->
                    java.io.File(Uri.parse(url).path.orEmpty()).readBytes()
                else -> java.io.File(url).readBytes()
            }
        }.getOrNull() ?: return null
        return decodeLimited(bytes, maxSize)
    }

    private fun decodeBytes(bytes: ByteArray, maxSize: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null
        return bmp.asImageBitmap()
    }
}

enum class CoverSize(val request: Int, val decode: Int) {
    SMALL(300, 260),
    MEDIUM(700, 620),
    LARGE(1200, 1024),
}

@Composable
fun NetCover(
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp? = null,
    contentDescription: String? = null,
    maxSize: Int = CoverSize.MEDIUM.decode,
    pinned: Boolean = false,
    // 长列表/分页场景的按需加载开关：为 false 时只占位、不解码。
    // 例如发现页在 20 个分类之间滑动时，只有真正要去的那一页才允许取图。
    active: Boolean = true,
) {

    val radius = corner ?: rememberSetting { it.coverCornerRadius }.dp

    val cachedInitial = remember(url, maxSize, pinned) {
        url?.let { CoverLoader.cached(it, maxSize, pinned) }
    }
    var image by remember(url, maxSize, pinned) { mutableStateOf(cachedInitial) }
    val fadeFromCache = cachedInitial != null
    val coverAlpha = remember(url, maxSize, pinned) { Animatable(if (fadeFromCache) 1f else 0f) }
    LaunchedEffect(url, maxSize, pinned, active) {
        if (!active) return@LaunchedEffect
        if (image != null || url == null) return@LaunchedEffect

        repeat(2) { attempt ->
            if (attempt > 0) kotlinx.coroutines.delay(400L)
            val loaded = CoverLoader.cached(url, maxSize, pinned)
                ?: CoverLoader.load(url, maxSize, pinned)
            if (loaded != null) {
                image = loaded
                coverAlpha.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
                return@LaunchedEffect
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.OverseasMusic.toImageVector(),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize(0.46f)
                .graphicsLayer { alpha = 1f - coverAlpha.value },
            tint = MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.6f),
        )
        image?.let {
            Image(
                bitmap = it,
                contentDescription = contentDescription,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = coverAlpha.value },
                contentScale = ContentScale.Crop,
            )
        }
    }
}
