package moe.megurine.music.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import moe.megurine.music.music.MusicLibrary
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun LabSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val settings by MusicLibrary.settings.collectAsState()

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            MusicLibrary.setLiveLyricNotification(true)
        }
    }

    DetailPage(
        title = "实验室",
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
                    SwitchPreference(
                        title = "实时通知歌词",
                        summary = "调用 Android 实时通知机制，在状态栏以实时通知/信息岛的方式显示歌词，此功能对 Android 16 及以上系统有效",
                        checked = settings.liveLyricNotification,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            if (!enabled) {
                                MusicLibrary.setLiveLyricNotification(false)
                                return@SwitchPreference
                            }
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                MusicLibrary.setLiveLyricNotification(true)
                            } else {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                }
                AnimatedVisibility(
                    visible = settings.liveLyricNotification,
                    modifier = Modifier.fillMaxWidth(),
                    enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
                ) {
                    SwitchPreference(
                        title = "显示翻译",
                        checked = settings.liveLyricNotificationTranslation,
                        enabled = settings.showLyricsTranslation,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            MusicLibrary.setLiveLyricNotificationTranslation(it)
                        },
                    )
                }
            }
        }
    }
}
