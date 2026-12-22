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

package moe.megurine.music.ui.components
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.ui.utils.isAppDarkTheme
import moe.megurine.music.ui.theme.AppColors

val BottomScrimHeight: Dp = 96.dp

private val BottomScrimLightColor = AppColors.ScrimLight
private val BottomScrimDarkColor = AppColors.ScrimDark

@Composable
fun BottomScrim(
    modifier: Modifier = Modifier,
    height: Dp = BottomScrimHeight,
    color: Color? = null,
) {
    val scrimColor = color ?: if (isAppDarkTheme()) BottomScrimDarkColor else BottomScrimLightColor
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height),
    ) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(scrimColor.copy(alpha = 0f), scrimColor),
                startY = 0f,
                endY = size.height,
            ),
        )
    }
}
