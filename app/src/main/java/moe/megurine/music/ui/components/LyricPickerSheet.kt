package moe.megurine.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
import moe.megurine.music.ui.effects.ContentFadeMillis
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
    var selectedTab by remember { mutableIntStateOf(0) }
    var fetching by remember { mutableStateOf(false) }
    val results = remember(song?.id) { mutableStateMapOf<String, List<LyricoCandidate>>() }
    val pending = remember(song?.id) { mutableStateMapOf<String, Boolean>() }
    val reveals = remember(song?.id) { mutableMapOf<String, Animatable<Float, *>>() }
    val listStates = plugins.map { rememberLazyListState() }
    val pagerState = rememberPagerState(pageCount = { plugins.size.coerceAtLeast(1) })

    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.75f
    val listBottomPadding =
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp

    LaunchedEffect(visible) {
        if (visible) {
            selectedTab = 0
            fetching = false
            pagerState.scrollToPage(0)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }.collect { selectedTab = it }
    }

    val activeScrollOffset by derivedStateOf { scrollOffsetOf(listStates, pagerState.currentPage) }

    HyperSheet(
        visible = visible,
        onDismiss = onDismiss,
        backdrop = backdrop,
        insideMargin = DpSize(0.dp, 0.dp),
        immersive = true,
        progressiveBlur = true,
        scrollOffset = { activeScrollOffset },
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
                    selectedIndex = selectedTab.coerceIn(0, plugins.size - 1),
                    onSelect = { index ->
                        if (index != pagerState.targetPage) {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            scope.launch { pagerState.animateScrollToPage(index) }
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
        val boxHeight = maxHeight + topPadding

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val plugin = plugins.getOrNull(page)
            if (plugin == null) {
                EmptyHint(
                    text = "未导入歌词插件，请在设置中导入",
                    icon = MiuixIcons.Symbol.NotesFill.toImageVector(),
                    centered = true,
                    modifier = Modifier.fillMaxWidth().height(boxHeight),
                )
            } else {
                val items = results[plugin.platform].orEmpty()
                val loading = pending[plugin.platform] == true
                val reveal = remember(plugin.platform) {
                    reveals.getOrPut(plugin.platform) { Animatable(0f) }
                }
                val target = song
                LaunchedEffect(visible, plugin.id, target?.id) {
                    if (!visible || target == null) return@LaunchedEffect
                    if (results.containsKey(plugin.platform)) return@LaunchedEffect
                    pending[plugin.platform] = true
                    val found = runCatching { LyricoRuntime.search(plugin, target) }
                        .getOrDefault(emptyList())
                    results[plugin.platform] = found
                    pending.remove(plugin.platform)
                }
                LaunchedEffect(loading, items.size) {
                    if (loading) return@LaunchedEffect
                    if (reveal.value < 1f) {
                        reveal.animateTo(1f, tween(ContentFadeMillis, easing = FastOutSlowInEasing))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(boxHeight)
                        .graphicsLayer { alpha = reveal.value },
                ) {
                    when {
                        items.isEmpty() -> if (!loading) {
                            EmptyHint(
                                text = "无搜索结果",
                                icon = MiuixIcons.Symbol.NotesFill.toImageVector(),
                                centered = true,
                                modifier = Modifier.fillMaxWidth().height(boxHeight),
                            )
                        }
                        else -> LazyColumn(
                            state = listStates[page],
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
                                        if (!fetching) {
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
    }
}

private fun scrollOffsetOf(states: List<LazyListState>, page: Int): Float {
    val state = states.getOrNull(page) ?: return 0f
    return if (state.firstVisibleItemIndex > 0) {
        Float.MAX_VALUE
    } else {
        state.firstVisibleItemScrollOffset.toFloat()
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
