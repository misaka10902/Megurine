package moe.megurine.music.ui.utils

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.LocalRailContentInset

data class WindowSizeDp(val width: Dp, val height: Dp)

/**
 * 搜索界面的顶部避让：系统栏 + 挖孔，只取顶部。
 *
 * 只避让 `statusBars` 是不够的：
 * - 小窗 / 自由窗口 / 桌面窗口化下，应用窗口里可能根本没有状态栏，顶部换成系统绘制的
 *   captionBar（窗口标题栏）。`systemBars` 本身就包含 captionBar（与 Android 的
 *   `Type.systemBars()` 一致），因此这里用 systemBars 而不是 statusBars，窗口标题栏也能让开。
 * - 平板的挖孔可能不在状态栏覆盖范围内（横屏时位于侧边），一并 union 进来，
 *   最后 `.only(Top)` 只保留顶部，不会多出左右留白。
 */
@Composable
fun searchTopInsets(): WindowInsets =
    WindowInsets.systemBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top)

@Composable
@ReadOnlyComposable
fun rememberWindowSizeDp(): WindowSizeDp {
    val info = LocalWindowInfo.current
    val density = LocalDensity.current
    return with(density) {
        WindowSizeDp(info.containerSize.width.toDp(), info.containerSize.height.toDp())
    }
}

fun isCompactWindow(size: WindowSizeDp): Boolean =
    size.width > size.height || size.height < 600.dp



@ReadOnlyComposable
fun isLargeScreen(size: WindowSizeDp): Boolean {
    if (size.width <= 0.dp) return false
    return size.width >= 840.dp || (size.width >= 600.dp && size.height / size.width < 1.2f)
}





fun isLandscapeOrTablet(size: WindowSizeDp): Boolean =
    size.width > size.height || minOf(size.width, size.height) >= 600.dp







fun responsiveColumnCount(
    availableWidth: Dp,
    horizontalPadding: Dp = 32.dp,
    minimumCellWidth: Dp = 280.dp,
    spacing: Dp = 12.dp,
    minimumColumns: Int = 1,
    maximumColumns: Int = 4,
): Int {
    if (availableWidth <= 0.dp) return minimumColumns
    val contentWidth = (availableWidth - horizontalPadding).coerceAtLeast(0.dp)
    val measured = ((contentWidth + spacing) / (minimumCellWidth + spacing)).toInt()
    return measured.coerceIn(minimumColumns, maximumColumns)
}

@Composable
fun songColumns(): Int {
    val size = rememberWindowSizeDp()
    if (size.width <= 0.dp) return 1
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val available = (
        size.width - LocalRailContentInset.current() -
            cutout.calculateStartPadding(LayoutDirection.Ltr) -
            cutout.calculateEndPadding(LayoutDirection.Ltr)
        ).coerceAtLeast(0.dp)
    
    return responsiveColumnCount(available, maximumColumns = 2)
}




@Composable
fun artistAlbumColumns(): Int {
    val size = rememberWindowSizeDp()
    if (size.width <= 0.dp) return 3
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val available = (
        size.width - LocalRailContentInset.current() -
            cutout.calculateStartPadding(LayoutDirection.Ltr) -
            cutout.calculateEndPadding(LayoutDirection.Ltr)
        ).coerceAtLeast(0.dp)
    return responsiveColumnCount(
        availableWidth = available,
        horizontalPadding = 24.dp,
        minimumCellWidth = 110.dp,
        spacing = 12.dp,
        minimumColumns = 3,
        maximumColumns = 8,
    )
}





@Composable
fun playlistColumns(): Int {
    val size = rememberWindowSizeDp()
    if (size.width <= 0.dp) return 2
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val available = (
        size.width - LocalRailContentInset.current() -
            cutout.calculateStartPadding(LayoutDirection.Ltr) -
            cutout.calculateEndPadding(LayoutDirection.Ltr)
        ).coerceAtLeast(0.dp)
    return responsiveColumnCount(
        availableWidth = available,
        horizontalPadding = 32.dp,
        minimumCellWidth = 150.dp,
        spacing = 12.dp,
        minimumColumns = 2,
        maximumColumns = 6,
    )
}


fun contentFraction(columns: Int): Float = if (columns >= 2) 0.9f else 1f


@Composable
@ReadOnlyComposable
fun horizontalContentPadding(): Dp =
    if (isLargeScreen(rememberWindowSizeDp())) 24.dp else 16.dp

const val BottomFloatingWidthFraction = 0.88f

val BottomFloatingHeight: Dp = 52.dp

val BottomFloatingPadding: Dp = 3.dp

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
