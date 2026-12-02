package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import moe.megurine.music.music.LocalSongs
import moe.megurine.music.music.Song
import moe.megurine.music.music.WebDavApi
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.components.GlassMenuOption
import moe.megurine.music.ui.components.GlassMenuSection
import moe.megurine.music.ui.components.GlassMenuSectionsPopup
import moe.megurine.music.ui.components.SelectionAction
import moe.megurine.music.ui.components.SelectionBarState
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.utils.LibrarySortKey
import moe.megurine.music.ui.utils.globalTabRowWidth
import moe.megurine.music.ui.utils.isTabRowWidthLimited
import moe.megurine.music.ui.utils.songColumns
import moe.megurine.music.ui.utils.sortedForLibrary
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import moe.megurine.music.ui.glass.GlassContextBridge
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme


private val TabRowBottomGap = 6.dp


@Composable
fun LibraryScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onSelectionChange: (SelectionBarState?) -> Unit = {},
    onBatchAddToPlaylist: (List<Song>) -> Unit = {},
    onBatchAddToQueue: (List<Song>) -> Unit = {},
    onRequestDelete: (List<Song>) -> Unit = {},
    onCloudDelete: (List<Song>) -> Unit = {},
    refreshSignal: Int = 0,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val advanced = LocalAdvancedMaterialEnabled.current

    var tab by remember { mutableIntStateOf(0) }
    var localSongs by remember { mutableStateOf(emptyList<Song>()) }
    var cloudSongs by remember { mutableStateOf(emptyList<Song>()) }
    var localLoading by remember { mutableStateOf(true) }
    var cloudLoading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var cloudSignal by remember { mutableIntStateOf(0) }
    val localRevision by LocalSongs.revision.collectAsState()


    val pagerState = rememberPagerState(pageCount = { 2 })
    val localListState = rememberLazyListState()
    val cloudListState = rememberLazyListState()
    val pageStates = remember(localListState, cloudListState) {
        listOf(localListState, cloudListState)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (tab != page) tab = page
        }
    }

    val readPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refreshKey++ }
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, readPermission) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(readPermission)
        }
    }

    LaunchedEffect(refreshKey, refreshSignal, localRevision) {
        localLoading = true
        localSongs = LocalSongs.scan(context)
        localLoading = false
        if (tab == 0) refreshing = false
    }

    LaunchedEffect(cloudSignal, WebDavApi.configured()) {
        cloudLoading = true
        val result = WebDavApi.listSongs()
        val loaded = result.getOrNull()
        if (loaded != null) {
            cloudSongs = loaded
        } else {
            cloudSongs = emptyList()
            if (cloudSignal > 0) {
                Toast.makeText(
                    context,
                    result.exceptionOrNull()?.message ?: "云端歌曲读取失败",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
        cloudLoading = false
        if (tab == 1) refreshing = false

        if (loaded != null) WebDavApi.enrichSongs(loaded) { cloudSongs = it }
    }

    // 本地与云端各自独立的排序方式，互不影响。
    var localSortKey by rememberSaveable { mutableStateOf(LibrarySortKey.TITLE) }
    var localSortDescending by rememberSaveable { mutableStateOf(false) }
    var cloudSortKey by rememberSaveable { mutableStateOf(LibrarySortKey.TITLE) }
    var cloudSortDescending by rememberSaveable { mutableStateOf(false) }
    val sortedLocalSongs = remember(localSongs, localSortKey, localSortDescending) {
        localSongs.sortedForLibrary(localSortKey, localSortDescending)
    }
    val sortedCloudSongs = remember(cloudSongs, cloudSortKey, cloudSortDescending) {
        cloudSongs.sortedForLibrary(cloudSortKey, cloudSortDescending)
    }
    val songs = if (tab == 0) sortedLocalSongs else sortedCloudSongs
    val libraryColumns = songColumns()
    val sortAnchor = rememberGlassPopupAnchor()
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val currentSortKey = if (tab == 0) localSortKey else cloudSortKey
    val currentSortDescending = if (tab == 0) localSortDescending else cloudSortDescending
    fun selectSortKey(key: LibrarySortKey) {
        if (tab == 0) localSortKey = key else cloudSortKey = key
    }
    fun setSortDescending(value: Boolean) {
        if (tab == 0) localSortDescending = value else cloudSortDescending = value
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
    // 进选择态时把排序菜单收掉，锚点按钮随之隐藏，不会留下悬空的弹层。
    LaunchedEffect(multiSelect) { if (multiSelect) sortMenuExpanded = false }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIds, songs, tab, selecting) {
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
                onExit = { exitSelect() },
            ),
        )
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionChange(null) }
    }

    ConfirmDialog(
        show = confirmDelete,
        title = "删除歌曲",
        summary = if (tab == 0) {
            "确认从下载文件夹中删除 ${selectedIds.size} 首歌曲吗？"
        } else {
            "确认从云端删除 ${selectedIds.size} 首歌曲吗？"
        },
        confirmText = "删除",
        onConfirm = {
            val picked = songs.filter { it.id in selectedIds }
            confirmDelete = false
            exitSelect()
            if (tab == 0) onRequestDelete(picked) else onCloudDelete(picked)
        },
        onDismiss = { confirmDelete = false },
        backdrop = rememberPopupBackdrop(),
    )

    DetailPage(
        title = "音乐库",
        onBack = onBack,
        backdrop = backdrop,
        multiSelect = multiSelect,
        selectionCount = selectedIds.size,
        onExitMultiSelect = { exitSelect() },
        listState = localListState,
        pagerState = pagerState,
        pagerStates = pageStates,
        glassTabBar = true,
        endAction = {
            // 选择态下顶栏右侧让给多选操作，排序入口隐藏（槽位保留，标题不跳位）。
            if (!multiSelect) {
                GlassIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        sortMenuExpanded = !sortMenuExpanded
                    },
                    modifier = Modifier.glassPopupAnchor(
                        anchor = sortAnchor,
                        cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                        floating = true,
                    ),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Tune.toImageVector(),
                        contentDescription = "排序方式",
                        modifier = Modifier.size(23.dp).glassPopupAnchorContent(sortAnchor),
                        tint = scheme.onSurface,
                    )
                }
            }
        },
        header = {},
        topBarBottomContent = {

            val tabRowWidthLimited = isTabRowWidthLimited()
            @Suppress("UNCHECKED_CAST")
            val barContext = GlassContextBridge.localGlassTopAppBarContext()
                    as ProvidableCompositionLocal<Any?>
            CompositionLocalProvider(barContext provides null) {
                GlassTabRow(
                    tabs = listOf("本地", "云端"),
                    selectedIndex = tab,
                    onSelect = { index ->
                        if (index != tab) {
                            tab = index
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                    },
                    backdrop = if (advanced) backdrop else null,
                    modifier = Modifier
                        .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding)
                        .globalTabRowWidth(tabRowWidthLimited)
                        .padding(bottom = TabRowBottomGap),
                    colors = GlassTabRowDefaults.primaryColors(),
                )
            }
        },
        pullRefresh = PullRefreshSpec(
            isRefreshing = refreshing,
            onRefresh = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                refreshing = true
                if (tab == 0) refreshKey++ else cloudSignal++
            },

            topInset = TabRowBottomGap,
        ),
        pagerList = { page ->
            libraryPage(
                page = page,
                songs = if (page == 0) sortedLocalSongs else sortedCloudSongs,
                loading = if (page == 0) localLoading else cloudLoading,
                columns = libraryColumns,
                multiSelect = multiSelect,
                selectedIds = selectedIds,
                onToggleSelect = { song ->
                    selectedIds = if (song.id in selectedIds) {
                        selectedIds - song.id
                    } else {
                        selectedIds + song.id
                    }
                },
                onPlay = onPlay,
                onMore = onMore,
                onLongPress = { song ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selecting = true
                    selectedIds = selectedIds + song.id
                },
            )
        },
        overlay = {},
        pagerPageOverlay = { page ->
            val pageSongs = if (page == 0) sortedLocalSongs else sortedCloudSongs
            val pageLoading = if (page == 0) localLoading else cloudLoading

            if (pageSongs.isEmpty() && !pageLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LibraryEmptyState(
                        icon = if (page == 0) MiuixIcons.Symbol.FileDownloads.toImageVector() else MiuixIcons.Symbol.CloudFill.toImageVector(),
                        text = if (page == 0) "没有本地歌曲" else "云端还没有歌曲",
                    )
                }
            }
        },
    )

    // 排序菜单：上图标的锚点弹层，云端列表不提供「时长」。
    val sortKeys = if (tab == 0) {
        LibrarySortKey.values().toList()
    } else {
        LibrarySortKey.values().filter { it != LibrarySortKey.DURATION }
    }
    GlassMenuSectionsPopup(
        expanded = sortMenuExpanded,
        anchor = sortAnchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.Tune.toImageVector(),
                contentDescription = null,
                modifier = Modifier.size(23.dp),
                tint = scheme.onSurface,
            )
        },
        backdrop = rememberPopupBackdrop(),
        onDismiss = { sortMenuExpanded = false },
        sections = listOf(
            GlassMenuSection(
                options = sortKeys.map { key ->
                    GlassMenuOption(
                        label = key.label,
                        selected = key == currentSortKey,
                    ) { selectSortKey(key) }
                },
            ),
            GlassMenuSection(
                options = listOf(
                    GlassMenuOption(
                        label = "倒序",
                        selected = currentSortDescending,
                    ) { setSortDescending(!currentSortDescending) },
                ),
            ),
        ),
    )
}

