package moe.megurine.music.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import kotlin.math.pow
import kotlin.math.roundToInt
import moe.megurine.music.ui.theme.AppColors

private const val PlayRingAlpha = 0.4f
private const val ScrimBottomAlpha = 176

internal object WidgetCanvas {
    private val rings = LruCache<Int, Bitmap>(4)
    private val scrims = LruCache<String, Bitmap>(8)
    private val covers = LruCache<String, Bitmap>(8)

    fun playRing(context: Context, diameterDp: Float): Bitmap {
        val density = context.resources.displayMetrics.density
        val edge = (diameterDp * density).roundToInt().coerceAtLeast(1)
        rings.get(edge)?.let { return it }
        val bitmap = createBitmap(edge, edge)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = (PlayRingAlpha * 255f).roundToInt()
        }
        val radius = edge / 2f
        canvas.drawCircle(radius, radius, radius, paint)
        rings.put(edge, bitmap)
        return bitmap
    }

    fun semiTransparentScrim(widthPx: Int, heightPx: Int): Bitmap {
        val width = widthPx.coerceIn(32, 2048)
        val height = heightPx.coerceIn(32, 2048)
        val key = "$width:$height"
        scrims.get(key)?.let { return it }
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                height * (2f / 3f),
                0f,
                height.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(ScrimBottomAlpha, 0, 0, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        scrims.put(key, bitmap)
        return bitmap
    }

    fun overlayTextColors(artwork: Bitmap?): Pair<Int, Int>? {
        if (artwork == null || artwork.width <= 0 || artwork.height <= 0) return null
        val startY = artwork.height / 3
        val span = (artwork.height - startY).toFloat()
        val stepX = (artwork.width / 32).coerceAtLeast(1)
        val stepY = ((artwork.height - startY) / 16).coerceAtLeast(1)
        var redTotal = 0.0
        var greenTotal = 0.0
        var blueTotal = 0.0
        var count = 0
        for (y in startY until artwork.height step stepY) {
            val shade = 1f - (ScrimBottomAlpha / 255f) * ((y - startY) / span)
            for (x in 0 until artwork.width step stepX) {
                val pixel = artwork.getPixel(x, y)
                if (Color.alpha(pixel) < 128) continue
                redTotal += (Color.red(pixel) / 255.0) * shade
                greenTotal += (Color.green(pixel) / 255.0) * shade
                blueTotal += (Color.blue(pixel) / 255.0) * shade
                count += 1
            }
        }
        if (count == 0) return null
        fun linearize(channel: Double): Double {
            val value = channel.coerceIn(0.0, 1.0)
            return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        val luminance = 0.2126 * linearize(redTotal / count) +
            0.7152 * linearize(greenTotal / count) +
            0.0722 * linearize(blueTotal / count)
        return if (luminance > 0.19) {
            Color.argb(255, 0x14, 0x14, 0x16) to Color.argb(200, 0x14, 0x14, 0x16)
        } else {
            Color.WHITE to Color.argb(200, 255, 255, 255)
        }
    }

    fun coverTextColors(seed: ComposeColor): WidgetContainerColors {
        val luminance = seed.red * 0.2126f + seed.green * 0.7152f + seed.blue * 0.0722f
        return widgetContainerColors(seed, dark = luminance < 0.55f)
    }

    fun coverBackground(
        context: Context,
        widthPx: Int,
        heightPx: Int,
        seed: ComposeColor,
    ): Bitmap {
        val width = widthPx.coerceIn(64, 1024)
        val height = heightPx.coerceIn(64, 1024)
        val key = "${seed.toArgb()}:$width:$height"
        covers.get(key)?.let { return it }
        val colors = coverTextColors(seed)
        val dark = colors.background.red * 0.2126f + colors.background.green * 0.7152f +
            colors.background.blue * 0.0722f < 0.5f
        val w = width.toFloat()
        val h = height.toFloat()
        val m = minOf(w, h)
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val blend = lerp(colors.background, seed, 0.42f)
        val baseColors = intArrayOf(
            lerp(blend, seed, 0.35f).toArgb(),
            blend.toArgb(),
            lerp(colors.background, seed, 0.18f).toArgb(),
        )
        fill.shader = LinearGradient(0f, 0f, w, h, baseColors, floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, fill)

        fun glow(centerX: Float, centerY: Float, radius: Float, color: Int, alpha: Int) {
            fill.shader = RadialGradient(
                w * centerX,
                h * centerY,
                m * radius,
                intArrayOf(
                    Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.TRANSPARENT,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, fill)
        }
        val warm = lerp(seed, AppColors.PlaceholderWarmGlowLight, 0.55f).toArgb()
        val lavender = lerp(seed, AppColors.PlaceholderLavenderGlowLight, 0.55f).toArgb()
        val blue = lerp(seed, AppColors.PlaceholderBlueGlowLight, 0.55f).toArgb()
        glow(0.12f, 0.08f, 1.05f, warm, if (dark) 110 else 170)
        glow(0.94f, 0.34f, 0.9f, lavender, if (dark) 90 else 140)
        glow(0.56f, 1.02f, 0.95f, blue, if (dark) 95 else 150)

        val shineAlpha = if (dark) 0.08f else 0.24f
        fill.shader = LinearGradient(
            w * 0.18f,
            0f,
            w * 0.72f,
            h * 0.62f,
            Color.argb((shineAlpha * 255f).roundToInt(), 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fill)
        covers.put(key, bitmap)
        return bitmap
    }
}
