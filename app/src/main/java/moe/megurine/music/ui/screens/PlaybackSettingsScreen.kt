package moe.megurine.music.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import moe.megurine.music.ui.components.EqualizerPickerSheet
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.PlaybackController
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun PlaybackSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val haptic = LocalHapticFeedback.current
    val musicSettings by MusicLibrary.settings.collectAsState()
    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val dropdownBackdrop = if (advancedMaterial) backdrop else null

    var showEqualizerSheet by remember { mutableStateOf(false) }

    DetailPage(
        title = "播放与音频",
        onBack = onBack,
        backdrop = backdrop,
        header = {},
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsSection {
                    SliderPreference(
                        title = "应用音量调节",
                        value = musicSettings.volume,
                        onValueChange = { v ->
                            MusicLibrary.setVolume(v)
                            PlaybackController.setVolume(v)
                        },
                        valueText = "${(musicSettings.volume * 100).toInt()}%",
                        valueRange = 0f..1f,
                        steps = 99,
                    )
                }

                SettingsSection(title = "播放") {
                    val speedOptions = MusicSettings.PLAYBACK_SPEEDS
                    SliderPreference(
                        title = "倍速播放",
                        value = speedOptions.indexOf(musicSettings.playbackSpeed)
                            .coerceAtLeast(0)
                            .toFloat(),
                        onValueChange = { index ->
                            val target = speedOptions[index.toInt().coerceIn(speedOptions.indices)]
                            if (target != musicSettings.playbackSpeed) {
                                MusicLibrary.setPlaybackSpeed(target)
                                PlaybackController.setPlaybackSpeed(target)
                            }
                        },
                        valueText = MusicSettings.PLAYBACK_SPEED_LABELS[
                            speedOptions.indexOf(musicSettings.playbackSpeed).coerceAtLeast(0)
                        ],
                        valueRange = 0f..speedOptions.lastIndex.toFloat(),
                        steps = (speedOptions.size - 2).coerceAtLeast(0),
                        keyPoints = speedOptions.indices.map { it.toFloat() },
                        showKeyPoints = true,
                    )
                    val waitOptions = MusicSettings.BUFFER_WAIT_OPTIONS
                    SliderPreference(
                        title = "缓冲等待时间",
                        value = waitOptions.indexOf(musicSettings.bufferWaitSeconds)
                            .coerceAtLeast(0)
                            .toFloat(),
                        onValueChange = { index ->
                            val target = waitOptions[index.toInt().coerceIn(waitOptions.indices)]
                            if (target != musicSettings.bufferWaitSeconds) {
                                MusicLibrary.setBufferWaitSeconds(target)
                            }
                        },
                        valueText = "${musicSettings.bufferWaitSeconds} 秒",
                        valueRange = 0f..(waitOptions.lastIndex).toFloat(),
                        steps = (waitOptions.size - 2).coerceAtLeast(0),
                        keyPoints = waitOptions.indices.map { it.toFloat() },
                        showKeyPoints = true,
                    )
                    OverlayDropdownMenu(
                        title = "播放音质",
                        summary = "实际音质以音源为准",
                        entry = qualityDropdownEntry(musicSettings, isDownload = false),
                        backdrop = dropdownBackdrop,
                    )
                    SwitchPreference(
                        title = "自动起播",
                        summary = "启动应用时自动恢复播放",
                        checked = musicSettings.autoResume,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setAutoResume(it)
                        },
                    )
                    SwitchPreference(
                        title = "原生切换机制",
                        summary = "歌曲播放未超过3秒时，点击上一首将从头播放该歌曲",
                        checked = musicSettings.nativePreviousSwitch,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setNativePreviousSwitch(it)
                        },
                    )
                    SwitchPreference(
                        title = "启停播放时淡入淡出",
                        checked = musicSettings.audioFade,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setAudioFade(it)
                        },
                    )
                }

                SettingsSection(title = "音频输出") {
                    ArrowPreference(
                        title = "均衡器",
                        onClick = { showEqualizerSheet = true },
                    )
                    SwitchPreference(
                        title = "高精度输出",
                        checked = musicSettings.highPrecisionOutput,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setHighPrecisionOutput(it)
                        },
                    )
                    SwitchPreference(
                        title = "音量平衡",
                        checked = musicSettings.volumeBalance,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setVolumeBalance(it)
                            PlaybackController.onVolumeBalanceChanged(it)
                        },
                    )
                    SwitchPreference(
                        title = "音频焦点",
                        summary = "当其他应用播放音频时暂停播放，系统的多声音设置会影响此功能",
                        checked = musicSettings.audioFocus,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setAudioFocus(it)
                            PlaybackController.applyAudioFocus()
                        },
                    )
                }
            }
        }
    }

    EqualizerPickerSheet(
        visible = showEqualizerSheet,
        onDismiss = { showEqualizerSheet = false },
    )
}
