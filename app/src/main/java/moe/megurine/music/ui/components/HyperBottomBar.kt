package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.BottomDockInset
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

private val BottomNavIconScale = 27f / 25f

/**
 * 收缩过程中底栏会变窄，标签会被挤成两行，把图标一起顶上去。
 * 用 word joiner 把标签钉成不可断行，宽度不足时改为横向省略，图标只做水平移动。
 */
private fun String.unbreakableLabel(): String =
    if (length <= 1) this else chunked(1).joinToString("\u2060")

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
    onExpandCollapsed: () -> Unit = {},
    hyperBackdrop: Backdrop? = null,
    widthFraction: Float = BottomFloatingWidthFraction,

    width: Dp? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    offsetX: Dp = 0.dp,
    offsetY: () -> Float = { 0f },
    collapsed: Boolean = false,
    presence: Float = 1f,
) {
    if (hyperBackdrop == null) return

    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val barBackdrop = if (advancedMaterial) hyperBackdrop else null

    val allItems = remember {
        listOf(
            GlassNavigationItem(icon = MiuixIcons.Symbol.Recording.toImageVector().scaledBottomBarIcon(), label = "探索".unbreakableLabel(), contentDescription = "探索"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.InsuranceFinance.toImageVector().scaledBottomBarIcon(), label = "发现".unbreakableLabel(), contentDescription = "发现"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.MultiSplitScreen.toImageVector().scaledBottomBarIcon(), label = "曲库".unbreakableLabel(), contentDescription = "曲库"),
            GlassNavigationItem(icon = MiuixIcons.Symbol.ContactsCircle.toImageVector().scaledBottomBarIcon(), label = "我的".unbreakableLabel(), contentDescription = "我的"),
        )
    }
    val currentIndex = selectedTab.coerceIn(allItems.indices)
    val visibleItems = if (collapsed) listOf(allItems[currentIndex]) else allItems

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = BottomDockInset)
            .offset(x = offsetX)
            .graphicsLayer {
                val shift = offsetY()
                if (shift != 0f) translationY = shift
            },
        contentAlignment = Alignment.Center,
    ) {
        GlassNavigationBar(
            items = visibleItems,
            selectedIndex = if (collapsed) 0 else currentIndex,
            onSelect = { index ->
                // 收缩态只剩当前 tab，点它就是展开底栏；展开态才切页。
                if (collapsed) onExpandCollapsed() else onTabSelected(index)
            },
            backdrop = barBackdrop,
            modifier = if (width != null) {
                Modifier
                    .width(width)
                    .graphicsLayer {
                        // 与搜索按钮同一套离场动画：原地缩放 + 淡出，保持在同一行里缩没。
                        val p = presence.coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.82f + 0.18f * p
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin.Center
                    }
            } else {
                Modifier.fillMaxWidth(widthFraction)
            },
            defaultWindowInsetsPadding = false,
            height = BottomFloatingHeight,

            trailingAction = trailingAction,
        )
    }
}
