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

package moe.megurine.music.ui.activities
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import moe.megurine.music.ui.components.BottomScrim
import moe.megurine.music.ui.theme.PopupPaletteOverride
import moe.megurine.music.ui.theme.miuixLocalColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
import androidx.compose.runtime.CompositionLocalProvider

@Composable
internal fun NavPage(
    scrim: Boolean = true,
    content: @Composable (LayerBackdrop) -> Unit,
) {
    val pageSurface = MiuixTheme.colorScheme.surface
    val pageLayer = rememberLayerBackdrop(backgroundColor = pageSurface)
    Box(modifier = Modifier.fillMaxSize()) {
        content(pageLayer)
        if (scrim) {
            BottomScrim(modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
internal fun ThemedPopupHost() {
    val base = MiuixTheme.colorScheme
    CompositionLocalProvider(
        miuixLocalColors provides (PopupPaletteOverride.colors ?: base),
    ) {
        MiuixPopupUtils.MiuixPopupHost()
    }
}
