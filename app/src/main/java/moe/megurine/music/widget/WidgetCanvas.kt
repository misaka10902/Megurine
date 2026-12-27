package moe.megurine.music.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

private const val PlayRingDiameterDp = 40f
private const val PlayRingAlpha = 0.4f

internal object WidgetCanvas {
    private val rings = LruCache<Int, Bitmap>(4)
    private val scrims = LruCache<String, Bitmap>(8)

    fun playRing(context: Context): Bitmap {
        val density = context.resources.displayMetrics.density
        val edge = (PlayRingDiameterDp * density).roundToInt().coerceAtLeast(1)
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

    fun featheredScrim(context: Context, widthPx: Int, heightPx: Int): Bitmap {
        val width = widthPx.coerceIn(32, 2048)
        val height = heightPx.coerceIn(32, 2048)
        val key = "$width:$height"
        scrims.get(key)?.let { return it }
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(158, 0, 0, 0)),
                floatArrayOf(0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        scrims.put(key, bitmap)
        return bitmap
    }
}
