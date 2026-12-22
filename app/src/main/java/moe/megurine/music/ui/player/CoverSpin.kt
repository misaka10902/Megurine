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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import moe.megurine.music.music.MusicSettings

private const val CoverSpinSeconds = 20f

internal object CoverSpinClock {
    var angle: Float by mutableFloatStateOf(0f)

    private var settledKey: String? = null

    fun resetForTrack(key: String?) {
        if (key == null || key == settledKey) return
        settledKey = key
        angle = 0f
    }
}

internal fun coverSpinEnabled(settings: MusicSettings): Boolean =
    settings.coverRotate && settings.coverCircular && !settings.immersiveCover

@Composable
internal fun CoverSpinDriver(
    enabled: Boolean,
    playing: Boolean,
    frozen: () -> Boolean,
) {
    LaunchedEffect(enabled, playing) {
        if (!enabled || !playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = (now - last) / 1_000_000_000f
            last = now
            if (frozen()) continue
            CoverSpinClock.angle = (CoverSpinClock.angle + delta * (360f / CoverSpinSeconds)) % 360f
        }
    }
}
