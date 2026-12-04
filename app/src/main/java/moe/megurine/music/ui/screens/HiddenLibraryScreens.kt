package moe.megurine.music.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.megurine.music.music.HiddenLibrary
import moe.megurine.music.music.LocalLibrary
import moe.megurine.music.ui.components.EmptyState
import moe.megurine.music.ui.components.SongPairRow
import moe.megurine.music.ui.components.TrackCoverSize
import moe.megurine.music.ui.components.TrackRow
import moe.megurine.music.ui.effects.ContentFadeMillis
import moe.megurine.music.ui.effects.contentFade
import moe.megurine.music.ui.effects.rememberContentFade
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import moe.megurine.music.ui.utils.songColumns
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.FolderFill
import top.yukonga.miuix.kmp.icon.symbol.Music2
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「被隐藏的歌曲」二级页。
 *
 * 只列「明确被隐藏」的歌曲；因为文件夹被隐藏而跟着消失的歌曲不在这里（它们挂在文件夹条目上，
 * 恢复文件夹就一起回来）。长按条目恢复显示，条目先淡出再真移除，剩下的条目平滑上移。
 */
@Composable
fun HiddenSongsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val localSongs by LocalLibrary.songs.collectAsState()
    val hiddenSongIds by HiddenLibrary.songIds.collectAsState()
    val hiddenFolderPaths by HiddenLibrary.folders.collectAsState()
    val songs = remember(localSongs, hiddenSongIds, hiddenFolderPaths) {
        HiddenLibrary.hiddenSongs(localSongs, hiddenSongIds)
            .filterNot { HiddenLibrary.isFolderHidden(it.folderPath, hiddenFolderPaths) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
    HiddenEntryPage(
        title = "被隐藏的歌曲",
        onBack = onBack,
        backdrop = backdrop,
        entries = songs,
        key = { it.id },
        emptyIcon = MiuixIcons.Symbol.Music2.toImageVector(),
        emptyText = "没有隐藏的歌曲",
        onRestore = { HiddenLibrary.unhideSong(it.id) },
    ) { song, rowModifier, columns, onLongPress ->
        // 与「本地」tab 的歌曲行同一套排版，但只读：没有更多按钮、没有时长。
        // 双列时横向留白交给 SongPairRow 的边界补偿，条目自身只留纵向间距。
        TrackRow(
            song = song,
            modifier = rowModifier,
            onClick = {},
            onMore = {},
            showMoreButton = false,
            showTrackDuration = false,
            showLocalBadge = false,
            showCloudBadge = false,
            onLongPress = onLongPress,
            contentPadding = if (columns >= 2) {
                PaddingValues(vertical = 8.dp)
            } else {
                PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)
            },
        )
    }
}

/**
 * 「被隐藏的文件夹」二级页。长按恢复：文件夹本身与它下面的歌曲一起回到列表里。
 */
@Composable
fun HiddenFoldersScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val hiddenFolderPaths by HiddenLibrary.folders.collectAsState()
    val folders = remember(hiddenFolderPaths) {
        hiddenFolderPaths.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    HiddenEntryPage(
        title = "被隐藏的文件夹",
        onBack = onBack,
        backdrop = backdrop,
        entries = folders,
        key = { it },
        emptyIcon = MiuixIcons.Symbol.FolderFill.toImageVector(),
        emptyText = "没有隐藏的文件夹",
        onRestore = { HiddenLibrary.unhideFolder(it) },
    ) { path, rowModifier, columns, onLongPress ->
        HiddenFolderRow(
            path = path,
            modifier = rowModifier,
            columns = columns,
            onLongPress = onLongPress,
        )
    }
}

/** 隐藏文件夹的显示名：下载目录仍然显示「下载文件夹」。 */
private fun folderDisplayName(path: String): String {
    val normalized = path.trimEnd('/')
    if (normalized.equals(downloadFolderPath(), ignoreCase = true)) return "下载文件夹"
    return normalized.substringAfterLast('/').ifBlank { normalized }
}

/**
 * 两个隐藏管理页共用的列表骨架：只有 topbar 标题 + 列表，长按恢复。
 *
 * 列表样式与「本地」tab 的歌曲列表一致（不套卡片），每行内容由 [row] 提供；
 * 列数取 [songColumns]，横屏/平板自动 1～2 列，与曲库、收藏页同一套弹性规则。
 * 过渡：条目被恢复时先 alpha 降到 0（[RestoreFadeMs]），再从数据里真正移除，剩下条目
 * 通过 `animateItem()` 补位；列表变空时由 [rememberContentFade] 交给空状态。
 */
