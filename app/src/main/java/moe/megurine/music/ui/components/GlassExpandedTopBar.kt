package moe.megurine.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 玻璃控件左右内缩，与 Melox 的 GlassTopAppBarDefaults.HorizontalPadding 一致。 */
private val ExpandedBarHorizontalPadding = 12.dp

/** 收起 / 展开过程中标题与头部内容的最大模糊半径。 */
private val ExpandedTitleBlurRadius = 8.dp

/** 标题行与展开内容之间的空隙。 */
private val ExpandedContentGap = 6.dp

/**
 * 折叠进度到什么程度时小标题才算「已就位」。Melox 用 3 倍关系：折叠到 1/3 时标题完全出现，
 * 头部内容也正好在这段里淡完、模糊完。
 */
private const val TitleFadeFactor = 3f

/**
 * 小型顶栏 + 可折叠的自定义展开内容（Melox `GlassCompactTopAppBar` 的移植）。
 *
 * 结构从上到下：状态栏留白 → 返回/动作行（标题在这一行居中）→ 展开内容 → 底部内容（Tab）。
 * 展开内容的高度完全由 [ScrollBehavior.state] 的 `heightOffset` 决定：
 *
 * - 第一次测量时把 `heightOffsetLimit` 设成 `-内容高度`，之后滚动由 miuix 的 nestedScroll
 *   连接直接消费成这个偏移（先折叠头部，折叠完再滚列表），和系统大标题栏是同一套机制；
 * - 收起的头部不是整块位移，而是**从顶上被裁掉**：外层按 `高度 + offset` 收窄并让内容贴底，
 *   于是头像先走、下面的统计行贴着 Tab 消失，过渡期间再叠加上移模糊与淡出。
 *
 * 这一整套不依赖库里的 TopAppBar：库内实现会在自己测量时改写 `heightOffsetLimit`
 * （`largeTitle` 为空也会写），和这里的折叠距离打架，滚动会先被吃掉一截却什么都不动。
 */
