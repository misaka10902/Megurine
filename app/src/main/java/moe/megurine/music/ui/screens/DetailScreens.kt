package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.widget.Toast
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.takeOrElse
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.music.LocalLibrary
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.PlaylistCoverStore
import moe.megurine.music.music.Song
import moe.megurine.music.music.WallpaperManager
import moe.megurine.music.music.WallpaperBackground
import moe.megurine.music.music.LocalFixedWallpaperBackdrop
import moe.megurine.music.music.LocalIsWideScreen
import moe.megurine.music.music.LocalRailContentInset
import moe.megurine.music.music.LocalRailObstructionStart
import moe.megurine.music.music.fixedWallpaperRegion
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.components.GlassTopBarBandDefaults
import moe.megurine.music.ui.components.GlassTopBarBandHost
import moe.megurine.music.ui.components.TopBarSlotGlassButton
import moe.megurine.music.ui.components.TopBarSlotSwap
import moe.megurine.music.ui.components.TopBarIcon
import moe.megurine.music.ui.components.toTopBarVector
import moe.megurine.music.ui.components.rememberGlassTopBarBandStrength
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.components.GlassMenuEntry
import moe.megurine.music.ui.components.GlassMenuOption
import moe.megurine.music.ui.components.GlassMenuPopup
import moe.megurine.music.ui.components.GlassMenuSection
import moe.megurine.music.ui.components.GlassMenuSectionsPopup
import moe.megurine.music.ui.effects.miuix.LocalActiveBackdrop
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.RefreshIndicator
import moe.megurine.music.ui.components.ReorderGeom
import moe.megurine.music.ui.components.SelectionAction
import moe.megurine.music.ui.components.SelectionBarState
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.components.DragReorderState
import moe.megurine.music.ui.components.dragReorderItem
import moe.megurine.music.ui.components.dragReorderSurface
import moe.megurine.music.ui.components.rememberDragReorderState
import moe.megurine.music.ui.components.rememberPlaylistCoverPick
import top.yukonga.miuix.kmp.utils.overScrollVertical
import moe.megurine.music.ui.utils.LibrarySortKey
import moe.megurine.music.ui.utils.songColumns
import moe.megurine.music.ui.utils.sortedForLibrary
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Cutout
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.FolderFill
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music2
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import moe.megurine.music.ui.player.BottomBarAreaHeight
import moe.megurine.music.ui.effects.contentFade
import moe.megurine.music.ui.effects.rememberContentFade

/**
 * 二级页统一的底部让位。
 *
 * 播放条位置：底部 padding 为 [BottomBarAreaHeight] + [MiniPlayerToNavBarSpacing]，同时
 * `miniPlayerShift` 又把它下移了 [MiniPlayerHeight] + [MiniPlayerToNavBarSpacing]，
 * 净结果就是播放条顶边距屏幕底恰好等于 [BottomBarAreaHeight]。
 * 播放条位置由这两处决定，**不要用改 [BottomBarAreaHeight] 的方式给内容腾地方**，
 * 那会连带把播放条本身顶上去。想加大二级页滑到底时的留白，只加 [SecondaryBottomGap]。
 *
 * 播放条在二级页恒渲染（MainActivity 的 `AnimatedVisibility(visible = !selectionActive && …)`），
 * 未播放歌曲时只是显示空态占位、高度不变，所以这里不能按「有没有歌」判定，
 * 否则无歌时内容会突然掉到底、被播放条压住。
 */
private val SecondaryBottomGap = 20.dp

internal fun secondaryBottomInset(): Dp = BottomBarAreaHeight + SecondaryBottomGap

/**
 * 当前顶栏 TabRow 的折叠进度（0 展开 / 1 折叠）。bottomContent 里的 TabRow
 * 用它把上下留白从 12/24dp 收敛到 6/12dp，与首页趋势页同一套手感。
 */
val LocalTabRowCollapse = staticCompositionLocalOf { 0f }

internal class PullRefreshSpec(
    val isRefreshing: Boolean,
    val onRefresh: () -> Unit,
    val texts: List<String> = listOf("下拉刷新", "松手刷新", "正在刷新", "刷新成功"),
    
    val topInset: Dp = 0.dp,
)

private fun DragReorderState.placementSpec() =
    if (isDragging || settling || suppressPlacement) {
        null
    } else {
        spring<IntOffset>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
    }

private inline fun interpolateOverPages(
    pagerState: PagerState,
    lastIndex: Int,
    valueAt: (Int) -> Float,
): Float {
    if (lastIndex <= 0) return valueAt(0)
    val p = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, lastIndex.toFloat())
    val lo = floor(p).toInt().coerceIn(0, lastIndex)
    val hi = (lo + 1).coerceAtMost(lastIndex)
    val t = (p - lo).coerceIn(0f, 1f)
    val start = valueAt(lo)
    return if (t <= 0f) start else start + (valueAt(hi) - start) * t
}

