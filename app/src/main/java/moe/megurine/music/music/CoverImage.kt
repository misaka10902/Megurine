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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.megurine.music.ui.utils.rememberSetting
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.OverseasMusic
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private class CoverDecodeLimiter {
    private val lock = Any()
    private val waiting = ArrayDeque<Request>()
    private var running = 0
    private var backgroundRunning = 0

    inner class Request internal constructor(val foreground: Boolean) {
        val ready = CompletableDeferred<Unit>()
        var submitted = false
        var started = false
        var countsAsBackground = false
    }

    fun request(foreground: Boolean): Request = Request(foreground)

    suspend fun <T> decode(foreground: Boolean, block: suspend () -> T): T =
        decode(request(foreground), block)

    suspend fun <T> decode(request: Request, block: suspend () -> T): T {
        synchronized(lock) {
            check(!request.submitted)
            request.submitted = true
            waiting.addLast(request)
            startWaitingRequests()
        }
        try {
            request.ready.await()
            return block()
        } finally {
            synchronized(lock) {
                if (request.started) {
                    running--
                    if (request.countsAsBackground) backgroundRunning--
                } else {
                    waiting.remove(request)
                }
                startWaitingRequests()
            }
        }
    }

    private fun startWaitingRequests() {
        while (running < 3) {
            val next = waiting.firstOrNull { it.foreground }
                ?: waiting.firstOrNull()?.takeIf { backgroundRunning < 2 }
                ?: return
            waiting.remove(next)
            next.started = true
            next.countsAsBackground = !next.foreground
            running++
            if (next.countsAsBackground) backgroundRunning++
            next.ready.complete(Unit)
        }
    }
}

/** 列表条目的取图延迟：让快滑过的行在组合阶段就被丢掉。 */
private const val LIST_SETTLE_MS = 90L

object CoverLoader {
    private const val DISK_MAX_BYTES = 128L * 1024 * 1024
    private const val MIN_BUDGET_BYTES = 32L * 1024 * 1024
    private const val MAX_BUDGET_BYTES = 96L * 1024 * 1024

    private val budgetBytes: Int = (Runtime.getRuntime().maxMemory() / 4L)
        .coerceIn(MIN_BUDGET_BYTES, MAX_BUDGET_BYTES)
        .toInt()

