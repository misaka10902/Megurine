package moe.megurine.music.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.GdApi
import moe.megurine.music.music.ListenMoeController
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.PlaybackController
import moe.megurine.music.music.Song
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Redo
import top.yukonga.miuix.kmp.icon.extended.Undo
import top.yukonga.miuix.kmp.icon.glass.OpenWithOtherApp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import android.widget.Toast
import kotlinx.coroutines.launch

@Composable
fun PlaybackQueueSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val state by PlaybackController.state.collectAsState()
    val radio by ListenMoeController.state.collectAsState()
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var confirmClear by remember { mutableStateOf(false) }
    var switchingId by remember { mutableStateOf<String?>(null) }
    // 列表高度上限：最多 9 行，同时不超过可视区域，超出则内部滚动而非被 Sheet 裁切。
    val listMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.75f

    LaunchedEffect(visible) {
        if (visible && state.index >= 0) {
            listState.scrollToItem(state.index.coerceAtLeast(0))
        }
    }

    HyperSheet(
        visible = visible,
        onDismiss = onDismiss,
        insideMargin = androidx.compose.ui.unit.DpSize(0.dp, 0.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(start = QueueHeaderHorizontalPadding, end = QueueHeaderEndPadding),
            ) {
                RoundIconButton(
                    icon = MiuixIcons.Close,
                    description = "关闭",
                    iconSize = 23.dp,
                    modifier = Modifier.align(Alignment.CenterStart),
                    onClick = onDismiss,
                )
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "播放队列",
                        color = scheme.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    val subtitle = when {
                        radio.active -> "LISTEN.moe · ${radio.station.label}"
                        state.queue.isNotEmpty() -> "${state.index + 1} / ${state.queue.size}"
                        else -> ""
                    }
                    if (subtitle.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            color = scheme.onSurfaceSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
                }
                if (!radio.active) {
                    RoundIconButton(
                        icon = MiuixIcons.Delete,
                        description = "清空队列",
                        iconSize = 24.dp,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        tint = if (state.queue.isEmpty()) {
                            scheme.onSurfaceSecondary.copy(alpha = 0.35f)
                        } else {
                            scheme.onSurface
                        },
                        onClick = {
                            if (state.queue.isEmpty()) return@RoundIconButton
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            confirmClear = true
                        },
                    )
                }
            }

            if (radio.active) {
                if (radio.queue.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (radio.loading) "正在获取播放队列" else "队列还是空的",
                            color = scheme.onSurfaceSecondary,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(queueSheetListHeight(radio.queue.size).coerceAtMost(listMaxHeight))
                            .fadeListEdges(listState),
                        contentPadding = PaddingValues(
                            horizontal = 0.dp,
                            vertical = QueueListVerticalPadding,
                        ),
                    ) {
                        itemsIndexed(radio.queue, key = { _, song -> song.id }) { _, item ->
                            val isCurrent = item.id == radio.song?.id
                            QueueRow(
                                song = item.toSong(),
                                isCurrent = isCurrent,
                                canMoveUp = false,
                                canMoveDown = false,
                                showActions = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onDismiss()
                                },
                                onMoveUp = {},
                                onMoveDown = {},
                                onRemove = {},
                                onSwitchOnline = if (isCurrent) null else {
                                    {
                                        if (switchingId == null) {
                                            switchingId = item.id
                                            scope.launch {
                                                val match = runCatching {
                                                    ListenMoeController.findNeteaseMatch(item)
                                                }.getOrNull()
                                                switchingId = null
                                                if (match != null) {
                                                    onDismiss()
                                                    PlaybackController.playSongs(listOf(match), 0, 0L)
                                                } else {
                                                    Toast.makeText(
                                                        context,
                                                        "未找到同名歌曲",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            } else if (state.queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "队列还是空的",
                        color = scheme.onSurfaceSecondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(queueSheetListHeight(state.queue.size).coerceAtMost(listMaxHeight))
                        .fadeListEdges(listState),
                    contentPadding = PaddingValues(
                        horizontal = 0.dp,
                        vertical = QueueListVerticalPadding,
                    ),
                ) {
                    itemsIndexed(state.queue, key = { index, song -> "${song.id}#$index" }) { index, song ->
                        QueueRow(
                            song = song,
                            isCurrent = index == state.index,
                            canMoveUp = index > state.index,
                            canMoveDown = index < state.index,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                PlaybackController.playAt(index)
                            },
                            onMoveUp = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PlaybackController.moveInQueue(index, index - 1)
                            },
                            onMoveDown = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PlaybackController.moveInQueue(index, index + 1)
                            },
                            onRemove = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                PlaybackController.removeFromQueue(song.id)
                            },
                        )
                    }
                }
            }
        }
    }

    ConfirmDialog(
        show = confirmClear,
        title = "清空播放列表",
        summary = "确定要清空播放列表吗？此操作会终止当前播放的歌曲",
        confirmText = "清空",
        onConfirm = {
            confirmClear = false
            PlaybackController.clearQueue()
            onDismiss()
        },
        onDismiss = { confirmClear = false },
    )
}

private fun queueSheetListHeight(count: Int) =
    QueueRowHeight * count.coerceAtMost(11) + QueueListVerticalPadding * 2

private fun Modifier.fadeListEdges(
    listState: LazyListState,
    fade: Dp = 16.dp,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = size.height
        val fadePx = fade.toPx()
        val topFrac = (fadePx / h).coerceIn(0f, 0.45f)
        val bottomFrac = (fadePx / h).coerceIn(0f, 0.45f)
        val canScrollBack = listState.canScrollBackward
        val canScrollFwd = listState.canScrollForward
        val stops = ArrayList<Pair<Float, Color>>(4)
        stops.add(0f to (if (canScrollBack) Color.Transparent else Color.Black))
        if (canScrollBack) stops.add(topFrac to Color.Black)
        if (canScrollFwd) stops.add((1f - bottomFrac) to Color.Black)
        stops.add(1f to (if (canScrollFwd) Color.Transparent else Color.Black))
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = stops.toTypedArray(),
                startY = 0f,
                endY = h,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

private val QueueRowHeight = 62.dp

private val QueueListVerticalPadding = 4.dp

@Composable
private fun QueueRow(
    song: Song,
    isCurrent: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    showActions: Boolean = true,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onSwitchOnline: (() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .then(
                if (isCurrent) {
                    // 选中态只保留整行高亮：无描边、无圆角、无额外内缩。
                    Modifier.background(scheme.onSurface.copy(alpha = 0.06f))
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(
                start = QueueRowStartPadding,
                top = 8.dp,
                end = QueueRowEndPadding,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetCover(
            url = GdApi.coverUrl(song, CoverSize.SMALL.request).ifBlank { null },
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape),
            corner = 22.dp,
            maxSize = CoverSize.SMALL.decode,
            contentDescription = song.name,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.name,
                color = scheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = song.artistText,
                color = scheme.onSurfaceSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (onSwitchOnline != null) {
            RoundIconButton(
                icon = MiuixIcons.Glass.OpenWithOtherApp,
                description = "切换至内置音源",
                iconSize = 21.dp,
                tint = scheme.onSurface.copy(alpha = 0.85f),
                onClick = onSwitchOnline,
            )
        }

        if (showActions) {
            if (canMoveUp || canMoveDown) {
                RoundIconButton(
                    icon = if (canMoveUp) MiuixIcons.Undo else MiuixIcons.Redo,
                    description = if (canMoveUp) "上移播放位置" else "下移播放位置",
                    iconSize = 19.dp,
                    tint = scheme.onSurface.copy(alpha = 0.85f),
                    onClick = if (canMoveUp) onMoveUp else onMoveDown,
                )
            } else {
                Spacer(Modifier.width(40.dp))
            }
            Spacer(Modifier.width(4.dp))
            RoundIconButton(
                icon = MiuixIcons.Close,
                description = "从播放列表移除",
                iconSize = 21.dp,
                tint = scheme.onSurface.copy(alpha = 0.85f),
                onClick = onRemove,
            )
        }
    }
}

// 行首封面与行尾图标左右对称：两边可见边缘都落在 24dp。
// 图标居中在 40dp 按钮盒里，所以内边距要从 24dp 里扣掉半个差值。
private val QueueHeaderHorizontalPadding = 12.dp
private val QueueIconSlot = 40.dp
private val QueueRowStartPadding = 24.dp
private val QueueTrailingIconSize = 21.dp
private val QueueRowEndPadding = QueueRowStartPadding - (QueueIconSlot - QueueTrailingIconSize) / 2
private val QueueHeaderIconSize = 24.dp
private val QueueHeaderEndPadding = QueueRowStartPadding - (QueueIconSlot - QueueHeaderIconSize) / 2

@Composable
private fun RoundIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    iconSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(iconSize),
            colorFilter = ColorFilter.tint(tint),
        )
    }
}
