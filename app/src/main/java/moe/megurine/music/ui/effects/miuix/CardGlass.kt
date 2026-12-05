package moe.megurine.music.ui.effects.miuix

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.megurine.music.music.WallpaperManager
import moe.megurine.music.music.WallpaperState
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
data class CardGlassStyle(
    val enabled: Boolean,
    val alpha: Float,
    val blurPx: Float,
)

private fun cardGlassStyleOf(state: WallpaperState): CardGlassStyle = if (!state.showing) {
    CardGlassStyle(enabled = false, alpha = 1f, blurPx = 0f)
} else {
    CardGlassStyle(
        enabled = true,
        alpha = state.cardOpacity.coerceIn(WallpaperManager.MIN_CARD_OPACITY, 1f),
        blurPx = state.cardBlur.coerceIn(0f, WallpaperManager.MAX_CARD_BLUR),
    )
}

val LocalCardGlassStyle = staticCompositionLocalOf<State<CardGlassStyle>> {
    mutableStateOf(CardGlassStyle(enabled = false, alpha = 1f, blurPx = 0f))
}

@Composable
fun rememberCardGlassStyleState(): State<CardGlassStyle> {
    val style = remember { mutableStateOf(cardGlassStyleOf(WallpaperManager.state.value)) }
    LaunchedEffect(Unit) {
        WallpaperManager.state
            .map { cardGlassStyleOf(it) }
            .distinctUntilChanged()
            .collect { style.value = it }
    }
    return style
}

private class SquircleOutlineShape(
    private val cornerRadius: Dp,
    private val squircleEnabled: Boolean,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        }
        val path = Path()
        path.addSquircleRect(
            width = size.width,
            height = size.height,
            cornerRadius = with(density) { cornerRadius.toPx() },
            squircleEnabled = squircleEnabled,
        )
        return Outline.Generic(path)
    }
}

@Composable
fun rememberSquircleShape(cornerRadius: Dp): Shape {
    val enabled = isSquircleEnabled()
    return remember(cornerRadius, enabled) { SquircleOutlineShape(cornerRadius, enabled) }
}

@Composable
fun Modifier.cardGlass(shape: Shape): Modifier {
    val style = LocalCardGlassStyle.current.value
    val scheme = MiuixTheme.colorScheme
    val backdrop = LocalActiveBackdrop.current
    val advanced = LocalAdvancedMaterialEnabled.current
    val tint = scheme.surfaceContainer.copy(alpha = style.alpha)
    return if (advanced && backdrop != null && style.blurPx > 0.01f) {
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { blur(style.blurPx) },
            onDrawSurface = { drawRect(color = tint) },
        )
    } else {
        this.background(color = tint, shape = shape)
    }
}

@Composable
fun cardGlassColors(): CardColors = if (LocalCardGlassStyle.current.value.enabled) {
    CardDefaults.defaultColors(
        color = Color.Transparent,
        contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
    )
} else {
    CardDefaults.defaultColors()
}
