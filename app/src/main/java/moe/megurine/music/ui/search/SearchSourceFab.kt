package moe.megurine.music.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.megurine.music.music.MusicFreePluginStore
import moe.megurine.music.music.MusicLibrary
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 搜索结果列表为悬浮按钮预留的底部空间。 */
internal val SearchSourceFabReserve: Dp = GlassFloatingActionButtonDefaults.Size + 12.dp

/**
 * 在线搜索的搜索源选择按钮：玻璃底色与底部导航栏一致，点击后由 [SearchSourceMenu] 弹出音源列表。
 */
@Composable
internal fun SearchSourceButton(
    backdrop: Backdrop?,
    onClick: () -> Unit,
    onBounds: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val plugins by MusicFreePluginStore.plugins.collectAsState()
    if (remember(plugins) { plugins.none { it.enabled } }) return
    GlassFloatingActionButton(
        onClick = onClick,
        backdrop = backdrop,
        material = GlassNavigationBarDefaults.material(),
        stroke = GlassNavigationBarDefaults.stroke(),
        fill = MiuixTheme.colorScheme.surfaceContainer,
        modifier = modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) },
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 搜索源下拉：列出所有已开启音源，选中项打勾；点击写入 [MusicLibrary.setSearchPluginId]，
 * 搜索页监听该设置并刷新结果。
 */
@Composable
internal fun BoxScope.SearchSourceMenu(
    show: Boolean,
    anchorBounds: Rect,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
) {
    val plugins by MusicFreePluginStore.plugins.collectAsState()
    val settings by MusicLibrary.settings.collectAsState()
    // 顺序以「在线音源」设置里拖动后的顺序为准，搜索源默认取第一个
    val enabled = remember(plugins) { MusicFreePluginStore.enabledPlugins() }
    if (enabled.isEmpty()) return
    val currentId = settings.searchPluginId.takeIf { id -> enabled.any { it.id == id } }
        ?: enabled.first().id
    // miuix 依据窗口下方剩余空间决定展开方向，但窗口边界不含 IME，键盘弹出时仍会误判为下方充足。
    // 将锚点上沿虚拟下移，强制判定为向上展开；最终位置仍以真实 anchor.bottom 贴着按钮上方。
    val upwardAnchor = anchorBounds.copy(
        top = anchorBounds.bottom + with(LocalDensity.current) { 800.dp.toPx() },
    )
    GlassDropdownPopup(
        show = show,
        onDismissRequest = onDismiss,
        anchorBounds = upwardAnchor,
        backdrop = backdrop,
        sizing = GlassPopupSizing(
            maxHeight = GlassPopupDefaults.ItemMinHeight * 5 +
                GlassPopupDefaults.ContentPaddingVertical * 2,
        ),
    ) {
        enabled.forEach { plugin ->
            GlassPopupItem(
                text = plugin.displayName,
                selected = plugin.id == currentId,
                onClick = {
                    MusicLibrary.setSearchPluginId(plugin.id)
                    onDismiss()
                },
            )
        }
    }
}
