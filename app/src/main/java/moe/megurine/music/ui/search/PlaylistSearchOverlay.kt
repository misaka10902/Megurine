package moe.megurine.music.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import moe.megurine.music.music.Song
import moe.megurine.music.ui.screens.SongResultList
import moe.megurine.music.ui.screens.secondaryBottomInset
import moe.megurine.music.ui.utils.searchTopInsets
import top.yukonga.miuix.kmp.blur.LayerBackdrop

private fun Song.matchesPlaylistKeyword(keyword: String): Boolean =
    name.contains(keyword, ignoreCase = true) ||
        artists.any { it.contains(keyword, ignoreCase = true) } ||
        album.contains(keyword, ignoreCase = true)

@Composable
internal fun PlaylistSearchOverlay(
    expanded: Boolean,
    songs: List<Song>,
    backdrop: LayerBackdrop,
    onDismiss: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onMore: (Song) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val keyword = query.trim()
    val results = remember(songs, keyword) {
        if (keyword.isEmpty()) emptyList() else songs.filter { it.matchesPlaylistKeyword(keyword) }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val searchTopInset = with(density) { searchTopInsets().getTop(density).toDp() }
    val contentPadding = PaddingValues(
        top = searchTopInset + SearchBarBlockHeight + SearchTabRowGap,
        bottom = secondaryBottomInset(),
    )

    GlassSearchOverlay(
        expanded = expanded,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        label = "搜索歌单内的歌曲...",
        query = query,
        onQueryChange = { query = it },
        backEnabled = true,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .imePadding(),
        ) {
            if (keyword.isNotEmpty()) {
                SongResultList(
                    songs = results,
                    loading = false,
                    listState = listState,
                    contentPadding = contentPadding,
                    onPlaySongs = onPlaySongs,
                    onMore = onMore,
                    onLoadMore = {},
                    loadingMore = false,
                    emptyText = "无搜索结果",
                )
            }
        }
    }
}
