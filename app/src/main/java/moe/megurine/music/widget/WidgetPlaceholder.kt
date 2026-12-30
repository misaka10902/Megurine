package moe.megurine.music.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt
import moe.megurine.music.ui.theme.AppColors
import moe.megurine.music.ui.utils.resolveDarkTheme
import moe.megurine.music.ui.utils.savedThemeMode
import moe.megurine.music.ui.utils.themePreferences
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.MusicNote
import top.yukonga.miuix.kmp.symbol.toImageVector

private const val PlaceholderEdgePx = 320
private const val PlaceholderIconFraction = 0.46f

internal object WidgetPlaceholder {
    @Volatile private var light: Bitmap? = null
    @Volatile private var dark: Bitmap? = null
    private val backgrounds = LruCache<String, Bitmap>(8)

    fun bitmap(context: Context): Bitmap {
        val isDark = isDark(context)
        val cached = if (isDark) dark else light
        if (cached != null) return cached
        val created = render(isDark, PlaceholderEdgePx, PlaceholderEdgePx, withIcon = true)
        if (isDark) dark = created else light = created
        return created
    }

    fun background(context: Context, widthPx: Int, heightPx: Int): Bitmap {
        val width = widthPx.coerceIn(64, 1024)
        val height = heightPx.coerceIn(64, 1024)
        val isDark = isDark(context)
        val key = "$isDark:$width:$height"
        backgrounds.get(key)?.let { return it }
        val created = render(isDark, width, height, withIcon = false)
        backgrounds.put(key, created)
        return created
    }

    fun emptyTextColors(context: Context): Pair<Int, Int> =
        if (isDark(context)) {
            AndroidColor.rgb(0xF5, 0xF5, 0xF5) to AndroidColor.rgb(0xB8, 0xB8, 0xB8)
        } else {
            AndroidColor.rgb(0x1C, 0x1C, 0x1E) to AndroidColor.rgb(0x5C, 0x5C, 0x5C)
        }

    private fun isDark(context: Context): Boolean {
        val app = context.applicationContext
        val systemDark = app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        return resolveDarkTheme(app.themePreferences().savedThemeMode(), systemDark)
    }

