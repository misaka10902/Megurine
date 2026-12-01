package moe.megurine.music.ui.components
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.utils.BottomFloatingHeight
import moe.megurine.music.ui.utils.BottomFloatingWidthFraction
import top.yukonga.miuix.kmp.basic.Text
import moe.megurine.music.ui.GlassCapsule
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.megurine.music.ui.utils.BottomFloatingPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.width
import android.os.Build

private val SelectionBarBottomPadding = 21.dp - 0.5.dp

data class SelectionAction(
    val label: String,
    val icon: ImageVector,
    val tint: Color = Color.Unspecified,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

data class SelectionBarState(
    val count: Int,
    val actions: List<SelectionAction>,
    val singleAction: SelectionAction? = null,
    val selectAllAction: SelectionAction? = null,
    val onExit: () -> Unit,
)

@Composable
fun SelectionActionBar(
    state: SelectionBarState,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
    widthFraction: Float = BottomFloatingWidthFraction,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = SelectionBarBottomPadding),
        contentAlignment = Alignment.Center,
    ) {
        // 长度按竖屏宽度固定：无论横屏、宽屏还是侧栏布局，都不再被拉长或压短。
        val portraitWidth = LocalConfiguration.current.smallestScreenWidthDp.dp
        val maxBarWidth = (portraitWidth * widthFraction).coerceAtMost(maxWidth)
        val pitch = (maxBarWidth - BottomFloatingPadding * 2) / 4

        val buttonCount = state.actions.size
        val targetWidth = (pitch * buttonCount)
            .coerceIn(BottomFloatingHeight, maxBarWidth)
        val barWidth by animateFloatAsState(
            targetValue = targetWidth.value,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 260f),
            label = "selectionBarWidth",
        )

        Box(
            modifier = Modifier
                .width(barWidth.dp)
                .height(BottomFloatingHeight)
                .floatingBarShadow(),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .width(barWidth.dp)
                    .height(BottomFloatingHeight)
                    .then(selectionBarSurface(backdrop)),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.actions.forEach { action ->
                    SelectionBarButton(
                        icon = action.icon,
                        label = action.label,
                        tint = if (action.tint == Color.Unspecified) {
                            MiuixTheme.colorScheme.onSurface
                        } else {
                            action.tint
                        },
                        enabled = action.enabled,
                        onClick = action.onClick,
                        modifier = Modifier.width(pitch),
                    )
                }
            }
        }
    }
}

@Composable
private fun selectionBarSurface(backdrop: Backdrop?): Modifier {
    val advanced = LocalAdvancedMaterialEnabled.current
    return Modifier
        .floatingBarGlass(
            backdrop = backdrop,
            shape = GlassCapsule(),
            enabled = advanced && Build.VERSION.SDK_INT >= 33,
        )
}

@Composable
private fun SelectionBarButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {

    val displayTint = if (enabled) {
        tint.copy(alpha = 0.92f)
    } else {
        MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.38f)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // 只有真正按下时才浮出滑块，松开立即收回；未按动时完全不出现。
    val pillAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 90 else 160),
        label = "selectionBarPillAlpha",
    )
    val pillScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 900f),
        label = "selectionBarPillScale",
    )
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .fillMaxHeight(0.78f)
                    .graphicsLayer {
                        alpha = pillAlpha
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .background(
                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                        shape = RoundedCornerShape(percent = 50),
                    ),
            )
            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(23.dp),
                    colorFilter = ColorFilter.tint(displayTint),
                )
                Text(
                    text = label,
                    color = displayTint,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
