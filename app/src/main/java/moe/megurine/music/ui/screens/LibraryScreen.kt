package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import moe.megurine.music.ui.effects.contentFade
import moe.megurine.music.ui.effects.rememberContentFade
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.music.LocalLibrary
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.Song
import moe.megurine.music.music.WebDavApi
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.components.SelectionAction
import moe.megurine.music.ui.components.SelectionBarState
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.utils.LibrarySortKey
import moe.megurine.music.ui.utils.songColumns
import moe.megurine.music.ui.utils.sortedForLibrary
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.FolderFill
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 列表底部呼吸位（实际让位由首页 Scaffold 的 bottomBar 高度传入）。 */
private val LibraryBottomGap = 12.dp

/**
 * 「下载设置」里配置的下载目录（去掉结尾斜杠）。
 *
 * 以前这里写死 `/storage/emulated/0/Download`，但应用实际落盘位置由下载设置决定：
 * 没选文件夹时走 MediaStore 的 `Music/`，选了文件夹时走 SAF 目录。写死常量必然对不上，
 * 于是「下载文件夹」永远识别不出来。统一以设置为准，与 [LocalLibrary] 拼出的 `folderPath`
 * 同一坐标系。
 */
internal fun downloadFolderPath(): String {
    val configured = MusicLibrary.settings.value.downloadPath.trim()
    val raw = configured.ifBlank { MusicSettings.DEFAULT_DOWNLOAD_PATH }
    return raw.trimEnd('/').ifBlank { "/storage/emulated/0/Music" }
}

/** 某个绝对路径是否就是当前下载目录。 */
internal fun isDownloadFolder(path: String): Boolean =
    path.trimEnd('/').equals(downloadFolderPath(), ignoreCase = true)

/** 扫描结果里「包含歌曲的文件夹」。 */
data class LocalFolder(
    val path: String,
    val songs: List<Song>,
    /** 下载文件夹单独标记：列表里换图标、标题固定为「下载文件夹」。 */
    val isDownload: Boolean = false,
) {
    val name: String
        get() = path.trimEnd('/').substringAfterLast('/').ifBlank { path }

    val displayName: String
        get() = if (isDownload) "下载文件夹" else name
}

/**
 * 按歌曲记录的文件夹路径分组；没有路径信息的旧缓存不进「文件夹」页。
 *
 * 下载文件夹恒定存在且排第一位：哪怕还没扫到歌，也要有入口（用户就是找不到入口才来问的）。
 * [extraFolders] 是扫描设置里配置的自定义文件夹：里面还没有歌时同样留一个入口，
 * 否则用户加完文件夹在曲库页看不到任何变化。
 */
internal fun localFoldersOf(
    songs: List<Song>,
    downloadPath: String = downloadFolderPath(),
    extraFolders: List<String> = emptyList(),
): List<LocalFolder> {
    val target = downloadPath.trimEnd('/').ifBlank { "/storage/emulated/0/Music" }
    val grouped = songs.filter { it.folderPath.isNotBlank() }
        .groupBy { it.folderPath.trimEnd('/') }
    return buildList {
        add(LocalFolder(target, grouped[target].orEmpty(), isDownload = true))
        grouped.forEach { (path, list) ->
            if (!path.equals(target, ignoreCase = true)) add(LocalFolder(path, list))
        }
        extraFolders.forEach { raw ->
            val path = raw.trimEnd('/')
            if (path.isBlank() || path.equals(target, ignoreCase = true)) return@forEach
            if (any { it.path.equals(path, ignoreCase = true) }) return@forEach
            add(LocalFolder(path, emptyList()))
        }
    }.sortedWith(
        compareByDescending<LocalFolder> { it.isDownload }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.path },
    )
}

