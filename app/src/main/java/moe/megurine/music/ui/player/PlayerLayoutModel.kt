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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.lyrics.LyricLine

@Stable
internal class PlayerLayoutModel(
    val state: PlayerState,
    val track: PlayerTrack,
    val reveal: PlayerReveal,
    val settings: MusicSettings,
    val circular: Boolean,
    val pageCorner: Dp,
    val coverScale: Float,
    val lyrics: List<LyricLine>,
    val lyricIndex: Int,
    val lyricsLoading: Boolean,
    val showLyrics: Boolean,
    val onShowLyricsChange: (Boolean) -> Unit,
    val radioMode: Boolean,
    val fetchingOnline: Boolean,
    val chromeVisible: Boolean,
    val coverFlipEnabled: Boolean,
    val coverFlipDirection: Int,
) {
    val sheet: PlayerSheetState get() = state.sheet

    val trackChangeDirection: Int
        @Composable get() {
            val direction by remember { derivedStateOf { state.playback.trackChangeDirection } }
            return direction
        }
}

internal class PlayerUiActions(
    val onOpenPlaybackSettings: () -> Unit = {},
    val onOpenQueue: () -> Unit = {},
    val onMore: () -> Unit = {},
    val onOpenSleepTimer: () -> Unit = {},
    val onOpenLyricsSettings: () -> Unit = {},
    val onToggleImmersive: () -> Unit = {},
    val onFetchOnline: () -> Unit = {},
)

@Immutable
internal data class PlayerLayoutEnv(
    val insets: PlayerInsets,
    val compact: Boolean = false,
    val scale: Float = 1f,
    val palette: AlbumPalette? = null,
    val coverBitmap: ImageBitmap? = null,
)
