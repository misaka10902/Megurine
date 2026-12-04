package moe.megurine.music.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 卡片内的「信息行 + 分界线 + 底部操作区」，全应用只有这一套参数：
 * - 图标 30dp 在左，与「标题 + 副标题」文字块整体垂直居中；
 * - 标题 17sp 粗体、用 [MiuixTheme.colorScheme.onSurfaceSecondary]（灰色，不跟黑白走）；
 * - 副标题 14sp、`onSurfaceVariantSummary`；
 * - 分界线 `HorizontalDivider`，两侧各留 16dp；
 * - 操作区留白固定 17dp：分界线→文字、文字↔文字、文字→卡底。
 *
 * 用法：卡片自身 `insideMargin = PaddingValues(0.dp)`，把左右内边距交给本组件统一处理。
 */
@Composable
fun CardInfoSection(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    // 信息行右侧的附加内容（如收藏卡的封面堆叠），与文字块垂直居中。
    trailing: (@Composable () -> Unit)? = null,
    actions: List<CardInfoAction> = emptyList(),
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    // 右侧有附加内容时标题可能被挤，单行截断避免整卡高度跳动。
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 保持紧凑：标题与副标题之间靠 5dp 而不是整段行距。
                Spacer(Modifier.height(5.dp))
                Text(
                    text = subtitle,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        // 操作区按固定留白排：不用固定高行（46dp 垂直居中会把首行文字再往下推），直接让留白决定位置。
        // 没有操作时不画分界线（否则卡片底部会多出一条悬空的线）。
        if (actions.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp)) {
                actions.forEach { action ->
                    Spacer(Modifier.height(17.dp))
                    CardInfoActionText(action = action)
                }
                Spacer(Modifier.height(17.dp))
            }
        }
    }
}

/** 一条底部操作：文字 + 是否可点 + 点击回调。 */
data class CardInfoAction(
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** 操作文字本体（样式只有一份）：主色加粗、无点击反馈的灰条，点击区铺满整行。 */
@Composable
private fun CardInfoActionText(action: CardInfoAction) {
    val scheme = MiuixTheme.colorScheme
    Text(
        text = action.label,
        color = if (action.enabled) scheme.primary else scheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = action.enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = action.onClick,
            ),
    )
}
