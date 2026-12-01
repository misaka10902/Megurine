package moe.megurine.music.ui.utils

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.LocalRailContentInset

data class WindowSizeDp(val width: Dp, val height: Dp)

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
