package moe.megurine.music.ui.screens
import moe.megurine.music.ui.effects.ContentFadeMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.LocalRailContentInset
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.Song
import moe.megurine.music.music.WallpaperBackground
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.basic.rememberChipBounce
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.GlassExpandedTopBar
import moe.megurine.music.ui.components.GlassTopBarBandHost
import moe.megurine.music.ui.components.TopBarIcon
import moe.megurine.music.ui.components.rememberGlassTopBarBandStrength
import moe.megurine.music.ui.components.RefreshIndicator
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.effects.ContentFadeState
import moe.megurine.music.ui.effects.contentFade
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.globalTabRowWidth
import moe.megurine.music.ui.utils.isAppDarkTheme
import moe.megurine.music.ui.utils.isTabRowWidthLimited
import moe.megurine.music.ui.utils.artistAlbumColumns
import moe.megurine.music.ui.utils.songColumns
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Album2
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Music2
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val ArtistHeaderGap = 6.dp

private val ArtistBottomReserve = 76.dp

@Composable
fun ArtistScreen(
    artistName: String,
    artistId: String = "",
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onOpenAlbum: (String, String) -> Unit,
    onSearch: () -> Unit,
) {
    val columns = songColumns()
    val albumColumns = artistAlbumColumns()
    val scheme = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    val contentFade = remember { ContentFadeState(emptyList<Unit>()) }
    LaunchedEffect(loading) { if (!loading) contentFade.blink() }
    var artistPic by remember { mutableStateOf("") }
    var resolvedId by remember { mutableStateOf(artistId) }
    var songOffset by remember { mutableIntStateOf(0) }
    var songTotal by remember { mutableIntStateOf(0) }
    var loadingMoreSongs by remember { mutableStateOf(false) }
    var hasMoreSongs by remember { mutableStateOf(true) }

    var albums by remember { mutableStateOf<List<StreamApi.ArtistAlbum>>(emptyList()) }
    var albumOffset by remember { mutableIntStateOf(0) }
    var albumLoading by remember { mutableStateOf(true) }
    var loadingMoreAlbums by remember { mutableStateOf(false) }
    var hasMoreAlbums by remember { mutableStateOf(true) }

    var albumTotal by remember { mutableIntStateOf(0) }
    var infoBrief by remember { mutableStateOf("") }
    var infoSections by remember { mutableStateOf<List<StreamApi.ArtistInfoSection>>(emptyList()) }
    var infoLoading by remember { mutableStateOf(false) }
    var infoLoaded by remember { mutableStateOf(false) }

    val pagerState = rememberPagerState(pageCount = { 3 })
    val songListState = rememberLazyListState()
    val albumGridState = rememberLazyGridState()
    val infoListState = rememberLazyListState()

    val reveal = remember { Animatable(0f) }
    LaunchedEffect(loading) {
        if (!loading) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
    }
    fun itemAlpha(index: Int): Float =
        ((reveal.value - (index * 0.015f).coerceAtMost(0.12f)) / 0.7f).coerceIn(0f, 1f)

    LaunchedEffect(artistName, artistId) {
        loading = true
        albumLoading = true
        songs = emptyList()
        albums = emptyList()
        songOffset = 0
        albumOffset = 0
        hasMoreSongs = true
        hasMoreAlbums = true

        val info = runCatching { StreamApi.artistInfo(artistId, artistName) }.getOrNull()
        val id = info?.id.orEmpty().ifBlank { artistId }
        resolvedId = id
        artistPic = info?.avatar.orEmpty()
        val hot = info?.hotSongs.orEmpty()
        songs = hot.map { StreamApi.asAuto(it) }
        songOffset = hot.size
        songTotal = info?.songCount ?: hot.size
        albumTotal = info?.albumCount ?: 0
        if (infoBrief.isBlank()) infoBrief = info?.brief.orEmpty()

        hasMoreSongs = if (songTotal > 0) songTotal > hot.size else hot.size >= 40
        loading = false

        if (id.isBlank()) {
            albumLoading = false
            hasMoreAlbums = false
            return@LaunchedEffect
        }
        val (firstAlbums, albumMore) = runCatching {
            StreamApi.artistAlbums(id, 0, 30)
        }.getOrDefault(emptyList<StreamApi.ArtistAlbum>() to false)
        albums = firstAlbums
        albumOffset = firstAlbums.size
        hasMoreAlbums = albumMore
        albumLoading = false
    }

    fun loadMoreSongs() {
        if (loadingMoreSongs || !hasMoreSongs || resolvedId.isBlank()) return
        scope.launch {
            loadingMoreSongs = true
            val (more, next) = runCatching {
                StreamApi.artistSongs(resolvedId, songOffset, 100)
            }.getOrDefault(emptyList<Song>() to false)
            val fresh = more.map { StreamApi.asAuto(it) }.filter { s -> songs.none { it.id == s.id } }
            if (fresh.isNotEmpty()) {
                songs = songs + fresh
                songOffset += more.size
            }
            hasMoreSongs = next && fresh.isNotEmpty()
            loadingMoreSongs = false
        }
    }

    fun loadMoreAlbums() {
        if (loadingMoreAlbums || !hasMoreAlbums || resolvedId.isBlank()) return
        scope.launch {
            loadingMoreAlbums = true
            val (more, next) = runCatching {
                StreamApi.artistAlbums(resolvedId, albumOffset, 30)
            }.getOrDefault(emptyList<StreamApi.ArtistAlbum>() to false)
            val fresh = more.filter { a -> albums.none { it.id == a.id } }
            if (fresh.isNotEmpty()) {
                albums = albums + fresh
                albumOffset += more.size
            }
            hasMoreAlbums = next && fresh.isNotEmpty()
            loadingMoreAlbums = false
        }
    }

    LaunchedEffect(pagerState.currentPage, resolvedId) {
        if (pagerState.currentPage != 2) return@LaunchedEffect
        if (infoLoaded || resolvedId.isBlank()) return@LaunchedEffect
        infoLoading = true
        val intro = runCatching { StreamApi.artistIntro(resolvedId) }.getOrNull()
        if (intro != null) {
            if (intro.brief.isNotBlank()) infoBrief = intro.brief
            infoSections = intro.sections
        }
        infoLoaded = true
        infoLoading = false
    }

    LaunchedEffect(songListState, songs.size, hasMoreSongs, loadingMoreSongs) {
        snapshotFlow { songListState.layoutInfo }
            .collect { info ->
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@collect
                if (songs.isNotEmpty() && hasMoreSongs && !loadingMoreSongs &&
                    last >= info.totalItemsCount - 3
                ) {
                    loadMoreSongs()
                }
            }
    }
    LaunchedEffect(albumGridState, albums.size, hasMoreAlbums, loadingMoreAlbums) {
        snapshotFlow { albumGridState.layoutInfo }
            .collect { info ->
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@collect
                if (hasMoreAlbums && !loadingMoreAlbums && last >= info.totalItemsCount - 3) {
                    loadMoreAlbums()
                }
            }
    }

    val cover = remember(artistPic, songs) {
        when {
            artistPic.isNotBlank() -> artistPic
            else -> songs.firstOrNull()?.picId
                ?.let { StreamApi.picUrl(it, CoverSize.MEDIUM.request) } ?: ""
        }.ifBlank { null }
    }

    val scrollBehavior = MiuixScrollBehavior()
    val bandStrength = rememberGlassTopBarBandStrength(
        scrollBehavior = scrollBehavior,
        expandable = true,
    )
    val barScrolled by remember(scrollBehavior) {
        derivedStateOf { scrollBehavior.state.collapsedFraction > 0.001f }
    }

    BackHandler(onBack = onBack)

    val railInset = LocalRailContentInset.current()
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val contentStart = railInset + cutoutPadding.calculateStartPadding(LayoutDirection.Ltr)

    val contentEnd = cutoutPadding.calculateEndPadding(LayoutDirection.Ltr)
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            ArtistTopBar(
                artistName = artistName,
                songCount = songTotal,
                albumCount = albumTotal,
                cover = cover,
                selectedTab = pagerState.currentPage,
                onSelectTab = { index ->
                    scope.launch { pagerState.animateScrollToPage(index) }
                },
                onBack = onBack,
                onSearch = onSearch,
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
                bandStrength = bandStrength,
                scrolled = barScrolled,
            )
        },
    ) { contentPadding ->
        val topBarHeight = contentPadding.calculateTopPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(scheme.surface),
            )
            WallpaperBackground()

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().padding(start = contentStart, end = contentEnd),
                beyondViewportPageCount = 1,
            ) { tab ->

            val infoRevealed = tab == 2 && !infoLoading &&
                (infoBrief.isNotBlank() || infoSections.isNotEmpty())
            val infoAlpha by animateFloatAsState(
                targetValue = when {
                    tab != 2 -> 1f
                    pagerState.currentPage != 2 -> 0f
                    infoRevealed -> 1f
                    else -> 0f
                },
                animationSpec = tween(durationMillis = 260, easing = LinearOutSlowInEasing),
                label = "artistInfoFade",
            )
                if (tab == 1) {
                    LazyVerticalGrid(
                        state = albumGridState,
                        columns = GridCells.Fixed(albumColumns),
                        modifier = Modifier
                            .fillMaxSize()
                            .contentFade(contentFade)
                            .overScrollVertical(onOffsetChanged = { offset ->
                                scrollBehavior.state.overscrollOffset = offset
                            })
                            .then(
                                if (tab == pagerState.currentPage) {
                                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                                } else {
                                    Modifier
                                },
                            )
                            .scrollEndHaptic(hapticFeedbackType = HapticFeedbackType.TextHandleMove),
                        contentPadding = PaddingValues(
                            start = GlassTopAppBarDefaults.HorizontalPadding,
                            end = GlassTopAppBarDefaults.HorizontalPadding,
                            top = topBarHeight + ArtistHeaderGap,
                            bottom = WindowInsets.navigationBars
                                .asPaddingValues().calculateBottomPadding() + ArtistBottomReserve,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (albums.isEmpty()) {
                            if (!albumLoading) {
                                item(key = "artist-album-empty", span = { GridItemSpan(maxLineSpan) }) {
                                    EmptyHint("没有专辑", icon = MiuixIcons.Symbol.Album2.toImageVector())
                                }
                            }
                        } else {
                            items(
                                count = albums.size,
                                key = { index -> albums[index].id },
                            ) { index ->
                                val album = albums[index]
                                AlbumGridCell(
                                    album = album,
                                    onClick = { onOpenAlbum(album.name, album.id) },
                                    modifier = Modifier
                                        .animateItem()
                                        .graphicsLayer { this.alpha = itemAlpha(index) },
                                )
                            }
                        }
                        if (loadingMoreAlbums) {
                            item(key = "artist-album-loading-more", span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    RefreshIndicator(text = "正在加载", size = 20.dp, strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = if (tab == 0) songListState else infoListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = infoAlpha }
                            .contentFade(contentFade)
                            .overScrollVertical(onOffsetChanged = { offset ->
                                scrollBehavior.state.overscrollOffset = offset
                            })
                            .then(
                                if (tab == pagerState.currentPage) {
                                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                                } else {
                                    Modifier
                                },
                            )
                            .scrollEndHaptic(hapticFeedbackType = HapticFeedbackType.TextHandleMove),
                        contentPadding = PaddingValues(
                            top = topBarHeight + ArtistHeaderGap,
                            bottom = WindowInsets.navigationBars
                                .asPaddingValues().calculateBottomPadding() + ArtistBottomReserve,
                        ),
                    ) {
                        if (!loading) {
                            if (tab == 0) {
                                songsContent(
                                    songs = songs,
                                    columns = columns,
                                    alpha = { index -> itemAlpha(index) },
                                    onPlay = onPlay,
                                    onMore = onMore,
                                    loadingMore = loadingMoreSongs,
                                )
                            } else {
                                infoContent(
                                    songCount = songTotal,
                                    albumCount = albumTotal,
                                    brief = infoBrief,
                                    sections = infoSections,
                                    loading = infoLoading,
                                )
                            }
                        }
                    }
                }
            }

            val loadingAlpha by animateFloatAsState(
                targetValue = if (loading) 1f else 0f,
                animationSpec = tween(ContentFadeMillis, easing = FastOutSlowInEasing),
                label = "artistLoadingAlpha",
            )
            if (loadingAlpha > 0.001f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(top = topBarHeight)
                        .graphicsLayer { alpha = loadingAlpha },
                ) {
                    RefreshIndicator(text = "正在刷新")
                }
            }
        }
    }
}