@Composable
internal fun DetailPage(
    title: String,
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    header: @Composable () -> Unit,
    background: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    compactTitle: Boolean = false,

    autoHideTitle: Boolean = false,
    autoHideTitleInWideScreen: Boolean = false,
    subtitle: String? = null,
    listState: LazyListState = rememberLazyListState(),

    pagerState: PagerState? = null,
    pagerStates: List<LazyListState> = emptyList(),
    pagerList: (LazyListScope.(Int) -> Unit)? = null,
    
    pagerPageOverlay: (@Composable (Int) -> Unit)? = null,

    hideWallpaper: Boolean = false,
    activeBackdrop: LayerBackdrop? = null,

    listModifier: Modifier = Modifier,
    endAction: (@Composable () -> Unit)? = null,
    /** 多选态下的右侧动作；与 [endAction] 一起交给同一套槽位动画做交叉缩放。 */
    endActionSelecting: (@Composable () -> Unit)? = null,
    endActionWidth: Dp = 44.dp,
    multiSelect: Boolean = false,

    selectionCount: Int = 0,
    onExitMultiSelect: (() -> Unit)? = null,
    
    topBarBottomContent: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    pullRefresh: PullRefreshSpec? = null,
    
    
    
    glassTabBar: Boolean = false,
    /** 通用内容槽：与列表互斥，供歌单/设置首页等自带滚动容器的页面复用同一二级页框架。 */
    body: (@Composable (topInset: Dp, scrollBehavior: ScrollBehavior) -> Unit)? = null,
    list: LazyListScope.() -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val scrollBehavior = MiuixScrollBehavior()
    val density = LocalDensity.current


    val isWideScreen = LocalIsWideScreen.current
    val railObstructionStart = LocalRailObstructionStart.current()
    val fixedWallpaperBackdrop = LocalFixedWallpaperBackdrop.current

    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val cutoutStart = cutoutPadding.calculateStartPadding(LayoutDirection.Ltr)
    val cutoutEnd = cutoutPadding.calculateEndPadding(LayoutDirection.Ltr)

    val contentStartInset = LocalRailContentInset.current() + cutoutStart

    val wallpaperBackdrop = rememberLayerBackdrop()

    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerHeightDp = with(density) { headerHeightPx.toDp() }

    val pagerHeaderScroll = remember(pagerState, pagerStates) {
        if (pagerState == null || pagerStates.isEmpty()) {
            null
        } else {
            derivedStateOf {
                val height = headerHeightPx.toFloat()
                interpolateOverPages(pagerState, pagerStates.lastIndex) { index ->
                    val state = pagerStates.getOrNull(index) ?: return@interpolateOverPages 0f
                    val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
                    val raw = if (first == null || first.index > 0) {
                        height
                    } else {
                        -first.offset.toFloat()
                    }
                    raw.coerceIn(0f, height)
                }
            }
        }
    }

    /**
     * Visibility of the selection title ("已选择 N 项").
     *
     * Entering multi-select used to force [collapsedTitleAlpha] to 1 on the same frame the flag
     * flipped, while the title text only swapped a frame later — that frame drew the page title at
     * full alpha even though the bar was not collapsed (so it was invisible a frame before), which
     * read as the top bar title jittering. The selection title now fades in from zero instead, so a
     * long press while the bar is expanded simply brings it up gradually.
     */
    val selectionTitleAlpha = remember { Animatable(0f) }

    val collapsedTitleAlpha = remember(listState, autoHideTitle, multiSelect, pagerState, pagerStates, pagerHeaderScroll) {
        derivedStateOf {
            val total = headerHeightPx.coerceAtLeast(1).toFloat()
            fun progressOf(state: LazyListState?): Float {
                if (state == null) return 0f
                val scrolled = if (state.firstVisibleItemIndex > 0) {
                    total
                } else {
                    state.firstVisibleItemScrollOffset.toFloat()
                }
                return (scrolled / (total * 0.7f)).coerceIn(0f, 1f)
            }
            when {
                !autoHideTitle -> 1f
                multiSelect || selectionTitleAlpha.value > 0f -> selectionTitleAlpha.value
                pagerHeaderScroll != null ->
                    (pagerHeaderScroll.value / (total * 0.8f)).coerceIn(0f, 1f)
                else -> progressOf(listState)
            }
        }
    }

    val pagerHeaderAlpha = remember(pagerHeaderScroll) {
        if (pagerHeaderScroll == null) {
            null
        } else {
            derivedStateOf {
                val total = headerHeightPx.coerceAtLeast(1).toFloat()
                val t = (pagerHeaderScroll.value / total - 0.62f) / 0.24f
                (1f - t).coerceIn(0f, 1f)
            }
        }
    }

    
    
    val pageScrolled by remember(pagerState, pagerStates, listState) {
        derivedStateOf {
            val state = pagerStates.getOrNull(pagerState?.currentPage ?: 0) ?: listState
            state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0
        }
    }

    val barTitle = when {
        !multiSelect -> title
        selectionCount > 0 -> "已选择 $selectionCount 项"
        else -> "请选择项目"
    }
    var shownTitle by remember { mutableStateOf(barTitle) }
    val titleSwap = remember { Animatable(1f) }
    var prevSelecting by remember { mutableStateOf(multiSelect) }
    LaunchedEffect(barTitle, multiSelect) {
        val selectionChanged = multiSelect != prevSelecting
        prevSelecting = multiSelect
        if (shownTitle == barTitle && !selectionChanged) return@LaunchedEffect
        if (selectionChanged && multiSelect) {
            // Fade the selection title up from nothing. Nothing is swapped while it is invisible,
            // so the page title can never be drawn at full alpha for a frame before the swap.
            selectionTitleAlpha.snapTo(0f)
            titleSwap.snapTo(1f)
            shownTitle = barTitle
            selectionTitleAlpha.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
        } else if (selectionChanged) {
            // Fade the selection title out before swapping. `glassTabBar` 的标题常驻显示，
            // 也必须走淡出，否则退出编辑时标题会瞬间消失再出现。
            val titleVisible = collapsedTitleAlpha.value > 0f || glassTabBar
            if (titleVisible) {
                titleSwap.animateTo(0f, tween(120, easing = FastOutSlowInEasing))
            }
            selectionTitleAlpha.snapTo(0f)
            // Snap the swap at zero alpha, then bring the page title back only if the bar is
            // actually visible (otherwise it stays hidden, as it was before the selection).
            shownTitle = barTitle
            if (titleVisible) {
                titleSwap.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
            } else {
                titleSwap.snapTo(1f)
            }
        } else {
            shownTitle = barTitle
        }
    }

    val navIcon: @Composable () -> Unit = {
        // 整颗圆钮参与切换：返回钮淡出缩没，关闭钮从 0.80 弹回原尺寸。
        // 之前给按钮加 fadeIn/fadeOut 会把玻璃阴影裁成方影，现在淡出交给
        // surfaceAlpha（见 TopBarSlotSwap）。
        TopBarSlotSwap(
            selecting = multiSelect,
            align = Alignment.CenterStart,
            normal = {
                TopBarSlotGlassButton(onClick = onBack) {
                    TopBarIcon(
                        symbol = MiuixIcons.Symbol.ChevronBackward,
                        contentDescription = "返回",
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            },
            selectingContent = {
                TopBarSlotGlassButton(onClick = { (onExitMultiSelect ?: onBack)() }) {
                    TopBarIcon(
                        symbol = MiuixIcons.Symbol.Close1,
                        contentDescription = "退出多选",
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            },
        )
    }
    val barActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        // 右侧动作和左侧返回钮用同一套槽位动画：整颗圆钮淡出缩没、再从很小长回来。
        // 之前这里用 AnimatedContent + scaleIn/scaleOut，淡入淡出走的是 alpha 离屏层，
        // 玻璃阴影被按 bounds 裁掉，长按进入多选的一瞬间会露出方角，和左边的手感也对不上。
        if (endAction != null || endActionSelecting != null) {
            TopBarSlotSwap(
                selecting = multiSelect,
                align = Alignment.CenterEnd,
                normal = {
                    Box(
                        modifier = Modifier.width(endActionWidth),
                        contentAlignment = Alignment.Center,
                    ) { endAction?.invoke() }
                },
                selectingContent = {
                    Box(
                        modifier = Modifier.width(endActionWidth),
                        contentAlignment = Alignment.Center,
                    ) { endActionSelecting?.invoke() }
                },
            )
        }
    }

    // 与首页趋势页一致：大标题与 bottomContent 共用同一 heightOffset，
    // 折叠态必须靠 TabRow 自身的留白收紧，才不会把折叠后的顶栏撑得过高。
    val tabRowCollapse = remember(scrollBehavior, isWideScreen) {
        derivedStateOf {
            val state = scrollBehavior.state
            if (isWideScreen || state.heightOffsetLimit == 0f) {
                0f
            } else {
                state.collapsedFraction.coerceIn(0f, 1f)
            }
        }
    }

    Scaffold(

        modifier = modifier.fillMaxSize(),
        containerColor = if (WallpaperManager.state.collectAsState().value.hasImage) {
            Color.Transparent
        } else {
            MiuixTheme.colorScheme.surface
        },
        topBar = {
            val tabCollapsed = if (glassTabBar) tabRowCollapse.value else 0f
            val tabTopPadding = 12.dp * (1f - tabCollapsed) + 6.dp * tabCollapsed
            val tabBottomPadding = 24.dp * (1f - tabCollapsed) + 12.dp * tabCollapsed
            val bandStrength = rememberGlassTopBarBandStrength(
                scrollBehavior = scrollBehavior,
                expandable = !compactTitle && !isWideScreen,
                isContentScrolled = pageScrolled,
            )
            GlassTopBarBandHost(
                backdrop = backdrop,
                advanced = advancedMaterial,
                strength = bandStrength,
                bottomContentHeight = if (glassTabBar) {
                    GlassTabRowDefaults.Height + tabTopPadding + tabBottomPadding
                } else {
                    null
                },
            ) {
                CompositionLocalProvider(LocalTabRowCollapse provides tabCollapsed) {
            if (glassTabBar) {
                
                
                
                
                GlassTopAppBar(
                    title = shownTitle,
                    largeTitle = shownTitle,
                    contentModifier = Modifier.padding(start = LocalRailContentInset.current()),
                    subtitle = "",
                    // 与首页趋势页一致：TabRow 作为 bottomContent 时同样允许大标题折叠。
                    expandable = !compactTitle && !isWideScreen,
                    isContentScrolled = pageScrolled,
                    backdrop = backdrop,
                    progressiveBlur = false,
                    bandBrush = GlassTopBarBandDefaults.TransparentBrush,
                    bandOverhang = 0.dp,
                    scrollBehavior = scrollBehavior,
                    titleAlpha = {
                        titleSwap.value * if (multiSelect) selectionTitleAlpha.value else 1f
                    },
                    centerObstructionStart = railObstructionStart ?: Dp.Unspecified,
                    navigationIcon = navIcon,
                    actions = barActions,
                    bottomContent = topBarBottomContent,
                )
            } else {
                GlassTopAppBar(
                    title = shownTitle,
                    largeTitle = shownTitle,

                    contentModifier = Modifier.padding(start = LocalRailContentInset.current()),

                    subtitle = if (isWideScreen) "" else subtitle.orEmpty(),

                    expandable = !compactTitle && !isWideScreen,
                    backdrop = backdrop,
                    progressiveBlur = false,
                    bandBrush = GlassTopBarBandDefaults.TransparentBrush,
                    bandOverhang = 0.dp,
                    scrollBehavior = scrollBehavior,

                    titleAlpha = {
                        titleSwap.value * if (isWideScreen && !autoHideTitleInWideScreen) {
                            1f
                        } else {
                            collapsedTitleAlpha.value
                        }
                    },

                    centerObstructionStart = railObstructionStart ?: Dp.Unspecified,
                    navigationIcon = navIcon,
                    actions = barActions,
                    bottomContent = topBarBottomContent,
                )
            }
            }
            }
        },
    ) { contentPadding ->
        val topBarHeightDp = contentPadding.calculateTopPadding()
        CompositionLocalProvider(LocalActiveBackdrop provides (activeBackdrop ?: wallpaperBackdrop)) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()

                        .layerBackdrop(backdrop),
                ) {

                    if (!hideWallpaper && fixedWallpaperBackdrop != null) {

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .layerBackdrop(wallpaperBackdrop)
                                .fixedWallpaperRegion(fixedWallpaperBackdrop),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(MiuixTheme.colorScheme.surface),
                        )
                        if (!hideWallpaper) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .layerBackdrop(wallpaperBackdrop),
                            ) {
                                WallpaperBackground()
                            }
                        }
                    }
                    Box(Modifier.matchParentSize()) { background() }
                val listBody: @Composable () -> Unit = {
                    val pg = pagerState
                    val pages = pagerList
                    if (pg != null && pages != null) {

                        Box(modifier = Modifier.fillMaxSize()) {
                            HorizontalPager(
                                state = pg,
                                modifier = Modifier.fillMaxSize(),

                                beyondViewportPageCount = 1,
                                userScrollEnabled = !multiSelect,
                            ) { page ->
                                val pageState = pagerStates.getOrNull(page) ?: listState
                                Box(modifier = Modifier.fillMaxSize()) {
                                    LazyColumn(
                                        state = pageState,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .overScrollVertical(onOffsetChanged = { offset -> scrollBehavior.state.overscrollOffset = offset })
                                            // 与首页趋势页一致：pager 页同样连接折叠连接，解除原先
                                            // glassTabBar 分支的折叠限制（顶栏不再被写死为固定高度）。
                                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                                            .scrollEndHaptic(hapticFeedbackType = HapticFeedbackType.TextHandleMove),
                                        contentPadding = PaddingValues(
                                            bottom = secondaryBottomInset(),
                                        ),
                                    ) {

                                        item(key = "detail-header-space") {
                                            Spacer(Modifier.height(topBarHeightDp + headerHeightDp))
                                        }
                                        pages(this, page)
                                    }
                                    if (pagerPageOverlay != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(
                                                    top = topBarHeightDp + headerHeightDp,
                                                    bottom = 96.dp,
                                                ),
                                        ) {
                                            pagerPageOverlay.invoke(page)
                                        }
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = topBarHeightDp)
                                    .graphicsLayer {
                                        translationY = -(pagerHeaderScroll?.value ?: 0f)
                                        alpha = pagerHeaderAlpha?.value ?: 1f
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onSizeChanged { headerHeightPx = it.height },
                                ) {
                                    header()
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .overScrollVertical(onOffsetChanged = { offset -> scrollBehavior.state.overscrollOffset = offset })
                                .nestedScroll(scrollBehavior.nestedScrollConnection)
                                .scrollEndHaptic(hapticFeedbackType = HapticFeedbackType.TextHandleMove),
                            contentPadding = PaddingValues(
                                top = topBarHeightDp,
                                bottom = secondaryBottomInset(),
                            ),
                        ) {
                            item {
                                Box(Modifier.fillMaxWidth().onSizeChanged { headerHeightPx = it.height }) {
                                    header()
                                }
                            }
                            list()
                        }
                    }
                }

                val bodyContent = body
                val refresh = pullRefresh
                if (bodyContent != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(start = contentStartInset, end = cutoutEnd)
                            .then(listModifier),
                    ) {
                        bodyContent(topBarHeightDp + 12.dp, scrollBehavior)
                    }
                } else if (refresh != null) {

                    PullToRefresh(
                        isRefreshing = refresh.isRefreshing,
                        onRefresh = refresh.onRefresh,
                        contentPadding = PaddingValues(top = topBarHeightDp + refresh.topInset),
                        refreshTexts = refresh.texts,
                        modifier = Modifier.fillMaxSize().padding(start = contentStartInset, end = cutoutEnd),
                    ) {
                        Box(Modifier.fillMaxSize().then(listModifier)) {
                            listBody()
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize().padding(start = contentStartInset, end = cutoutEnd).then(listModifier)) {
                        listBody()
                    }
                }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = contentStartInset, end = cutoutEnd)
                        .padding(top = topBarHeightDp + headerHeightDp, bottom = 96.dp),
                ) {
                    overlay()
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song, Boolean) -> Unit,
    onSelectionChange: (SelectionBarState?) -> Unit = {},
    onExport: (() -> Unit)? = null,
    onBatchAddToPlaylist: (List<Song>) -> Unit = {},
    onBatchAddToQueue: (List<Song>) -> Unit = {},
) {
    val playlists by MusicLibrary.playlists.collectAsState()
    val playlist = playlists.firstOrNull { it.id == playlistId }
    val hiddenSongIds by HiddenLibrary.songIds.collectAsState()
    val hiddenFolderPaths by HiddenLibrary.folders.collectAsState()
    // 歌单里可能存着本地歌曲：被隐藏的本地歌在任何列表里都不出现。
    val songs = remember(playlist?.songs, hiddenSongIds, hiddenFolderPaths) {
        HiddenLibrary.visibleSongs(playlist?.songs.orEmpty(), hiddenSongIds, hiddenFolderPaths)
    }
    // 删除歌单内全部歌曲时先渐隐旧列表，再切到空状态（统一状态机的基准行为）。
    val listFade = rememberContentFade(songs)
    val shownSongs = listFade.shown
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val pickCover = rememberPlaylistCoverPick()
    val columns = songColumns()
    val cover = remember(playlist?.cover, songs) {
        playlist?.cover?.ifBlank { null }
            ?: songs.firstOrNull()?.let { StreamApi.coverUrl(it, CoverSize.SMALL.request) }?.ifBlank { null }
    }

    // 选择态独立于「已选中集合」：取消最后一个勾选时停留在选择态，操作条置灰而不是退出。
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val multiSelect = selecting
    fun exitSelect() {
        selecting = false
        selectedIds = emptySet()
    }
    BackHandler(enabled = multiSelect) { exitSelect() }
    var confirmDelete by remember { mutableStateOf(false) }
    val allSelected = songs.isNotEmpty() && songs.all { it.id in selectedIds }
    fun toggleSelectAll() {
        selectedIds = if (allSelected) emptySet() else songs.map { it.id }.toSet()
    }
    LaunchedEffect(selectedIds, songs, selecting) {
        if (!selecting) {
            onSelectionChange(null)
            return@LaunchedEffect
        }
        val picked = songs.filter { it.id in selectedIds }
        val hasPicked = picked.isNotEmpty()
        onSelectionChange(
            SelectionBarState(
                count = picked.size,
                actions = listOf(
                    SelectionAction(
                        label = "添加到",
                        icon = MiuixIcons.Symbol.AddCircle.toImageVector(),
                        enabled = hasPicked,
                    ) { onBatchAddToPlaylist(picked) },
                    SelectionAction(
                        label = "加入队列",
                        icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                        enabled = hasPicked,
                    ) {
                        onBatchAddToQueue(picked)
                        exitSelect()
                    },
                    SelectionAction(
                        label = "删除",
                        icon = MiuixIcons.Symbol.Delete.toImageVector(),
                        tint = scheme.error,
                        enabled = hasPicked,
                    ) { confirmDelete = true },
                ),
                selectAllAction = SelectionAction(
                    label = if (allSelected) "取消全选" else "全选",
                    icon = MiuixIcons.Symbol.SelectAll.toTopBarVector(),
                    tint = if (allSelected) scheme.primary else Color.Unspecified,
                ) { toggleSelectAll() },
                onExit = { exitSelect() },
            )
        )
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionChange(null) }
    }

    val listState = rememberLazyListState()
    val dragState = rememberDragReorderState { from, to ->
        MusicLibrary.reorderPlaylistSongs(playlistId, from, to)
    }

    val songGeoms = rememberSongDragGeometry(dragState, listState)

    var confirmRemoveCover by remember { mutableStateOf(false) }
    val hasCustomCover = !playlist?.cover.isNullOrBlank()

    val menuAnchor = rememberGlassPopupAnchor()
    var menuExpanded by remember { mutableStateOf(false) }

    val topSelectAllAction: @Composable () -> Unit = {
        TopBarSlotGlassButton(
            onClick = { toggleSelectAll() },
        ) {
            TopBarIcon(
                symbol = MiuixIcons.Symbol.SelectAll,
                contentDescription = if (allSelected) "取消全选" else "全选",
                tint = (if (allSelected) scheme.primary else Color.Unspecified).takeOrElse { MiuixTheme.colorScheme.onSurface },
            )
        }
    }

    val topEndAction: (@Composable () -> Unit)? = if (songs.isNotEmpty()) {
        {
            TopBarSlotGlassButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    menuExpanded = !menuExpanded
                },
                modifier = Modifier.glassPopupAnchor(
                    anchor = menuAnchor,
                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                    floating = true,
                ),
            ) {
                TopBarIcon(
                    symbol = MiuixIcons.Symbol.More,
                    contentDescription = "更多操作",
                    modifier = Modifier.glassPopupAnchorContent(menuAnchor),
                    tint = scheme.onSurface,
                )
            }
        }
    } else {
        null
    }

    val endActionWidth = 44.dp

    DetailPage(
        title = playlist?.name ?: "歌单",
        onBack = onBack,
        backdrop = backdrop,
        compactTitle = true,
        autoHideTitle = true,
        autoHideTitleInWideScreen = true,
        listState = listState,

        listModifier = Modifier.dragReorderSurface(dragState, multiSelect) { songGeoms() }
            .contentFade(listFade),
        endAction = topEndAction,
        endActionSelecting = topSelectAllAction,
        endActionWidth = endActionWidth,
        multiSelect = multiSelect,
        selectionCount = selectedIds.size,
        onExitMultiSelect = { exitSelect() },
        header = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            pickCover(playlistId)
                        },
                    ),
                ) {
                    if (cover == null) {
                        EmptyCoverCard(
                            icon = MiuixIcons.Symbol.Item.toImageVector(),
                            iconAlpha = 0.35f,
                        )
                    } else {
                        NetCover(
                            url = cover,
                            modifier = Modifier.size(96.dp),
                            corner = 18.dp,
                            maxSize = CoverSize.SMALL.decode,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = playlist?.name ?: "歌单",
                    color = scheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${songs.size} 首歌曲",
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
            }
        },
    ) {
        if (shownSongs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 100.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LibraryEmptyState(
                        icon = MiuixIcons.Symbol.Music2.toImageVector(),
                        text = "歌单还没有歌曲",
                    )
                }
            }
        } else {
            songRows(
                songs = shownSongs,
                columns = columns,
                multiSelect = multiSelect,
                selectedIds = selectedIds,
                onToggleSelect = { song ->
                    selectedIds = if (song.id in selectedIds) {
                        selectedIds - song.id
                    } else {
                        selectedIds + song.id
                    }
                },
                onPlayAt = { index -> onPlay(shownSongs, index) },
                onMore = { song -> onMore(song, true) },
                onLongPress = { song ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selecting = true
                    selectedIds = selectedIds + song.id
                },
                dragState = dragState,
                songGeoms = { songGeoms() },
            )
        }
    }

    GlassMenuPopup(
        expanded = menuExpanded,
        anchor = menuAnchor,
        anchorContent = {
            TopBarIcon(
                symbol = MiuixIcons.Symbol.More,
                contentDescription = null,
                tint = scheme.onSurface,
            )
        },
        backdrop = backdrop,
        onDismiss = { menuExpanded = false },
        items = buildList {
            add(
                GlassMenuEntry(label = "播放全部", icon = MiuixIcons.Symbol.Play.toImageVector()) {
                    if (songs.isNotEmpty()) onPlay(songs, 0)
                },
            )
            if (onExport != null) {
                add(
                    GlassMenuEntry(label = "导出歌单", icon = MiuixIcons.Symbol.Forward.toImageVector()) {
                        onExport()
                    },
                )
            }
            if (hasCustomCover) {
                add(
                    GlassMenuEntry(label = "清除封面", icon = MiuixIcons.Symbol.Cutout.toImageVector()) {
                        confirmRemoveCover = true
                    },
                )
            }
        },
    )

    ConfirmDialog(
        show = confirmDelete,
        title = "删除歌曲",
        summary = "是否删除这些歌曲？",
        onConfirm = {
            confirmDelete = false
            val targets = songs.filter { it.id in selectedIds }
            targets.forEach { MusicLibrary.removeSongFromPlaylist(playlistId, it.id) }
            exitSelect()
        },
        onDismiss = { confirmDelete = false },
        backdrop = rememberPopupBackdrop(),
    )

    ConfirmDialog(
        show = confirmRemoveCover,
        title = "删除歌单封面",
        summary = "确认移除歌单封面吗？移除后歌单封面将显示第一首歌曲的专辑封面",
        confirmText = "确定",
        onConfirm = {
            confirmRemoveCover = false
            val old = MusicLibrary.playlist(playlistId)?.cover.orEmpty()
            MusicLibrary.setPlaylistCover(playlistId, "")
            PlaylistCoverStore.delete(old)
            Toast.makeText(context, "已移除歌单封面", Toast.LENGTH_SHORT).show()
        },
        onDismiss = { confirmRemoveCover = false },
        backdrop = rememberPopupBackdrop(),
    )
}