    private val memory = object : LruCache<String, ImageBitmap>(budgetBytes / 2) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    private val pinnedCache =
        object : LruCache<String, ImageBitmap>(budgetBytes - budgetBytes / 2) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                value.width * value.height * 4
        }

    private val locks = ConcurrentHashMap<String, Mutex>()

    private val decodeLimiter = CoverDecodeLimiter()

    private suspend fun decodeLimited(bytes: ByteArray, maxSize: Int, foreground: Boolean): ImageBitmap? =
        decodeLimiter.decode(foreground) {
            withContext(Dispatchers.Default) { decodeBytes(bytes, maxSize) }
        }

    fun cached(url: String, maxSize: Int = 720, pinned: Boolean = false): ImageBitmap? =
        if (pinned) pinnedCache.get(key(url, maxSize)) else memory.get(key(url, maxSize))

    suspend fun load(
        url: String,
        maxSize: Int = 720,
        pinned: Boolean = false,
        foreground: Boolean = false,
    ): ImageBitmap? {
        if (url.isBlank()) return null
        val k = key(url, maxSize)
        if (pinned) pinnedCache.get(k)?.let { return it }
        memory.get(k)?.let { return it }
        return withContext(Dispatchers.IO) {
            val mutex = locks.computeIfAbsent(k) { Mutex() }
            try {
                mutex.withLock {
                    if (pinned) pinnedCache.get(k)?.let { return@withLock it }
                    memory.get(k)?.let { return@withLock it }

                    val image = readDisk(url, maxSize, foreground) ?: download(url, url, maxSize, foreground)
                    image?.also {
                        if (pinned) pinnedCache.put(k, it) else memory.put(k, it)
                    }
                }
            } finally {
                locks.remove(k, mutex)
            }
        }
    }

    suspend fun pin(url: String, maxSize: Int = CoverSize.MEDIUM.decode): ImageBitmap? =
        load(url, maxSize, pinned = true, foreground = true)

    fun clearPinned() {
        pinnedCache.evictAll()
    }

    fun clearMemory() {
        memory.evictAll()
        pinnedCache.evictAll()
    }

    fun clearDisk() {
        AppCache.deleteDir(diskDir())
    }

    fun trimMemory() {
        memory.evictAll()
        pinnedCache.evictAll()
    }

    private fun key(url: String, maxSize: Int): String = url + "@" + maxSize

    private suspend fun readDisk(cacheKey: String, maxSize: Int, foreground: Boolean): ImageBitmap? {
        val file = diskFile(cacheKey)
        if (!file.isFile || file.length() <= 0L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null

        val _ = runCatching { file.setLastModified(System.currentTimeMillis()) }
        return decodeLimited(bytes, maxSize, foreground)
    }

    private suspend fun download(
        url: String,
        cacheKey: String,
        maxSize: Int,
        foreground: Boolean,
    ): ImageBitmap? {
        if (LocalArtwork.isLocalArt(url) || url.startsWith("file://") ||
            url.startsWith("content://") || url.startsWith("/")
        ) {
            return decodeLocal(url, maxSize, foreground)
        }
        val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 14)")
        val bytes = HttpClient.imageBytes(url, headers) ?: return null
        val image = decodeLimited(bytes, maxSize, foreground) ?: return null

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

    private suspend fun decodeLocal(url: String, maxSize: Int, foreground: Boolean): ImageBitmap? {
        val bytes = runCatching {
            val app = moe.megurine.music.HyperApp.instance
            when {
                LocalArtwork.isLocalArt(url) -> LocalArtwork.read(app, url)
                url.startsWith("content://") ->
                    app.contentResolver.openInputStream(Uri.parse(url))?.use { it.readBytes() }
                url.startsWith("file://") ->
                    java.io.File(Uri.parse(url).path.orEmpty()).readBytes()
                else -> java.io.File(url).readBytes()
            }
        }.getOrNull() ?: return null
        return decodeLimited(bytes, maxSize, foreground)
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
    /** 列表缩略图：请求 150，解码留一点余量。 */
    SMALL(150, 180),
    MEDIUM(700, 620),
    LARGE(1200, 1024),
}

/**
 * 封面统一布局（NetCover / FlipCover / FlyingArtwork 共用，保证三处画法完全一致）：
 * 等比内嵌（Fit），算出图片在画框里的实际矩形，图片四周的空白就是真实留白。
 */
internal data class CoverFitLayout(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

internal fun coverFitLayout(
    frameWidth: Float,
    frameHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
): CoverFitLayout {
    if (frameWidth <= 0f || frameHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
        return CoverFitLayout(0f, 0f, frameWidth, frameHeight)
    }
    val scale = minOf(frameWidth / imageWidth, frameHeight / imageHeight)
    val width = imageWidth * scale
    val height = imageHeight * scale
    return CoverFitLayout(
        left = (frameWidth - width) / 2f,
        top = (frameHeight - height) / 2f,
        width = width,
        height = height,
    )
}

/**
 * 铺白底：只画图片矩形之外的留白带，图片铺满时一条都不画。
 * 调用方必须先把白底和图片放在同一个裁切形状里，保证白底永远落在形状内部。
 */
internal fun DrawScope.drawCoverPlate(
    frameLeft: Float,
    frameTop: Float,
    frameWidth: Float,
    frameHeight: Float,
    layout: CoverFitLayout,
    color: Color,
) {
    if (frameWidth <= 0f || frameHeight <= 0f) return
    val overlap = CoverPlateOverlap
    val insetY = layout.top
    val insetX = layout.left
    if (insetY > 0.5f) {
        drawRect(color, Offset(frameLeft, frameTop), Size(frameWidth, insetY + overlap))
        drawRect(
            color,
            Offset(frameLeft, frameTop + frameHeight - insetY - overlap),
            Size(frameWidth, insetY + overlap),
        )
    }
    if (insetX > 0.5f) {
        drawRect(color, Offset(frameLeft, frameTop), Size(insetX + overlap, frameHeight))
        drawRect(
            color,
            Offset(frameLeft + frameWidth - insetX - overlap, frameTop),
            Size(insetX + overlap, frameHeight),
        )
    }
}

/**
 * 封面统一绘制规则：
 * 1. 永远等比内嵌（Fit），完整显示、不裁切；
 * 2. 只有图片内嵌后真实存在的留白才铺白底，图片铺满时不画任何白底；
 * 3. 白底与图片共用同一个裁切形状，不会露成切边。
 */
internal fun DrawScope.drawCoverLetterbox(
    bitmap: ImageBitmap?,
    color: Color,
    contentScale: ContentScale = ContentScale.Fit,
) {
    if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return
    if (size.width <= 0f || size.height <= 0f) return
    // 只有 Fit 才可能产生留白；Crop / Fill 都是铺满，没有白底。
    if (contentScale != ContentScale.Fit) return
    val layout = coverFitLayout(size.width, size.height, bitmap.width, bitmap.height)
    drawCoverPlate(0f, 0f, size.width, size.height, layout, color)
}

private const val CoverPlateOverlap = 0.5f

@Composable
fun NetCover(
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp? = null,
    contentDescription: String? = null,
    maxSize: Int = CoverSize.MEDIUM.decode,
    pinned: Boolean = false,

    active: Boolean = true,
    placeholder: Boolean = true,
    contentScale: ContentScale = ContentScale.Crop,
    frame: Boolean = true,
    frameColor: Color? = null,
    plateInLetterboxOnly: Boolean = false,
) {
    val radius = corner ?: rememberSetting { it.coverCornerRadius }.dp

    val cachedInitial = remember(url, maxSize, pinned) {
        url?.let { CoverLoader.cached(it, maxSize, pinned) }
    }
    var image by remember(url, maxSize, pinned) { mutableStateOf(cachedInitial) }
    val fadeFromCache = cachedInitial != null
    val coverAlpha = remember(url, maxSize, pinned) { Animatable(if (fadeFromCache) 1f else 0f) }
    val activeState = rememberUpdatedState(active)
    LaunchedEffect(url, maxSize, pinned) {
        if (!activeState.value) return@LaunchedEffect
        if (image != null || url == null) return@LaunchedEffect

        // 列表快滑时先让位：条目一离开组合这段就取消，不会再去排队解码。
        if (!pinned) kotlinx.coroutines.delay(LIST_SETTLE_MS)
        if (!activeState.value) return@LaunchedEffect

        repeat(if (pinned) 1 else 2) { attempt ->
            if (attempt > 0) kotlinx.coroutines.delay(400L)
            val loaded = CoverLoader.cached(url, maxSize, pinned)
                ?: CoverLoader.load(url, maxSize, pinned, foreground = pinned)
            if (loaded != null) {
                image = loaded
                coverAlpha.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
                return@LaunchedEffect
            }
        }
    }

    val plate = if (frame) frameColor ?: MiuixTheme.colorScheme.secondaryContainer else null

    Box(
        modifier = modifier.then(if (frame) Modifier.clip(RoundedCornerShape(radius)) else Modifier),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        if (plate != null) {
            if (plateInLetterboxOnly) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBehind { drawCoverLetterbox(image, plate, contentScale) },
                )
            } else {
                Box(modifier = Modifier.matchParentSize().background(plate))
            }
        }
        if (placeholder) {
            Icon(
                imageVector = MiuixIcons.Symbol.OverseasMusic.toImageVector(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize(0.46f)
                    .graphicsLayer { alpha = 1f - coverAlpha.value },
                tint = MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.6f),
            )
        }
        image?.let {
            Image(
                bitmap = it,
                contentDescription = contentDescription,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = coverAlpha.value },
                contentScale = contentScale,
            )
        }
    }
}
