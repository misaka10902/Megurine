package moe.megurine.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.text.style.TextOverflow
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
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.InsuranceFinance
import top.yukonga.miuix.kmp.icon.symbol.MultiSplitScreen
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BottomNavIconScale = 27f / 25f
private val NavContentPadding = 8.dp
private val NavExpandedIconSize = 27.dp
private val NavIndicatorOverhang = 5.dp
private val NavIndicatorInset = 3.dp
private val NavIconCenterOffset = 6.5.dp
private val NavLabelCenterOffset = 13.5.dp

private data class NavEntry(
    val icon: ImageVector,
    val label: String,
    val contentDescription: String,
)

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

    val entries = remember {
        listOf(
            NavEntry(MiuixIcons.Symbol.Recording.toImageVector().scaledBottomBarIcon(), "探索", "探索"),
            NavEntry(MiuixIcons.Symbol.InsuranceFinance.toImageVector().scaledBottomBarIcon(), "发现", "发现"),
            NavEntry(MiuixIcons.Symbol.MultiSplitScreen.toImageVector().scaledBottomBarIcon(), "曲库", "曲库"),
            NavEntry(MiuixIcons.Symbol.ContactsCircle.toImageVector().scaledBottomBarIcon(), "我的", "我的"),
        )
    }
    val currentIndex = selectedTab.coerceIn(entries.indices)
    val p = collapse.coerceIn(0f, 1f)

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
        if (width == null || expandedWidth == null) {
            // 宽屏没有收缩过程，保持原生导航条原样。
            val visibleItems = if (collapsed) {
                listOf(
                    GlassNavigationItem(
                        icon = entries[currentIndex].icon,
                        label = entries[currentIndex].label,
                        contentDescription = entries[currentIndex].contentDescription,
                    ),
                )
            } else {
                entries.map {
                    GlassNavigationItem(
                        icon = it.icon,
                        label = it.label,
                        contentDescription = it.contentDescription,
                    )
                }
            }
            GlassNavigationBar(
                items = visibleItems,
                selectedIndex = if (collapsed) 0 else currentIndex,
                onSelect = { index -> if (collapsed) onExpandCollapsed() else onTabSelected(index) },
                backdrop = barBackdrop,
                modifier = Modifier.fillMaxWidth(widthFraction),
                defaultWindowInsetsPadding = false,
                height = BottomFloatingHeight,
                trailingAction = trailingAction,
            )
        } else {
            val selectedColor = if (rememberDynamicColorEnabled()) {
                MiuixTheme.colorScheme.primary
            } else {
                MiuixTheme.colorScheme.onBackground
            }
            val unselectedColor = MiuixTheme.colorScheme.onBackground
            val collapsedInteraction = remember { MutableInteractionSource() }
            val indicatorColor = GlassNavigationBarDefaults.indicatorColor()
            val density = LocalDensity.current

            val slotWidth = ((expandedWidth - NavContentPadding * 2) / entries.size).coerceAtLeast(0.dp)
            val slotWidthPx = with(density) { slotWidth.toPx() }
            val padPx = with(density) { NavContentPadding.toPx() }
            val barWidthPx = with(density) { width.toPx() }
            val barCenterPx = barWidthPx / 2f
            val restCenterPx = padPx + slotWidthPx * (currentIndex + 0.5f)

            val settledCenter by animateFloatAsState(
                targetValue = restCenterPx,
                animationSpec = spring(),
                label = "navIndicatorCenter",
            )
            val indicatorCenterPx = settledCenter + (barCenterPx - settledCenter) * p
            val expandedIndicatorWidth = slotWidth + NavIndicatorOverhang * 2
            val collapsedIndicatorWidth = (width - NavIndicatorInset * 2).coerceAtLeast(0.dp)
            val indicatorWidth = expandedIndicatorWidth +
                (collapsedIndicatorWidth - expandedIndicatorWidth) * p
            val indicatorHeight = BottomFloatingHeight - NavIndicatorInset * 2

            Box(
                modifier = Modifier
                    .width(width)
                    .height(BottomFloatingHeight)
                    .graphicsLayer {
                        val presenceValue = presence.coerceIn(0f, 1f)
                        alpha = presenceValue
                        val s = 0.82f + 0.18f * presenceValue
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin.Center
                    },
            ) {
                // 唯一的玻璃底板：宽度连续收缩，模糊层始终只有一层。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .floatingBarShadow()
                        .floatingBarGlass(
                            backdrop = hyperBackdrop,
                            shape = GlassCapsule(),
                            enabled = advancedMaterial,
                        ),
                )

                // 内容层零背景：展开层与收起层只做 alpha 交叉，无位移无缩放。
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
                                alpha = 1f - p,
                                tint = if (index == currentIndex) selectedColor else unselectedColor,
                                onClick = { onTabSelected(index) },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (p > 0.96f) {
                                        Modifier.clickable(
                                            interactionSource = collapsedInteraction,
                                            indication = null,
                                            onClick = onExpandCollapsed,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .semantics {
                                    contentDescription = entries[currentIndex].contentDescription
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = entries[currentIndex].icon,
                                contentDescription = null,
                                tint = selectedColor,
                                modifier = Modifier
                                    .size(NavExpandedIconSize)
                                    .graphicsLayer { alpha = p },
                            )
                        }
                    },
                ) { measurables, constraints ->
                    val height = constraints.maxHeight
                    val indW = indicatorWidth.roundToPx()
                    val indH = indicatorHeight.roundToPx()
                    val indicator = measurables[0].measure(Constraints.fixed(indW, indH))
                    val slots = measurables.drop(1).take(entries.size).map {
                        it.measure(Constraints.fixed(slotWidthPx.roundToInt(), height))
                    }
                    val collapsedSlot = measurables[measurables.lastIndex].measure(
                        Constraints.fixed(constraints.maxWidth, height),
                    )
                    layout(constraints.maxWidth, height) {
                        indicator.place(
                            (indicatorCenterPx - indW / 2f).roundToInt(),
                            (height - indH) / 2,
                        )
                        slots.forEachIndexed { index, placeable ->
                            placeable.place((padPx + slotWidthPx * index).roundToInt(), 0)
                        }
                        collapsedSlot.place(0, 0)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavEntryContent(
    entry: NavEntry,
    alpha: Float,
    tint: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.6f else 1f,
        label = "navEntryPress",
    )
    val itemAlpha = alpha * pressAlpha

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
                    this.alpha = itemAlpha
                    translationY = -NavIconCenterOffset.toPx()
                },
        )
        Text(
            text = entry.label,
            fontSize = 11.sp,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.graphicsLayer {
                this.alpha = itemAlpha
                translationY = NavLabelCenterOffset.toPx()
            },
        )
    }
}
