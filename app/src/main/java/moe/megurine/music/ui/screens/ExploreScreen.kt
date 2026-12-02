package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.R
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.Song
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.RefreshIndicator
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.basic.rememberChipBounce
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Album2
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.Data
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.HealthyPhoneUsage
import top.yukonga.miuix.kmp.icon.symbol.Music2
import top.yukonga.miuix.kmp.icon.symbol.OverseasMusic
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.megurine.music.music.CoverSize
import androidx.compose.ui.text.font.FontWeight
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.CoverLoader
import moe.megurine.music.music.StreamApi.SearchAlbum
import moe.megurine.music.music.StreamApi.SearchArtist
import moe.megurine.music.music.StreamApi.SearchPlaylist
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import moe.megurine.music.music.SearchHistoryStore
import moe.megurine.music.music.StreamApi
import moe.megurine.music.music.TrendStore
import moe.megurine.music.ui.utils.contentFraction
import moe.megurine.music.ui.utils.songColumns
import top.yukonga.miuix.kmp.utils.overScrollVertical
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.interaction.collectIsPressedAsState
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import top.yukonga.miuix.kmp.basic.Card

internal val SectionGap = 12.dp

private val PlayBarTopReserve = 133.dp

private val GenreKeywords = listOf(
    "摇滚", "民谣", "电子", "说唱", "嘻哈", "爵士", "古典", "流行",
    "金属", "后摇", "R&B", "ACG", "古风", "轻音乐",
)


private fun inferGenreKeyword(songs: List<Song>): String? {
    val text = songs.joinToString(" ") { song ->
        "${song.name} ${song.album} ${song.artists.joinToString(" ")}"
    }
    val hit = GenreKeywords.firstOrNull { text.contains(it, ignoreCase = true) } ?: return null
    return "$hit 歌曲"
}

private object RecommendStore {
    val ids = MutableStateFlow<List<String>?>(null)
}

