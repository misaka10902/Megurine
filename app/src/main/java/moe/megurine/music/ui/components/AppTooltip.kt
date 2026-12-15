package moe.megurine.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TooltipBackground = Color(0xFF2E2E2E)
private val TooltipTextColor = Color(0xFFFFFFFF)

@Composable
fun AppTooltip(
    lines: List<String>,
    modifier: Modifier = Modifier,
    title: String? = null,
    maxWidth: Dp = 340.dp,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .widthIn(max = maxWidth)
            .background(TooltipBackground, shape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        if (title != null) {
            Text(
                text = title,
                color = TooltipTextColor,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
        }
        lines.forEachIndexed { index, line ->
            if (index > 0) Spacer(Modifier.height(9.dp))
            Text(
                text = line,
                color = TooltipTextColor,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
    }
}

/**
 * 统一的说明按钮：点击常显 tooltip，触摸屏幕任意处才消失（isPersistent = true）。
 * 位置右对齐并位于图标下方，供各设置页 topbar 复用。
 */
@Composable
fun AppTooltipIconButton(
    lines: List<String>,
    maxWidth: Dp = 300.dp,
    contentDescription: String = "说明",
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tooltipState = rememberTooltipState(isPersistent = true)
    val positionProvider = remember(density) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val marginPx = with(density) { 6.dp.roundToPx() }
                val spacingPx = with(density) { 8.dp.roundToPx() }
                val x = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(0)
                val y = anchorBounds.bottom + spacingPx
                return IntOffset(x, y.coerceAtLeast(0))
            }
        }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = tooltipState.isVisible,
        onBackCompleted = { tooltipState.dismiss() },
    )
    TooltipBox(
        positionProvider = positionProvider,
        tooltip = { AppTooltip(lines = lines, maxWidth = maxWidth) },
        state = tooltipState,
    ) {
        GlassIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch { tooltipState.show() }
            },
        ) {
            TopBarIcon(
                symbol = MiuixIcons.Symbol.Info,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}