/**
 * 本地文件夹详情页：标题就是文件夹名，右上角排序菜单，长按进多选。
 *
 * 歌曲直接订阅 [LocalLibrary.songs] 并按 [folderPath] 过滤，删歌后由 ContentFade 渐隐，
 * 不额外维护一份列表副本；文件夹被删空时退回空状态。
 */
@Composable
fun FolderSongsScreen(
    folderPath: String,
    folderName: String,
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onSelectionChange: (SelectionBarState?) -> Unit = {},
    onBatchAddToPlaylist: (List<Song>) -> Unit = {},
    onBatchAddToQueue: (List<Song>) -> Unit = {},
    onRequestDelete: (List<Song>) -> Unit = {},
) {
    val localSongs by LocalLibrary.songs.collectAsState()
    val hiddenSongIds by HiddenLibrary.songIds.collectAsState()
    val hiddenFolderPaths by HiddenLibrary.folders.collectAsState()
    val folderSongs = remember(localSongs, folderPath, hiddenSongIds, hiddenFolderPaths) {
        val target = folderPath.trimEnd('/')
        localSongs.filter {
            it.folderPath.trimEnd('/').equals(target, ignoreCase = true) &&
                !HiddenLibrary.isHidden(it, hiddenSongIds, hiddenFolderPaths)
        }
    }
    var sortKey by rememberSaveable { mutableStateOf(LibrarySortKey.TITLE) }
    var sortDescending by rememberSaveable { mutableStateOf(false) }
    val songs = remember(folderSongs, sortKey, sortDescending) {
        folderSongs.sortedForLibrary(sortKey, sortDescending)
    }
    val isDownload = isDownloadFolder(folderPath)

    // 删除全部歌曲时先渐隐旧列表，再切到空状态（统一状态机的基准行为）。
    val listFade = rememberContentFade(songs)
    val shownSongs = listFade.shown
    val columns = songColumns()
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    // 选择态独立于「已选中集合」：取消最后一个勾选时停留在选择态，操作条置灰而不是退出。
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val multiSelect = selecting
    fun exitSelect() {
        selecting = false
        selectedIds = emptySet()
    }
    BackHandler(enabled = multiSelect) { exitSelect() }
    var confirmHide by remember { mutableStateOf(false) }

    val allSelected = songs.isNotEmpty() && songs.all { it.id in selectedIds }
    fun toggleSelectAll() {
        selectedIds = if (allSelected) emptySet() else songs.map { it.id }.toSet()
    }

    LaunchedEffect(selectedIds, songs, selecting) {
        if (!selecting) {
            onSelectionChange(null)
            return@LaunchedEffect
        }
        val picked = songs.filter { it.id in selectedIds }
        val hasPicked = picked.isNotEmpty()
        onSelectionChange(
            SelectionBarState(
                count = picked.size,
                actions = listOf(
                    SelectionAction(
                        label = "添加到",
                        icon = MiuixIcons.Symbol.AddCircle.toImageVector(),
                        enabled = hasPicked,
                    ) { onBatchAddToPlaylist(picked) },
                    SelectionAction(
                        label = "加入队列",
                        icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                        enabled = hasPicked,
                    ) {
                        onBatchAddToQueue(picked)
                        exitSelect()
                    },
                    SelectionAction(
                        label = "隐藏",
                        icon = MiuixIcons.Symbol.Hide.toImageVector(),
                        enabled = hasPicked,
                    ) {
                        confirmHide = true
                    },
                    SelectionAction(
                        label = "删除",
                        icon = MiuixIcons.Symbol.Delete.toImageVector(),
                        tint = scheme.error,
                        enabled = hasPicked,
                    ) {
                        onRequestDelete(picked)
                        exitSelect()
                    },
                ),
                selectAllAction = SelectionAction(
                    label = if (allSelected) "取消全选" else "全选",
                    icon = MiuixIcons.Symbol.SelectAll.toTopBarVector(),
                    tint = if (allSelected) scheme.primary else Color.Unspecified,
                ) { toggleSelectAll() },
                onExit = { exitSelect() },
            )
        )
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionChange(null) }
    }

    val listState = rememberLazyListState()
    val sortAnchor = rememberGlassPopupAnchor()
    var sortExpanded by remember { mutableStateOf(false) }

    // 隐藏歌曲：应用内不再显示，可在「本地曲库 → 隐藏」里恢复。
    ConfirmDialog(
        show = confirmHide,
        title = "隐藏歌曲",
        summary = "是否要隐藏${selectedIds.size}首歌曲？",
        confirmText = "隐藏",
        onConfirm = {
            val picked = songs.filter { it.id in selectedIds }
            confirmHide = false
            exitSelect()
            HiddenLibrary.hideSongs(picked)
        },
        onDismiss = { confirmHide = false },
        backdrop = rememberPopupBackdrop(),
    )

    val sortAction: (@Composable () -> Unit)? = if (songs.isEmpty()) {
        null
    } else {
        {
            TopBarSlotGlassButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    sortExpanded = !sortExpanded
                },
                modifier = Modifier.glassPopupAnchor(
                    anchor = sortAnchor,
                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                    floating = true,
                ),
            ) {
                TopBarIcon(
                    symbol = MiuixIcons.Symbol.Tune,
                    contentDescription = "排序方式",
                    modifier = Modifier.glassPopupAnchorContent(sortAnchor),
                    tint = scheme.onSurface,
                )
            }
        }
    }

    DetailPage(
        title = folderName,
        onBack = onBack,
        backdrop = backdrop,
        compactTitle = true,
        autoHideTitle = true,
        autoHideTitleInWideScreen = true,
        listState = listState,
        listModifier = Modifier.contentFade(listFade),
        multiSelect = multiSelect,
        selectionCount = selectedIds.size,
        onExitMultiSelect = { exitSelect() },
        endAction = sortAction,
        endActionSelecting = {
            TopBarSlotGlassButton(
                onClick = { toggleSelectAll() },
            ) {
                TopBarIcon(
                    symbol = MiuixIcons.Symbol.SelectAll,
                    contentDescription = if (allSelected) "取消全选" else "全选",
                    tint = (if (allSelected) scheme.primary else Color.Unspecified)
                        .takeOrElse { scheme.onSurface },
                )
            }
        },
        header = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                EmptyCoverCard(
                    icon = if (isDownload) {
                        MiuixIcons.Symbol.FileDownloads.toImageVector()
                    } else {
                        MiuixIcons.Symbol.FolderFill.toImageVector()
                    },
                    iconAlpha = 0.45f,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = folderName,
                    color = scheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${songs.size} 首歌曲",
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = folderPath,
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote2,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(16.dp))
            }
        },
    ) {
        if (shownSongs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 100.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LibraryEmptyState(
                        icon = if (isDownload) {
                            MiuixIcons.Symbol.FileDownloads.toImageVector()
                        } else {
                            MiuixIcons.Symbol.FolderFill.toImageVector()
                        },
                        text = "文件夹里还没有歌曲",
                    )
                }
            }
        } else {
            songRows(
                songs = shownSongs,
                columns = columns,
                multiSelect = multiSelect,
                selectedIds = selectedIds,
                onToggleSelect = { song ->
                    selectedIds = if (song.id in selectedIds) {
                        selectedIds - song.id
                    } else {
                        selectedIds + song.id
                    }
                },
                onPlayAt = { index -> onPlay(shownSongs, index) },
                onMore = { song -> onMore(song) },
                onLongPress = { song ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selecting = true
                    selectedIds = selectedIds + song.id
                },
                showLocalBadge = false,
            )
        }
    }

    GlassMenuSectionsPopup(
        expanded = sortExpanded,
        anchor = sortAnchor,
        anchorContent = {
            TopBarIcon(
                symbol = MiuixIcons.Symbol.Tune,
                contentDescription = null,
                tint = scheme.onSurface,
            )
        },
        backdrop = backdrop,
        onDismiss = { sortExpanded = false },
        sections = listOf(
            GlassMenuSection(
                options = LibrarySortKey.values().map { key ->
                    GlassMenuOption(
                        label = key.label,
                        selected = key == sortKey,
                    ) { sortKey = key }
                },
            ),
            GlassMenuSection(
                options = listOf(
                    GlassMenuOption(
                        label = "倒序",
                        selected = sortDescending,
                    ) { sortDescending = !sortDescending },
                ),
            ),
        ),
    )
}