@Composable
private fun <T> HiddenEntryPage(
    title: String,
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    entries: List<T>,
    key: (T) -> String,
    emptyIcon: ImageVector,
    emptyText: String,
    onRestore: (T) -> Unit,
    row: @Composable (item: T, modifier: Modifier, columns: Int, onLongPress: () -> Unit) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val listFade = rememberContentFade(entries)
    val shown = listFade.shown
    val columns = songColumns()
    // 正在淡出的条目：淡出结束才真正恢复。恢复后**不立刻清标记**——数据刷新要晚一帧，
    // 提前清掉会让这一行在「已恢复 / 列表还没刷新」的那一帧重新淡入，看起来就是闪一下；
    // 等它真的从「正在绘制的列表」里消失再清。
    var fadingKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(fadingKey) {
        val target = fadingKey ?: return@LaunchedEffect
        delay(RestoreFadeMs.toLong())
        val entry = entries.firstOrNull { key(it) == target }
        if (entry != null) onRestore(entry) else fadingKey = null
    }
    // 列表实际要画的那一份：有数据就画数据；数据空了先画渐隐快照（淡出交给 ContentFadeState）。
    val rows = if (entries.isNotEmpty()) entries else shown
    // 清标记必须看「正在绘制的列表」，不能只看 entries：数据里已经没了，但列表此刻画的还是
    // 渐隐快照，被恢复的那一行仍在快照里。按 entries 清标记会让它重新淡入（alpha 0→1），
    // 再跟着列表一起消失 —— 现象就是「移除最后一项时页面闪一下」。
    LaunchedEffect(rows) {
        val target = fadingKey ?: return@LaunchedEffect
        if (rows.none { key(it) == target }) fadingKey = null
    }
    // 列表「有内容 → 空」时，空状态从 0 淡入，接住列表渐隐的尾巴，而不是整页硬切一下；
    // 首次进入本来就没有隐藏项时直接显示，不做一次无意义的淡入。
    val emptyAlpha by animateFloatAsState(
        targetValue = if (rows.isEmpty()) 1f else 0f,
        animationSpec = tween(ContentFadeMillis, easing = FastOutSlowInEasing),
        label = "hiddenEmptyFade",
    )

    DetailPage(
        title = title,
        onBack = onBack,
        backdrop = backdrop,
        listState = listState,
        listModifier = Modifier.contentFade(listFade),
        header = {},
        // 空态不能塞进 LazyColumn 的空 item：LazyColumn 量子项时给的是无限高约束，
        // 居中形态量不到视口高度只能退化成包裹内容，图标和文字就贴到了左上角。
        // 改走 DetailPage 的 body 槽——它拿到的是「顶栏以下、播放条以上」的真实有界区域，
        // 居中结果恒定（播放队列/历史能用居中档，是因为那边自己在定高 Box 里）。
        body = if (rows.isEmpty()) {
            { topInset, _ ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(emptyAlpha)
                        .padding(top = topInset, bottom = secondaryBottomInset()),
                ) {
                    EmptyState(icon = emptyIcon, text = emptyText)
                }
            }
        } else {
            null
        },
    ) {
        if (rows.isNotEmpty()) {
            if (columns > 1) {
                itemsIndexed(
                    rows.chunked(columns),
                    key = { _, group -> key(group.first()) },
                ) { groupIndex, group ->
                    SongPairRow(
                        pair = group,
                        startIndex = groupIndex * columns,
                        columns = columns,
                    ) { _, entry ->
                        HiddenRowCell(
                            entry = entry,
                            columns = columns,
                            fading = fadingKey == key(entry),
                            onLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (fadingKey == null) fadingKey = key(entry)
                            },
                            row = row,
                        )
                    }
                }
            } else {
                items(rows, key = { key(it) }) { entry ->
                    HiddenRowCell(
                        entry = entry,
                        columns = columns,
                        // 条目自身的 fadeIn/fadeOut 会和这里的 alpha 叠加：移除时旧行会在
                        // 离屏位置残一帧，看起来像闪一下。淡入淡出统一由本行的 alpha 负责。
                        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                        fading = fadingKey == key(entry),
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (fadingKey == null) fadingKey = key(entry)
                        },
                        row = row,
                    )
                }
            }
        }
    }
}

/** 单行内容 + 恢复淡出：alpha 只在这一层动，列表结构不参与动画。 */
@Composable
private fun <T> HiddenRowCell(
    entry: T,
    columns: Int,
    fading: Boolean,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    row: @Composable (item: T, modifier: Modifier, columns: Int, onLongPress: () -> Unit) -> Unit,
) {
    val alpha by animateFloatAsState(
        targetValue = if (fading) 0f else 1f,
        animationSpec = tween(RestoreFadeMs),
        label = "hiddenRowFade",
    )
    row(entry, modifier.alpha(alpha), columns, onLongPress)
}

/**
 * 文件夹行：与歌曲行同一套节奏（48dp 前置方块 + 标题 + 副标题、上下 8dp、左右 16dp），
 * 只是前置块是文件夹图标而不是按钮，尾部没有按钮。双列时左右留白交给 [SongPairRow]。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HiddenFolderRow(
    path: String,
    modifier: Modifier = Modifier,
    columns: Int = 1,
    onLongPress: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scheme = MiuixTheme.colorScheme
    val isDownload = path.trimEnd('/').equals(downloadFolderPath(), ignoreCase = true)
    val tileShape = rememberSquircleShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            )
            .padding(
                start = if (columns >= 2) 0.dp else 16.dp,
                top = 8.dp,
                end = if (columns >= 2) 0.dp else 16.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(TrackCoverSize)
                .cardGlass(tileShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = if (isDownload) {
                    MiuixIcons.Symbol.FileDownloads.toImageVector()
                } else {
                    MiuixIcons.Symbol.FolderFill.toImageVector()
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(scheme.onSurface),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = folderDisplayName(path),
                color = scheme.onSurface,
                style = MiuixTheme.textStyles.headline2,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = path,
                color = scheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 恢复条目的淡出时长（毫秒）。 */
private const val RestoreFadeMs = 200
