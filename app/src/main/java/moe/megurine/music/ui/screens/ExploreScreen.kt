package moe.megurine.music.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import kotlin.math.roundToInt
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.RefreshIndicator
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.basic.rememberChipBounce
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.megurine.music.music.CoverSize
import androidx.compose.ui.text.font.FontWeight
import top.yukonga.miuix.kmp.icon.extended.Album
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.ContactsCircle
import top.yukonga.miuix.kmp.icon.glass.Music1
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
import moe.megurine.music.ui.utils.contentFraction
import moe.megurine.music.ui.utils.songColumns
import top.yukonga.miuix.kmp.utils.overScrollVertical
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.interaction.collectIsPressedAsState
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassAlpha
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.glass.OverseasMusic
import top.yukonga.miuix.kmp.icon.glass.HealthyPhoneUsage
import top.yukonga.miuix.kmp.icon.glass.Data

internal val SectionGap = 12.dp

private val PlayBarTopReserve = 133.dp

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
    // 内容左右内缩：起始侧含侧栏 + 摄像头避让，结束侧含右侧摄像头避让。
    // 这里由页面自己加内缩（而不是外层统一 padding），"猜你想听"行才能铺满整屏左右滑动。
    contentStartInset: Dp = 0.dp,
    contentEndInset: Dp = 0.dp,
) {
    val scheme = MiuixTheme.colorScheme
    val history by MusicLibrary.history.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val favorites by MusicLibrary.favorites.collectAsState()

    val recommendPool = remember(history, playlists) {
        (history + playlists.flatMap { it.songs }).distinctBy { it.id }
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
            val c = s.cover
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

    Box(
        modifier = modifier
            .fillMaxSize()

            .overScrollVertical(onOffsetChanged = { offset -> scrollBehavior?.state?.overscrollOffset = offset })
            .then(scrollBehavior?.let { Modifier.nestedScroll(it.nestedScrollConnection) } ?: Modifier),
    ) {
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
                    .verticalScroll(rememberScrollState())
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
                                icon = MiuixIcons.Glass.OverseasMusic,
                                title = "还没有推荐歌曲",
                                subtitle = "多听几首歌，我们会为你生成专属推荐",
                            )
                        }
                    } else {
                        LazyRow(
                            state = recommendRowState,
                            // 不跟随外层内缩：整行铺满屏幕宽度，滑动时可以钻到侧栏下方（侧栏绘制在上层）。
                            // 内容仍从侧栏右侧开始，右侧留出摄像头避让。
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
                        covers = favorites.take(3).mapNotNull { it.cover },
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
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding, end = endPadding)
            .clip(shape)
            .background(Color(0xFF0B0908))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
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
                    imageVector = MiuixIcons.Glass.Data,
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
                    imageVector = MiuixIcons.Glass.HealthyPhoneUsage,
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
                maxSize = CoverSize.MEDIUM.decode,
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp),
    ) {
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
                    icon = MiuixIcons.ContactsCircle,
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
                    icon = MiuixIcons.Album,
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
                    icon = MiuixIcons.Album,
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
            icon = MiuixIcons.Glass.Music1,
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
                ) { index, song ->
                    TrackRow(
                        song = song,
                        onClick = { onPlaySongs(songs, index) },
                        onMore = { onMore(song) },
                        contentPadding = PaddingValues(
                            horizontal = if (columns == 2) 8.dp else 0.dp,
                            vertical = 8.dp,
                        ),
                        moreAlignEnd = true,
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
            .padding(horizontal = 0.dp, vertical = 8.dp),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.songCount > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${artist.songCount} 首歌曲",
                    color = scheme.onSurfaceSecondary,
                    fontSize = 12.sp,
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 0.dp, vertical = 8.dp),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = album.artist.ifBlank { "未知艺人" },
                color = scheme.onSurfaceSecondary,
                fontSize = 12.sp,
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
            .padding(horizontal = 0.dp, vertical = 8.dp),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(playlist.creator.ifBlank { "网易云音乐" })
                    if (playlist.trackCount > 0) append(" · ${playlist.trackCount} 首")
                },
                color = scheme.onSurfaceSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !adding,
                    onClick = onAdd,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = MiuixIcons.Add,
                contentDescription = "添加到歌单",
                modifier = Modifier.size(22.dp).graphicsLayer { alpha = if (adding) 0.35f else 1f },
                colorFilter = ColorFilter.tint(scheme.onSurfaceSecondary),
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
            url = song.cover.ifBlank { null },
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
                    url = song.cover.ifBlank { null },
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
    val scheme = MiuixTheme.colorScheme

    val chipBg = scheme.surfaceContainer.copy(alpha = cardGlassAlpha())

    var removingKeywords by remember { mutableStateOf(setOf<String>()) }
    val clearScope = rememberCoroutineScope()
    LaunchedEffect(history) {
        if (removingKeywords.isNotEmpty()) {
            removingKeywords = removingKeywords.intersect(history.toSet())
        }
    }

    val clearAlpha = remember { Animatable(1f) }
    LaunchedEffect(clearing) {
        if (!clearing) {
            clearAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        clearAlpha.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
        onClearFinished()
    }
    val columns = songColumns()
    val fraction = contentFraction(columns)
    val sidePad = if (columns == 2) 0.dp else 28.dp
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .fillMaxWidth(fraction)
            .verticalScroll(rememberScrollState())
            .padding(top = topPadding + 8.dp, bottom = 140.dp),
    ) {
        Text(
            text = "搜索历史",
            color = scheme.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = sidePad, end = sidePad, bottom = 16.dp),
        )
        if (history.isEmpty()) {
            Text(
                text = "暂无搜索历史",
                color = scheme.onSurfaceSecondary.copy(alpha = 0.75f),
                fontSize = 14.sp,
                modifier = Modifier.padding(start = sidePad),
            )
        } else {

            Box(modifier = Modifier.graphicsLayer { alpha = clearAlpha.value }) {
            Column {
            FlowRow(
                modifier = Modifier.padding(start = sidePad, end = if (columns == 2) sidePad else 18.dp),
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
            Spacer(Modifier.height(28.dp))
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val clearInteraction = remember { MutableInteractionSource() }
                val clearBounce = rememberChipBounce(clearInteraction)
                Box(
                    modifier = Modifier
                        .chipBounce(clearBounce)
                        .clip(RoundedCornerShape(20.dp))
                        .background(chipBg)
                        .clickable(
                            interactionSource = clearInteraction,
                            indication = null,
                            onClick = {

                                clearScope.launch {
                                    delay(120)
                                    onClear()
                                }
                            },
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "清除所有",
                        color = scheme.primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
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

    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val w = (placeable.width * (1f - p)).roundToInt()
                layout(w, placeable.height) {

                    placeable.placeRelative(0, 0)
                }
            },
    ) {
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
