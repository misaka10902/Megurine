/*
 * Copyright 2026 Megurine
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package moe.megurine.music.ui.player
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.megurine.music.ui.theme.AppColors

internal const val PlayerTitleSlideMs = 400
internal val PlayerTitleEdgeFadeWidth = 12.dp

internal fun copyTrackInfo(context: Context, track: PlayerTrack) {
    val text = track.title + " - " + track.artist
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("歌曲信息", text))
    Toast.makeText(context, "已将信息复制到剪贴板", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun rememberTrackCopyAction(track: PlayerTrack, enabled: Boolean): (() -> Unit)? {
    val context = LocalContext.current
    val action = remember(context, track.title, track.artist) {
        { copyTrackInfo(context, track) }
    }
    return if (enabled) action else null
}

internal fun trackTitleKey(track: PlayerTrack): String = track.title + "\u0000" + track.artist

internal fun Modifier.playerHeaderEdgeMask(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fadeWidth = PlayerTitleEdgeFadeWidth.toPx()
        val edgeFraction = (
            fadeWidth / size.width.coerceAtLeast(1f)
        ).coerceIn(0f, 0.18f)
        val edgeMask = Brush.horizontalGradient(
            0f to AppColors.Transparent,
            edgeFraction to AppColors.Black,
            1f - edgeFraction to AppColors.Black,
            1f to AppColors.Transparent,
        )
        onDrawWithContent {
            drawContent()
            drawRect(edgeMask, blendMode = BlendMode.DstIn)
        }
    }

internal fun Modifier.expandLeftForMarquee(extra: Dp): Modifier = layout { measurable, constraints ->
    val extraPx = extra.roundToPx()
    val expandedConstraints = constraints.copy(
        minWidth = constraints.minWidth + extraPx,
        maxWidth = constraints.maxWidth + extraPx,
    )
    val placeable = measurable.measure(expandedConstraints)
    layout(constraints.maxWidth, placeable.height) {
        placeable.placeRelative(-extraPx, 0)
    }
}

@Composable
internal fun rememberTrackSwitchFreeze(track: PlayerTrack): Boolean {
    val key = remember(track) { trackTitleKey(track) }
    var switching by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (!armed) {
            armed = true
            return@LaunchedEffect
        }
        switching = true
        delay(PlayerTitleSlideMs.toLong())
        switching = false
    }
    return switching
}

internal data class PlayerTitleContent(
    val key: String,
    val title: String,
    val artist: String,
    val direction: Int,
)

@Composable
internal fun PlayerTitle(
    track: PlayerTrack,
    revealHeader: Float,
    modifier: Modifier = Modifier,
    centered: Boolean = true,
    sheet: PlayerSheetState? = null,
    direction: Int = 1,
    onLongPress: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val titleFontSize = with(density) { (23.sp.toPx() - 6f).toSp() }
    val artistFontSize = with(density) {
        val base = MiuixTheme.textStyles.footnote1.fontSize
        if (base == TextUnit.Unspecified) 13.sp else (base.toPx() + 2f).toSp()
    }
    val palette = LocalPlayerPalette.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onLongPress == null) {
                    Modifier
                } else {
                    Modifier.combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onLongClick = onLongPress,
                        onClick = {},
                    )
                },
            )
            .graphicsLayer {
                val e = revealHeader.coerceIn(0f, 1f)
                val p = sheet?.progress?.coerceIn(0f, 1f) ?: 1f
                val contentAlpha = if (sheet != null) easeOutCubic((p - 0.1f) / 0.5f) else 1f
                alpha = e * contentAlpha
                val drift = if (sheet != null) sheet.contentDriftY(p) else 0f
                translationY = (1f - e) * -14.dp.toPx() + drift
            },
    ) {
        val sideInset = PlayerSpacing.ProgressSideInset
        val header = PlayerTitleContent(
            key = trackTitleKey(track),
            title = track.title,
            artist = track.artist,
            direction = direction,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sideInset),
        ) {
            Box(
                modifier = Modifier
                    .expandLeftForMarquee(PlayerTitleEdgeFadeWidth)
                    .fillMaxWidth()
                    .playerHeaderEdgeMask(),
            ) {
                AnimatedContent(
                    targetState = header,
                    contentKey = { it.key },
                    transitionSpec = {
                        slideInHorizontally(tween(PlayerTitleSlideMs)) {
                            it * targetState.direction
                        }.togetherWith(
                            slideOutHorizontally(tween(PlayerTitleSlideMs)) {
                                -it * targetState.direction
                            },
                        ).using(null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = "playerTitleTrack",
                ) { target ->
                    var titleLineWidth by remember { mutableFloatStateOf(0f) }
                    var artistLineWidth by remember { mutableFloatStateOf(0f) }
                    val titleAlign by animateFloatAsState(
                        targetValue = if (centered) 1f else 0f,
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                        label = "playerTitleLineAlign",
                    )
                    val artistAlign by animateFloatAsState(
                        targetValue = if (centered) 1f else 0f,
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                        label = "playerArtistLineAlign",
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = target.title,
                            color = palette.primary,
                            fontSize = titleFontSize,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { titleLineWidth = it.getLineRight(0) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = PlayerTitleEdgeFadeWidth)
                                .graphicsLayer {
                                    translationX = ((size.width - titleLineWidth) / 2f) * titleAlign
                                },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = target.artist,
                            color = palette.secondary,
                            style = MiuixTheme.textStyles.footnote1,
                            fontSize = artistFontSize,
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { artistLineWidth = it.getLineRight(0) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = PlayerTitleEdgeFadeWidth)
                                .graphicsLayer {
                                    translationX = ((size.width - artistLineWidth) / 2f) * artistAlign
                                },
                        )
                    }
                }
            }
        }
    }
}
