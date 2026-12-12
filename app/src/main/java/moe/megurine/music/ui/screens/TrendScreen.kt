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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.utils.AnimationBooster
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
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.SoundWave
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private const val RankingTab = "排行榜"

val TrendCategories: List<String> = listOf(
    "全部",
    RankingTab,
    "华语",
    "欧美",
    "日语",
    "韩语",
    "粤语",
    "流行",
    "摇滚",
    "民谣",
    "电子",
    "说唱",
    "古典",
    "ACG",
    "游戏",
    "影视原声",
    "综艺",
    "校园",
    "轻音乐",
    "怀旧",
    "治愈",
)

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
    val categories = TrendCategories
    val scope = rememberCoroutineScope()
    val columns = artistAlbumColumns()

    val cardStart = 20.dp + contentStartInset
    val cardEnd = 20.dp + contentEndInset

    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val coverPx = remember(columns, density, screenWidthDp, cardStart, cardEnd) {
        val available = screenWidthDp.dp - cardStart - cardEnd
        val cell = (available - 12.dp * (columns - 1)) / columns
        with(density) { cell.toPx().roundToInt() }.coerceIn(260, 620)
    }

    val itemsByCat = remember { mutableStateMapOf<String, List<StreamApi.TrendItem>>() }
    val offsetByCat = remember { mutableStateMapOf<String, Int>() }
    val noMoreByCat = remember { mutableStateMapOf<String, Boolean>() }
    val loadingByCat = remember { mutableStateMapOf<String, Boolean>() }
    val loadingMoreByCat = remember { mutableStateMapOf<String, Boolean>() }

    fun loadFirst(cat: String) {
        if (loadingByCat[cat] == true || itemsByCat.containsKey(cat)) return
        loadingByCat[cat] = true
        scope.launch {
            val first = if (cat == RankingTab) {
                runCatching { StreamApi.rankingBoards() }.getOrDefault(emptyList())
            } else {
                runCatching { StreamApi.chartBoards(offset = 0, limit = 30, cat = cat) }
                    .getOrDefault(emptyList())
            }
            itemsByCat[cat] = first
            offsetByCat[cat] = first.size
            noMoreByCat[cat] = cat == RankingTab || first.size < 30
            loadingByCat[cat] = false
        }
    }

    fun loadMore(cat: String) {
        if (loadingByCat[cat] == true) return
        if (loadingMoreByCat[cat] == true) return
        if (noMoreByCat[cat] == true) return
        if (!itemsByCat.containsKey(cat)) return
        loadingMoreByCat[cat] = true
        scope.launch {
            val offset = offsetByCat[cat] ?: 0
            val next = runCatching { StreamApi.chartBoards(offset = offset, limit = 30, cat = cat) }
                .getOrDefault(emptyList())
            offsetByCat[cat] = offset + next.size
            val current = itemsByCat[cat].orEmpty()
            val fresh = next.filter { n -> current.none { it.id == n.id } }
            if (fresh.isEmpty()) {
                noMoreByCat[cat] = true
            } else {
                itemsByCat[cat] = current + fresh
            }
            if (next.size < 30) noMoreByCat[cat] = true
            loadingMoreByCat[cat] = false
        }
    }

    var tab by remember { mutableIntStateOf(selectedTab.coerceIn(categories.indices)) }
    val pagerState = rememberPagerState(pageCount = { categories.size })
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (tab != page) tab = page
        }
    }
    LaunchedEffect(selectedTab) {
        val target = selectedTab.coerceIn(categories.indices)
        if (tab != target) {
            tab = target
            pagerState.animateScrollToPage(target)
        }
    }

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

        userScrollEnabled = false,
    ) { page ->
        val cat = categories[page]
        val items = itemsByCat[cat].orEmpty()

        val loading = !itemsByCat.containsKey(cat) || loadingByCat[cat] == true
        val loadingMore = loadingMoreByCat[cat] == true
        val tabGridState = rememberLazyGridState()

        LaunchedEffect(page, cat, tab) {
            if (page != tab) return@LaunchedEffect
            snapshotFlow { tabGridState.firstVisibleItemIndex * 100_000 + tabGridState.firstVisibleItemScrollOffset }
                .collect { AnimationBooster.standard() }
        }

        LaunchedEffect(cat) {
            loadFirst(cat)
        }

        LaunchedEffect(page, cat, items.size, tab) {
            if (page != tab) return@LaunchedEffect
            snapshotFlow { tabGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastIndex ->
                    if (lastIndex < 0 || items.isEmpty()) return@collect

                    val rows = (items.size + columns - 1) / columns
                    val lastRow = lastIndex.coerceAtMost(items.size - 1) / columns

                    if (lastRow >= rows - 2) loadMore(cat)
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
                        .padding(top = topInset, bottom = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyHint(text = "暂无榜单", icon = MiuixIcons.Symbol.SoundWave.toImageVector())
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
                    items(items, key = { item -> "$cat#${item.id}" }) { item ->
                        TrendCard(
                            item = item,
                            coverPx = coverPx,
                            onClick = { onOpenBoard(item) },
                            modifier = Modifier.animateItem(),

                            active = page == tab,
                        )
                    }
                    if (loadingMore) {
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
    coverPx: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val scheme = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bounce = rememberChipBounce(interactionSource)
    val cover = remember(item.cover, coverPx) {
        StreamApi.sizedCover(item.cover, coverPx).ifBlank { null }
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
                    maxSize = coverPx,
                    contentDescription = item.name,
                    active = active,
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
