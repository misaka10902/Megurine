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

package moe.megurine.music.ui.screens
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.FavoriteAlbum
import moe.megurine.music.ui.components.CardInfoSection
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberSquircleShape
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Album2
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
internal fun AlbumLibrary(
    albums: List<FavoriteAlbum>,
    onOpenAlbum: (FavoriteAlbum) -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    if (albums.isEmpty()) {
        val shape = rememberSquircleShape(20.dp)
        val colors = cardGlassColors()
        Card(
            cornerRadius = 20.dp,
            modifier = modifier
                .fillMaxWidth()
                .cardGlass(shape),
            insideMargin = PaddingValues(0.dp),
            colors = colors,
        ) {
            CardInfoSection(
                icon = MiuixIcons.Symbol.Album2.toImageVector(),
                title = "专辑库为空",
                subtitle = "为喜爱的专辑点亮红心吧",
            )
        }
        return
    }
    AlbumBanner(
        albums = albums,
        onOpen = onOpenAlbum,
        modifier = modifier,
        active = active,
    )
}
