package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.megurine.music.music.LyricoCandidate
import moe.megurine.music.music.LyricoPlugins
import moe.megurine.music.music.LyricoRuntime
import moe.megurine.music.music.LyricResult
import moe.megurine.music.music.Song
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PickerRowStart = 20.dp
private val PickerRowEnd = 16.dp
private val PickerRowVertical = 10.dp

@Composable
fun LyricPickerSheet(
    visible: Boolean,
    song: Song?,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    onPicked: (LyricResult) -> Unit,
) {
    val plugins = LyricoPlugins.state.collectAsState().value.plugins
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var fetching by remember { mutableStateOf(false) }
    val results = remember(song?.id) { mutableStateMapOf<String, List<LyricoCandidate>>() }
    val pending = remember(song?.id) { mutableStateMapOf<String, Boolean>() }

    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.75f
    val listBottomPadding =
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp
    val safeTab = selectedTab.coerceIn(0, (plugins.size - 1).coerceAtLeast(0))
    val current = plugins.getOrNull(safeTab)

    LaunchedEffect(visible) {
        if (visible) {
            selectedTab = 0
            fetching = false
        }
    }

    LaunchedEffect(visible, current?.id, song?.id) {
        val plugin = current ?: return@LaunchedEffect
        val target = song ?: return@LaunchedEffect
        if (results.containsKey(plugin.platform)) return@LaunchedEffect
        pending[plugin.platform] = true
        val found = runCatching { LyricoRuntime.search(plugin, target) }.getOrDefault(emptyList())
        results[plugin.platform] = found
        pending.remove(plugin.platform)
    }

    HyperSheet(
        visible = visible,
        onDismiss = onDismiss,
        backdrop = backdrop,
        insideMargin = DpSize(0.dp, 0.dp),
        immersive = true,
        progressiveBlur = true,
        scrollOffset = {
            if (listState.firstVisibleItemIndex > 0) {
                Float.MAX_VALUE
            } else {
                listState.firstVisibleItemScrollOffset.toFloat()
            }
        },
        title = "选择歌词",
        startAction = {
            TopBarGlassAction(
                imageVector = MiuixIcons.Symbol.Close1.toTopBarVector(),
                description = "关闭",
                onClick = onDismiss,
                modifier = Modifier.padding(start = 12.dp),
            )
        },
        headerBottomContent = {
            if (plugins.isNotEmpty()) {
                GlassScrollableTabRow(
                    tabs = plugins.map { it.label },
                    selectedIndex = safeTab,
                    onSelect = { index ->
                        if (index != selectedTab) {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            selectedTab = index
                        }
                    },
                    backdrop = backdrop,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                )
            }
        },
    ) { innerPadding ->
        val topPadding = innerPadding.calculateTopPadding()
        val plugin = current
        val items = plugin?.let { results[it.platform] }.orEmpty()
        val loading = plugin?.let { pending[it.platform] } == true
        val boxHeight = maxHeight + topPadding

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(boxHeight),
        ) {
            when {
                plugins.isEmpty() -> EmptyHint(
                    text = "未导入歌词插件，请在设置中导入",
                    icon = MiuixIcons.Symbol.NotesFill.toImageVector(),
                    centered = true,
                    modifier = Modifier.fillMaxWidth().height(boxHeight),
                )
                items.isEmpty() -> if (!loading) {
                    EmptyHint(
                        text = "无搜索结果",
                        icon = MiuixIcons.Symbol.NotesFill.toImageVector(),
                        centered = true,
                        modifier = Modifier.fillMaxWidth().height(boxHeight),
                    )
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(boxHeight),
                    contentPadding = PaddingValues(
                        top = topPadding + 4.dp,
                        bottom = listBottomPadding,
                    ),
                ) {
                    items(items, key = { it.platform + "#" + it.payload.hashCode() }) { candidate ->
                        PickerRow(
                            candidate = candidate,
                            onClick = {
                                if (!fetching && plugin != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    fetching = true
                                    scope.launch {
                                        val result = runCatching {
                                            LyricoRuntime.lyrics(plugin, candidate)
                                        }.getOrNull()
                                        fetching = false
                                        if (result != null) {
                                            onPicked(result)
                                            onDismiss()
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    candidate: LyricoCandidate,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(
            start = PickerRowStart,
            top = PickerRowVertical,
            end = PickerRowEnd,
            bottom = PickerRowVertical,
        ),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = candidate.title,
                color = scheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = candidate.subtitle,
                color = scheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
