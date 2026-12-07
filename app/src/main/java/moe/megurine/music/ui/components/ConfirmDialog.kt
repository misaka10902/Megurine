package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.glassSurfaceMaterial
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ConfirmDialog(
    show: Boolean,
    title: String,
    summary: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "删除",

    destructive: Boolean = false,

    backdrop: Backdrop? = rememberPopupBackdrop(),

    /** 左侧按钮文案，默认「取消」。 */
    cancelText: String = "取消",

    /** 左侧按钮是否用危险样式（例如「取消并移除」这种本身带破坏性的操作）。 */
    cancelDestructive: Boolean = false,

    /** 左侧按钮的独立回调；不传则等同 [onDismiss]（点空白关闭不会触发）。 */
    onCancel: (() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    GlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop?.takeIf { LocalAdvancedMaterialEnabled.current },
        material = glassSurfaceMaterial(),
        title = title,
        summary = summary,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    val action = onCancel
                    if (action != null) action() else onDismiss()
                },
                modifier = Modifier.weight(1f),
                role = if (cancelDestructive) {
                    GlassDialogButtonRole.Destructive
                } else {
                    GlassDialogButtonRole.Normal
                },
            ) {
                Text(cancelText, style = MiuixTheme.textStyles.button)
            }
            if (destructive) {
                GlassDialogButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onConfirm()
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) {
                    Text(confirmText, style = MiuixTheme.textStyles.button)
                }
            } else {
                TextButton(
                    text = confirmText,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onConfirm()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(
                        color = scheme.error,
                        disabledColor = scheme.error,
                        textColor = Color.White,
                        disabledTextColor = Color.White,
                    ),
                )
            }
        }
    }
}
