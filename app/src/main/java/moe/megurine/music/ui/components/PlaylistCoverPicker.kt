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
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import moe.megurine.music.ui.actions.LocalAppActions
import moe.megurine.music.music.store.PlaylistCoverStore

@Composable
fun rememberPlaylistCoverPick(): (String) -> Unit {
    val appActions = LocalAppActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var targetId by remember { mutableStateOf("") }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val id = targetId
        if (uri == null || id.isBlank()) return@rememberLauncherForActivityResult
        scope.launch {
            val path = PlaylistCoverStore.importFromUri(id, uri)
            if (path != null) {
                val old = appActions.library.playlist(id)?.cover.orEmpty()
                appActions.library.setPlaylistCover(id, path)
                PlaylistCoverStore.delete(old)
                Toast.makeText(context, "已更换歌单封面", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "更换失败，请重试", Toast.LENGTH_SHORT).show()
            }
        }
    }

    return { id ->
        if (id.isNotBlank()) {
            targetId = id
            Toast.makeText(context, "选择一张图片作为歌单封面", Toast.LENGTH_SHORT).show()
            launcher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }
    }
}
