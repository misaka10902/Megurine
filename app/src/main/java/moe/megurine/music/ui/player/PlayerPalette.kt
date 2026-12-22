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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
internal data class PlayerPalette(
    val primary: Color,
    val secondary: Color,
    val controlDim: Color,
) {
    companion object {
        val Dark = PlayerPalette(
            primary = Color.White,
            secondary = Color.White.copy(alpha = 0.66f),
            controlDim = Color.White.copy(alpha = 0.78f),
        )
        val Light = PlayerPalette(
            primary = Color(0xFF15151A),
            secondary = Color(0xFF15151A).copy(alpha = 0.66f),
            controlDim = Color(0xFF15151A).copy(alpha = 0.78f),
        )
    }
}

internal fun playerPaletteFor(light: Boolean): PlayerPalette =
    if (light) PlayerPalette.Light else PlayerPalette.Dark

internal val LocalPlayerPalette = staticCompositionLocalOf { PlayerPalette.Dark }

internal val PageTextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalPlayerPalette.current.primary

internal val PageTextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalPlayerPalette.current.secondary

internal val ControlTint: Color
    @Composable @ReadOnlyComposable get() = LocalPlayerPalette.current.primary

internal val ControlTintDim: Color
    @Composable @ReadOnlyComposable get() = LocalPlayerPalette.current.controlDim
