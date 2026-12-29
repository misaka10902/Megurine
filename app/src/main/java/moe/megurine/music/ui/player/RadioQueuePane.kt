package moe.megurine.music.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.megurine.music.music.api.ListenMoeController
import moe.megurine.music.ui.actions.LocalAppActions
import moe.megurine.music.ui.components.EmptyHint
import moe.megurine.music.ui.components.QueueRow
import moe.megurine.music.ui.components.switchRadioToOnline
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
internal fun RadioQueuePane(
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
) {
    val radio by ListenMoeController.state.collectAsStateWithLifecycle()
    val appActions = LocalAppActions.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var switchingId by remember { mutableStateOf<String?>(null) }
    val items = radio.queue
    val immersiveAlpha = remember { mutableFloatStateOf(0f) }
    val viewportModifier = modifier
        .fillMaxSize()
        .portraitLyricViewport(topInset, bottomInset, immersiveAlpha)
    if (items.isEmpty()) {
        Box(modifier = viewportModifier) {
            EmptyHint(
                text = if (radio.loading) "正在获取播放队列" else "队列还是空的",
                icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                centered = true,
            )
        }
        return
    }
    val currentId = radio.song?.id
    Box(modifier = viewportModifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            itemsIndexed(items, key = { index, item -> "${item.id}#$index" }) { _, item ->
                val song = remember(item) { item.toSong() }
                val isCurrent = currentId != null && item.id == currentId
                QueueRow(
                    song = song,
                    modifier = Modifier.fillMaxWidth(),
                    isCurrent = isCurrent,
                    showCurrentMarker = isCurrent,
                    onClick = {},
                    onRemove = {},
                    showRemove = false,
                    switchingOnline = switchingId == item.id,
                    onSwitchOnline = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        if (switchingId == null) {
                            switchingId = item.id
                            scope.launch {
                                try {
                                    switchRadioToOnline(context, item, currentId, {}, appActions)
                                } finally {
                                    switchingId = null
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}