@Composable
fun FavoritesScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onSelectionChange: (SelectionBarState?) -> Unit = {},
    onBatchAddToPlaylist: (List<Song>) -> Unit = {},
    onBatchAddToQueue: (List<Song>) -> Unit = {},
) {
    val favorites by MusicLibrary.favorites.collectAsState()
    val hiddenSongIds by HiddenLibrary.songIds.collectAsState()
    val hiddenFolderPaths by HiddenLibrary.folders.collectAsState()
    // 收藏里可能存着本地歌曲：被隐藏的本地歌在任何列表里都不出现。
    val songs = remember(favorites, hiddenSongIds, hiddenFolderPaths) {
        HiddenLibrary.visibleSongs(favorites, hiddenSongIds, hiddenFolderPaths)
    }
    // 取消全部收藏时先渐隐旧列表，再切到空状态（统一状态机的基准行为）。
    val listFade = rememberContentFade(songs)
    val shownSongs = listFade.shown
    val favoriteColumns = songColumns()
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    // 选择态独立于「已选中集合」：取消最后一个勾选时停留在选择态，操作条置灰而不是退出。
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val multiSelect = selecting
    fun exitSelect() {
        selecting = false
        selectedIds = emptySet()
    }
    BackHandler(enabled = multiSelect) { exitSelect() }

    // 与本地歌单详情页一致：选择态下右上角切换成「全选」按钮。
    val allSelected = songs.isNotEmpty() && songs.all { it.id in selectedIds }
    fun toggleSelectAll() {
        selectedIds = if (allSelected) emptySet() else songs.map { it.id }.toSet()
    }

    var confirmUnfavorite by remember { mutableStateOf(false) }
    LaunchedEffect(selectedIds, songs, selecting) {
        if (!selecting) {
            onSelectionChange(null)
            return@LaunchedEffect
        }
        val picked = songs.filter { it.id in selectedIds }
        val hasPicked = picked.isNotEmpty()
        onSelectionChange(
            SelectionBarState(
                count = picked.size,
                actions = listOf(
                    SelectionAction(
                        label = "添加到",
                        icon = MiuixIcons.Symbol.AddCircle.toImageVector(),
                        enabled = hasPicked,
                    ) { onBatchAddToPlaylist(picked) },
                    SelectionAction(
                        label = "加入队列",
                        icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                        enabled = hasPicked,
                    ) {
                        onBatchAddToQueue(picked)
                        exitSelect()
                    },
                    SelectionAction(
                        label = "删除",
                        icon = MiuixIcons.Symbol.Delete.toImageVector(),
                        tint = scheme.error,
                        enabled = hasPicked,
                    ) { confirmUnfavorite = true },
                ),
                selectAllAction = SelectionAction(
                    label = if (allSelected) "取消全选" else "全选",
                    icon = MiuixIcons.Symbol.SelectAll.toTopBarVector(),
                    tint = if (allSelected) scheme.primary else Color.Unspecified,
                ) { toggleSelectAll() },
                onExit = { exitSelect() },
            )
        )
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionChange(null) }
    }

    val listState = rememberLazyListState()
    val dragState = rememberDragReorderState { from, to ->
        MusicLibrary.reorderFavorites(from, to)
    }

    val songGeoms = rememberSongDragGeometry(dragState, listState)

    DetailPage(
        title = "我喜欢的歌曲",
        onBack = onBack,
        backdrop = backdrop,
        compactTitle = true,
        autoHideTitle = true,
        autoHideTitleInWideScreen = true,
        multiSelect = multiSelect,
        selectionCount = selectedIds.size,
        onExitMultiSelect = { exitSelect() },
        listState = listState,

        listModifier = Modifier.dragReorderSurface(dragState, multiSelect) { songGeoms() }
            .contentFade(listFade),
        endAction = {
            TopBarSlotGlassButton(
                onClick = {
                    if (songs.isEmpty()) return@TopBarSlotGlassButton
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay(songs, 0)
                },
            ) {
                TopBarIcon(
                    symbol = MiuixIcons.Symbol.Play,
                    contentDescription = "播放全部",
                    tint = scheme.onSurface,
                )
            }
        },
        endActionSelecting = {
            TopBarSlotGlassButton(
                onClick = { toggleSelectAll() },
            ) {
                TopBarIcon(
                    symbol = MiuixIcons.Symbol.SelectAll,
                    contentDescription = if (allSelected) "取消全选" else "全选",
                    tint = (if (allSelected) scheme.primary else Color.Unspecified)
                        .takeOrElse { scheme.onSurface },
                )
            }
        },
        header = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                EmptyCoverCard(
                    icon = MiuixIcons.Symbol.FavoritesFill.toImageVector(),
                    iconAlpha = 0.55f,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "我喜欢的歌曲",
                    color = scheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${songs.size} 首歌曲",
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
            }
        },
    ) {
        if (shownSongs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 100.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LibraryEmptyState(
                        icon = MiuixIcons.Symbol.FavoritesFill.toImageVector(),
                        text = "暂无收藏的歌曲",
                    )
                }
            }
        } else {
            songRows(
                songs = shownSongs,
                columns = favoriteColumns,
                multiSelect = multiSelect,
                selectedIds = selectedIds,
                onToggleSelect = { song ->
                    selectedIds = if (song.id in selectedIds) {
                        selectedIds - song.id
                    } else {
                        selectedIds + song.id
                    }
                },
                onPlayAt = { index -> onPlay(shownSongs, index) },
                onMore = { song -> onMore(song) },
                onLongPress = { song ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selecting = true
                    selectedIds = selectedIds + song.id
                },
                dragState = dragState,
                songGeoms = { songGeoms() },
            )
        }
    }

    ConfirmDialog(
        show = confirmUnfavorite,
        title = "取消收藏",
        summary = "是否取消收藏这些歌曲？",
        confirmText = "取消收藏",
        onConfirm = {
            confirmUnfavorite = false
            val targets = songs.filter { it.id in selectedIds }
            targets.forEach { MusicLibrary.removeFavorite(it.id) }
            exitSelect()
        },
        onDismiss = { confirmUnfavorite = false },
        backdrop = rememberPopupBackdrop(),
    )
}

