package moe.megurine.music.ui.player

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.AttributeSet
import android.util.Base64
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.max
import kotlin.math.roundToInt

class GlowProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var progressFraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var headGlowAlpha: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var trackHeightPx: Float = dp(6f)
        set(value) {
            field = max(1f, value)
            invalidate()
        }

    var trackHorizontalPaddingPx: Float = 0f
        set(value) {
            field = max(0f, value)
            invalidate()
        }

    var trackColor: Int = Color.argb(49, 255, 255, 255)
        set(value) {
            field = value
            invalidate()
        }

    var fallbackProgressColor: Int = Color.argb(209, 255, 255, 255)
        set(value) {
            field = value
            invalidate()
        }

    var glowEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var glowColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var runtimeShader: RuntimeShader? = null
    private var headBitmapShader: BitmapShader? = null
    private var headWidth = 75f
    private var headHeight = 38f

    private val canvasSizeUniform = floatArrayOf(0f, 0f)
    private val trackPositionUniform = floatArrayOf(0f, 0f)
    private val trackSizeUniform = floatArrayOf(0f, 0f)
    private val headSizeUniform = floatArrayOf(0f, 0f)
    private val contentColorUniform = floatArrayOf(0f, 0f, 0f)

    init {
        configureShader()
    }

    fun setProgress(progress: Int, max: Int) {
        progressFraction = if (max <= 0) 0f else progress.toFloat() / max.toFloat()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = dp(272f).roundToInt()
        val desiredHeight = dp(36f).roundToInt()
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val widthPx = width.toFloat()
        val heightPx = height.toFloat()
        if (widthPx <= 0f || heightPx <= 0f) return

        val shader = runtimeShader
        if (!glowEnabled || shader == null) {
            drawFallbackProgress(canvas, widthPx, heightPx)
            return
        }

        val trackHeight = trackHeightPx.coerceAtMost(heightPx)
        val trackWidth = max(0f, widthPx - trackHorizontalPaddingPx * 2f)
        updateRuntimeShaderUniforms(shader, widthPx, heightPx, trackWidth, trackHeight)
        canvas.drawRect(0f, 0f, widthPx, heightPx, shaderPaint)
    }

    private fun configureShader() {

        val shader = runCatching {
            RuntimeShader(HIGH_END_SHADER).also { shader ->
                val input = headBitmapShader ?: createHeadBitmapShader().also { headBitmapShader = it }
                shader.setInputShader("uTex", input)
            }
        }.getOrNull()
        runtimeShader = shader
        shaderPaint.shader = shader
    }

    private fun createHeadBitmapShader(): BitmapShader {
        val bytes = Base64.decode(HEAD_PNG_BASE64, Base64.DEFAULT)
        val originalBitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        val w = originalBitmap.width
        val h = originalBitmap.height

        val cleanBitmap = originalBitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        cleanBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            for (x in 0 until 3) {
                pixels[y * w + x] = 0
            }
            pixels[y * w + (w - 1)] = 0
        }
        for (x in 0 until w) {
            pixels[x] = 0
            pixels[(h - 1) * w + x] = 0
        }
        cleanBitmap.setPixels(pixels, 0, w, 0, 0, w, h)

        headWidth = w.toFloat()
        headHeight = h.toFloat()
        return BitmapShader(cleanBitmap, Shader.TileMode.DECAL, Shader.TileMode.DECAL)
    }

    private fun updateRuntimeShaderUniforms(
        shader: RuntimeShader,
        widthPx: Float,
        heightPx: Float,
        trackWidth: Float,
        trackHeight: Float,
    ) {
        canvasSizeUniform[0] = widthPx
        canvasSizeUniform[1] = heightPx
        trackPositionUniform[0] = trackHorizontalPaddingPx
        trackPositionUniform[1] = heightPx / 2f
        trackSizeUniform[0] = trackWidth
        trackSizeUniform[1] = trackHeight
        headSizeUniform[0] = headWidth
        headSizeUniform[1] = headHeight
        contentColorUniform[0] = Color.red(glowColor) / 255f
        contentColorUniform[1] = Color.green(glowColor) / 255f
        contentColorUniform[2] = Color.blue(glowColor) / 255f
        shader.setFloatUniform("uResolution", canvasSizeUniform)
        shader.setFloatUniform("uTrackCanvasSize", canvasSizeUniform)
        shader.setFloatUniform("uTrackPosition", trackPositionUniform)
        shader.setFloatUniform("uTrackSize", trackSizeUniform)
        shader.setFloatUniform("uHeadSize", headSizeUniform)
        shader.setFloatUniform("uTrackProgress", progressFraction)
        shader.setFloatUniform("uHeadGlowAlpha", headGlowAlpha)
        shader.setFloatUniform("uHdrBoost", 1f)
        shader.setFloatUniform("uHdrGain", 1f)
        shader.setIntUniform("uIsRtl", if (layoutDirection == LAYOUT_DIRECTION_RTL) 1 else 0)
        shader.setFloatUniform("uContentColor", contentColorUniform)
    }

    private fun drawFallbackProgress(canvas: Canvas, widthPx: Float, heightPx: Float) {
        val trackHeight = trackHeightPx.coerceAtMost(heightPx)
        val left = trackHorizontalPaddingPx
        val right = max(left, widthPx - trackHorizontalPaddingPx)
        val top = (heightPx - trackHeight) / 2f
        val bottom = top + trackHeight
        val radius = trackHeight / 2f

        fallbackPaint.color = trackColor
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, fallbackPaint)

        val progressWidth = (right - left) * progressFraction
        if (progressWidth <= 0f) return

        fallbackPaint.color = fallbackProgressColor
        if (layoutDirection == LAYOUT_DIRECTION_RTL) {
            canvas.drawRoundRect(
                right - progressWidth, top, right, bottom, radius, radius, fallbackPaint,
            )
        } else {
            canvas.drawRoundRect(
                left, top, left + progressWidth, bottom, radius, radius, fallbackPaint,
            )
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    companion object {
        private const val HEAD_PNG_BASE64 =
            "iVBORw0KGgoAAAANSUhEUgAAAEsAAAAmCAQAAAAmLa7lAAAD9UlEQVRYw+2YvY7dNhBGz1CU7rpNkyJd3v8l7JcIkARxkSBO5WKdhe31ipOCI2r4p12nCBDAurgSRVHi0TfD4VDwbfuPNpW+XB9VfI2Kv+Nqk38PcvFMrY59A81PEv0KLBXRy+4F0HJn7jzXjV9TG0A9kWdg8gIlZPoaHm3eSu1/nKmHHYPJBKo/azUSe7BUeDQq4vZaALW6NkCLF/qcGkj51wAygJHOkKmYMaEFCQ82BFAZIM330p0diNJA1jplqFRqnGatXnGoEhcI/b8vhWLcZEDZARKJUOmlY72i02qmTVv2GL5WuutKAJREAhJiaI0Bh75VhYORMnNNapizlNU6/UkIBhYA2MtzFAG9MKJMwKQpn2gey/9CFd8CyUwpCLtBK8mekUZmjJXD9+NMOnPVMBSUFu70noSS2FGUgAKB3bS0ENzqFQfu3YLkt/JqBDsPpRxYSimwNIgZ7JEPPPCZZEYV03Lg9lG9DocaR2dL6Th3u1jNSrSajZWFhciNyMLCSuSOaPdEghlTeeB3fuJPPpVxKsX9OyOK63KxR8XSxVbOVzY7rtxYWdiI3NjK8Y7VSq9YWVkJBKKNQeUjv/Ga1/xhY1K7GaEy4kJkJbKxWrcrWzluhpQBcruboRzl3G6zFhlwYyMgxaOEL3zPzjvec1+0Or2sU0uKIrE8+EBaXWd1/Vp0OtocLxaLsRcLFHm78R0/8gN3fCjjfWLE4JKPNvWQKharywRSGbWhuRMLoPl6KnMik1xDxxlftMEr5poHQiKx80Qi8cTGbjUbSmIDdvZm+lWHFoAFWFyu8MR73vKOjxVUmmHtQGLns8l/7LPHLY3Db9xKKRsze9idtX9lnhe5YytYAeFvfuUNv/DJAqzOU5soqgk1vagiUg4QUoa62HEpNZsLChsLwUZibnNjNZcXFoR73vIzf/HFQeWYJiqjcKrWIE8OMgioZ1ANLqjm7gJi0MECjQCL+a2apyUeueeBR8snzrwCXpAGamV5sf05saZqPsRhSjM5qfPUw1t3K2mXdeEVi91i4Myz68UDnaNKidPB2oaCSYnt5xDK++Rqq0Dqzeiz0+cyTumm8HkWcQSDFmw3rL261rl8nTT3YEwzriPm9flWndhkJIpax1maQ5VU5tkM9Tpvl2HCSAm9HuwEPf1rrNY052Ky3JJhukiVy3u1ai9TB+uWsd7lx+tEmayDdIpWZ+/iBk+9RtQSHs4sS6dGHK6qZbh+brG1Wyd6z6KDa5awz6yqLxb8Mvz4IdU6+/wcQjXF+2vJxibXK+qLLzYZ7/iy0qyOZh9Jrr4AHZFe6rj+gk8jX/cxqQVtzqvUzl/LIO0cOKv7tv2Pt38A9nPaiTc6xcoAAAAASUVORK5CYII="

        private val HIGH_END_SHADER = """
            uniform vec2 uResolution;
            uniform shader uTex;
            uniform float uTrackProgress;
            uniform vec2 uTrackSize;
            uniform vec2 uTrackPosition;
            uniform vec2 uTrackCanvasSize;
            uniform vec2 uHeadSize;
            uniform float uHeadGlowAlpha;
            uniform float uHdrBoost;
            uniform float uHdrGain;
            uniform int uIsRtl;
            uniform vec3 uContentColor;

            vec4 alphaBlend(vec4 src, vec4 dst) {
                vec3 color = src.rgb + (1.0 - src.a) * dst.rgb;
                float alpha = src.a + dst.a * (1.0 - src.a);
                return vec4(color, alpha);
            }

            float rbx(in vec2 p, in vec2 b, in vec4 r) {
                r.xy = (p.x > 0.0) ? r.xy : r.zw;
                r.x = (p.y > 0.0) ? r.x : r.y;
                vec2 q = abs(p) - b + r.x;
                return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r.x;
            }

            float capsule(in vec2 uv, in vec2 pos, in vec2 size) {
                vec2 p = uv - vec2(0.5);
                p.x *= uResolution.x / uResolution.y;
                vec2 b = size / uResolution.y / 2.0;
                p.y += (uResolution.y / 2.0 - pos.y - size.y / 2.0) / uResolution.y;
                p.x -= pos.x / uResolution.y + b.x - uResolution.x / uResolution.y / 2.0;
                vec4 r = vec4(min(size.x, size.y) / uResolution.y / 2.0);
                return rbx(p, b, r);
            }

            vec4 draw_track(in vec2 uv) {
                float d = capsule(uv, vec2(uTrackPosition.x, uResolution.y - uTrackPosition.y - uTrackSize.y / 2.0), uTrackSize);
                float a = smoothstep(1.0 / uResolution.y, -1.0 / uResolution.y, d);
                return vec4(0.2 * a);
            }

            vec4 draw_track_progress(in vec2 uv, in float progress) {
                float m = min(uTrackSize.x, uTrackSize.y);
                vec2 size = uTrackSize;
                size.x = mix(m, uTrackSize.x, progress);
                float d = capsule(uv, vec2(uTrackPosition.x, uResolution.y - uTrackPosition.y - uTrackSize.y / 2.0), size);
                float fillGain = clamp(uHdrBoost, 1.0, 1.65);
                float a = smoothstep(1.0 / uResolution.y, -1.0 / uResolution.y, d) * 0.6 * fillGain;

                vec2 hsize = vec2(75.0, 38.0) * 2.7551020408;
                float thight = 6.0 * 2.7551020408;
                float xoffset = 52.0 * 2.7551020408;
                vec2 st = uv;
                st.x = (st.x - uTrackPosition.x / uResolution.x) / (uTrackSize.x / uResolution.x);
                st.y -= (uResolution.y - uTrackPosition.y - uTrackSize.y / 2.0) / uResolution.y;
                st.y *= uResolution.y / uTrackSize.y;
                float startFade = smoothstep(0.0, uTrackSize.y / uTrackSize.x * (hsize.x / hsize.y) * 1.5, st.x);
                st.x -= mix(uTrackSize.y / 2.0, uTrackSize.x - uTrackSize.y / 2.0, progress) / uTrackSize.x;
                st.y -= 0.5;
                float headScale = clamp(uTrackSize.y / thight, 0.75, 1.15);
                st.x /= headScale * (hsize.x / uTrackSize.x);
                st.y /= headScale * (hsize.y / uTrackSize.y);
                st.y += 0.5;
                st.x -= -xoffset / hsize.x;
                vec2 clampedSt = clamp(st, 0.0, 1.0);
                float inBounds = step(0.0, st.x) * step(st.x, 1.0) * step(0.0, st.y) * step(st.y, 1.0);
                vec4 head = uTex.eval(clampedSt * uHeadSize) * (startFade * uHeadGlowAlpha * inBounds * fillGain);
                vec4 blended = alphaBlend(head, vec4(a));
                float t = clamp(1.0 - 1.0 / max(uHdrBoost, 1.0), 0.0, 1.0);
                blended.rgb = mix(blended.rgb, vec3(1.0) * blended.a + blended.rgb * (1.0 - blended.a), t);
                blended.rgb = min(blended.rgb, vec3(1.0));
                blended.a = min(blended.a, 1.0);
                blended.rgb *= max(uHdrGain, 1.0);
                return blended;
            }

            vec4 main(vec2 fragCoord) {
                vec2 vUv = fragCoord / uResolution;
                if (uIsRtl == 1) {
                    vUv.x = 1.0 - vUv.x;
                }
                vec4 color = vec4(0.0);
                color = alphaBlend(draw_track(vUv), color);
                color = alphaBlend(draw_track_progress(vUv, uTrackProgress), color);
                return vec4(color.rgb * uContentColor, color.a);
            }
        """.trimIndent()
    }
}

@Composable
fun GlowProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    trackHeightDp: Float = 4.5f,
    content: androidx.compose.ui.graphics.Color,
    track: androidx.compose.ui.graphics.Color,
    fallback: androidx.compose.ui.graphics.Color,
    glow: Boolean = true,
) {
    val contentArgb = remember(content) { content.toArgb() }
    val trackArgb = remember(track) { track.toArgb() }
    val fallbackArgb = remember(fallback) { fallback.toArgb() }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GlowProgressView(ctx).apply {
                trackHeightPx = trackHeightDp * resources.displayMetrics.density
                trackHorizontalPaddingPx = 0f
                headGlowAlpha = 1f
            }
        },
        update = { view ->
            view.glowEnabled = glow
            view.progressFraction = progress
            view.glowColor = contentArgb
            view.trackColor = trackArgb
            view.fallbackProgressColor = fallbackArgb
            view.trackHeightPx = trackHeightDp * view.resources.displayMetrics.density
        },
    )
}
