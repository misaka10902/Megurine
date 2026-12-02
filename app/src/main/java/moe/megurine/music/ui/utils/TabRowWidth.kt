package moe.megurine.music.ui.utils

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection

/** 受限时全局 TabRow 占可用宽度的比例。 */
private const val LimitedTabRowWidthFraction = 2f / 3f

/**
 * 横屏且系统导航栏不在屏幕侧边（手势条 / 已收起）时，返回 true。
 *
 * 此时屏幕左右两端完全交给内容，TabRow 铺满会显得过于松散，
 * 因此收窄到 2/3 并保持居中；竖屏、以及横屏下侧边为三键导航时返回 false，维持原样。
 */
@Composable
fun isTabRowWidthLimited(): Boolean {
    val size = rememberWindowSizeDp()
    if (size.width <= size.height) return false
    val insets = WindowInsets.navigationBars
    val density = LocalDensity.current
    val sideInsets = with(density) {
        insets.getLeft(this, LayoutDirection.Ltr) + insets.getRight(this, LayoutDirection.Ltr)
    }
    return sideInsets == 0
}

/**
 * 全局 TabRow 的宽度约束（歌手页 / 趋势页 / 音乐库页 / 搜索结果页共用）。
 *
 * [limited] 为 true 时先占满父宽，再把 TabRow 收到 2/3 并居中——
 * 注意调用方要先把水平 padding 加在这之前，让 padding 落在整宽上，
 * 否则 padding 会吃掉 2/3 宽度里的内容。
 */
fun Modifier.globalTabRowWidth(limited: Boolean): Modifier =
    if (limited) {
        fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .fillMaxWidth(LimitedTabRowWidthFraction)
    } else {
        fillMaxWidth()
    }