/**
 * 收藏页与本地歌单详情页共用的歌曲列表。
 *
 * 参数一律以收藏页为准：单列内容内边距 16/0/8/8（时长与三点贴着条目右缘），
 * 双列交给 [SongPairRow] 的边界补偿与选中底色外扩，左右观感与单列一致。
 * 两个页面不要再各写一份 itemsIndexed / SongPairRow。
 */
private fun LazyListScope.songRows(
    songs: List<Song>,
    columns: Int,
    multiSelect: Boolean,
    selectedIds: Set<String>,
    onToggleSelect: (Song) -> Unit,
    onPlayAt: (Int) -> Unit,
    onMore: (Song) -> Unit,
    onLongPress: (Song) -> Unit,
    /** 文件夹页没有拖拽重排，传 null 即整条拖拽链路不挂载。 */
    dragState: DragReorderState? = null,
    songGeoms: () -> List<ReorderGeom> = { emptyList() },
    /** 文件夹详情里的歌全是本地歌，「本地」标签纯属噪音，那里传 false。 */
    showLocalBadge: Boolean = true,
) {
    if (columns > 1) {
        itemsIndexed(
            songs.chunked(columns),
            key = { _, group -> group.first().id },
        ) { groupIndex, group ->
            SongPairRow(
                pair = group,
                startIndex = groupIndex * columns,
                columns = columns,
            ) { index, song ->
                TrackRow(
                    song = song,
                    onClick = { if (multiSelect) onToggleSelect(song) else onPlayAt(index) },
                    onMore = { onMore(song) },
                    selectionMode = multiSelect,
                    selected = song.id in selectedIds,
                    contentPadding = PaddingValues(vertical = 8.dp),
                    onLongPress = if (multiSelect) null else ({ onLongPress(song) }),
                    showLocalBadge = showLocalBadge,
                )
            }
        }
    } else {
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            TrackRow(
                song = song,
                modifier = Modifier
                    .animateItem(
                        // 删除/清空由 ContentFade 统一处理；item 自己的 fadeOut 会让旧行
                        // 在列表变空后继续残留一帧，看起来像「闪回删除前页面」。
                        fadeInSpec = null,
                        placementSpec = dragState?.placementSpec(),
                        fadeOutSpec = null,
                    )
                    .then(
                        if (dragState != null) {
                            Modifier.dragReorderItem(
                                id = song.id,
                                index = index,
                                state = dragState,
                                enabled = multiSelect,
                                snapshot = songGeoms,
                            )
                        } else {
                            Modifier
                        },
                    ),
                onClick = { if (multiSelect) onToggleSelect(song) else onPlayAt(index) },
                onMore = { onMore(song) },
                selectionMode = multiSelect,
                selected = song.id in selectedIds,
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 0.dp, bottom = 8.dp),
                onLongPress = if (multiSelect) null else ({ onLongPress(song) }),
                showLocalBadge = showLocalBadge,
            )
        }
    }
}

