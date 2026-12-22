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

package moe.megurine.music.ui.utils
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.megurine.music.ui.actions.LocalAppActions
import moe.megurine.music.music.MusicSettings

@Composable
fun <T> rememberSetting(selector: (MusicSettings) -> T): T {
    val appActions = LocalAppActions.current
    val current = rememberUpdatedState(selector)
    val flow = remember(appActions) {
        appActions.library.settings
            .map { current.value(it) }
            .distinctUntilChanged()
    }
    return flow.collectAsStateWithLifecycle(initialValue = selector(appActions.library.settings.value)).value
}
