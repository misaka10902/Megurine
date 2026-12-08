package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.GlassCapsule
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.BottomDockInset
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.InsuranceFinance
import top.yukonga.miuix.kmp.icon.symbol.MultiSplitScreen
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.symbol.toImageVector

private val BottomNavIconScale = 27f / 25f

/** 导航栏左右留白，与 miuix 默认值一致，用于计算收缩平移量。 */
private val NavContentPadding = 8.dp

/**
 * 收缩过程中底栏会变窄，标签会被挤成两行，把图标一起顶上去。
 * 用 word joiner 把标签钉成不可断行。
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
    expandedWidth: Dp? = null,
    collapse: Float = 0f,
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
    val p = collapse.coerceIn(0f, 1f)
    // 单个 tab 的槽位（按展开宽度算，和 miuix 内部 slotWidth 同一套公式）。
    val slotWidth = if (expandedWidth != null) {
        ((expandedWidth - NavContentPadding * 2) / allItems.size).coerceAtLeast(0.dp)
    } else {
        0.dp
    }
    // 切成单 item 的临界容器宽度：4 item 的滑块占 [3dp, w-3dp]，单 item 的滑块也占 [3dp, w-3dp]，
    // 容器收到这个宽度时两套布局的滑块几何完全重合，切换那一帧滑块不会有任何形状突变。
    // 以前写死 p > 0.96，那时容器已经比 4 item 的滑块还窄，滑块被胶囊裁到贴边（看起来"突然变长"），
    // 下一帧再跳回单 item 的留白状态，中间没有任何过渡。
    val singleWidth = slotWidth + NavContentPadding * 2
    val single = width != null && expandedWidth != null && width <= singleWidth
    val shownItems = if (single) listOf(allItems[currentIndex]) else allItems
    val shownIndex = if (single) 0 else currentIndex

    // 展开态走原生渲染：不 clip、不缩放、不平移，滑块与切 tab 全部交给 miuix，
    // 与上午基线（f7c310f）完全一致；收缩/离场态才启用胶囊裁剪与平移。
    // 判定只看 collapse：presence 在切播放条状态时会先于 collapse 离开 1，若把它算进来，
    // 导航条会提前切到 else 分支造成一次闪动。presence 的淡出交给外层 AnimatedVisibility。
    // trailingAction 恒为 null（搜索按钮始终是 dock 右缘的独立按钮），导航条宽度全程恒定，
    // miuix 内部的指示器弹簧不会因为宽度变化被反复重启。
    val nativeExpanded = p <= 0.001f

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
        if (nativeExpanded) {
            GlassNavigationBar(
                items = allItems,
                selectedIndex = currentIndex,
                onSelect = onTabSelected,
                backdrop = barBackdrop,
                modifier = if (expandedWidth != null) {
                    Modifier.width(expandedWidth)
                } else {
                    Modifier.fillMaxWidth(widthFraction)
                },
                defaultWindowInsetsPadding = false,
                height = BottomFloatingHeight,
                trailingAction = trailingAction,
            )
        } else {
            // 容器负责连续收缩：clip 出胶囊形状，宽度从展开宽度收到圆形宽度。
            Box(
                modifier = Modifier
                    .then(
                        if (width != null) {
                            Modifier.width(width)
                        } else {
                            Modifier.fillMaxWidth(widthFraction)
                        },
                    )
                    .height(BottomFloatingHeight)
                    .clip(GlassCapsule())
                    .graphicsLayer {
                        val presenceValue = presence.coerceIn(0f, 1f)
                        alpha = presenceValue
                        val s = 0.82f + 0.18f * presenceValue
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin.Center
                    },
            ) {
                // 原生导航条始终保持展开宽度，item 永不被挤压，滑块与切 tab 动画全部走官方实现。
                // 收缩时整体水平平移，让当前 tab 的 slot 中心对齐圆形容器中心，其余 tab 被 clip 裁掉。
                val navShift: Dp = if (!single && width != null && expandedWidth != null) {
                    val slotCenter = NavContentPadding + slotWidth * (currentIndex + 0.5f)
                    // 平移在"切单 item 的临界宽度"之前就走满：否则切换那一帧当前 tab 还留着偏移，
                    // 滑块和图标会跳一下。到点后保持满偏移，剩下的收缩交给单 item 原生居中。
                    val ramp = if (singleWidth > 0.dp && expandedWidth > singleWidth) {
                        ((expandedWidth - width) / (expandedWidth - singleWidth)).coerceIn(0f, 1f)
                    } else {
                        p
                    }
                    (width / 2f - slotCenter) * ramp
                } else {
                    0.dp
                }
                GlassNavigationBar(
                    items = shownItems,
                    selectedIndex = shownIndex,
                    onSelect = { index ->
                        // 收缩态只剩当前 tab，点它就是展开底栏。
                        if (single) onExpandCollapsed() else onTabSelected(index)
                    },
                    backdrop = barBackdrop,
                    modifier = Modifier
                        .then(
                            if (single) {
                                // 单 item 用容器宽度，让 miuix 把图标精确居中在圆形底栏里。
                                Modifier.width(width)
                            } else if (expandedWidth != null) {
                                Modifier.width(expandedWidth)
                            } else {
                                Modifier.fillMaxWidth()
                            },
                        )
                        .offset(x = navShift),
                    defaultWindowInsetsPadding = false,
                    height = BottomFloatingHeight,
                    trailingAction = null,
                )
            }
        }
    }
}