@Composable
fun AlbumScreen(
    albumName: String,
    artistName: String,
    albumId: String = "",
    songId: String = "",
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
) {
    val columns = songColumns()
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var cover by remember { mutableStateOf<String?>(null) }
    var albumTitle by remember { mutableStateOf(albumName) }
    var albumArtist by remember { mutableStateOf(artistName) }
    var publishDate by remember { mutableStateOf("") }
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val reveal = remember { Animatable(0f) }
    LaunchedEffect(loading) {
        if (!loading) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
    }
    fun itemAlpha(index: Int): Float =
        ((reveal.value - (index * 0.015f).coerceAtMost(0.12f)) / 0.7f).coerceIn(0f, 1f)


    LaunchedEffect(albumName, artistName, albumId, songId) {
        loading = true
        var id = albumId
        var exactSong: Song? = null
        if (id.isBlank() && songId.isNotBlank()) {
            exactSong = runCatching { StreamApi.songDetail(songId) }.getOrNull()
            id = exactSong?.albumId.orEmpty()
        }
        if (id.isBlank()) {
            id = runCatching { StreamApi.resolveAlbumId(albumName, artistName) }
                .getOrNull()
                .orEmpty()
        }
        val info = if (id.isNotBlank()) {
            runCatching { StreamApi.albumInfo(id) }.getOrNull()
        } else {
            null
        }
        if (info != null) {
            songs = info.songs
            albumTitle = info.name.ifBlank { albumName }
            cover = StreamApi.sizedCover(info.cover, CoverSize.MEDIUM.request).ifBlank { null }
            albumArtist = info.artist
            publishDate = info.publishDate
        } else if (exactSong != null && exactSong.album.isNotBlank()) {

            songs = emptyList()
            albumTitle = exactSong.album
            cover = exactSong.cover.ifBlank { null }
            publishDate = ""
        } else {

            val kw = listOf(albumName, artistName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
            val guess = if (kw.isBlank()) {
                emptyList()
            } else {
                runCatching { StreamApi.searchNetease(kw, 50, 1) }.getOrDefault(emptyList())
            }
            val target = StreamApi.normalizeName(albumName)
            val picked = if (target.isEmpty()) {
                emptyList()
            } else {
                guess.filter { StreamApi.normalizeName(it.album) == target }
            }
            songs = picked
            cover = picked.firstOrNull()
                ?.let { StreamApi.coverUrl(it, CoverSize.MEDIUM.request) }
                ?.ifBlank { null }
            publishDate = ""
        }
        loading = false
    }

    val albumArtistLabel = remember(albumArtist, songs) {
        when {
            albumArtist.isNotBlank() -> albumArtist
            else -> {
                val mainArtists = songs.mapNotNull {
                    it.artists.firstOrNull()?.trim()?.takeIf { n -> n.isNotEmpty() }
                }.distinct()
                when {
                    mainArtists.size > 1 -> "Various Artists"
                    mainArtists.size == 1 -> mainArtists.first()
                    else -> "未知专辑艺术家"
                }
            }
        }
    }

    DetailPage(
        title = albumTitle,
        onBack = onBack,
        backdrop = backdrop,
        compactTitle = true,
        autoHideTitle = true,
        autoHideTitleInWideScreen = true,
        endAction = {
            GlassIconButton(
                onClick = {
                    if (songs.isEmpty()) return@GlassIconButton
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay(songs, 0)
                },
            ) {
                TopBarIcon(
                    symbol = MiuixIcons.Symbol.Play,
                    contentDescription = "播放全部",
                    tint = scheme.onSurface,
                )
            }
        },
        header = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NetCover(
                    url = cover,
                    modifier = Modifier.size(96.dp),
                    corner = 18.dp,
                    maxSize = CoverSize.MEDIUM.decode,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = albumTitle,
                    color = scheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = albumArtistLabel,
                    color = scheme.onSurfaceSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${songs.size} 首歌曲" + if (publishDate.isNotBlank()) " · $publishDate" else "",
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
            }
        },
        overlay = {
            AnimatedVisibility(
                visible = loading,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(240)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                RefreshIndicator(text = "正在刷新")
            }
        },
    ) {
        if (!loading) when {
            songs.isEmpty() -> item { EmptyHint("暂无歌曲") }
            else -> itemsIndexed(songs.chunked(columns), key = { _, group -> group.first().id }) { groupIndex, group ->
                SongPairRow(
                    pair = group,
                    startIndex = groupIndex * columns,
                    columns = columns,
                ) { index, song ->
                    val a = itemAlpha(index)
                    TrackRow(
                        song = song,
                        onClick = { onPlay(songs, index) },
                        onMore = { onMore(song) },
                        showCover = false,
                        showAlbum = false,
                        trackNumber = index + 1,
                        contentPadding = if (columns == 2) {
                            PaddingValues(vertical = 8.dp)
                        } else {
                            PaddingValues(start = 16.dp, top = 8.dp, end = 0.dp, bottom = 8.dp)
                        },
                        modifier = Modifier.graphicsLayer {
                            alpha = a
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun EmptyCoverCard(
    icon: ImageVector,
    iconAlpha: Float,
) {
    val shape = rememberSquircleShape(18.dp)
    Card(
        cornerRadius = 18.dp,
        modifier = Modifier.size(96.dp).cardGlass(shape),
        insideMargin = PaddingValues(0.dp),
        colors = cardGlassColors(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(46.dp),
                colorFilter = ColorFilter.tint(
                    MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = iconAlpha)
                ),
            )
        }
    }
}

@Composable
private fun rememberSongDragGeometry(
    dragState: DragReorderState,
    listState: LazyListState,
): () -> List<ReorderGeom> {
    val density = LocalDensity.current
    LaunchedEffect(dragState.isDragging) {
        if (!dragState.isDragging) return@LaunchedEffect
        val edge = with(density) { 96.dp.toPx() }
        val maxStep = with(density) { 16.dp.toPx() }
        while (isActive) {
            withFrameNanos { }
            val info = listState.layoutInfo
            val top = info.viewportStartOffset.toFloat()
            val bottom = info.viewportEndOffset.toFloat()
            val p = dragState.pointer.y
            val step = when {
                p < top + edge -> -maxStep * ((top + edge - p) / edge).coerceIn(0.15f, 1.6f)
                p > bottom - edge -> maxStep * ((p - (bottom - edge)) / edge).coerceIn(0.15f, 1.6f)
                else -> 0f
            }
            if (step != 0f) {
                listState.scrollBy(step)
                dragState.onViewportScrolled()
            }
        }
    }
    return remember(listState) {
        {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                val dataIndex = info.index - 1
                if (dataIndex < 0) null else ReorderGeom(
                    dataIndex,
                    0f,
                    info.offset.toFloat(),
                    0f,
                    info.size.toFloat(),
                )
            }
        }
    }
}
