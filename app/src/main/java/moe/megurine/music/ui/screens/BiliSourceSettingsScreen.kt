package moe.megurine.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun BiliSourceSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val haptic = LocalHapticFeedback.current
    val settings by MusicLibrary.settings.collectAsState()
    var showKeywordDialog by remember { mutableStateOf(false) }

    DetailPage(
        title = "音源设置",
        onBack = onBack,
        backdrop = backdrop,
        header = {},
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsSection(title = "B 站音源") {
                    SwitchPreference(
                        title = "启用",
                        checked = settings.biliEnabled,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setBiliEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "为 B 站音源显示歌词",
                        summary = "可能会出现进度不一致的情况",
                        checked = settings.biliLyrics,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setBiliLyrics(it)
                        }
                    )
                    ArrowPreference(
                        title = "搜索关键词",
                        summary = settings.biliKeywords,
                        enabled = settings.biliEnabled,
                        onClick = { showKeywordDialog = true },
                    )
                }
            }
        }
    }

    BiliKeywordDialog(
        show = showKeywordDialog,
        current = settings.biliKeywords,
        backdrop = backdrop,
        onConfirm = { MusicLibrary.setBiliKeywords(it) },
        onDismiss = { showKeywordDialog = false },
    )
}
