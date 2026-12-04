package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.basic.rememberChipBounce
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.RefreshIndicator
import moe.megurine.music.ui.effects.contentFade
import moe.megurine.music.ui.effects.rememberContentFade
import moe.megurine.music.ui.player.BottomBarAreaHeight
import moe.megurine.music.ui.player.MiniPlayerHeight
import moe.megurine.music.ui.player.MiniPlayerToNavBarSpacing
import moe.megurine.music.ui.utils.artistAlbumColumns
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical







@Composable
fun TrendScreen(
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    active: Boolean = true,
    contentStartInset: Dp = 0.dp,
    contentEndInset: Dp = 0.dp,
    selectedTab: Int,
    scrollBehavior: ScrollBehavior? = null,
    onOpenBoard: (StreamApi.TrendItem) -> Unit,
) {
    var chartItems by remember { mutableStateOf<List<StreamApi.TrendItem>>(emptyList()) }
    var rankingItems by remember { mutableStateOf<List<StreamApi.TrendItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 「推荐」tab 上滑加载更多（与搜索页同款阈值触发）。
    var loadingMore by remember { mutableStateOf(false) }
    var chartNoMore by remember { mutableStateOf(false) }
    // 后端分页游标：按实际请求到的条数推进，不能用去重后的展示条数（会重复拉同一页）。
    var chartOffset by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val columns = artistAlbumColumns()

    val cardStart = 20.dp + contentStartInset
    val cardEnd = 20.dp + contentEndInset

    fun loadMoreChart() {
        if (loading || loadingMore || chartNoMore) return
        loadingMore = true
        scope.launch {
            val next = runCatching { StreamApi.chartBoards(offset = chartOffset, limit = 30) }
                .getOrDefault(emptyList())
            chartOffset += next.size
            val fresh = next.filter { n -> chartItems.none { it.id == n.id } }
            if (fresh.isEmpty()) {
                chartNoMore = true
            } else {
                chartItems = chartItems + fresh
            }
            if (next.size < 30) chartNoMore = true
            loadingMore = false
        }
    }

    LaunchedEffect(Unit) {
        loading = true
        val first = runCatching { StreamApi.chartBoards(offset = 0) }.getOrDefault(emptyList())
        chartItems = first
        chartOffset = first.size
        chartNoMore = first.size < 30
        rankingItems = runCatching { StreamApi.rankingBoards() }.getOrDefault(emptyList())
        loading = false
    }

    
    // 与曲库页同一套切页机制：pager + 整体淡入（见 LibraryScreen 的 tab/pagerState 同步）。
    var tab by remember { mutableIntStateOf(selectedTab) }
    val pagerState = rememberPagerState(pageCount = { 2 })
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (tab != page) tab = page
        }
    }
    LaunchedEffect(selectedTab) {
        if (tab != selectedTab) {
            tab = selectedTab
            pagerState.animateScrollToPage(selectedTab)
        }
    }
    // 换页瞬间归零后淡入，滑动过程交给 pager 自己画，和曲库页手感一致。
    val pageFade = rememberContentFade(emptyList<StreamApi.TrendItem>())
    LaunchedEffect(tab) {
        pageFade.blink()
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .contentFade(pageFade),
        beyondViewportPageCount = 1,
        // 首页态的横向手势归外层四个 tab 的 pager；推荐/排行榜切页只走顶栏 TabRow。
        userScrollEnabled = false,
    ) { page ->
        val items = if (page == 0) chartItems else rankingItems
        val tabGridState = rememberLazyGridState()
        // 上滑加载更多：倒数第 4 行触发（与搜索页一致），仅「推荐」tab。
        LaunchedEffect(page, items.size) {
            if (page != 0) return@LaunchedEffect
            snapshotFlow { tabGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastIndex ->
                    if (lastIndex < 0 || items.isEmpty()) return@collect
                    // 触底判定必须按「行」比较：lastIndex 是条目下标，rows 是行数，
                    // 之前拿条目下标直接比行数，双列下一到中段就反复触发，一次滑到底会连着拉好几页。
                    // 页脚（loadingMore 占位）不是真实条目，按最后一条真实条目算。
                    val rows = (items.size + columns - 1) / columns
                    val lastRow = lastIndex.coerceAtMost(items.size - 1) / columns
                    // 只在离底部 2 行时触发一次；追加 30 条后行数涨了 15 行，
                    // 旧位置离新底部还很远，不会连续触发，缓存不会无限膨胀。
                    if (lastRow >= rows - 2) loadMoreChart()
                }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topInset),
                    contentAlignment = Alignment.Center,
                ) {
                    RefreshIndicator(text = "正在获取榜单")
                }
            } else if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topInset),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyHint(text = "暂无榜单", icon = MiuixIcons.Symbol.Playlist.toImageVector())
                }
            } else {
                LazyVerticalGrid(
                    state = tabGridState,
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(onOffsetChanged = { offset ->
                            
                            if (page == tab) {
                                scrollBehavior?.state?.overscrollOffset = offset
                            }
                        })
                        .then(
                            if (page == tab && scrollBehavior != null) {
                                Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                            } else {
                                Modifier
                            },
                        ),
                    contentPadding = PaddingValues(
                        start = cardStart,
                        end = cardEnd,
                        
                        top = topInset,
                        
                        bottom = MiniPlayerHeight + MiniPlayerToNavBarSpacing +
                            BottomBarAreaHeight + 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(items, key = { "$page#${it.id}" }) { item ->
                        TrendCard(
                            item = item,
                            onClick = { onOpenBoard(item) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (page == 0 && loadingMore) {
                        // 页脚跨整行：不跨列时它会只占左侧一格，看起来像"跑到两侧去"。
                        item(key = "loadingMore", span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                RefreshIndicator(text = "正在获取榜单")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendCard(
    item: StreamApi.TrendItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bounce = rememberChipBounce(interactionSource)
    val cover = remember(item.cover) {
        StreamApi.sizedCover(item.cover, CoverSize.MEDIUM.request).ifBlank { null }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .chipBounce(bounce)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                NetCover(
                    url = cover,
                    modifier = Modifier.fillMaxSize(),
                    corner = 18.dp,
                    maxSize = CoverSize.MEDIUM.decode,
                    contentDescription = item.name,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceContainer.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(scheme.onSurfaceContainer.copy(alpha = 0.24f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = scheme.onSurfaceContainer.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            modifier = Modifier.padding(horizontal = 6.dp),
            color = scheme.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
        )
        if (item.trackCount > 0) {
            Text(
                text = "${item.trackCount}首",
                modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                color = scheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}