private fun LazyListScope.libraryPage(
    page: Int,
    songs: List<Song>,
    loading: Boolean,
    columns: Int,
    multiSelect: Boolean,
    selectedIds: Set<String>,
    onToggleSelect: (Song) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onLongPress: (Song) -> Unit,
) {
    item(key = "library-tabs-space-$page") {
        Box(Modifier.fillMaxWidth().padding(top = TabRowBottomGap))
    }
    if (songs.isNotEmpty()) {
        
        itemsIndexed(
            songs.chunked(columns),
            key = { _, group -> "$page-${group.first().id}" },
        ) { groupIndex, group ->
            SongPairRow(
                pair = group,
                startIndex = groupIndex * columns,
                columns = columns,
                modifier = Modifier.animateItem(
                    fadeInSpec = tween(200),
                    placementSpec = spring(dampingRatio = 1f, stiffness = 320f),
                    fadeOutSpec = tween(260),
                ),
            ) { index, song ->
                TrackRow(
                    song = song,
                    onClick = {
                        if (multiSelect) onToggleSelect(song) else onPlay(songs, index)
                    },
                    onMore = { onMore(song) },
                    selectionMode = multiSelect,
                    showLocalBadge = false,
                    showCloudBadge = false,
                    selected = song.id in selectedIds,
                    onLongPress = { onLongPress(song) },
                    contentPadding = if (columns >= 2) {
                        PaddingValues(vertical = 8.dp)
                    } else {
                        PaddingValues(start = 16.dp, top = 8.dp, end = 0.dp, bottom = 8.dp)
                    },
                )
            }
        }
    }
}
