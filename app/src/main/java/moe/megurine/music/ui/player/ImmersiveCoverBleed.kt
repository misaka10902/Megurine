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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import moe.megurine.music.ui.theme.AppColors

internal const val ImmersiveCoverFeather = 0.14f

private const val TailStopCount = 13

internal fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)

internal const val ImmersiveLandscapeFeather = 0.28f

internal fun immersiveRightFeatherBrush(
    edge: Float = ImmersiveLandscapeFeather,
    startX: Float = 0f,
    endX: Float = Float.POSITIVE_INFINITY,
): Brush {
    val fade = edge.coerceIn(0.001f, 0.999f)
    val stops = ArrayList<Pair<Float, Color>>(TailStopCount + 1)
    stops += 0f to AppColors.Black
    stops += (1f - fade) to AppColors.Black
    for (index in 1 until TailStopCount) {
        val t = index / (TailStopCount - 1f)
        stops += ((1f - fade) + fade * t) to AppColors.Black.copy(alpha = 1f - smoothstep(t))
    }
    return Brush.horizontalGradient(
        *stops.toTypedArray(),
        startX = startX,
        endX = endX,
    )
}

internal fun immersiveFeatherBrush(
    feather: Float,
    startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY,
): Brush {
    val edge = feather.coerceIn(0f, 0.5f)
    if (edge <= 0.001f) {
        return Brush.verticalGradient(
            0f to AppColors.Black,
            1f to AppColors.Black,
            startY = startY,
            endY = endY,
        )
    }
    val stops = ArrayList<Pair<Float, Color>>(TailStopCount * 2)
    for (index in 0 until TailStopCount) {
        val t = index / (TailStopCount - 1f)
        stops += (edge * t) to AppColors.Black.copy(alpha = smoothstep(t))
    }
    for (index in 0 until TailStopCount) {
        val t = index / (TailStopCount - 1f)
        stops += ((1f - edge) + edge * t) to AppColors.Black.copy(alpha = 1f - smoothstep(t))
    }
    return Brush.verticalGradient(*stops.toTypedArray(), startY = startY, endY = endY)
}
