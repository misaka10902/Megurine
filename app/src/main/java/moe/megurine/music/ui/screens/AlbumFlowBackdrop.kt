package moe.megurine.music.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.megurine.music.music.CoverLoader
import moe.megurine.music.music.CoverSize
import moe.megurine.music.ui.player.AlbumPalette
import moe.megurine.music.ui.player.AlbumPaletteExtractor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val AlbumFlowCycleSeconds = 26f

@Composable
internal fun rememberAlbumPalette(cover: String?): AlbumPalette? {
    var palette by remember { mutableStateOf<AlbumPalette?>(null) }
    LaunchedEffect(cover) {
        val url = cover?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        palette = null
        val bitmap = runCatching {
            withContext(Dispatchers.Default) {
                CoverLoader.load(url, maxSize = CoverSize.LARGE.decode, foreground = true)
            }
        }.getOrNull() ?: return@LaunchedEffect
        palette = withContext(Dispatchers.Default) {
            runCatching { AlbumPaletteExtractor.paletteOf(bitmap.asAndroidBitmap()) }.getOrNull()
        }
    }
    return palette
}

@Composable
internal fun AlbumFlowBackdrop(
    palette: AlbumPalette?,
    dark: Boolean,
    depth: Float,
    modifier: Modifier = Modifier,
) {
    val surface = MiuixTheme.colorScheme.surface
    val fade = tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing)
    val topTint by animateColorAsState(
        targetValue = palette?.let { tintOf(it.top, dark) } ?: surface,
        animationSpec = fade,
        label = "albumFlowTop",
    )
    val midTint by animateColorAsState(
        targetValue = palette?.let { tintOf(it.middle, dark) } ?: surface,
        animationSpec = fade,
        label = "albumFlowMiddle",
    )
    val bottomTint by animateColorAsState(
        targetValue = palette?.let { tintOf(it.bottom, dark) } ?: surface,
        animationSpec = fade,
        label = "albumFlowBottom",
    )
    val glowTint by animateColorAsState(
        targetValue = palette?.let {
            if (dark) it.accent else lerp(it.accent, Color.White, 0.42f)
        } ?: Color.Transparent,
        animationSpec = fade,
        label = "albumFlowGlow",
    )

    val glowAlpha = if (dark) 0.20f else 0.15f
    val strength = depth.coerceIn(0.35f, 1.2f)

    var phase by remember { mutableFloatStateOf(0.4f) }
    LaunchedEffect(palette) {
        if (palette == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            phase += (now - last) / 1_000_000_000f * (2f * PI.toFloat() / AlbumFlowCycleSeconds)
            last = now
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = surface.copy(alpha = if (dark) 0.92f else 0.94f))
        drawRect(
            brush = Brush.verticalGradient(
                0f to topTint.copy(alpha = (if (dark) 0.94f else 0.88f) * strength),
                0.40f to midTint.copy(alpha = (if (dark) 0.86f else 0.80f) * strength),
                1f to bottomTint.copy(alpha = (if (dark) 0.76f else 0.70f) * strength),
            ),
        )

        if (glowAlpha > 0.001f) {
            val w = size.width
            val h = size.height
            val firstRadius = w * 0.86f
            val firstCenter = Offset(
                x = w * (0.24f + 0.10f * sin(phase)),
                y = h * (0.60f + 0.07f * cos(phase * 0.8f + 0.7f)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowTint.copy(alpha = glowAlpha * strength), Color.Transparent),
                    center = firstCenter,
                    radius = firstRadius,
                ),
                radius = firstRadius,
                center = firstCenter,
            )

            val secondRadius = w * 0.72f
            val secondCenter = Offset(
                x = w * (0.82f + 0.08f * cos(phase * 1.1f + 1.9f)),
                y = h * (0.34f + 0.06f * sin(phase * 0.9f + 2.6f)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowTint.copy(alpha = glowAlpha * 0.72f * strength),
                        Color.Transparent,
                    ),
                    center = secondCenter,
                    radius = secondRadius,
                ),
                radius = secondRadius,
                center = secondCenter,
            )
        }
    }
}

private fun tintOf(color: Color, dark: Boolean): Color =
    if (dark) color else lerp(color, Color.White, 0.78f)
