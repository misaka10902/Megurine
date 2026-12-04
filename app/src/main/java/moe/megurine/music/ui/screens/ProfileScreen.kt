package moe.megurine.music.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.Playlist
import moe.megurine.music.music.StreamApi
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.ui.basic.chipBounce
import moe.megurine.music.ui.basic.rememberChipBounce
import moe.megurine.music.ui.components.CardInfoAction
import moe.megurine.music.ui.components.CardInfoSection
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import moe.megurine.music.ui.utils.playlistColumns
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.MyServices
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private val ProfilePlayBarReserve = 133.dp

/**
 * 「我的」一级页：收藏入口 + 最新 12 个歌单网格（与歌单页同一套列数与卡片）。
 * 布局间距与探索页一致：标题 26dp、卡片 20dp、段间距 20dp。
 */
@Composable
fun ProfileScreen(
    onOpenFavorites: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onImportPlaylist: () -> Unit,
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    scrollBehavior: ScrollBehavior? = null,
    contentStartInset: Dp = 0.dp,
    contentEndInset: Dp = 0.dp,
) {
    val favorites by MusicLibrary.favorites.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    // 最新 12 个歌单（按创建时间倒序），竖屏 2 列、横屏弹性多列。
    val recentPlaylists = remember(playlists) {
        playlists.sortedByDescending { it.createdAt }.take(12)
    }
    val playlistCols = playlistColumns()
    // 收藏卡右侧封面堆叠：沿用探索页原来的取图规则（前 3 首 SMALL 封面）。
    val favoriteCovers = remember(favorites) {
        favorites.take(3).mapNotNull {
            StreamApi.coverUrl(it, CoverSize.SMALL.request).ifBlank { null }
        }
    }

    val titlePad = 26.dp
    val cardPad = 20.dp
    val titleStart = titlePad + contentStartInset
    val titleEnd = titlePad + contentEndInset
    val cardStart = cardPad + contentStartInset
    val cardEnd = cardPad + contentEndInset

    val cardShape = rememberSquircleShape(20.dp)
    val cardColors = cardGlassColors()

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 本页没有下拉刷新，回弹必须交给 miuix 自己的弹性滚动手势（趋势页 / 曲库页
                // 都是这一套）：否则顶部下拉会落到系统拉伸回弹上，那段缩放位移会被
                // page 层原样录进去，顶栏模糊带采样时就是一条被切过的壁纸。
                // 顺带把回弹量上报给 scrollBehavior，弹性和其它首页保持一致。
                .overScrollVertical(onOffsetChanged = { offset ->
                    scrollBehavior?.state?.overscrollOffset = offset
                })
                // 挂载顺序与曲库页 / 趋势页逐字一致：弹性滚动在外、ScrollBehavior 更贴近
                // 滚动容器。顺序反了（ScrollBehavior 在外）时，下拉位移会先被弹性层吃掉，
                // ScrollBehavior 收不到同一段 delta，顶栏带强度与页面快照对不上。
                .then(
                    scrollBehavior?.let {
                        Modifier.nestedScroll(it.nestedScrollConnection)
                    } ?: Modifier,
                )
                .verticalScroll(rememberScrollState())
                .padding(
                    top = topInset + 4.dp,
                    bottom = ProfilePlayBarReserve + 24.dp,
                ),
        ) {
            ProfileSectionHeading(
                text = "收藏",
                startPadding = titleStart,
                endPadding = titleEnd,
            )
            Card(
                cornerRadius = 20.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = cardStart, end = cardEnd)
                    .cardGlass(cardShape),
                // 与空歌单卡同一套内容布局：内边距全部交给 CardInfoSection。
                insideMargin = PaddingValues(0.dp),
                colors = cardColors,
            ) {
                ProfileFavoritesCard(
                    hasSongs = favorites.isNotEmpty(),
                    count = favorites.size,
                    covers = favoriteCovers,
                    onOpen = onOpenFavorites,
                )
            }

            Spacer(Modifier.height(20.dp))

            ProfilePlaylistsHeading(
                startPadding = titleStart,
                endPadding = titleEnd,
                onClick = onOpenPlaylists,
            )
            if (recentPlaylists.isEmpty()) {
                Card(
                    cornerRadius = 20.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = cardStart, end = cardEnd)
                        .cardGlass(cardShape),
                    // 卡片自身留出统一的左右内边距：分界线、图标行、操作行都按同一基准对齐。
                    insideMargin = PaddingValues(0.dp),
                    colors = cardColors,
                ) {
                    // 排版照小米相册「地图相册」卡：图标在左、与右侧「标题 + 说明」文字块整体垂直居中
                    // （图标不再单独占一行），分界线带左右留白，底部操作行左对齐。
                    CardInfoSection(
                        icon = MiuixIcons.Symbol.Item.toImageVector(),
                        title = "还没有歌单",
                        subtitle = "可导入从QQ音乐/网易云音乐/酷狗音乐分享的歌单，也可以手动创建",
                        actions = listOf(
                            CardInfoAction(label = "导入歌单", onClick = onImportPlaylist),
                            CardInfoAction(label = "手动创建", onClick = onCreatePlaylist),
                        ),
                    )
                }
            } else {
                // 与歌单页同一套网格：列数取 playlistColumns()（竖屏 2 列、横屏 3~6 列弹性），
                // 卡片复用 PlaylistCard 并填满单元格，尺寸与歌单页完全一致。
                // 页面本身是 verticalScroll，不能嵌 LazyVerticalGrid，按行 chunk 后手动排布。
                recentPlaylists.chunked(playlistCols).forEachIndexed { rowIndex, rowItems ->
                    if (rowIndex > 0) Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = cardStart, end = cardEnd),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowItems.forEach { playlist ->
                            PlaylistCard(
                                playlist = playlist,
                                selected = false,
                                selectionMode = false,
                                onClick = { onOpenPlaylist(playlist) },
                                onLongPress = null,
                                dragModifier = Modifier.weight(1f),
                            )
                        }
                        // 末行不满时补等宽占位，避免最后几张卡被拉宽。
                        repeat(playlistCols - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSectionHeading(
    text: String,
    startPadding: Dp,
    endPadding: Dp,
) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = startPadding, end = endPadding, top = 4.dp, bottom = 12.dp),
    )
}

