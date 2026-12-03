package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.basic.rememberChipBounce
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.RefreshIndicator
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
    val columns = artistAlbumColumns()

    val cardStart = 20.dp + contentStartInset
    val cardEnd = 20.dp + contentEndInset

    
    
    LaunchedEffect(Unit) {
        loading = true
        chartItems = runCatching { StreamApi.chartBoards() }.getOrDefault(emptyList())
        rankingItems = runCatching { StreamApi.rankingBoards() }.getOrDefault(emptyList())
        loading = false
    }

    
    AnimatedContent(
        targetState = selectedTab,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            val forward = targetState > initialState
            val enter = slideInHorizontally(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
            ) { width -> if (forward) width else -width } + fadeIn(tween(220))
            val exit = slideOutHorizontally(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
            ) { width -> if (forward) -width / 3 else width / 3 } + fadeOut(tween(180))
            enter togetherWith exit
        },
        label = "trendTabSlide",
    ) { tab ->
        val items = if (tab == 0) chartItems else rankingItems
        val tabGridState = rememberLazyGridState()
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
                            
                            if (tab == selectedTab) {
                                scrollBehavior?.state?.overscrollOffset = offset
                            }
                        })
                        .then(
                            if (tab == selectedTab && scrollBehavior != null) {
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
                    items(items, key = { "$tab#${it.id}" }) { item ->
                        TrendCard(
                            item = item,
                            onClick = { onOpenBoard(item) },
                            modifier = Modifier.animateItem(),
                        )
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