@Composable
fun ExploreScreen(
    onPlaySongs: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String, String, String) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenRadio: () -> Unit = {},
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    active: Boolean = true,
    scrollBehavior: ScrollBehavior? = null,
    
    
    contentStartInset: Dp = 0.dp,
    contentEndInset: Dp = 0.dp,
) {
    val scheme = MiuixTheme.colorScheme
    val history by MusicLibrary.history.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val favorites by MusicLibrary.favorites.collectAsState()

    
    val excludedRankingIds by TrendStore.rankingExclusions.collectAsState()
    val localPool = remember(history, playlists, favorites, excludedRankingIds) {
        (history + favorites + playlists.flatMap { it.songs })
            .distinctBy { it.id }
            // Radio-only tracks are not a usable taste signal: they inject an unrelated (often
            // foreign-language) genre into the seeds and cannot resolve artist/album lookups.
            .filterNot { it.isRadio }
            .filterNot { it.id in excludedRankingIds }
    }
    var expandedPool by remember { mutableStateOf<List<Song>>(emptyList()) }

    
    LaunchedEffect(localPool, excludedRankingIds) {
        if (localPool.isEmpty()) {
            expandedPool = emptyList()
            return@LaunchedEffect
        }
        val seeds = localPool.take(12)
        val extra = LinkedHashMap<String, Song>()
        seeds.mapNotNull { it.artistIds.firstOrNull() }
            .distinct()
            .take(3)
            .forEach { artistId ->
                runCatching { StreamApi.artistSongs(artistId, 0, 20).first }
                    .getOrDefault(emptyList())
                    .take(8)
                    .forEach { extra[it.id] = it }
            }
        seeds.mapNotNull { it.albumId.takeIf { id -> id.isNotBlank() } }
            .distinct()
            .take(2)
            .forEach { albumId ->
                runCatching { StreamApi.albumInfo(albumId)?.songs.orEmpty() }
                    .getOrDefault(emptyList())
                    .take(8)
                    .forEach { extra[it.id] = it }
            }
        inferGenreKeyword(seeds)?.let { keyword ->
            runCatching { StreamApi.searchNetease(keyword, 20) }
                .getOrDefault(emptyList())
                .take(10)
                .forEach { extra[it.id] = it }
        }
        expandedPool = extra.values
            .filterNot { it.id in excludedRankingIds }
            .filter { song -> localPool.none { it.id == song.id } }
    }

    val recommendPool = remember(localPool, expandedPool) {
        (localPool + expandedPool).distinctBy { it.id }
    }
    val poolById = remember(recommendPool) { recommendPool.associateBy { it.id } }

    val recommendedIds by RecommendStore.ids.collectAsState()
    val recommendSongs: List<Song> = remember(recommendedIds, poolById) {
        recommendedIds?.mapNotNull { poolById[it] }.orEmpty()
    }

    val refreshScope = rememberCoroutineScope()
    val pullState = rememberPullToRefreshState()
    var refreshing by remember { mutableStateOf(false) }

    val recommendRowState = rememberLazyListState()

    fun refreshRecommend() {
        if (refreshing) return

        val snapshot = recommendPool
        refreshing = true
        refreshScope.launch {

            delay(420)
            if (snapshot.isNotEmpty()) {
                RecommendStore.ids.value = snapshot.shuffled().take(10).map { it.id }
            }
            refreshing = false
        }
    }

    LaunchedEffect(recommendPool) {
        if (recommendPool.isEmpty() || recommendSongs.isNotEmpty()) return@LaunchedEffect
        RecommendStore.ids.value = recommendPool.shuffled().take(10).map { it.id }
    }

    LaunchedEffect(recommendSongs) {
        recommendSongs.forEach { s ->
            // Same normalised URL the card asks for, so the warm-up lands on the exact cache key.
            val c = StreamApi.coverUrl(s, CoverSize.MEDIUM.request)
            if (c.isNotBlank()) CoverLoader.pin(c, CoverSize.MEDIUM.decode)
        }
    }

    val columns = songColumns()
    val fraction = contentFraction(columns)

    val titlePad = 26.dp
    val cardPad = 20.dp
    val titleStart = titlePad + contentStartInset
    val titleEnd = titlePad + contentEndInset
    val cardStart = cardPad + contentStartInset
    val cardEnd = cardPad + contentEndInset

    val cardShape = rememberSquircleShape(20.dp)
    val cardColors = cardGlassColors()
    val pageScrollState = rememberScrollState()

        Box(
        modifier = modifier
            .fillMaxSize()

            .then(scrollBehavior?.let { Modifier.nestedScroll(it.nestedScrollConnection) } ?: Modifier),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
        // Landscape only: the pull indicator used to push the whole page down while pulling, which
        // shifted the page snapshot the top blur band samples and made the band look misaligned.
        // Pinning the content keeps the page still; while an actual refresh runs the indicator is
        // allowed to push again so it stays visible.
        val pinContent = LocalConfiguration.current.let {
            it.screenWidthDp > it.screenHeightDp
        } && !refreshing && pageScrollState.value > 0
        PullToRefresh(
            isRefreshing = refreshing,
            onRefresh = { refreshRecommend() },
            pullToRefreshState = pullState,

            contentPadding = PaddingValues(top = topInset),
            refreshTexts = listOf("下拉刷新推荐", "松开刷新推荐", "正在为你重新推荐", "推荐已更新"),
            refreshTextStyle = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (pinContent) Modifier.cancelRefreshPush(fullHeightPx) else Modifier)
                    .overScrollVertical(onOffsetChanged = { offset -> scrollBehavior?.state?.overscrollOffset = offset })
                    .verticalScroll(pageScrollState)
                    .padding(
                        top = topInset + 4.dp,
                        bottom = PlayBarTopReserve + 24.dp,
                    ),
            ) {

                SectionHeading(
                    text = "猜你想听",
                    horizontalPadding = 0.dp,
                    startPadding = titleStart,
                    endPadding = titleEnd,
                )

                AnimatedContent(
                    targetState = recommendSongs.isEmpty(),
                    transitionSpec = {
                        (
                            fadeIn(animationSpec = tween(260)) + slideInVertically(
                                animationSpec = tween(260, easing = FastOutSlowInEasing),
                            ) { h -> h / 10 }
                            ).togetherWith(
                            fadeOut(animationSpec = tween(170)),
                        ).using(
                            SizeTransform(clip = false) { _, _ ->
                                tween(300, easing = FastOutSlowInEasing)
                            },
                        )
                    },
                    label = "recommendSection",
                ) { empty ->
                    if (empty) {
                        Card(
                            cornerRadius = 20.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = cardStart, end = cardEnd)
                                .cardGlass(cardShape),
                            insideMargin = PaddingValues(16.dp),
                            colors = cardColors,
                        ) {
                            ExploreEmptyCard(
                                icon = MiuixIcons.Symbol.OverseasMusic.toImageVector(),
                                title = "还没有推荐歌曲",
                                subtitle = "多听几首歌，我们会为你生成专属推荐",
                            )
                        }
                    } else {
                        LazyRow(
                            state = recommendRowState,
                            
                            
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(start = cardStart, end = cardEnd),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(recommendSongs, key = { _, s -> s.id }) { index, song ->
                                RecommendCard(
                                    song = song,

                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(320, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(200, easing = FastOutSlowInEasing),
                                        placementSpec = null,
                                    ),
                                ) { onPlaySongs(recommendSongs, index) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                SectionHeading(
                    text = "电台模式",
                    horizontalPadding = 0.dp,
                    startPadding = titleStart,
                    endPadding = titleEnd,
                )

                RadioModeCard(
                    onOpen = onOpenRadio,
                    startPadding = cardStart,
                    endPadding = cardEnd,
                )

                Spacer(Modifier.height(20.dp))

                SectionHeading(
                    text = "我喜欢的歌曲",
                    horizontalPadding = 0.dp,
                    startPadding = titleStart,
                    endPadding = titleEnd,
                )
                Card(
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = cardStart, end = cardEnd)
                        .cardGlass(cardShape),

                    insideMargin = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 0.dp),
                    colors = cardColors,
                ) {
                    FavoritesCard(
                        hasSongs = favorites.isNotEmpty(),
                        count = favorites.size,
                        covers = favorites.take(3).mapNotNull {
                            StreamApi.coverUrl(it, CoverSize.SMALL.request).ifBlank { null }
                        },
                        onOpen = onOpenFavorites,
                    )
                }

                Spacer(Modifier.height(20.dp))

                SectionHeading(
                    text = "我的音乐库",
                    horizontalPadding = 0.dp,
                    startPadding = titleStart,
                    endPadding = titleEnd,
                )
                Card(
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = cardStart, end = cardEnd)
                        .cardGlass(cardShape),
                    insideMargin = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 0.dp),
                    colors = cardColors,
                ) {
                    MusicLibraryCard(onOpen = onOpenDownloads)
                }
            }
        }
        }
    }
}