    private fun render(dark: Boolean, width: Int, height: Int, withIcon: Boolean): Bitmap {
        val w = width.toFloat()
        val h = height.toFloat()
        val m = minOf(w, h)
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val baseColors = if (dark) {
            intArrayOf(
                AppColors.PlaceholderDarkStart.toArgb(),
                AppColors.PlaceholderDarkMiddle.toArgb(),
                AppColors.PlaceholderDarkEnd.toArgb(),
            )
        } else {
            intArrayOf(
                AppColors.PlaceholderLightStart.toArgb(),
                AppColors.PlaceholderLightMiddle.toArgb(),
                AppColors.PlaceholderLightEnd.toArgb(),
            )
        }
        fill.shader = LinearGradient(
            0f,
            0f,
            w,
            h,
            baseColors,
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fill)

        fun glow(centerX: Float, centerY: Float, radius: Float, color: Int) {
            fill.shader = RadialGradient(
                w * centerX,
                h * centerY,
                m * radius,
                intArrayOf(color, AndroidColor.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, fill)
        }
        val warm = if (dark) AppColors.PlaceholderWarmGlowDark else AppColors.PlaceholderWarmGlowLight
        val lavender = if (dark) AppColors.PlaceholderLavenderGlowDark else AppColors.PlaceholderLavenderGlowLight
        val blue = if (dark) AppColors.PlaceholderBlueGlowDark else AppColors.PlaceholderBlueGlowLight
        glow(0.12f, 0.08f, 1.05f, warm.toArgb())
        glow(0.94f, 0.34f, 0.9f, lavender.toArgb())
        glow(0.56f, 1.02f, 0.95f, blue.toArgb())

        val shineAlpha = if (dark) 0.08f else 0.3f
        fill.shader = LinearGradient(
            w * 0.18f,
            0f,
            w * 0.72f,
            h * 0.62f,
            AndroidColor.argb((shineAlpha * 255f).roundToInt(), 255, 255, 255),
            AndroidColor.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fill)

        if (!withIcon) return bitmap

        val iconEdge = width * PlaceholderIconFraction
        val iconPx = iconEdge.roundToInt().coerceAtLeast(1)
        val iconBitmap = createBitmap(iconPx, iconPx)
        val iconCanvas = Canvas(iconBitmap)
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        drawImageVector(iconCanvas, MiuixIcons.Symbol.MusicNote.toImageVector(), iconPx.toFloat(), iconPaint)
        val iconAlpha = if (dark) 0.72f else 0.64f
        val iconColors = if (dark) {
            intArrayOf(
                AppColors.PlaceholderIconPeachDark.toArgb(),
                AppColors.PlaceholderIconPinkDark.toArgb(),
                AppColors.PlaceholderIconBlueDark.toArgb(),
            )
        } else {
            intArrayOf(
                AppColors.PlaceholderIconPeachLight.toArgb(),
                AppColors.PlaceholderIconPinkLight.toArgb(),
                AppColors.PlaceholderIconBlueLight.toArgb(),
            )
        }
        val alpha = (iconAlpha * 255f).roundToInt()
        val tinted = IntArray(iconColors.size) { index ->
            val color = iconColors[index]
            AndroidColor.argb(
                alpha,
                AndroidColor.red(color),
                AndroidColor.green(color),
                AndroidColor.blue(color),
            )
        }
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                iconPx.toFloat(),
                0f,
                0f,
                iconPx.toFloat(),
                tinted,
                null,
                Shader.TileMode.CLAMP,
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        iconCanvas.drawRect(0f, 0f, iconPx.toFloat(), iconPx.toFloat(), tintPaint)
        val left = ((width - iconPx) / 2f)
        val top = ((height - iconPx) / 2f)
        canvas.drawBitmap(iconBitmap, left, top, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        iconBitmap.recycle()
        return bitmap
    }

    private fun drawImageVector(canvas: Canvas, vector: ImageVector, edge: Float, paint: Paint) {
        canvas.save()
        canvas.scale(
            edge / vector.viewportWidth,
            edge / vector.viewportHeight,
        )
        drawGroup(canvas, vector.root, paint)
        canvas.restore()
    }

    private fun drawGroup(canvas: Canvas, group: VectorGroup, paint: Paint) {
        val save = canvas.save()
        if (group.translationX != 0f || group.translationY != 0f) {
            canvas.translate(group.translationX, group.translationY)
        }
        if (group.rotation != 0f) {
            canvas.rotate(group.rotation, group.pivotX, group.pivotY)
        }
        if (group.scaleX != 1f || group.scaleY != 1f) {
            canvas.scale(group.scaleX, group.scaleY, group.pivotX, group.pivotY)
        }
        if (group.clipPathData.isNotEmpty()) {
            canvas.clipPath(group.clipPathData.toAndroidPath())
        }
        for (node in group) {
            when (node) {
                is VectorGroup -> drawGroup(canvas, node, paint)
                is VectorPath -> drawPath(canvas, node, paint)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun drawPath(canvas: Canvas, vector: VectorPath, paint: Paint) {
        val path = vector.pathData.toAndroidPath().apply {
            fillType = if (vector.pathFillType == PathFillType.EvenOdd) {
                Path.FillType.EVEN_ODD
            } else {
                Path.FillType.WINDING
            }
        }
        val fill = vector.fill ?: if (vector.stroke == null) SolidColor(androidx.compose.ui.graphics.Color.Black) else null
        if (fill is SolidColor) {
            paint.style = Paint.Style.FILL
            paint.color = AndroidColor.WHITE
            paint.alpha = ((fill.value.alpha * vector.fillAlpha).coerceIn(0f, 1f) * 255f).roundToInt()
            canvas.drawPath(path, paint)
        }
        val stroke = vector.stroke
        if (stroke is SolidColor) {
            paint.style = Paint.Style.STROKE
            paint.color = AndroidColor.WHITE
            paint.strokeWidth = vector.strokeLineWidth
            paint.strokeMiter = vector.strokeLineMiter
            paint.strokeCap = when (vector.strokeLineCap) {
                StrokeCap.Round -> Paint.Cap.ROUND
                StrokeCap.Square -> Paint.Cap.SQUARE
                else -> Paint.Cap.BUTT
            }
            paint.strokeJoin = when (vector.strokeLineJoin) {
                StrokeJoin.Round -> Paint.Join.ROUND
                StrokeJoin.Bevel -> Paint.Join.BEVEL
                else -> Paint.Join.MITER
            }
            paint.alpha = ((stroke.value.alpha * vector.strokeAlpha).coerceIn(0f, 1f) * 255f).roundToInt()
            canvas.drawPath(path, paint)
        }
    }

    private fun List<PathNode>.toAndroidPath(): Path {
        val path = Path()
        var currentX = 0f
        var currentY = 0f
        var startX = 0f
        var startY = 0f
        var cubicX = 0f
        var cubicY = 0f
        var cubicReady = false
        var quadX = 0f
        var quadY = 0f
        var quadReady = false
        for (node in this) {
            when (node) {
                is PathNode.MoveTo -> {
                    currentX = node.x
                    currentY = node.y
                    startX = currentX
                    startY = currentY
                    cubicReady = false
                    quadReady = false
                    path.moveTo(currentX, currentY)
                }
                is PathNode.RelativeMoveTo -> {
                    currentX += node.dx
                    currentY += node.dy
                    startX = currentX
                    startY = currentY
                    cubicReady = false
                    quadReady = false
                    path.moveTo(currentX, currentY)
                }
                is PathNode.LineTo -> {
                    currentX = node.x
                    currentY = node.y
                    cubicReady = false
                    quadReady = false
                    path.lineTo(currentX, currentY)
                }
                is PathNode.RelativeLineTo -> {
                    currentX += node.dx
                    currentY += node.dy
                    cubicReady = false
                    quadReady = false
                    path.lineTo(currentX, currentY)
                }
                is PathNode.HorizontalTo -> {
                    currentX = node.x
                    cubicReady = false
                    quadReady = false
                    path.lineTo(currentX, currentY)
                }
                is PathNode.RelativeHorizontalTo -> {
                    currentX += node.dx
                    cubicReady = false
                    quadReady = false
                    path.lineTo(currentX, currentY)
                }
                is PathNode.VerticalTo -> {
                    currentY = node.y
                    cubicReady = false
                    quadReady = false
                    path.lineTo(currentX, currentY)
                }
                is PathNode.RelativeVerticalTo -> {
                    currentY += node.dy
                    cubicReady = false
                    quadReady = false
                    path.lineTo(currentX, currentY)
                }
                is PathNode.CurveTo -> {
                    path.cubicTo(node.x1, node.y1, node.x2, node.y2, node.x3, node.y3)
                    cubicX = node.x2
                    cubicY = node.y2
                    cubicReady = true
                    quadReady = false
                    currentX = node.x3
                    currentY = node.y3
                }
                is PathNode.RelativeCurveTo -> {
                    val x1 = currentX + node.dx1
                    val y1 = currentY + node.dy1
                    val x2 = currentX + node.dx2
                    val y2 = currentY + node.dy2
                    val x3 = currentX + node.dx3
                    val y3 = currentY + node.dy3
                    path.cubicTo(x1, y1, x2, y2, x3, y3)
                    cubicX = x2
                    cubicY = y2
                    cubicReady = true
                    quadReady = false
                    currentX = x3
                    currentY = y3
                }
                is PathNode.ReflectiveCurveTo -> {
                    val c1x = if (cubicReady) 2f * currentX - cubicX else currentX
                    val c1y = if (cubicReady) 2f * currentY - cubicY else currentY
                    path.cubicTo(c1x, c1y, node.x1, node.y1, node.x2, node.y2)
                    cubicX = node.x1
                    cubicY = node.y1
                    cubicReady = true
                    quadReady = false
                    currentX = node.x2
                    currentY = node.y2
                }
                is PathNode.RelativeReflectiveCurveTo -> {
                    val c1x = if (cubicReady) 2f * currentX - cubicX else currentX
                    val c1y = if (cubicReady) 2f * currentY - cubicY else currentY
                    val x1 = currentX + node.dx1
                    val y1 = currentY + node.dy1
                    val x2 = currentX + node.dx2
                    val y2 = currentY + node.dy2
                    path.cubicTo(c1x, c1y, x1, y1, x2, y2)
                    cubicX = x1
                    cubicY = y1
                    cubicReady = true
                    quadReady = false
                    currentX = x2
                    currentY = y2
                }
                is PathNode.QuadTo -> {
                    path.quadTo(node.x1, node.y1, node.x2, node.y2)
                    quadX = node.x1
                    quadY = node.y1
                    quadReady = true
                    cubicReady = false
                    currentX = node.x2
                    currentY = node.y2
                }
                is PathNode.RelativeQuadTo -> {
                    val x1 = currentX + node.dx1
                    val y1 = currentY + node.dy1
                    val x2 = currentX + node.dx2
                    val y2 = currentY + node.dy2
                    path.quadTo(x1, y1, x2, y2)
                    quadX = x1
                    quadY = y1
                    quadReady = true
                    cubicReady = false
                    currentX = x2
                    currentY = y2
                }
                is PathNode.ReflectiveQuadTo -> {
                    val c1x = if (quadReady) 2f * currentX - quadX else currentX
                    val c1y = if (quadReady) 2f * currentY - quadY else currentY
                    path.quadTo(c1x, c1y, node.x, node.y)
                    quadX = c1x
                    quadY = c1y
                    quadReady = true
                    cubicReady = false
                    currentX = node.x
                    currentY = node.y
                }
                is PathNode.RelativeReflectiveQuadTo -> {
                    val c1x = if (quadReady) 2f * currentX - quadX else currentX
                    val c1y = if (quadReady) 2f * currentY - quadY else currentY
                    val x = currentX + node.dx
                    val y = currentY + node.dy
                    path.quadTo(c1x, c1y, x, y)
                    quadX = c1x
                    quadY = c1y
                    quadReady = true
                    cubicReady = false
                    currentX = x
                    currentY = y
                }
                is PathNode.ArcTo -> {
                    appendArc(
                        path = path,
                        startX = currentX,
                        startY = currentY,
                        radiusX = node.horizontalEllipseRadius,
                        radiusY = node.verticalEllipseRadius,
                        rotation = node.theta,
                        largeArc = node.isMoreThanHalf,
                        sweep = node.isPositiveArc,
                        endX = node.arcStartX,
                        endY = node.arcStartY,
                    )
                    currentX = node.arcStartX
                    currentY = node.arcStartY
                    cubicReady = false
                    quadReady = false
                }
                is PathNode.RelativeArcTo -> {
                    val x = currentX + node.arcStartDx
                    val y = currentY + node.arcStartDy
                    appendArc(
                        path = path,
                        startX = currentX,
                        startY = currentY,
                        radiusX = node.horizontalEllipseRadius,
                        radiusY = node.verticalEllipseRadius,
                        rotation = node.theta,
                        largeArc = node.isMoreThanHalf,
                        sweep = node.isPositiveArc,
                        endX = x,
                        endY = y,
                    )
                    currentX = x
                    currentY = y
                    cubicReady = false
                    quadReady = false
                }
                is PathNode.Close -> {
                    path.close()
                    currentX = startX
                    currentY = startY
                    cubicReady = false
                    quadReady = false
                }
            }
        }
        return path
    }
}

private fun appendArc(
    path: Path,
    startX: Float,
    startY: Float,
    radiusX: Float,
    radiusY: Float,
    rotation: Float,
    largeArc: Boolean,
    sweep: Boolean,
    endX: Float,
    endY: Float,
) {
    if (radiusX == 0f || radiusY == 0f || (startX == endX && startY == endY)) {
        path.lineTo(endX, endY)
        return
    }
    val rx = kotlin.math.abs(radiusX)
    val ry = kotlin.math.abs(radiusY)
    val phi = Math.toRadians(rotation.toDouble())
    val cosPhi = kotlin.math.cos(phi)
    val sinPhi = kotlin.math.sin(phi)
    val halfDx = (startX - endX) / 2.0
    val halfDy = (startY - endY) / 2.0
    val x1p = cosPhi * halfDx + sinPhi * halfDy
    val y1p = -sinPhi * halfDx + cosPhi * halfDy
    val lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
    val scale = if (lambda > 1.0) kotlin.math.sqrt(lambda) else 1.0
    val rxScaled = rx * scale
    val ryScaled = ry * scale
    val rx2 = rxScaled * rxScaled
    val ry2 = ryScaled * ryScaled
    val numerator = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p
    val denominator = rx2 * y1p * y1p + ry2 * x1p * x1p
    val factor = kotlin.math.sqrt(kotlin.math.max(0.0, numerator / denominator)) *
        (if (largeArc == sweep) -1.0 else 1.0)
    val cxp = factor * rxScaled * y1p / ryScaled
    val cyp = factor * -ryScaled * x1p / rxScaled
    val centerX = cosPhi * cxp - sinPhi * cyp + (startX + endX) / 2.0
    val centerY = sinPhi * cxp + cosPhi * cyp + (startY + endY) / 2.0
    val ux = (x1p - cxp) / rxScaled
    val uy = (y1p - cyp) / ryScaled
    val vx = (-x1p - cxp) / rxScaled
    val vy = (-y1p - cyp) / ryScaled
    val startAngle = kotlin.math.atan2(uy, ux)
    var delta = kotlin.math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
    if (!sweep && delta > 0.0) delta -= 2.0 * kotlin.math.PI
    if (sweep && delta < 0.0) delta += 2.0 * kotlin.math.PI
    val segments = kotlin.math.ceil(kotlin.math.abs(delta) / (kotlin.math.PI / 2.0)).toInt().coerceAtLeast(1)
    val step = delta / segments
    val alpha = 4.0 / 3.0 * kotlin.math.tan(step / 4.0)
    fun point(angle: Double, derivativeX: Boolean): Pair<Double, Double> {
        val cos = kotlin.math.cos(angle)
        val sin = kotlin.math.sin(angle)
        return if (derivativeX) {
            (-rxScaled * sin) to (ryScaled * cos)
        } else {
            (rxScaled * cos) to (ryScaled * sin)
        }
    }
    for (index in 0 until segments) {
        val t1 = startAngle + step * index
        val t2 = t1 + step
        val p1 = point(t1, derivativeX = false)
        val d1 = point(t1, derivativeX = true)
        val p2 = point(t2, derivativeX = false)
        val d2 = point(t2, derivativeX = true)
        fun transform(x: Double, y: Double): Pair<Float, Float> {
            val xr = centerX + cosPhi * x - sinPhi * y
            val yr = centerY + sinPhi * x + cosPhi * y
            return xr.toFloat() to yr.toFloat()
        }
        val p0 = transform(p1.first, p1.second)
        val c1 = transform(p1.first + alpha * d1.first, p1.second + alpha * d1.second)
        val c2 = transform(p2.first - alpha * d2.first, p2.second - alpha * d2.second)
        val p3 = transform(p2.first, p2.second)
        if (index == 0) path.lineTo(p0.first, p0.second)
        path.cubicTo(c1.first, c1.second, c2.first, c2.second, p3.first, p3.second)
    }
}
