package moe.megurine.music.ui.screens

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.megurine.music.R
import moe.megurine.music.music.ShizukuPermissionHelper
import moe.megurine.music.music.isXiaomi
import moe.megurine.music.music.superisland.SuperIslandLyricBridge
import moe.megurine.music.ui.actions.LocalAppActions
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.widget.WidgetPinResult
import moe.megurine.music.widget.WidgetStyle
import moe.megurine.music.widget.requestPlaybackWidget
import moe.megurine.music.widget.widgetAppDetailsIntent
import moe.megurine.music.widget.xiaomiWidgetPermissionIntent
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val WidgetSizeOptions = listOf(
    "2×1" to WidgetStyle.MINI,
    "2×2" to WidgetStyle.COMPACT,
    "4×2" to WidgetStyle.WIDE,
)

@Composable
fun LabSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val context = LocalContext.current
    val appActions = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val settings by appActions.library.settings.collectAsStateWithLifecycle()

    var pendingStyle by rememberSaveable { mutableStateOf<WidgetStyle?>(null) }
    fun showRequestResult(result: WidgetPinResult) {
        val message = when (result) {
            WidgetPinResult.REQUESTED -> return
            WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED -> R.string.widget_shortcut_permission_required
            WidgetPinResult.UNAVAILABLE -> R.string.widget_add_unavailable
        }
        Toast.makeText(context, context.getString(message), Toast.LENGTH_LONG).show()
    }
    val permissionEditor = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val style = pendingStyle ?: return@rememberLauncherForActivityResult
        pendingStyle = null
        showRequestResult(requestPlaybackWidget(context, style))
    }
    fun addWidget(style: WidgetStyle) {
        val result = requestPlaybackWidget(context, style)
        if (result != WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED) {
            showRequestResult(result)
            return
        }
        pendingStyle = style
        for (intent in listOf(xiaomiWidgetPermissionIntent(context), widgetAppDetailsIntent(context))) {
            try {
                permissionEditor.launch(intent)
                Toast.makeText(
                    context,
                    context.getString(R.string.widget_shortcut_permission_required),
                    Toast.LENGTH_LONG,
                ).show()
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        pendingStyle = null
        showRequestResult(result)
    }

    val dropdownBackdrop = backdrop

    SettingsPage(
        title = "实验室",
        onBack = onBack,
        backdrop = backdrop,
    ) {
        SettingsSection {
            SwitchPreference(
                title = "Modern Standby",
                summary = "开启后，在手机接入电源时，应用将自动横屏并进入播放界面，且保持屏幕常亮",
                checked = settings.modernStandby,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setModernStandby(it)
                },
            )
        }

        SettingsSection {
            SwitchPreference(
                title = "小米超级岛歌词",
                summary = "通过 Shizuku 临时阻断小米服务框架，实现在小米设备上显示焦点歌词，在小米澎湃OS3及更高版本上可在状态栏实时预览歌词",
                checked = settings.xiaomiSuperIslandEnabled && isXiaomi,
                enabled = isXiaomi,
                onCheckedChange = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    if (!enabled) {
                        appActions.library.setXiaomiSuperIslandEnabled(false)
                        return@SwitchPreference
                    }
                    scope.launch {
                        val granted = ShizukuPermissionHelper.ensurePermission()
                        appActions.library.setXiaomiSuperIslandEnabled(granted)
                    }
                },
            )
            AnimatedVisibility(
                visible = settings.xiaomiSuperIslandEnabled && isXiaomi,
                modifier = Modifier.fillMaxWidth(),
                enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
            ) {
                Column {
                    OverlayDropdownMenu(
                        title = "歌词显示方式",
                        backdrop = dropdownBackdrop,
                        entry = remember(settings.xiaomiSuperIslandMode) {
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                        text = "只显示原文",
                                        selected = settings.xiaomiSuperIslandMode == SuperIslandLyricBridge.MODE_SPLIT,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions.library.setXiaomiSuperIslandMode(SuperIslandLyricBridge.MODE_SPLIT)
                                        },
                                    ),
                                    DropdownItem(
                                        text = "原文与翻译分列展示",
                                        selected = settings.xiaomiSuperIslandMode == SuperIslandLyricBridge.MODE_BILINGUAL,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions.library.setXiaomiSuperIslandMode(SuperIslandLyricBridge.MODE_BILINGUAL)
                                        },
                                    ),
                                    DropdownItem(
                                        text = "原文与翻译滚动显示",
                                        selected = settings.xiaomiSuperIslandMode == SuperIslandLyricBridge.MODE_SCROLL,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions.library.setXiaomiSuperIslandMode(SuperIslandLyricBridge.MODE_SCROLL)
                                        },
                                    ),
                                ),
                            )
                        },
                    )
                    SwitchPreference(
                        title = "在超级岛显示封面",
                        checked = settings.xiaomiSuperIslandCover,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setXiaomiSuperIslandCover(it)
                        },
                    )
                    SwitchPreference(
                        title = "歌词主题色",
                        summary = "根据专辑封面的颜色适配歌词颜色",
                        checked = settings.xiaomiSuperIslandThemeColor,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setXiaomiSuperIslandThemeColor(it)
                        },
                    )
                }
            }
        }
        SettingsSection {
            BasicComponent(
                title = "小部件",
                endActions = {
                    Row(
                        modifier = Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for ((label, style) in WidgetSizeOptions) {
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    addWidget(style)
                                },
                                modifier = Modifier.height(30.dp),
                                shape = RoundedCornerShape(percent = 50),
                                color = MiuixTheme.colorScheme.primary,
                                contentColor = MiuixTheme.colorScheme.onPrimary,
                                shadowElevation = 0.dp,
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MiuixTheme.textStyles.body2,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
    }
}
