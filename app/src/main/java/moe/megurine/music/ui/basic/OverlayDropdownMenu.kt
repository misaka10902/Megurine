package moe.megurine.music.ui.basic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference

@Composable
fun OverlayDropdownMenu(
    entry: DropdownEntry,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    backdrop: Backdrop? = null,
    startAction: @Composable (() -> Unit)? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    GlassDropdownPreference(
        entry = entry,
        title = title,
        backdrop = backdrop,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        startAction = startAction,
        onExpandedChange = onExpandedChange,
    )
}

@Composable
fun OverlayDropdownMenu(
    entries: List<DropdownEntry>,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    backdrop: Backdrop? = null,
    startAction: @Composable (() -> Unit)? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    GlassDropdownPreference(
        entries = entries,
        title = title,
        backdrop = backdrop,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        startAction = startAction,
        collapseOnSelection = true,
        onExpandedChange = onExpandedChange,
    )
}