/**
 * Cancels the pull-to-refresh header push: the content is measured against the full container
 * height and placed back at the top, so a growing refresh indicator never moves the page.
 */
private fun Modifier.cancelRefreshPush(fullHeightPx: Float): Modifier = layout { measurable, constraints ->
    val available = constraints.maxHeight
    if (available == Constraints.Infinity) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
    val shift = (fullHeightPx - available).coerceAtLeast(0f)
    val placeable = measurable.measure(
        constraints.copy(minHeight = 0, maxHeight = fullHeightPx.roundToInt()),
    )
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(0, -shift.roundToInt())
    }
}

@Composable
private fun SectionHeading(
    text: String,
    horizontalPadding: Dp = 0.dp,
    startPadding: Dp = horizontalPadding,
    endPadding: Dp = horizontalPadding,
) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = startPadding, end = endPadding, top = 4.dp, bottom = 12.dp),
    )
}

@Composable
private fun ExploreEmptyCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Image(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.disabledOnSecondaryVariant),
        )
        Spacer(Modifier.height(14.dp))
        Text(text = title, color = MiuixTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(text = subtitle, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 13.sp)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = actionText,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onAction,
                ),
            )
        }
    }
}


@Composable
private fun RadioModeCard(
    onOpen: () -> Unit,
    startPadding: Dp = 20.dp,
    endPadding: Dp = 20.dp,
) {
    val shape = rememberSquircleShape(20.dp)
    
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bounce = rememberChipBounce(interactionSource)
    val highlightAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.12f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 600f),
        label = "radioCardHighlight",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding, end = endPadding)
            .chipBounce(bounce)
            .clip(shape)
            .background(Color(0xFF0B0908))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onOpen,
            ),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_radio_card_bg),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.White.copy(alpha = highlightAlpha)),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {

            Spacer(Modifier.height(42.dp))
            Image(
                painter = painterResource(R.drawable.ic_listen_moe_wordmark),
                contentDescription = "LISTEN.moe",
                modifier = Modifier.height(26.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "不知道听什么？点击收听 LISTEN.moe 吧",
                color = Color(0xFFF6EADA).copy(alpha = 0.8f),
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun MusicLibraryCard(onOpen: () -> Unit) {
    val scheme = MiuixTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Image(
                    imageVector = MiuixIcons.Symbol.Data.toImageVector(),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    colorFilter = ColorFilter.tint(scheme.disabledOnSecondaryVariant),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "管理我的音乐库",
                    color = scheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "管理下载文件夹和 WebDAV 服务器里的歌曲",
                    color = scheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(scheme.onSurface.copy(alpha = 0.12f)),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = "查看音乐库",
                color = scheme.primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun FavoritesCard(
    hasSongs: Boolean,
    count: Int,
    covers: List<String>,
    onOpen: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Image(
                    imageVector = MiuixIcons.Symbol.HealthyPhoneUsage.toImageVector(),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    colorFilter = ColorFilter.tint(scheme.disabledOnSecondaryVariant),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (hasSongs) "共${count}首收藏歌曲" else "还没有喜欢的歌曲",
                    color = scheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (hasSongs) "点击管理收藏的歌曲" else "快收藏几首喜欢的歌曲吧",
                    color = scheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
            }
            if (covers.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                FavoritesCoverStack(covers)
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(scheme.onSurface.copy(alpha = 0.12f)),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clickable(
                    enabled = hasSongs,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = "查看收藏",

                color = if (hasSongs) scheme.primary else scheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun FavoritesCoverStack(covers: List<String>) {
    if (covers.isEmpty()) return

    val specs = listOf(
        Triple(64.dp, 84.dp, 0.dp),
        Triple(53.dp, 70.dp, 22.dp),
        Triple(43.dp, 57.dp, 18.dp),
    ).take(covers.size)

    val offsets = specs.indices.map { i ->
        var x = 0.dp
        for (k in 1..i) x += specs[k - 1].first - specs[k].first + specs[k].third
        x
    }
    val totalWidth = offsets.last() + specs.last().first

    Box(modifier = Modifier.width(totalWidth).height(84.dp)) {

        for (i in specs.indices.reversed()) {
            val (w, h, _) = specs[i]
            StackCover(
                url = covers.getOrNull(i),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = offsets[i])
                    .size(w, h),
            )
        }
    }
}

@Composable
private fun StackCover(url: String?, modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer),
    ) {
        if (!url.isNullOrBlank()) {
            NetCover(
                url = url,
                modifier = Modifier.fillMaxSize(),
                corner = 10.dp,
                // Same decode size as the song rows, so these thumbnails hit the cache those rows
                // already filled instead of decoding a fresh, larger copy.
                maxSize = CoverSize.SMALL.decode,
            )
        }
    }
}

@Composable
internal fun SearchResults(
    category: Int,
    songs: List<Song>,
    artists: List<SearchArtist>,
    albums: List<SearchAlbum>,
    playlists: List<SearchPlaylist>,
    loading: Boolean,
    listStates: List<androidx.compose.foundation.lazy.LazyListState>,
    topPadding: Dp,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onOpenArtist: (String, String) -> Unit,
    onOpenAlbum: (String, String, String) -> Unit,
    onOpenPlaylist: (SearchPlaylist) -> Unit,
    onAddPlaylist: (SearchPlaylist) -> Unit,
    addingPlaylistIds: Set<String>,
    onLoadMoreSongs: () -> Unit,
    loadingMoreSongs: Boolean,
    onLoadMorePlaylists: () -> Unit,
    loadingMorePlaylists: Boolean,
) {
    val contentPadding = PaddingValues(

        top = topPadding,
        bottom = androidx.compose.foundation.layout.WindowInsets.navigationBars
            .asPaddingValues().calculateBottomPadding() + PlayBarTopReserve + SectionGap,
    )
    val songState = listStates.getOrNull(0) ?: rememberLazyListState()
    val artistState = listStates.getOrNull(1) ?: rememberLazyListState()
    val albumState = listStates.getOrNull(2) ?: rememberLazyListState()
    val playlistState = listStates.getOrNull(3) ?: rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        when (category) {
            0 -> SongResultList(
                songs = songs,
                loading = loading,
                listState = songState,
                contentPadding = contentPadding,
                onPlaySongs = onPlaySongs,
                onMore = onMore,
                onLoadMore = onLoadMoreSongs,
                loadingMore = loadingMoreSongs,
            )

            1 -> if (artists.isEmpty() && !loading) {
                EmptyHint(
                    text = "没有找到相关歌手",
                    centered = true,
                    icon = MiuixIcons.Symbol.ContactsCircle.toImageVector(),
                )
            } else {
                LazyColumn(
                    state = artistState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                ) {
                    items(artists, key = { it.id }) { a ->
                        ArtistResultRow(artist = a, onClick = { onOpenArtist(a.name, a.id) })
                    }
                }
            }

            2 -> if (albums.isEmpty() && !loading) {
                EmptyHint(
                    text = "没有找到相关专辑",
                    centered = true,
                    icon = MiuixIcons.Symbol.Album2.toImageVector(),
                )
            } else {
                LazyColumn(
                    state = albumState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                ) {
                    items(albums, key = { it.id }) { al ->
                        AlbumResultRow(album = al, onClick = { onOpenAlbum(al.name, al.artist, al.id) })
                    }
                }
            }

            3 -> if (playlists.isEmpty() && !loading) {
                EmptyHint(
                    text = "没有找到相关歌单",
                    centered = true,
                    icon = MiuixIcons.Symbol.Album2.toImageVector(),
                )
            } else {
                LazyColumn(
                    state = playlistState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                ) {
                    items(playlists, key = { it.id }) { p ->
                        PlaylistResultRow(
                            playlist = p,
                            adding = p.id in addingPlaylistIds,
                            onClick = { onOpenPlaylist(p) },
                            onAdd = { onAddPlaylist(p) },
                        )
                    }
                    if (loadingMorePlaylists) {
                        item(key = "loadingMorePlaylists") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                RefreshIndicator(text = "正在加载", size = 20.dp, strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SongResultList(
    songs: List<Song>,
    loading: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    contentPadding: PaddingValues,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onLoadMore: () -> Unit,
    loadingMore: Boolean,
) {
    val columns = songColumns()
    if (songs.isEmpty() && !loading) {
        EmptyHint(
            text = "没有找到相关歌曲",
            centered = true,
            icon = MiuixIcons.Symbol.Music2.toImageVector(),
        )
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            itemsIndexed(songs.chunked(columns), key = { _, group -> group.first().id }) { groupIndex, group ->
                SongPairRow(
                    pair = group,
                    startIndex = groupIndex * columns,
                    columns = columns,
                    // 搜索结果列表不再由外层补 24dp，改由行自身与 SongPairRow 的边界补偿给出 16dp / 0dp。
                    cellHorizontalPadding = 0.dp,
                ) { index, song ->
                    TrackRow(
                        song = song,
                        onClick = { onPlaySongs(songs, index) },
                        onMore = { onMore(song) },
                        contentPadding = if (columns == 2) {
                            PaddingValues(vertical = 8.dp)
                        } else {
                            PaddingValues(start = 16.dp, top = 8.dp, end = 0.dp, bottom = 8.dp)
                        },
                    )
                }
            }
            if (loadingMore) {
                item(key = "loadingMore") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        RefreshIndicator(text = "正在加载", size = 20.dp, strokeWidth = 2.dp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArtistResultRow(artist: SearchArtist, onClick: () -> Unit) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(start = 16.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetCover(
            url = artist.avatar.ifBlank { null },
            modifier = Modifier.size(48.dp),
            corner = 100.dp,
            maxSize = CoverSize.SMALL.decode,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                color = scheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.songCount > 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${artist.songCount} 首歌曲",
                    color = scheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun AlbumResultRow(album: SearchAlbum, onClick: () -> Unit) {
    val scheme = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bounce = rememberChipBounce(interactionSource)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .chipBounce(bounce)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(start = 16.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetCover(
            url = album.cover.ifBlank { null },
            modifier = Modifier.size(48.dp),
            corner = 100.dp,
            maxSize = CoverSize.SMALL.decode,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name,
                color = scheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = album.artist.ifBlank { "未知艺人" },
                color = scheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun PlaylistResultRow(
    playlist: SearchPlaylist,
    adding: Boolean,
    onClick: () -> Unit,
    onAdd: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    var fallbackCover by remember(playlist.id) { mutableStateOf("") }
    LaunchedEffect(playlist.id, playlist.cover) {
        fallbackCover = if (playlist.cover.isBlank()) {
            StreamApi.playlistFirstCover(playlist.id)
        } else {
            ""
        }
    }
    val cover = remember(playlist.cover, fallbackCover) {
        StreamApi.sizedCover(
            playlist.cover.ifBlank { fallbackCover },
            CoverSize.SMALL.request,
        ).ifBlank { null }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            // 加号图标右边缘对齐搜索框右侧圆形 X 按钮的右边缘：
            // X 按钮距屏幕 12dp（GlassTopAppBarDefaults.HorizontalPadding），
            // 加号 24dp 居中于 40dp 槽位，槽位右留 4dp 时图标右边缘正好也是 12dp。
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetCover(
            url = cover,
            modifier = Modifier.size(48.dp),
            corner = 12.dp,
            maxSize = CoverSize.SMALL.decode,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = scheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(playlist.creator.ifBlank { "网易云音乐" })
                    if (playlist.trackCount > 0) append(" · ${playlist.trackCount} 首")
                },
                color = scheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !adding,
                    onClick = onAdd,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = "添加到歌单",
                modifier = Modifier.size(24.dp).graphicsLayer { alpha = if (adding) 0.35f else 1f },
                colorFilter = ColorFilter.tint(scheme.onSurface),
            )
        }
    }
}

@Composable
private fun RecommendCard(
    song: Song,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val advancedMaterial = LocalAdvancedMaterialEnabled.current

    val bounce = rememberChipBounce(interactionSource)
    // Normalised the way every list row does it: the plain `song.cover` can be an expired CDN URL
    // and, when blank, leaves songs that only have a `picId` without any cover at all — so the card
    // missed the disk cache the rest of the app already filled under this key.
    val coverUrl = remember(song.cover, song.picId) {
        StreamApi.coverUrl(song, CoverSize.MEDIUM.request).ifBlank { null }
    }
    val highlightAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.12f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 600f),
        label = "recommendCardHighlight",
    )
    Box(
        modifier = modifier
            .width(200.dp)
            .height(280.dp)
            .chipBounce(bounce)
            .squircleClip(20.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        NetCover(
            url = coverUrl,
            modifier = Modifier.fillMaxSize(),
            corner = 0.dp,
            maxSize = CoverSize.MEDIUM.decode,
            pinned = true,
        )
        if (advancedMaterial) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .blur(38.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.58f to Color.Transparent,
                                    0.74f to Color.Black,
                                    1.0f to Color.Black,
                                )
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                NetCover(
                    url = coverUrl,
                    modifier = Modifier.fillMaxSize(),
                    corner = 0.dp,
                    maxSize = CoverSize.MEDIUM.decode,
                    pinned = true,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.45f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = if (advancedMaterial) 0.40f else 0.62f),
                        )
                    )
                ),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = highlightAlpha)),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
        ) {
            Text(
                text = song.name,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = song.artistText,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchHistorySection(
    history: List<String>,
    topPadding: Dp,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    clearing: Boolean = false,
    onClearFinished: () -> Unit = {},
) {
    
    val headerAlpha = remember { Animatable(1f) }
    val clearAlpha = remember { Animatable(1f) }
    var present by remember { mutableStateOf(history.isNotEmpty() || clearing) }
    LaunchedEffect(history.isEmpty(), clearing) {
        when {
            history.isNotEmpty() -> {
                present = true
                headerAlpha.snapTo(1f)
                if (!clearing) clearAlpha.snapTo(1f)
            }

            
            clearing -> present = true

            clearAlpha.value <= 0f -> present = false

            else -> {
                headerAlpha.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
                present = false
                headerAlpha.snapTo(1f)
            }
        }
    }
    if (!present) return

    val scheme = MiuixTheme.colorScheme
    
    val chipBg = scheme.surfaceContainerHigh
    
    val headerColor = scheme.onSurface
    val hPad = GlassTopAppBarDefaults.HorizontalPadding
    val headerPad = 26.dp

    var removingKeywords by remember { mutableStateOf(setOf<String>()) }
    val clearScope = rememberCoroutineScope()
    LaunchedEffect(history) {
        if (removingKeywords.isNotEmpty()) {
            removingKeywords = removingKeywords.intersect(history.toSet())
        }
    }

    
    LaunchedEffect(clearing) {
        if (!clearing) {
            if (history.isNotEmpty()) clearAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        clearAlpha.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
        onClearFinished()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            
            .graphicsLayer { alpha = clearAlpha.value }
            .padding(top = topPadding + 8.dp, bottom = 140.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = headerAlpha.value }
                .padding(horizontal = headerPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "搜索历史",
                color = headerColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            val clearInteraction = remember { MutableInteractionSource() }
            Icon(
                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                contentDescription = "清除搜索历史",
                tint = headerColor,
                modifier = Modifier
                    .size(20.dp)
                    .clickable(
                        interactionSource = clearInteraction,
                        indication = null,
                        enabled = !clearing,
                        onClick = {
                            clearScope.launch {
                                delay(120)
                                onClear()
                            }
                        },
                    ),
            )
        }
        Spacer(Modifier.height(16.dp))
        Box {
            FlowRow(
                modifier = Modifier.padding(horizontal = hPad),
                horizontalArrangement = Arrangement.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                history.forEach { keyword ->
                    key(keyword) {
                        HistoryChip(
                            keyword = keyword,
                            removing = keyword in removingKeywords,
                            chipBg = chipBg,
                            onPick = { onPick(keyword) },
                            onLongClick = {
                                if (keyword !in removingKeywords) {
                                    removingKeywords = removingKeywords + keyword
                                }
                            },
                            onGone = { SearchHistoryStore.remove(keyword) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryChip(
    keyword: String,
    removing: Boolean,
    chipBg: Color,
    onPick: () -> Unit,
    onLongClick: () -> Unit,
    onGone: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme

    val progress = remember { Animatable(0f) }
    LaunchedEffect(removing) {
        if (removing) {
            progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            onGone()
        }
    }

    val p = progress.value
    val interactionSource = remember { MutableInteractionSource() }
    val bounce = rememberChipBounce(interactionSource)

    
    
    Box {
        Row(

            modifier = Modifier.graphicsLayer { alpha = 1f - p },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(

                modifier = Modifier
                    .height(40.dp)
                    .graphicsLayer {
                        val s = bounce.scale.value * (1f - p)
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .background(chipBg)
                    .combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { if (!removing) onPick() },
                        onLongClick = { if (!removing) onLongClick() },
                    )
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = keyword,
                    color = scheme.onSurface,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(10.dp))
        }
    }
}