@Composable
fun GlassExpandedTopBar(
    title: String,
    scrollBehavior: ScrollBehavior,
    expandedContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
) {
    val state = scrollBehavior.state
    val density = LocalDensity.current
    val blurRadius = with(density) { ExpandedTitleBlurRadius.toPx() }
    // 与测量里的 contentTop 同值（收起后的标题行 + 间隙），也就是展开内容槽位到整条顶栏顶边的距离。
    val clipTop = with(density) { (TopAppBarDefaults.CollapsedHeight + ExpandedContentGap).toPx() }

    // 折叠到 1/3 时小标题出现；反过来要先回到 1/3 以上才收起，避免临界点抖动。
    val titleVisible by remember(state) {
        derivedStateOf { state.collapsedFraction * TitleFadeFactor >= 1f }
    }
    val titleAlpha = remember { Animatable(if (titleVisible) 1f else 0f) }
    val titleRise = remember { Animatable(if (titleVisible) 0f else 20f) }
    LaunchedEffect(titleVisible) {
        val spec = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
        launch { titleAlpha.animateTo(if (titleVisible) 1f else 0f, spec) }
        launch { titleRise.animateTo(if (titleVisible) 0f else 20f, spec) }
    }

    // 标题在两侧控件之间居中；宽度不够时退回起始对齐。居中的插值本身也要平滑，
    // 否则窗口尺寸变化的一瞬间标题会横向跳一下。
    var canCenterTitle by remember { mutableStateOf<Boolean?>(null) }
    val centeredFraction by animateFloatAsState(
        targetValue = if (canCenterTitle == false) 0f else 1f,
        animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow),
        label = "expandedBarTitleCenter",
    )

    Layout(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                    .only(WindowInsetsSides.Horizontal),
            )
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
        content = {
            Box(Modifier.padding(start = ExpandedBarHorizontalPadding)) { navigationIcon() }
            Row(
                modifier = Modifier.padding(end = ExpandedBarHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
            Text(
                text = title,
                modifier = Modifier.graphicsLayer {
                    val alpha = titleAlpha.value
                    this.alpha = alpha
                    translationY = titleRise.value
                    val radius = blurRadius * 0.5f * (1f - alpha).coerceIn(0f, 1f)
                    renderEffect = if (radius > 0.1f) {
                        BlurEffect(radius, radius, TileMode.Decal)
                    } else {
                        null
                    }
                },
                color = MiuixTheme.colorScheme.onSurface,
                // 与库内小顶栏（专辑页收起态）完全一致：title3 字号 + Medium，
                // 早先用的是 title4，收起后的标题明显小一号。
                fontSize = MiuixTheme.textStyles.title3.fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box { bottomContent() }
            CollapsingExpandedContent(
                scrollBehavior = scrollBehavior,
                blurRadius = blurRadius,
                clipTop = clipTop,
                content = expandedContent,
            )
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leading = measurables[0].measure(loose)
        val trailing = measurables[1].measure(loose)

        val spacing = TopAppBarDefaults.TitleControlSpacing.roundToPx()
        val titlePadding = TopAppBarDefaults.TitlePadding.roundToPx()
        val start = leading.width + if (leading.width > 0) spacing else titlePadding
        val end = constraints.maxWidth - trailing.width -
            if (trailing.width > 0) spacing else titlePadding
        val titleMaxWidth = (end - start).coerceAtLeast(0)

        val heading = measurables[2].measure(loose.copy(maxWidth = titleMaxWidth))
        val bottom = measurables[3].measure(loose)
        val expanded = measurables[4].measure(loose)

        val collapsedHeight = TopAppBarDefaults.CollapsedHeight.roundToPx()
        val center = collapsedHeight / 2
        val contentTop = collapsedHeight + ExpandedContentGap.roundToPx()
        val centeredStart = (constraints.maxWidth - heading.width) / 2
        canCenterTitle = centeredStart >= start && centeredStart + heading.width <= end

        layout(constraints.maxWidth, contentTop + expanded.height + bottom.height) {
            // 展开内容在标题行之下、Tab 之上；负 zIndex 让它在折叠时从控件下面穿过去。
            expanded.placeRelative(0, contentTop, zIndex = -1f)
            leading.placeRelative(0, center - leading.height / 2)
            trailing.placeRelative(constraints.maxWidth - trailing.width, center - trailing.height / 2)
            if (titleMaxWidth > 0) {
                val centeredX = (constraints.maxWidth - heading.width) / 2
                val x = (start + (centeredX - start) * centeredFraction)
                    .toInt()
                    .coerceIn(start, (end - heading.width).coerceAtLeast(start))
                heading.placeRelative(x, center - heading.height / 2)
            }
            bottom.placeRelative(0, contentTop + expanded.height)
        }
    }
}

/**
 * 展开内容本体：高度跟着 `heightOffset` 收窄、内容贴底（于是顶部被裁掉），
 * 同时按折叠进度淡出并加模糊。高度为 0 时不占位，Tab 会顺势贴到标题行下方。
 *
 * 裁剪边界取**整条顶栏的顶边**（`-clipTop`），不是这一格的顶边。折叠时头部是整体
 * 往上走、从顶栏顶端滑出去的，Melox 的 `clipRect(top = -compactHeaderHeight)` 就是这个意思。
 * 若直接用 `clipToBounds`（边界在本格顶边），内容刚上移一点，顶部就被齐平切断，
 * 头像露出平直的切口——叠上模糊后尤其明显，看着像「信息顶部被剪切」。
 */
@Composable
private fun CollapsingExpandedContent(
    scrollBehavior: ScrollBehavior,
    blurRadius: Float,
    clipTop: Float,
    content: @Composable () -> Unit,
) {
    val state = scrollBehavior.state
    Box(
        modifier = Modifier
            .drawWithContent {
                clipRect(top = -clipTop) { this@drawWithContent.drawContent() }
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val offset = state.heightOffset
                val height = (placeable.height + offset).toInt().coerceIn(0, placeable.height)
                layout(placeable.width, height) {
                    if (height > 0) placeable.placeRelative(0, height - placeable.height)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .onSizeChanged { size ->
                    if (size.height <= 0) return@onSizeChanged
                    val limit = -size.height.toFloat()
                    if (state.heightOffsetLimit != limit) {
                        // 保持当前折叠比例，尺寸变化（换歌手、横竖屏）时不会突然弹回或全折叠。
                        val fraction = state.collapsedFraction.coerceIn(0f, 1f)
                        state.heightOffsetLimit = limit
                        state.heightOffset = limit * fraction
                    }
                }
                .graphicsLayer {
                    val fade = (state.collapsedFraction * TitleFadeFactor).coerceIn(0f, 1f)
                    alpha = 1f - fade
                    val radius = blurRadius * fade
                    renderEffect = if (radius > 0.1f) {
                        BlurEffect(radius, radius, TileMode.Decal)
                    } else {
                        null
                    }
                },
        ) {
            content()
        }
    }
}
