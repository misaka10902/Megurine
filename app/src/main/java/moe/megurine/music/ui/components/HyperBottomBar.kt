package moe.megurine.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.MultiSplitScreen
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.icon.symbol.XiaomiOneFingerLink
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BottomNavIconScale = 27f / 25f

/** 导航栏左右留白，与 miuix 默认值一致，用于计算收缩平移量。 */
private val NavContentPadding = 8.dp

/** 收缩进度里导航条内容（图标、文字、滑块）淡完的位置。 */
private const val NavContentFadeEnd = 0.5f

/** 收缩进度里纯图标开始淡入的位置，与淡出末端留一点交叠，中间不会出现空帧。 */
private const val CollapsedIconFadeStart = 0.46f

/** 收缩态纯图标的尺寸，比导航条内的 27dp 大一号。 */
private val CollapsedIconSize = 30.dp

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

/**
 * 收缩态（dockslot）里只剩这一枚图标。
 *
 * 左右滑动切 tab 时索引会换，但容器里始终只有一枚图标，直接换图就是硬切。
 * 这里让旧图标先横向压扁到消失，新图标再从一条竖线横向展开出来，
 * 读起来就是"图标被挤出去、又抽回来"的伸缩过渡。
 */
@Composable
private fun CollapsedTabIcon(
    icons: List<ImageVector>,
    index: Int,
    iconAlpha: Float,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableIntStateOf(index) }
    var outgoing by remember { mutableIntStateOf(-1) }
    val stretch = remember { Animatable(1f) }

    LaunchedEffect(index) {
        if (index == shown) return@LaunchedEffect
        val from = shown
        shown = index
        outgoing = from
        stretch.snapTo(0f)
        stretch.animateTo(
            targetValue = 1f,
            // 弹簧角频率 ∝ √stiffness，速度取 0.6 倍 ⇒ stiffness × 0.36（900 → 324）。
            // 阻尼比保持不变，所以慢下来之后还是同一段"压扁—回弹"的曲线，只是更从容。
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = 324f,
                visibilityThreshold = 0.001f,
            ),
        )
        outgoing = -1
    }

    val p = stretch.value.coerceIn(0f, 1f)
    val scale = 0.86f + 0.14f * iconAlpha
    Box(
        modifier = modifier
            .size(CollapsedIconSize)
            .graphicsLayer {
                alpha = iconAlpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin.Center
            },
        contentAlignment = Alignment.Center,
    ) {
        val previous = outgoing
        if (previous >= 0) {
            Icon(
                imageVector = icons[previous],
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 旧图标横向压扁并淡出（压扁只走前 60%，后半段留给新图标展开）。
                        val k = (p / 0.6f).coerceIn(0f, 1f)
                        scaleX = 1f - k
                        scaleY = 1f - 0.12f * k
                        alpha = 1f - k
                        transformOrigin = TransformOrigin.Center
                    },
            )
        }
        Icon(
            imageVector = icons[shown],
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // 新图标从一条竖线横向展开，末尾略微过冲再回落。
                    val grow = (p / 0.7f).coerceIn(0f, 1f)
                    scaleX = 0.06f + 0.94f * grow
                    scaleY = 0.9f + 0.1f * grow
                    alpha = (p * 1.4f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin.Center
                },
        )
    }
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

    // 图标单独留一份：收缩态要拿当前 tab 的图标画一枚纯图标。
    val tabIcons = remember {
        listOf(
            MiuixIcons.Symbol.Recording.toImageVector().scaledBottomBarIcon(),
            MiuixIcons.Symbol.XiaomiOneFingerLink.toImageVector().scaledBottomBarIcon(),
            MiuixIcons.Symbol.MultiSplitScreen.toImageVector().scaledBottomBarIcon(),
            MiuixIcons.Symbol.ContactsCircle.toImageVector().scaledBottomBarIcon(),
        )
    }
    val allItems = remember(tabIcons) {
        listOf(
            GlassNavigationItem(icon = tabIcons[0], label = "首页".unbreakableLabel(), contentDescription = "首页"),
            GlassNavigationItem(icon = tabIcons[1], label = "发现".unbreakableLabel(), contentDescription = "发现"),
            GlassNavigationItem(icon = tabIcons[2], label = "曲库".unbreakableLabel(), contentDescription = "曲库"),
            GlassNavigationItem(icon = tabIcons[3], label = "我的".unbreakableLabel(), contentDescription = "我的"),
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

    // 三个 alpha 都只是 p 的纯函数，没有"展开走另一套"的分支，所以展开就是收缩把 p 倒着走：
    //   contentAlpha 官方导航条（图标/文字/滑块 + 它自己的玻璃底）
    //   shapeAlpha   独立玻璃胶囊（内容层玻璃底淡掉后由它接管）
    //   iconAlpha    收缩态那枚纯图标
    val contentAlpha = (1f - p / NavContentFadeEnd).coerceIn(0f, 1f)
    val shapeAlpha = (p / NavContentFadeEnd).coerceIn(0f, 1f)
    val iconAlpha = ((p - CollapsedIconFadeStart) / (1f - CollapsedIconFadeStart)).coerceIn(0f, 1f)
    // 只有收缩过程才需要窗口裁剪、离场淡出和额外投影；p = 0 时全部退回中性值，
    // 渲染结果等价于"完全交给官方导航条"，所以不需要再给展开态单独一条分支。
    // 以前正是那条分支：p 跨过阈值时 GlassNavigationBar 换了个调用点重新挂载，
    // 内部的指示器 Animatable 被重置、玻璃重新采样，展开末段必然多出一次闪动。
    val collapsing = p > 0.001f
    // 当前 tab 的 slot 中心对齐窗口中心：内容是从两侧滑出去，而不是在半路被窗口边缘切一刀。
    val navShift: Dp = if (width != null && expandedWidth != null && expandedWidth > 0.dp) {
        val slotCenter = NavContentPadding + slotWidth * (currentIndex + 0.5f)
        (width / 2f - slotCenter) * p
    } else {
        0.dp
    }
    // 投影只在独立形状层接手之后才需要，否则会和导航条自带的投影叠成两层。
    val collapseShadow = if (shapeAlpha > 0.002f) Modifier.floatingBarShadow() else Modifier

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
        // 整条导航条只挂载一次：收缩态与展开态是同一棵树，只是 p 的方向不同。
            // 容器只负责尺寸和离场淡出。背景形状由独立的一层玻璃提供：导航条里的玻璃底
            // 是 GlassNavigationBar 自己画的，内容一淡它就跟着没了，收缩态会变成"图标飘在壁纸上"。
            // 这里用和 GlassNavigationBarDefaults 同一套 material/stroke 画一颗胶囊，
            // 形状、描边、投影与展开态完全一致，视觉上是同一个控件在收窄，而不是换了一个控件。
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
                    .graphicsLayer {
                        if (collapsing) {
                            val presenceValue = presence.coerceIn(0f, 1f)
                            alpha = presenceValue
                            val s = 0.82f + 0.18f * presenceValue
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin.Center
                        }
                    }
                    .then(collapseShadow),
            ) {
                // 形状层：透明度与内容层严格互补（相加恒为 1）。收缩前半段由官方导航条自己的
                // 玻璃底提供形状，后半段由这一层接管，交接处总不透明度都在 0.75 以上，
                // 既不会出现两层玻璃叠到发白，也不会出现中间某一帧底变透明。
                // 展开到底时 shapeAlpha 归 0，这一层根本不组合。
                if (shapeAlpha > 0.002f) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = shapeAlpha }
                            .floatingBarGlass(
                                backdrop = barBackdrop,
                                shape = GlassCapsule(),
                                enabled = advancedMaterial,
                            )
                            .clip(GlassCapsule()),
                    )
                }
                // 内容层：窗口裁剪只在收缩时启用（p = 0 时导航条宽度正好等于容器，不需要裁，
                // 裁了反而会把官方投影切掉）。始终是同一个 GlassNavigationBar 调用点，
                // 随 p 变化只有 alpha / offset，不会重新挂载。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(if (collapsing) Modifier.clip(GlassCapsule()) else Modifier),
                ) {
                    if (contentAlpha > 0.002f) {
                        GlassNavigationBar(
                            items = allItems,
                            selectedIndex = currentIndex,
                            onSelect = onTabSelected,
                            backdrop = barBackdrop,
                            modifier = Modifier
                                .then(
                                    if (expandedWidth != null) {
                                        Modifier.width(expandedWidth)
                                    } else {
                                        Modifier.fillMaxWidth()
                                    },
                                )
                                .offset(x = navShift)
                                .graphicsLayer { alpha = contentAlpha },
                            defaultWindowInsetsPadding = false,
                            height = BottomFloatingHeight,
                            trailingAction = trailingAction,
                        )
                    }

                    // 内容淡完后，容器里只剩当前 tab 这一枚纯图标：无滑块、无文字，居中并略放大。
                    if (iconAlpha > 0.002f) {
                        CollapsedTabIcon(
                            icons = tabIcons,
                            index = currentIndex,
                            iconAlpha = iconAlpha,
                            tint = MiuixTheme.colorScheme.onSurfaceContainer,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    // 内容退场后整块胶囊都可以点：点它就展开底栏（原先由收缩态导航条的 onSelect 承担）。
                    if (contentAlpha <= 0.002f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onExpandCollapsed,
                                ),
                        )
                    }
                }
            }
    }
}