@Composable
fun LibraryScreen(
    selectedTab: Int = 0,
    localSortKey: LibrarySortKey = LibrarySortKey.TITLE,
    localSortDescending: Boolean = false,
    cloudSortKey: LibrarySortKey = LibrarySortKey.TITLE,
    cloudSortDescending: Boolean = false,
    topInset: Dp = 0.dp,
    onPlay: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
    onSelectionChange: (SelectionBarState?) -> Unit = {},
    onBatchAddToPlaylist: (List<Song>) -> Unit = {},
    onBatchAddToQueue: (List<Song>) -> Unit = {},
    onRequestDelete: (List<Song>) -> Unit = {},
    onCloudDelete: (List<Song>) -> Unit = {},
    /** 打开某个文件夹的二级页。 */
    onOpenFolder: (LocalFolder) -> Unit = {},
    /** 底部让位：首页 Scaffold 的 bottomBar（播放条 + 导航条）已经算好的高度。 */
    bottomInset: Dp = 0.dp,
    /** 横屏 / 挖孔 / 导航栏展开时的左右避让，与其它首页页面同一套来源。 */
    contentStartInset: Dp = 0.dp,
    contentEndInset: Dp = 0.dp,
    scrollBehavior: ScrollBehavior? = null,
) {
    val context = LocalContext.current
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    var tab by remember { mutableIntStateOf(selectedTab) }
    // 本地曲库来自 LocalLibrary 的扫描缓存，不再由本页触发扫描。
    val localSongs by LocalLibrary.songs.collectAsState()
    var cloudSongs by remember { mutableStateOf(emptyList<Song>()) }
    var cloudLoading by remember { mutableStateOf(true) }
    var cloudSignal by remember { mutableIntStateOf(0) }

    // 下载目录跟随「下载设置」，设置一改文件夹列表立即重算（标题与绝对路径同步）。
    val settings by MusicLibrary.settings.collectAsState()
    val downloadPath = remember(settings.downloadPath) { downloadFolderPath() }
    // 隐藏状态：被隐藏的歌曲、被隐藏的文件夹（含其子目录）都不进任何本地列表。
    val hiddenSongIds by HiddenLibrary.songIds.collectAsState()
    val hiddenFolderPaths by HiddenLibrary.folders.collectAsState()
    val visibleLocalSongs = remember(localSongs, hiddenSongIds, hiddenFolderPaths) {
        HiddenLibrary.visibleSongs(localSongs, hiddenSongIds, hiddenFolderPaths)
    }
    // 自定义文件夹（「扫描本地音乐」里加的 SAF 目录）即使一首歌都没扫到，也要在「文件夹」
    // 里留出入口：路径与扫描时写进歌曲 `folderPath` 的坐标系一致（`customFolderDisplayPath`
    // 与 `LocalLibrary.treeRootPath` 是同一套换算）。
    val customFolderPaths = remember(settings.scanFolders) {
        settings.scanFolders.mapNotNull { raw ->
            customFolderDisplayPath(raw)
                .trimEnd('/')
                .ifBlank { "/storage/emulated/0" }
                .takeIf { it.startsWith("/") }
        }
    }
    val folders = remember(visibleLocalSongs, downloadPath, hiddenFolderPaths, customFolderPaths) {
        localFoldersOf(visibleLocalSongs, downloadPath, customFolderPaths)
            .filterNot { HiddenLibrary.isFolderHidden(it.path, hiddenFolderPaths) }
    }
    // 文件夹卡片与其它页面共用同一套玻璃参数（卡片不透明度 + 卡片模糊度）。
    val folderCardShape = rememberSquircleShape(20.dp)
    val folderCardColors = cardGlassColors()

    val pagerState = rememberPagerState(pageCount = { 3 })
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

    // 读取权限在「设置 → 扫描本地音乐」里按需申请，本页不做任何权限或扫描动作。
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

        if (loaded != null) WebDavApi.enrichSongs(loaded) { cloudSongs = it }
    }

    // 本地与云端各自独立的排序方式，互不影响；状态由首页顶栏统一持有。
    val sortedLocalSongs = remember(visibleLocalSongs, localSortKey, localSortDescending) {
        visibleLocalSongs.sortedForLibrary(localSortKey, localSortDescending)
    }
    val sortedCloudSongs = remember(cloudSongs, cloudSortKey, cloudSortDescending) {
        cloudSongs.sortedForLibrary(cloudSortKey, cloudSortDescending)
    }
    val songs = when (tab) {
        0 -> sortedLocalSongs
        1 -> sortedCloudSongs
        else -> emptyList()
    }
    val libraryColumns = songColumns()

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
    var confirmHideSongs by remember { mutableStateOf(false) }
    var hideFolderTarget by remember { mutableStateOf<LocalFolder?>(null) }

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
                actions = buildList {
                    add(
                        SelectionAction(
                            label = "添加到",
                            icon = MiuixIcons.Symbol.AddCircle.toImageVector(),
                            enabled = hasPicked,
                        ) { onBatchAddToPlaylist(picked) },
                    )
                    add(
                        SelectionAction(
                            label = "加入队列",
                            icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                            enabled = hasPicked,
                        ) {
                            onBatchAddToQueue(picked)
                            exitSelect()
                        },
                    )
                    // 隐藏只对本地歌曲开放：云端歌曲没有本地文件，隐藏没有意义。
                    if (tab == 0) {
                        add(
                            SelectionAction(
                                label = "隐藏",
                                icon = MiuixIcons.Symbol.Hide.toImageVector(),
                                enabled = hasPicked,
                            ) { confirmHideSongs = true },
                        )
                    }
                    add(
                        SelectionAction(
                            label = "删除",
                            icon = MiuixIcons.Symbol.Delete.toImageVector(),
                            tint = scheme.error,
                            enabled = hasPicked,
                        ) { confirmDelete = true },
                    )
                },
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
        summary = if (tab == 1) {
            "确认从云端删除 ${selectedIds.size} 首歌曲吗？"
        } else {
            "确认从下载文件夹中删除 ${selectedIds.size} 首歌曲吗？"
        },
        confirmText = "删除",
        onConfirm = {
            val picked = songs.filter { it.id in selectedIds }
            confirmDelete = false
            exitSelect()
            if (tab == 1) onCloudDelete(picked) else onRequestDelete(picked)
        },
        onDismiss = { confirmDelete = false },
        backdrop = rememberPopupBackdrop(),
    )

    // 隐藏歌曲：应用内不再显示，可在「本地曲库 → 隐藏」里恢复。
    ConfirmDialog(
        show = confirmHideSongs,
        title = "隐藏歌曲",
        summary = "是否要隐藏${selectedIds.size}首歌曲？",
        confirmText = "隐藏",
        onConfirm = {
            val picked = songs.filter { it.id in selectedIds }
            confirmHideSongs = false
            exitSelect()
            HiddenLibrary.hideSongs(picked)
        },
        onDismiss = { confirmHideSongs = false },
        backdrop = rememberPopupBackdrop(),
    )

    // 隐藏文件夹：文件夹本身与它下面的所有歌曲一起隐藏。
    val folderToHide = hideFolderTarget
    ConfirmDialog(
        show = folderToHide != null,
        title = "隐藏文件夹",
        summary = "是否隐藏该文件夹及其所有歌曲？",
        confirmText = "隐藏",
        onConfirm = {
            val target = hideFolderTarget
            hideFolderTarget = null
            if (target != null) HiddenLibrary.hideFolder(target.path)
        },
        onDismiss = { hideFolderTarget = null },
        backdrop = rememberPopupBackdrop(),
    )

    val ownScrollBehavior = MiuixScrollBehavior()
    val resolvedScrollBehavior = scrollBehavior ?: ownScrollBehavior

    // 排序 / 切页：内容整体换序，走统一状态机的淡入（与歌单页同一套时长与缓动）。
    val pageFade = rememberContentFade(emptyList<Song>())
    LaunchedEffect(tab) {
        pageFade.blink()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                // 左右避让（横屏导航栏 / 挖孔 / 分屏）：放在列表外侧，滚动区域本身
                // 也不再伸进被遮挡的那条边，条目不会贴着挖孔或滑到导航栏底下。
                .padding(start = contentStartInset, end = contentEndInset)
                .clipToBounds()
                .contentFade(pageFade),
            beyondViewportPageCount = 1,
            // 首页态的横向手势归外层四个 tab 的 pager；本地/云端/文件夹切页只走 TabRow。
            userScrollEnabled = false,
        ) { page ->
            val pageSongs = when (page) {
                0 -> sortedLocalSongs
                1 -> sortedCloudSongs
                else -> emptyList()
            }
            val pageLoading = page == 1 && cloudLoading
            // 删除全部歌曲时先渐隐旧列表，再切到空状态（统一状态机的基准行为）。
            val listFade = rememberContentFade(pageSongs)
            val visibleSongs = listFade.shown
            // 只有「列表变空」才需要渐隐快照。换序（排序 / 过滤）必须与列表重建在同一帧生效：
            // 数据晚一帧到达时，LazyColumn 会按 key 把旧首项锚定到新下标（≠0），contentPadding
            // 里那段顶栏高度被跳过，条目直接画到 y=0 —— 就是排序后穿到标题上的那一帧。
            val rows = if (pageSongs.isNotEmpty()) pageSongs else visibleSongs
            val listSignature = when (page) {
                0 -> "local-${localSortKey.ordinal}-$localSortDescending"
                1 -> "cloud-${cloudSortKey.ordinal}-$cloudSortDescending"
                else -> "folders"
            }
            // 换序时列表状态是新建的（停在第 0 项），顶栏却还停在上一次的折叠量上，
            // 于是新列表会先按折叠后的顶栏高度画一帧（条目顶到状态栏）。
            // 归位必须发生在测量之前，所以放进 SideEffect（LaunchedEffect 已经画过一帧了）。
            var appliedSignature by remember { mutableStateOf(listSignature) }
            SideEffect {
                if (appliedSignature != listSignature) {
                    appliedSignature = listSignature
                    resolvedScrollBehavior.state.contentOffset = 0f
                    resolvedScrollBehavior.state.heightOffset = 0f
                }
            }
            Box(modifier = Modifier.fillMaxSize().contentFade(listFade)) {
                key(listSignature) {
                    LazyColumn(
                        state = rememberLazyListState(),
                        modifier = Modifier
                            .fillMaxSize()
                            .overScrollVertical(onOffsetChanged = { offset ->
                                resolvedScrollBehavior.state.overscrollOffset = offset
                            })
                            .nestedScroll(resolvedScrollBehavior.nestedScrollConnection)
                            .scrollEndHaptic(hapticFeedbackType = HapticFeedbackType.TextHandleMove),
                        contentPadding = PaddingValues(
                            top = topInset,
                            // 底部让位由首页 Scaffold 算好（播放条 + 导航条），这里只补 12dp 呼吸。
                            bottom = bottomInset + LibraryBottomGap,
                        ),
                    ) {
                        if (page == 2) {
                            folderPage(
                                folders = folders,
                                cardShape = folderCardShape,
                                cardColors = folderCardColors,
                                onOpenFolder = onOpenFolder,
                                onLongPressFolder = { hideFolderTarget = it },
                            )
                        } else {
                            libraryPage(
                                page = page,
                                songs = rows,
                                loading = pageLoading,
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
                        }
                    }
                }
                val empty = if (page == 2) folders.isEmpty() else rows.isEmpty() && !pageLoading
                if (empty) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = topInset,
                                bottom = bottomInset + LibraryBottomGap,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        LibraryEmptyState(
                            icon = when (page) {
                                0 -> MiuixIcons.Symbol.FileDownloads.toImageVector()
                                1 -> MiuixIcons.Symbol.CloudFill.toImageVector()
                                else -> MiuixIcons.Symbol.FolderFill.toImageVector()
                            },
                            text = when (page) {
                                0 -> "没有本地歌曲"
                                1 -> "没有云端歌曲"
                                else -> "没有文件夹"
                            },
                        )
                    }
                }
            }
        }
    }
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
    if (songs.isNotEmpty()) {

        itemsIndexed(
            songs.chunked(columns),
            key = { _, group -> "$page-${group.first().id}" },
        ) { groupIndex, group ->
            // 曲库两页的条目点击补上触感反馈（此前只有长按与顶栏有，点歌是静默的）。
            val haptic = LocalHapticFeedback.current
            SongPairRow(
                pair = group,
                startIndex = groupIndex * columns,
                columns = columns,
                // 排序的位置变化统一交给 ContentFade 整页淡入；
                // 这里的 item 级 fadeOut 会让旧项在离屏位置继续绘制，穿出列表边界并与新项重叠。
            ) { index, song ->
                TrackRow(
                    song = song,
                    onClick = {
                        if (multiSelect) {
                            onToggleSelect(song)
                        } else {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            onPlay(songs, index)
                        }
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

/** 「文件夹」页：标题 + 绝对路径，点进二级页；长按弹「隐藏文件夹」。下载文件夹单独换图标与标题。 */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.folderPage(
    folders: List<LocalFolder>,
    cardShape: Shape,
    cardColors: CardColors,
    onOpenFolder: (LocalFolder) -> Unit,
    onLongPressFolder: (LocalFolder) -> Unit,
) {
    if (folders.isEmpty()) return
    itemsIndexed(folders, key = { _, folder -> folder.path }) { _, folder ->
        val entry = folder
        val haptic = LocalHapticFeedback.current
        Card(
            cornerRadius = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
                .cardGlass(cardShape),
            insideMargin = PaddingValues(0.dp),
            colors = cardColors,
        ) {
            BasicComponent(
                modifier = Modifier.combinedClickable(
                    onClick = { onOpenFolder(entry) },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressFolder(entry)
                    },
                ),
                title = entry.displayName,
                summary = entry.path,
                startAction = {
                    Image(
                        imageVector = if (entry.isDownload) {
                            MiuixIcons.Symbol.FileDownloads.toImageVector()
                        } else {
                            MiuixIcons.Symbol.FolderFill.toImageVector()
                        },
                        contentDescription = null,
                        modifier = Modifier.padding(end = 10.dp).size(24.dp),
                        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
                    )
                },
            )
        }
    }
}
