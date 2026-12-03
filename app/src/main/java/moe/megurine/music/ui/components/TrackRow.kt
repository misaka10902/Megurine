package moe.megurine.music.ui.components
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.megurine.music.music.CoverSize
import moe.megurine.music.music.NetCover
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.Song
import moe.megurine.music.ui.utils.rememberSetting
import moe.megurine.music.music.StreamApi
import moe.megurine.music.ui.effects.miuix.cardGlass
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.symbol.toImageVector

internal val TrackCoverSize = 48.dp

/** Melox 歌曲行的尾部图标槽宽度（时长文字 / 更多按钮 / 复选框共用）。 */
private val TrackTrailingSlot = 40.dp

internal val SourceColorNetease = Color(0xFFE53935)
internal val SourceColorJoox = Color(0xFF8CC63F)
internal val SourceColorBili = Color(0xFFFB7299)
internal val SourceColorCloud = Color(0xFF2196F3)
internal val SourceColorLocal = Color(0xFF21BA6A)

fun formatTime(ms: Long): String {
    if (ms <= 0) return "--:--"
    val total = ms / 1000
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

@Composable
fun TrackRow(
    song: Song,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    showCover: Boolean = true,
    highlight: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, top = 8.dp, end = 0.dp, bottom = 8.dp),
    moreAlignEnd: Boolean = false,
    showLocalBadge: Boolean = true,
    showCloudBadge: Boolean = true,
    showSourceTag: Boolean = true,
    showAlbum: Boolean = true,
    trackNumber: Int? = null,
) {
    val scheme = MiuixTheme.colorScheme
    // 按字段订阅：整份 settings 会让任意一项设置变化都重组每一行。
    val hideSongDuration = rememberSetting { it.hideSongDuration }
    val showSourceTags = rememberSetting { it.showSourceTags }
    val coverUrl = StreamApi.coverUrl(song, CoverSize.SMALL.request).ifBlank { null }
    // 双列时首列由 SongPairRow 提供外部留白，选中底色要向左蔓延这段留白。
    val selectionBleedStart = LocalSongCellSelectionBleedStart.current

    val showDuration = !hideSongDuration && !song.isJoox && !song.isCloud

    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                if (selected) {
                    val bleed = selectionBleedStart.toPx()
                    drawRect(
                        color = scheme.onSurface.copy(alpha = 0.10f),
                        topLeft = Offset(-bleed, 0f),
                        size = Size(size.width + bleed, size.height),
                    )
                }
                drawContent()
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 封面 + 文字块整体吃剩余宽度；封面与文字之间 12dp（Melox MusicTrackRow）。
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCover) {
                NetCover(
                    url = coverUrl,
                    modifier = Modifier.size(TrackCoverSize),
                    corner = TrackCoverSize / 2,
                    contentDescription = song.name,
                    maxSize = CoverSize.SMALL.decode,
                )
            } else if (trackNumber != null) {
                TrackNumberBadge(number = trackNumber)
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = song.name,
                    color = if (highlight) scheme.primary else scheme.onSurface,
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (song.isBili && showSourceTags && showSourceTag) {
                        SourceBadge(text = "B站", container = SourceColorBili)
                    } else if (song.isJoox && showSourceTags && showSourceTag) {
                        SourceBadge(text = "JOOX", container = SourceColorJoox)
                    } else if (song.isCloud && showCloudBadge) {
                        SourceBadge(text = "云端", container = SourceColorCloud)
                    } else if (showLocalBadge && song.isLocal) {
                        SourceBadge(text = "本地", container = SourceColorLocal)
                    } else if (showSourceTags && showSourceTag && !song.isCloud && !song.isLocal) {
                        SourceBadge(text = "网易", container = SourceColorNetease)
                    }
                    Text(
                        text = if (showAlbum && !song.isBili) song.subtitle else song.artistText,
                        modifier = Modifier.weight(1f),
                        color = scheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showDuration) {
                Text(
                    text = formatTime(song.durationMs),
                    modifier = Modifier.width(TrackTrailingSlot),
                    color = scheme.onSurfaceVariantActions,
                    style = MiuixTheme.textStyles.footnote2,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (selectionMode) {
                Box(
                    modifier = Modifier.size(TrackTrailingSlot),
                    contentAlignment = Alignment.Center,
                ) {
                    Checkbox(
                        state = if (selected) ToggleableState.On else ToggleableState.Off,
                        onClick = null,
                        modifier = Modifier
                            .size(26.dp)
                            .scale(20f / 26f),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(TrackTrailingSlot)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onMore,
                        ),
                    contentAlignment = if (moreAlignEnd) Alignment.CenterEnd else Alignment.Center,
                ) {
                    androidx.compose.foundation.Image(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = "更多",
                        modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(scheme.onSurfaceVariantActions),
                    )
                }
            }
        }
    }
}

/**
 * 专辑曲目的序号圆章：与 [TrackCoverSize] 封面同形同尺寸。
 * 无壁纸时是跟随深浅模式的中性灰（surfaceContainer）；有壁纸时复用 cardGlass，
 * 透明度与模糊度分别跟随「卡片透明度调节」和「卡片模糊度调节」。
 */
@Composable
private fun TrackNumberBadge(number: Int) {
    Box(
        modifier = Modifier
            .size(TrackCoverSize)
            .cardGlass(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number.toString(),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
internal fun SourceBadge(text: String, container: Color) {
    // 参数对齐 Melox 的 ProjectBadge：3dp 圆角、左右 4dp、最小高度 = 次级文字行高、9sp SemiBold。
    Box(
        modifier = Modifier
            .wrapContentSize()
            .defaultMinSize(minHeight = 13.dp)
            .background(color = container.copy(alpha = 0.16f), shape = RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = container,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun EmptyHint(
    text: String,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    icon: ImageVector? = null,
) {
    if (centered) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            EmptyHintContent(text = text, icon = icon)
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth().padding(top = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyHintContent(text = text, icon = icon)
        }
    }
}

@Composable
private fun EmptyHintContent(text: String, icon: ImageVector?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) {
            androidx.compose.foundation.Image(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                colorFilter = ColorFilter.tint(
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                ),
            )
            Spacer(Modifier.height(14.dp))
        }
        EmptyHintText(text)
    }
}

@Composable
private fun EmptyHintText(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.7f),
        fontSize = 17.sp,
    )
}
