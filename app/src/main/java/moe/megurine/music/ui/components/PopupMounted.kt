package moe.megurine.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay

@Composable
internal fun rememberPopupMounted(
    expanded: Boolean,
    exitMs: Long = 320L,
): MutableState<Boolean> {
    val mounted = remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            mounted.value = true
        } else if (mounted.value) {
            delay(exitMs)
            mounted.value = false
        }
    }
    return mounted
}
