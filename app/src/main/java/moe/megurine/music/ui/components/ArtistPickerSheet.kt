package moe.megurine.music.ui.components
import moe.megurine.music.ui.actions.LocalAppActions
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.megurine.music.music.Song
import moe.megurine.music.music.store.CoverLoader
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircleFill
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ArtistPickerSheet(
    song: Song?,
    onDismiss: () -> Unit,
    onPick: (String, String) -> Unit,
    backdrop: Backdrop? = null,
) {
    val appActions = LocalAppActions.current
    var lastSong by remember { mutableStateOf<Song?>(null) }
    if (song != null) lastSong = song
    val scheme = MiuixTheme.colorScheme

    PickerSheet(
        visible = song != null,
        title = "选择歌手",
        onDismiss = onDismiss,
        backdrop = backdrop,
    ) {
        val target = lastSong ?: return@PickerSheet
        val entry = appActions.stream.entrySong(target)
        val pluginId = appActions.stream.entryPluginId(target)
        val visible = song != null

        fun artistIdAt(index: Int): String =
            entry.artistIds.getOrNull(index).orEmpty()
        var avatars by remember(target.id) { mutableStateOf<Map<Int, String>>(emptyMap()) }
        LaunchedEffect(target.id, visible) {
            if (!visible) return@LaunchedEffect
            avatars = emptyMap()
            entry.artists.forEachIndexed { index, artist ->
                launch {
                    val url = runCatching {
                        appActions.stream.artistAvatar(
                            artist,
                            artistIdAt(index),
                            pluginId,
                        )
                    }.getOrDefault("")
                    if (url.isNotBlank()) avatars = avatars + (index to url)
                }
            }
        }
        entry.artists.forEachIndexed { index, artist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        onPick(artist, artistIdAt(index))
                        onDismiss()
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtistPickerAvatar(url = avatars[index].orEmpty())
                Spacer(Modifier.width(16.dp))
                Text(
                    text = artist,
                    color = scheme.onSurface,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ArtistPickerAvatar(url: String) {
    val scheme = MiuixTheme.colorScheme
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    val alpha = remember(url) { Animatable(0f) }
    LaunchedEffect(url) {
        if (url.isBlank()) return@LaunchedEffect
        val loaded = CoverLoader.load(url, 180)
        if (loaded != null) {
            bitmap = loaded
            alpha.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        }
    }
    Box(
        modifier = Modifier
            .size(23.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            imageVector = MiuixIcons.Symbol.ContactsCircleFill.toImageVector(),
            contentDescription = null,
            modifier = Modifier.size(23.dp),
            colorFilter = ColorFilter.tint(scheme.onSurface.copy(alpha = 0.92f)),
        )
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = alpha.value },
            )
        }
    }
}