/** 歌单标题行：右侧 chevronforward，整行可点击进原歌单页（Melox 首页做法）。 */
@Composable
private fun ProfilePlaylistsHeading(
    startPadding: Dp,
    endPadding: Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(start = startPadding, end = endPadding, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "歌单",
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = "查看歌单",
            modifier = Modifier.size(18.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}

@Composable
private fun ProfileFavoritesCard(
    hasSongs: Boolean,
    count: Int,
    covers: List<String>,
    onOpen: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val bounce = rememberChipBounce(interaction)
    // 与空歌单卡同一套布局（图标 + 标题/副标题 + 分界线 + 操作行），封面堆叠作为信息行右侧附加内容。
    CardInfoSection(
        icon = MiuixIcons.Symbol.MyServices.toImageVector(),
        title = if (hasSongs) "共${count}首收藏歌曲" else "还没有收藏歌曲",
        subtitle = if (hasSongs) "点击管理收藏的歌曲" else "快收藏几首喜欢的歌曲吧",
        modifier = Modifier.chipBounce(bounce),
        trailing = {
            if (covers.isNotEmpty()) ProfileFavoritesCoverStack(covers)
        },
        actions = listOf(
            CardInfoAction(label = "查看收藏", enabled = hasSongs, onClick = onOpen),
        ),
    )
}

/** 收藏卡信息行右侧的三张专辑封面堆叠：尺寸按当前卡片信息行高度收敛（原 64~43dp → 42~27dp）。 */
@Composable
private fun ProfileFavoritesCoverStack(covers: List<String>) {
    if (covers.isEmpty()) return

    val specs = listOf(
        Triple(42.dp, 52.dp, 0.dp),
        Triple(35.dp, 43.dp, 14.dp),
        Triple(27.dp, 35.dp, 11.dp),
    ).take(covers.size)

    val offsets = specs.indices.map { i ->
        var x = 0.dp
        for (k in 1..i) x += specs[k - 1].first - specs[k].first + specs[k].third
        x
    }
    val totalWidth = offsets.last() + specs.last().first
    val totalHeight = specs.maxOf { it.second }

    Box(modifier = Modifier.width(totalWidth).height(totalHeight)) {
        for (i in specs.indices.reversed()) {
            val (w, h, _) = specs[i]
            ProfileStackCover(
                url = covers.getOrNull(i),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = offsets[i])
                    .size(w, h),
            )
        }
    }
}

@Composable
private fun ProfileStackCover(url: String?, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer),
    ) {
        if (!url.isNullOrBlank()) {
            NetCover(
                url = url,
                modifier = Modifier.fillMaxSize(),
                corner = 8.dp,
                maxSize = CoverSize.SMALL.decode,
            )
        }
    }
}
