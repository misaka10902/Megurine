package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.InsuranceFinance
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HyperBottomBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    hyperBackdrop: Backdrop? = null,
    widthFraction: Float = BottomFloatingWidthFraction,
    trailingAction: (@Composable () -> Unit)? = null,
    offsetY: () -> Float = { 0f },
) {
    if (hyperBackdrop == null) return

    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val barBackdrop = if (advancedMaterial) hyperBackdrop else null

    val items = remember {
        listOf(
            GlassNavigationItem(icon = MiuixIcons.Symbol.Recording.toImageVector(), label = "探索", contentDescription = "探索"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.InsuranceFinance.toImageVector(), label = "趋势", contentDescription = "趋势"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.Item.toImageVector(), label = "歌单", contentDescription = "歌单"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.AppSettings.toImageVector(), label = "设置", contentDescription = "设置"),
        )
    }

    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 21.dp)
            .graphicsLayer {
                val shift = offsetY()
                if (shift != 0f) translationY = shift
            },
        contentAlignment = Alignment.Center,
    ) {
        key(
            colors.onBackground.toArgb(),
            colors.primary.toArgb(),
            colors.background.toArgb(),
        ) {
            GlassNavigationBar(
                items = items,
                selectedIndex = selectedTab,
                onSelect = onTabSelected,
                backdrop = barBackdrop,
                modifier = Modifier.fillMaxWidth(widthFraction),
                defaultWindowInsetsPadding = false,
                height = BottomFloatingHeight,
                trailingAction = trailingAction,
            )
        }
    }
}
