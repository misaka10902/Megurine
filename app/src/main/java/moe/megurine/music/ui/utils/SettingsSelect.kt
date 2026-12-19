package moe.megurine.music.ui.utils
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.megurine.music.music.store.MusicLibrary
import moe.megurine.music.music.MusicSettings

@Composable
fun <T> rememberSetting(selector: (MusicSettings) -> T): T {
    val current = rememberUpdatedState(selector)
    val flow = remember {
        MusicLibrary.settings
            .map { current.value(it) }
            .distinctUntilChanged()
    }
    return flow.collectAsStateWithLifecycle(initialValue = selector(MusicLibrary.settings.value)).value
}
