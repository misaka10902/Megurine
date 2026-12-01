package moe.megurine.music.ui.effects.miuix
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.staticCompositionLocalOf
import moe.megurine.music.music.MusicLibrary
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalAdvancedMaterialEnabled = staticCompositionLocalOf { true }

val LocalActiveBackdrop = staticCompositionLocalOf<Backdrop?> { null }

val LocalPageBackdrop = staticCompositionLocalOf<androidx.compose.runtime.State<Backdrop?>?> { null }

@Composable
fun rememberAdvancedMaterialEnabled(): Boolean {
    val settings by MusicLibrary.settings.collectAsState()
    return settings.advancedMaterial
}

@Composable
fun rememberPopupBackdrop(): Backdrop? =
    LocalPageBackdrop.current?.value ?: LocalActiveBackdrop.current








val GlassSurfaceBlurRadius = 12.dp


@Composable
fun glassSurfaceMaterial(): GlassMaterial {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    return remember(isDark) {
        GlassMaterials.dialogGlass(isDark).copy(blurRadius = GlassSurfaceBlurRadius)
    }
}
