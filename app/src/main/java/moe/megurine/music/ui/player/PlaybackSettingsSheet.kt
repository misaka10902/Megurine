package moe.megurine.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.PlaybackController
import moe.megurine.music.music.Song
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.ui.components.EqualizerPickerSheet
import moe.megurine.music.ui.components.HyperSheet
import moe.megurine.music.ui.components.SheetCard
import moe.megurine.music.ui.screens.qualityDropdownEntry
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 播放页「播放设置」面板。
 *
 * 与「播放与音频」设置页 **刻意解耦**：这里不引用设置页的任何组合，只维护下面这三张卡片，
 * 设置页以后新增/调整设置项不会同步到这个面板；要加东西必须在这里另外写。
 * 卡片无标题，间距与设置页无标题卡片一致（12dp）。
 */
@Composable
internal fun PlaybackSettingsSheet(
    visible: Boolean,
    song: Song?,
    onDismiss: () -> Unit,
) {
    val settings by MusicLibrary.settings.collectAsState()
    val haptic = LocalHapticFeedback.current

    var showEqualizer by remember { mutableStateOf(false) }
    var equalizerPending by remember { mutableStateOf(false) }

    // 本地/云端歌曲没有「播放音质」这一层，但仍保留「倍速播放」
    val showQuality = song != null && !song.isLocal && !song.isCloud

    HyperSheet(
        visible = visible,
        onDismiss = onDismiss,
        title = "播放设置",
        progressiveBlur = true,
        bodyScroll = true,
        // 等「播放设置」完全收起后再弹「选择均衡器」，避免两层玻璃面板叠在一起
        onDismissFinished = {
            if (equalizerPending) {
                equalizerPending = false
                showEqualizer = true
            }
        },
    ) {
        Spacer(Modifier.height(4.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetCard(
                contentPadding = PaddingValues(0.dp),
                clipContent = true,
            ) {
                SliderPreference(
                    title = "应用音量调节",
                    value = settings.volume,
                    onValueChange = { v ->
                        MusicLibrary.setVolume(v)
                        PlaybackController.setVolume(v)
                    },
                    valueText = "${(settings.volume * 100).toInt()}%",
                    valueRange = 0f..1f,
                    steps = 99,
                )
            }

            val speedOptions = MusicSettings.PLAYBACK_SPEEDS
            SheetCard(
                contentPadding = PaddingValues(0.dp),
                clipContent = true,
            ) {
                SliderPreference(
                    title = "倍速播放",
                    value = speedOptions.indexOf(settings.playbackSpeed)
                        .coerceAtLeast(0)
                        .toFloat(),
                    onValueChange = { index ->
                        val target = speedOptions[index.toInt().coerceIn(speedOptions.indices)]
                        if (target != settings.playbackSpeed) {
                            MusicLibrary.setPlaybackSpeed(target)
                            PlaybackController.setPlaybackSpeed(target)
                        }
                    },
                    valueText = MusicSettings.PLAYBACK_SPEED_LABELS[
                        speedOptions.indexOf(settings.playbackSpeed).coerceAtLeast(0)
                    ],
                    valueRange = 0f..speedOptions.lastIndex.toFloat(),
                    steps = (speedOptions.size - 2).coerceAtLeast(0),
                    keyPoints = speedOptions.indices.map { it.toFloat() },
                    showKeyPoints = true,
                )
                if (showQuality) {
                    OverlayDropdownMenu(
                        title = "播放音质",
                        summary = "实际音质以音源为准",
                        entry = qualityDropdownEntry(settings, isDownload = false),
                    )
                }
            }

            SheetCard(
                contentPadding = PaddingValues(0.dp),
                clipContent = true,
            ) {
                ArrowPreference(
                    title = "均衡器",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        equalizerPending = true
                        onDismiss()
                    },
                )
                SwitchPreference(
                    title = "高精度输出",
                    checked = settings.highPrecisionOutput,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        MusicLibrary.setHighPrecisionOutput(it)
                    },
                )
                SwitchPreference(
                    title = "音量平衡",
                    checked = settings.volumeBalance,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        MusicLibrary.setVolumeBalance(it)
                        PlaybackController.onVolumeBalanceChanged(it)
                    },
                )
                SwitchPreference(
                    title = "音频焦点",
                    summary = "当其他应用播放音频时暂停播放，系统的多声音设置会影响此功能",
                    checked = settings.audioFocus,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        MusicLibrary.setAudioFocus(it)
                        PlaybackController.applyAudioFocus()
                    },
                )
            }
        }
    }

    EqualizerPickerSheet(
        visible = showEqualizer,
        onDismiss = { showEqualizer = false },
    )
}
