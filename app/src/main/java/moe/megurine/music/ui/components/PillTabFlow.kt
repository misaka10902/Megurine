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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PillHeight = 36.dp
private val PillMinWidth = 74.dp
private val PillPaddingHorizontal = 14.dp
private val PillGap = 10.dp
private val PillShape = RoundedCornerShape(percent = 50)
private val PillColorSpec = tween<Color>(durationMillis = 300, easing = FastOutSlowInEasing)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PillTabFlow(
    titles: List<String>,
    isSelected: (Int) -> Boolean,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(PillGap),
        verticalArrangement = Arrangement.spacedBy(PillGap),
    ) {
        titles.forEachIndexed { index, title ->
            val selected = isSelected(index)
            val background by animateColorAsState(
                targetValue = if (selected) colors.primary else colors.secondaryContainer,
                animationSpec = PillColorSpec,
                label = "pillTabBackground",
            )
            val content by animateColorAsState(
                targetValue = if (selected) colors.onPrimary else colors.onSecondaryContainer,
                animationSpec = PillColorSpec,
                label = "pillTabContent",
            )
            Surface(
                onClick = { onSelect(index) },
                modifier = Modifier
                    .height(PillHeight)
                    .widthIn(min = PillMinWidth),
                enabled = enabled,
                shape = PillShape,
                color = background,
                contentColor = content,
                shadowElevation = 0.dp,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = PillPaddingHorizontal),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.body2,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
