package moe.megurine.music.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全局空状态的唯一规格。
 *
 * 以前每个页面自己写图标大小、灰度、文字字号字重，同一类空状态在不同页面长得不一样。
 * 现在所有「图标 + 下面一段文字」的空状态都读这里，改一处就全局生效。
 *
 * 两种固定形态：
 * - [EmptyState]：列表 / 整页空状态，图标 56dp + 17sp 正文；
 * - [EmptyStateCard]：卡片内空状态，图标 28dp + 20sp 标题 + 13sp 说明。
 */
object EmptyStateSpec {
    /** 整页 / 列表空状态的图标边长。 */
    val IconSize = 56.dp
    /** 图标与文字的间距。 */
    val IconSpacing = 14.dp
    /** 空状态正文。 */
    val TextSize = 17.sp
    val TextWeight = FontWeight.Normal
    /** 正文颜色 = onSurfaceSecondary 的固定透明度（灰度的统一方式）。 */
    val TextAlpha = 0.7f

    /** 卡片内空状态。 */
    val CardIconSize = 28.dp
    val CardTitleSize = 20.sp
    val CardTitleWeight = FontWeight.Bold
    val CardSubtitleSize = 13.sp
    val CardTitleSpacing = 6.dp
}

/** 空状态的排版形态。 */
enum class EmptyStateLayout {
    /**
     * 铺满可用空间并居中：整页、定高容器（sheet 主体 / 弹窗）走这一档，保证图标与文字恒定
     * 落在可视区域的几何中心。
     *
     * 注意：**不能直接放在 LazyColumn 的 item 里**——LazyColumn 量子项时给的是无限高约束，
     * 量不到视口高度就只能退化成「包裹内容」，图标和文字会贴到左上角。列表空态要么给一个
     * 定高容器（像播放队列那样自己算高度），要么改用 `DetailPage` 的 `body` 槽渲染。
     */
    Centered,

    /** 列表里贴着内容走的空状态：不撑满，只补一段固定顶部留白。 */
    Inline,
}

/** 统一的空状态图标：灰度方式固定为主题的 disabled 色。 */
@Composable
fun EmptyStateIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = EmptyStateSpec.IconSize,
) {
    Image(
        imageVector = icon,
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.disabledOnSecondaryVariant),
    )
}

/** 统一的空状态正文。 */
@Composable
fun EmptyStateText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = EmptyStateSpec.TextAlpha),
        fontSize = EmptyStateSpec.TextSize,
        fontWeight = EmptyStateSpec.TextWeight,
        textAlign = TextAlign.Center,
    )
}

/**
 * 全局空状态：图标在上、文字在下。
 *
 * @param modifier 外层修饰（[EmptyStateLayout.Inline] 时会在这里追加顶部留白）
 * @param inlineTopPadding 列表内空状态的顶部留白
 */
@Composable
fun EmptyState(
    icon: ImageVector?,
    text: String,
    modifier: Modifier = Modifier,
    layout: EmptyStateLayout = EmptyStateLayout.Centered,
    inlineTopPadding: Dp = 120.dp,
) {
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) {
                EmptyStateIcon(icon = icon)
                Spacer(Modifier.height(EmptyStateSpec.IconSpacing))
            }
            EmptyStateText(text = text)
        }
    }
    when (layout) {
        // 居中形态必须自己铺满父容器：父容器（sheet 主体、整页 Box、DetailPage body）虽然有
        // 确定尺寸，但 Box 默认只包裹内容，不 fill 的话内容会贴在左上角。
        // 高度无界（LazyColumn item、verticalScroll 里）时 fillMaxSize 会退化成 0 高，
        // 此时至少铺满宽度，保证横向仍然居中，纵向贴顶也不会偏到左边。
        EmptyStateLayout.Centered -> BoxWithConstraints(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            val fill = if (constraints.hasBoundedHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
            Box(modifier = fill, contentAlignment = Alignment.Center) { content() }
        }
        EmptyStateLayout.Inline -> Box(
            modifier = modifier.fillMaxWidth().padding(top = inlineTopPadding),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/**
 * 卡片内空状态：图标 + 标题 + 说明（可选底部可点操作）。
 *
 * 与 [EmptyState] 同一套规格来源，只是尺寸按卡片形态取值。
 */
@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MiuixTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        EmptyStateIcon(icon = icon, size = EmptyStateSpec.CardIconSize)
        Spacer(Modifier.height(EmptyStateSpec.IconSpacing))
        Text(
            text = title,
            color = scheme.onSurface,
            fontSize = EmptyStateSpec.CardTitleSize,
            fontWeight = EmptyStateSpec.CardTitleWeight,
        )
        Spacer(Modifier.height(EmptyStateSpec.CardTitleSpacing))
        Text(
            text = subtitle,
            color = scheme.onSurfaceVariantSummary,
            fontSize = EmptyStateSpec.CardSubtitleSize,
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(EmptyStateSpec.IconSpacing))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(scheme.onSurface.copy(alpha = 0.12f)),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = actionText,
                color = scheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onAction,
                ),
            )
        }
    }
}
