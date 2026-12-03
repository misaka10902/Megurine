package moe.megurine.music.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.megurine.music.music.MusicLibrary
import moe.megurine.music.music.MusicSettings

/**
 * 只订阅 [MusicSettings] 里的某几个字段。
 *
 * 直接 `MusicLibrary.settings.collectAsState()` 会把整份设置读进当前组合作用域：任何一项设置
 * 变化（例如拖动歌词字号、切换任意开关）都会重组所有读取者。列表行、封面这种成百上千个实例
 * 的组合尤其吃不消，所以热点处一律用本函数按字段取值，只有该字段真正变化时才重组。
 */
@Composable
fun <T> rememberSetting(selector: (MusicSettings) -> T): T {
    val current = rememberUpdatedState(selector)
    val flow = remember {
        MusicLibrary.settings
            .map { current.value(it) }
            .distinctUntilChanged()
    }
    return flow.collectAsState(initial = selector(MusicLibrary.settings.value)).value
}
