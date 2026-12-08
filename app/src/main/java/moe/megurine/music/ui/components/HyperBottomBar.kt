package moe.megurine.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import moe.megurine.music.ui.GlassCapsule
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.theme.rememberDynamicColorEnabled
import moe.megurine.music.ui.utils.BottomDockInset
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.InsuranceFinance
import top.yukonga.miuix.kmp.icon.symbol.MultiSplitScreen
import top.yukonga.miuix.kmp.icon.symbol.Recording
import androidx.compose.ui.graphics.LayerOutsets
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BottomNavIconScale = 27f / 25f

/** 底栏内容与胶囊边缘的水平留白，与 miuix 导航栏默认值一致。 */
private val NavContentPadding = 8.dp

/** 收起后图标放大到原“图标 + 文字”所占的高度。 */
private val NavExpandedIconSize = 27.dp

private val NavIndicatorOverhang = 5.dp

private val NavIndicatorInset = 3.dp

/** 图标静止时中心相对胶囊中线的偏移（图标在上、文字在下）。 */
private val NavIconCenterOffset = 6.5.dp

/** 文字静止时中心相对胶囊中线的偏移。 */
private val NavLabelCenterOffset = 13.5.dp

/** 收起过程中文字额外向下移动的距离。 */
private val NavLabelDrop = 8.dp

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

private data class NavEntry(
    val icon: ImageVector,
    val label: String,
    val contentDescription: String,
)

@Composable
internal fun HyperBottomBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onExpandCollapsed: () -> Unit = {},
    hyperBackdrop: Backdrop? = null,
    widthFraction: Float = BottomFloatingWidthFraction,

    width: Dp? = null,
    expandedWidth: Dp? = null,
    offsetX: Dp = 0.dp,
    offsetY: () -> Float = { 0f },
    collapse: Float = 0f,
    presence: Float = 1f,
) {
    if (hyperBackdrop == null) return

    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val barBackdrop = if (advancedMaterial) hyperBackdrop else null
    val density = LocalDensity.current
    // miuix 的弹窗阴影外扩量在库内为 internal，这里按浮动阴影同样的量手动外扩。
    val shadowOutsets = remember { LayerOutsets(24.dp, 24.dp, 24.dp, 24.dp) }

    val entries = remember {
        listOf(
            NavEntry(MiuixIcons.Symbol.Recording.toImageVector(), "探索", "探索"),
            NavEntry(MiuixIcons.Symbol.InsuranceFinance.toImageVector(), "发现", "发现"),
            NavEntry(MiuixIcons.Symbol.MultiSplitScreen.toImageVector(), "曲库", "曲库"),
            NavEntry(MiuixIcons.Symbol.ContactsCircle.toImageVector(), "我的", "我的"),
        )
    }
    val mentionedItems = remember {
        entries.map {
            GlassNavigationItem(
                icon = it.icon.scaledBottomBarIcon(),
                label = it.label.unbreakableLabel(),
                contentDescription = it.contentDescription,
            )
        }
    }
    val currentIndex = selectedTab.coerceIn(entries.indices)
    val collapsing = width != null && expandedWidth != null && collapse > 0f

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
        Box(
            modifier = (if (width != null) Modifier.width(width) else Modifier.fillMaxWidth(widthFraction))
                .height(BottomFloatingHeight)
                .graphicsLayer {
                    // 与搜索按钮同一套离场动画：原地缩放 + 淡出，保持在同一行里缩没。
                    val p = presence.coerceIn(0f, 1f)
                    alpha = p
                    val s = 0.82f + 0.18f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin.Center
                    // 半透明时会离屏合成，外扩一层避免把胶囊阴影裁成直角。
                    outsets = shadowOutsets
                },
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .floatingBarGlass(barBackdrop, GlassCapsule(), advancedMaterial, GlassShadows.Float),
            )
            if (collapsing) {
                CollapsedNavContent(
                    entries = entries,
                    selected = currentIndex,
                    expandedWidth = expandedWidth,
                    barWidth = width,
                    collapse = collapse,
                    onSelect = { index ->
                        if (collapse > 0.5f) onExpandCollapsed() else onTabSelected(index)
                    },
                )
            } else {
                // 展开态沿用 miuix 导航栏，保证静止时外观与原来完全一致。
                GlassNavigationBar(
                    items = mentionedItems,
                    selectedIndex = currentIndex,
                    onSelect = onTabSelected,
                    backdrop = barBackdrop,
                    modifier = Modifier.fillMaxSize(),
                    defaultWindowInsetsPadding = false,
                    height = BottomFloatingHeight,
                )
            }
        }
    }
}

