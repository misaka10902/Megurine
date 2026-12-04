package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.InsuranceFinance
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.icon.symbol.MultiSplitScreen
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BottomNavIconScale = 27f / 25f

/**
 * GlassNavigationBar 把图标固定画在 25dp 盒子里，ImageVector 的 defaultSize 不会改变
 * 实际占位。
 *
 * 注意 viewport 是坐标空间而不是图形尺寸：绘制缩放比 = 盒子尺寸 ÷ viewport，
 * 所以放大 viewport 只会让图形变小。这里保持 viewport 不变，改为把根分组围绕
 * viewport 中心放大 [BottomNavIconScale]，图形才会真正居中放大。
 */
private fun ImageVector.scaledBottomBarIcon(): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = defaultWidth,
        defaultHeight = defaultHeight,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
    )
    val centerX = viewportWidth / 2f
    val centerY = viewportHeight / 2f

    fun addGroup(group: VectorGroup, isRoot: Boolean) {
        builder.addGroup(
            group.name,
            group.rotation,
            if (isRoot) centerX else group.pivotX,
            if (isRoot) centerY else group.pivotY,
            if (isRoot) group.scaleX * BottomNavIconScale else group.scaleX,
            if (isRoot) group.scaleY * BottomNavIconScale else group.scaleY,
            group.translationX,
            group.translationY,
            group.clipPathData,
        )
        group.forEach { node ->
            when (node) {
                is VectorGroup -> addGroup(node, false)
                is VectorPath -> builder.addPath(
                    node.pathData,
                    node.pathFillType,
                    node.name,
                    node.fill,
                    node.fillAlpha,
                    node.stroke,
                    node.strokeAlpha,
                    node.strokeLineWidth,
                    node.strokeLineCap,
                    node.strokeLineJoin,
                    node.strokeLineMiter,
                    node.trimPathStart,
                    node.trimPathEnd,
                    node.trimPathOffset,
                )
            }
        }
        builder.clearGroup()
    }

    addGroup(root, true)
    return builder.build()
}

@Composable
internal fun HyperBottomBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    hyperBackdrop: Backdrop? = null,
    widthFraction: Float = BottomFloatingWidthFraction,
    // 与播放条 / 操作条共用的固定宽度：给了它就不再按比例拉伸，
    // 三条底部浮动条左右边缘完全对齐。
    width: Dp? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    offsetY: () -> Float = { 0f },
) {
    if (hyperBackdrop == null) return

    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val barBackdrop = if (advancedMaterial) hyperBackdrop else null

    val items = remember {
        listOf(
            GlassNavigationItem(icon = MiuixIcons.Symbol.Recording.toImageVector().scaledBottomBarIcon(), label = "探索", contentDescription = "探索"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.InsuranceFinance.toImageVector().scaledBottomBarIcon(), label = "发现", contentDescription = "发现"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.MultiSplitScreen.toImageVector().scaledBottomBarIcon(), label = "曲库", contentDescription = "曲库"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.ContactsCircle.toImageVector().scaledBottomBarIcon(), label = "我的", contentDescription = "我的"),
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
                modifier = if (width != null) {
                    Modifier.width(width)
                } else {
                    Modifier.fillMaxWidth(widthFraction)
                },
                defaultWindowInsetsPadding = false,
                height = BottomFloatingHeight,
                trailingAction = trailingAction,
            )
        }
    }
}
