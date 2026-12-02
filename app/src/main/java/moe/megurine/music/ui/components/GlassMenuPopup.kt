package moe.megurine.music.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout

internal data class GlassMenuEntry(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/** 可带选中标记的菜单项：选中时前置图标替换为对号。 */
internal data class GlassMenuOption(
    val label: String,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

/** 菜单分组：组与组之间绘制一条分隔线。 */
internal data class GlassMenuSection(val options: List<GlassMenuOption>)

@Composable
internal fun GlassMenuPopup(
    expanded: Boolean,
    anchor: GlassPopupAnchor,
    anchorContent: @Composable () -> Unit,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    items: List<GlassMenuEntry>,
) {
    val mounted = rememberPopupMounted(expanded)
    if (!mounted.value) return

    PopupLayout(
        visible = mounted,
        enableWindowDim = false,
        enableBackHandler = false,
        enterTransition = EnterTransition.None,
        exitTransition = ExitTransition.None,
        renderInRootScaffold = true,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            GlassMenuTransformContent(
                expanded = expanded,
                anchor = anchor,
                anchorContent = anchorContent,
                backdrop = backdrop,
                onDismiss = onDismiss,
                items = items,
            )
        }
    }
}

@Composable
private fun BoxScope.GlassMenuTransformContent(
    expanded: Boolean,
    anchor: GlassPopupAnchor,
    anchorContent: @Composable () -> Unit,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    items: List<GlassMenuEntry>,
) {
    val haptic = LocalHapticFeedback.current
    val show = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        show.value = true
    }
    LaunchedEffect(expanded) {
        if (!expanded) show.value = false
    }

    GlassTransformPopup(
        show = show.value,
        onDismissRequest = onDismiss,
        anchor = anchor,
        backdrop = backdrop?.takeIf { LocalAdvancedMaterialEnabled.current },
        anchorContent = anchorContent,
    ) {
        items.forEach { item ->
            GlassPopupItem(
                text = item.label,
                icon = item.icon,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onDismiss()
                    item.onClick()
                },
            )
        }
    }
}

/** 分组菜单：组间有分隔线，选中项前置对号。 */
@Composable
internal fun GlassMenuSectionsPopup(
    expanded: Boolean,
    anchor: GlassPopupAnchor,
    anchorContent: @Composable () -> Unit,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    sections: List<GlassMenuSection>,
) {
    val mounted = rememberPopupMounted(expanded)
    if (!mounted.value) return

    PopupLayout(
        visible = mounted,
        enableWindowDim = false,
        enableBackHandler = false,
        enterTransition = EnterTransition.None,
        exitTransition = ExitTransition.None,
        renderInRootScaffold = true,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            GlassMenuSectionsContent(
                expanded = expanded,
                anchor = anchor,
                anchorContent = anchorContent,
                backdrop = backdrop,
                onDismiss = onDismiss,
                sections = sections,
            )
        }
    }
}

@Composable
private fun BoxScope.GlassMenuSectionsContent(
    expanded: Boolean,
    anchor: GlassPopupAnchor,
    anchorContent: @Composable () -> Unit,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    sections: List<GlassMenuSection>,
) {
    val haptic = LocalHapticFeedback.current
    val show = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        show.value = true
    }
    LaunchedEffect(expanded) {
        if (!expanded) show.value = false
    }

    GlassTransformPopup(
        show = show.value,
        onDismissRequest = onDismiss,
        anchor = anchor,
        backdrop = backdrop?.takeIf { LocalAdvancedMaterialEnabled.current },
        anchorContent = anchorContent,
    ) {
        sections.forEachIndexed { sectionIndex, section ->
            if (sectionIndex > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 7.75.dp)
                        .height(0.5.dp)
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                )
            }
            section.options.forEach { option ->
                GlassPopupItem(
                    text = option.label,
                    icon = option.icon,
                    selected = option.selected,
                    selectedContentColor = MiuixTheme.colorScheme.primary,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onDismiss()
                        option.onClick()
                    },
                )
            }
        }
    }
}