/**
 * 收缩中的导航栏内容：文字向下淡出、当前图标放大占满“图标 + 文字”的位置，
 * 其余图标向当前图标平移并淡出；展开过程完全反向。
 *
 * 胶囊底板仍由 [floatingBarGlass] 绘制（与 miuix 导航栏同一套材质），这里只负责内容。
 */
@Composable
private fun CollapsedNavContent(
    entries: List<NavEntry>,
    selected: Int,
    expandedWidth: Dp,
    barWidth: Dp,
    collapse: Float,
    onSelect: (Int) -> Unit,
) {
    val p = collapse.coerceIn(0f, 1f)
    val density = LocalDensity.current
    val selectedColor = if (rememberDynamicColorEnabled()) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onBackground
    }
    val unselectedColor = MiuixTheme.colorScheme.onBackground
    val indicatorColor = GlassNavigationBarDefaults.indicatorColor()

    val slotWidth = ((expandedWidth - NavContentPadding * 2) / entries.size).coerceAtLeast(0.dp)
    val slotWidthPx = with(density) { slotWidth.toPx() }
    val padPx = with(density) { NavContentPadding.toPx() }
    val barCenterPx = with(density) { barWidth.toPx() } / 2f
    val slotCenterPx = padPx + slotWidthPx * (selected + 0.5f)

    // 切 tab 时指示器用 miuix 原生的弹簧；收缩则由 p 直接驱动，跟手不拖尾。
    val indicatorSpec = remember { GlassMotion.navIndicator<Float>() }
    val settledCenter by animateFloatAsState(
        targetValue = slotCenterPx,
        animationSpec = indicatorSpec,
        label = "navIndicatorCenter",
    )
    val indicatorCenterPx = settledCenter + (barCenterPx - settledCenter) * p

    val indicatorWidth = slotWidth + NavIndicatorOverhang * 2
    val indicatorHeight = BottomFloatingHeight - NavIndicatorInset * 2
    val iconScaleTarget = (BottomFloatingHeight - 12.dp) / NavExpandedIconSize

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .clip(GlassCapsule()),
        content = {
            Box(
                modifier = Modifier
                    .width(indicatorWidth)
                    .height(indicatorHeight)
                    .background(indicatorColor, RoundedCornerShape(percent = 50)),
            )
            entries.forEachIndexed { index, entry ->
                NavEntryContent(
                    entry = entry,
                    selected = index == selected,
                    collapse = p,
                    iconScaleTarget = iconScaleTarget,
                    tint = if (index == selected) selectedColor else unselectedColor,
                    onClick = { onSelect(index) },
                )
            }
        },
    ) { measurables, constraints ->
        val height = constraints.maxHeight
        val indW = indicatorWidth.roundToPx()
        val indH = indicatorHeight.roundToPx()
        val indicator = measurables.first().measure(Constraints.fixed(indW, indH))
        val slots = measurables.drop(1).map {
            it.measure(Constraints.fixed(slotWidthPx.roundToInt(), height))
        }
        layout(constraints.maxWidth, height) {
            indicator.place((indicatorCenterPx - indW / 2f).roundToInt(), (height - indH) / 2)
            slots.forEachIndexed { index, placeable ->
                val rest = padPx + slotWidthPx * (index + 0.5f)
                val center = rest + (constraints.maxWidth / 2f - rest) * p
                placeable.place((center - slotWidthPx / 2f).roundToInt(), 0)
            }
        }
    }
}

@Composable
private fun NavEntryContent(
    entry: NavEntry,
    selected: Boolean,
    collapse: Float,
    iconScaleTarget: Float,
    tint: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.6f else 1f,
        label = "navEntryPress",
    )
    val p = collapse
    val itemAlpha = (if (selected) 1f else 1f - p).coerceIn(0f, 1f) * pressAlpha
    val iconScale = if (selected) 1f + (iconScaleTarget - 1f) * p else 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = entry.contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(NavExpandedIconSize)
                .graphicsLayer {
                    alpha = itemAlpha
                    // 图标静止在文字上方；收起时文字淡出，图标回到胶囊中线并放大。
                    translationY = -NavIconCenterOffset.toPx() * (1f - p)
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Text(
            text = entry.label,
            fontSize = 11.sp,
            color = tint,
            maxLines = 1,
            modifier = Modifier.graphicsLayer {
                alpha = (1f - p) * pressAlpha
                translationY = (NavLabelCenterOffset + NavLabelDrop * p).toPx()
            },
        )
    }
}
