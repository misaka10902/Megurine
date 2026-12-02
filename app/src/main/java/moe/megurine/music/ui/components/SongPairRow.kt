package moe.megurine.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 歌曲列表相对屏幕的首/尾留白，与 [TrackRow] 默认 contentPadding 保持一致。
 *
 * 尾部留白为 0：Melox 的歌曲列表右侧常驻一条 20dp 的首字母导航，
 * 它的 14dp 尾留白实际被导航占去，去掉这一部分后剩余为 0，我们不再补。
 */
private val SongListStartInset = 16.dp
private val SongListEndInset = 0.dp

/**
 * 双列时首列的选中底色需要越过 [SongPairRow] 的外部留白，一直铺到条目左边缘，
 * 否则单列（底色从屏幕边开始）与双列（底色从 16dp 留白内开始）观感不一致。
 */
internal val LocalSongCellSelectionBleedStart = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
fun <T> SongPairRow(
    pair: List<T>,
    startIndex: Int,
    columns: Int,
    modifier: Modifier = Modifier,
    gap: Dp = 12.dp,
    cellHorizontalPadding: Dp = 0.dp,
    edgeInsetEnabled: Boolean = true,
    content: @Composable (index: Int, item: T) -> Unit,
) {
    // 双列时每格自带的横向内边距小于单列的首/尾留白，列表外沿会紧贴屏幕；
    // 这里按单列留白补齐差额，让两种列数的左右边距一致。
    val edgeInset = if (edgeInsetEnabled && columns >= 2) {
        Modifier
            .padding(
                start = (SongListStartInset - cellHorizontalPadding).coerceAtLeast(0.dp),
                end = (SongListEndInset - cellHorizontalPadding).coerceAtLeast(0.dp),
            )
    } else {
        Modifier
    }
    Row(
        modifier = modifier.then(edgeInset).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        repeat(columns) { col ->
            val bleedStart = when {
                !edgeInsetEnabled || columns < 2 -> 0.dp
                col == 0 -> (SongListStartInset - cellHorizontalPadding).coerceAtLeast(0.dp)
                // 后续列向左吃掉列间距，选中底色与前一列连成一条，不再露出白色竖缝。
                else -> gap
            }
            androidx.compose.runtime.CompositionLocalProvider(
                LocalSongCellSelectionBleedStart provides bleedStart,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    pair.getOrNull(col)?.let { item -> content(startIndex + col, item) }
                }
            }
        }
    }
}