@Composable
private fun ArtistTopBar(
    artistName: String,
    songCount: Int,
    albumCount: Int,
    cover: String?,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    backdrop: LayerBackdrop,
    scrollBehavior: ScrollBehavior,
    bandStrength: () -> Float,
    scrolled: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val advanced = LocalAdvancedMaterialEnabled.current

    GlassTopBarBandHost(
        backdrop = backdrop,
        advanced = advanced,
        strength = bandStrength,
    ) {
        GlassExpandedTopBar(
            title = artistName,
            scrollBehavior = scrollBehavior,
            modifier = modifier.padding(start = LocalRailContentInset.current()),
            navigationIcon = {
                val backAlpha by animateFloatAsState(
                    targetValue = if (scrolled) 1f else 0f,
                    animationSpec = tween(durationMillis = 160, easing = LinearEasing),
                    label = "artistBackGlass",
                )
                Box(modifier = Modifier.size(GlassTopAppBarDefaults.ButtonSize)) {
                    if (backAlpha > 0.002f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = backAlpha },
                        ) {
                            GlassIconButton(
                                onClick = onBack,
                                inheritTopBarMaterial = false,
                                backdrop = backdrop,
                                material = GlassMaterials.puredThinGlass(isAppDarkTheme()),
                                size = GlassTopAppBarDefaults.ButtonSize,
                                shadow = GlassShadows.Regular,
                                stroke = GlassTopAppBarDefaults.buttonStroke(),
                            ) {}
                        }
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onBack,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        TopBarIcon(
                            symbol = MiuixIcons.Symbol.ChevronBackward,
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            actions = {
                val searchAlpha by animateFloatAsState(
                    targetValue = if (scrolled) 1f else 0f,
                    animationSpec = tween(durationMillis = 160, easing = LinearEasing),
                    label = "artistSearchGlass",
                )
                Box(modifier = Modifier.size(GlassTopAppBarDefaults.ButtonSize)) {
                    if (searchAlpha > 0.002f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = searchAlpha },
                        ) {
                            GlassIconButton(
                                onClick = onSearch,
                                inheritTopBarMaterial = false,
                                backdrop = backdrop,
                                material = GlassMaterials.puredThinGlass(isAppDarkTheme()),
                                size = GlassTopAppBarDefaults.ButtonSize,
                                shadow = GlassShadows.Regular,
                                stroke = GlassTopAppBarDefaults.buttonStroke(),
                            ) {}
                        }
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onSearch,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        TopBarIcon(
                            symbol = MiuixIcons.Symbol.Search,
                            contentDescription = "搜索",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
            bottomContent = {
                GlassSegmentedTabRow(
                    tabs = listOf("歌曲", "专辑", "百科"),
                    selectedIndex = selectedTab,
                    onSelect = onSelectTab,
                    backdrop = backdrop,

                    surfaceAlpha = if (advanced) 1f else 0f,
                    trackColor = scheme.onSurface.copy(alpha = 0.06f),
                    modifier = Modifier
                        .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding)
                        .padding(top = 6.dp, bottom = 6.dp)

                        .globalTabRowWidth(isTabRowWidthLimited()),
                )
            },
            expandedContent = {
                ArtistHeader(
                    artistName = artistName,
                    artistPic = cover,
                    songCount = songCount,
                    albumCount = albumCount,
                )
            },
        )
    }
}

@Composable
private fun ArtistHeader(
    artistName: String,
    artistPic: String?,
    songCount: Int,
    albumCount: Int,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetCover(
            url = artistPic,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape),
            corner = 100.dp,
            maxSize = CoverSize.MEDIUM.decode,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = artistName,
                color = scheme.onSurface,
                style = MiuixTheme.textStyles.title3,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (songCount > 0) {
                Text(
                    text = "${songCount}首歌曲",
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    maxLines = 1,
                )
            }
            if (albumCount > 0) {
                Text(
                    text = "${albumCount}张专辑",
                    color = scheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun LazyListScope.songsContent(
    songs: List<Song>,
    columns: Int,
    alpha: (Int) -> Float,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    loadingMore: Boolean,
) {
    if (songs.isEmpty()) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { this.alpha = alpha(0) },
            ) {
                EmptyHint("暂无歌曲", icon = MiuixIcons.Symbol.Music2.toImageVector())
            }
        }
    }
    itemsIndexed(songs.chunked(columns), key = { _, group -> group.first().id }) { groupIndex, group ->
        SongPairRow(
            pair = group,
            startIndex = groupIndex * columns,
            columns = columns,
        ) { index, song ->
            val a = alpha(index)
            TrackRow(
                song = song,
                onClick = { onPlay(songs, index) },
                onMore = { onMore(song) },
                highlightCurrentSong = true,
                showSourceTag = false,
                contentPadding = if (columns == 2) {
                    PaddingValues(vertical = 8.dp)
                } else {
                    PaddingValues(start = 16.dp, top = 8.dp, end = 0.dp, bottom = 8.dp)
                },
                modifier = Modifier.graphicsLayer { this.alpha = a },
            )
        }
    }
    if (loadingMore) {
        item(key = "loading-more-songs") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                RefreshIndicator(text = "正在加载", size = 20.dp, strokeWidth = 2.dp)
            }
        }
    }
}

private fun LazyListScope.infoContent(
    songCount: Int,
    albumCount: Int,
    brief: String,
    sections: List<StreamApi.ArtistInfoSection>,
    loading: Boolean,
) {
    if (brief.isBlank() && sections.isEmpty()) {
        if (!loading) {
            item(key = "artist-info-empty") {
                EmptyHint(
                    text = "没有百科",
                    icon = MiuixIcons.Symbol.Book.toImageVector(),
                )
            }
        }
        return
    }
    item(key = "artist-info-stats") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            ArtistStat(label = "歌曲", value = if (songCount > 0) "$songCount" else "—")
            ArtistStat(label = "专辑", value = if (albumCount > 0) "$albumCount" else "—")
        }
    }
    if (brief.isNotBlank()) {
        item(key = "artist-info-brief") {
            Text(
                text = brief,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 18.dp),
            )
        }
    }

    sections.forEachIndexed { index, section ->
        item(key = "artist-info-section-$index") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 24.dp,
                        end = 24.dp,
                        top = if (index == 0 && brief.isBlank()) 18.dp else 22.dp,
                    ),
            ) {
                if (section.title.isNotBlank()) {
                    Text(
                        text = section.title,
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = section.text,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                )
            }
        }
    }
}

@Composable
private fun ArtistStat(label: String, value: String) {
    Column {
        Text(
            text = value,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun AlbumGridCell(
    album: StreamApi.ArtistAlbum,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bounce = rememberChipBounce(interactionSource)
    Column(
        modifier = modifier
            .chipBounce(bounce)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        NetCover(
            url = StreamApi.sizedCover(album.cover, CoverSize.MEDIUM.request).ifBlank { null },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            corner = 18.dp,
            maxSize = CoverSize.MEDIUM.decode,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = album.name,
            modifier = Modifier.padding(horizontal = 6.dp),
            color = MiuixTheme.colorScheme.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
        )
        if (album.size > 0) {
            Text(
                text = "${album.size}首",
                modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}
