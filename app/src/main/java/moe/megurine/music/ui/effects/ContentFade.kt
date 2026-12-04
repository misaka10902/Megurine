package moe.megurine.music.ui.effects

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** 淡入淡出统一时长（毫秒），取自歌单页「删除全部歌单」的渐隐。 */
const val ContentFadeMillis = 280

/**
 * 页面内容淡入淡出的统一状态机。
 *
 * 基准是歌单页「删除全部歌单」：旧内容先 `280ms` 渐隐，随后替换为空状态并立即显形。
 * 所有需要「内容整体消失 / 整体换序」的页面都走这里，不要再各写一份 `Animatable`。
 *
 * 状态只持有「当前要绘制的内容快照」[shown]，数据源变化通过 [accept] 推进；
 * 透明度 [alpha] 供 `graphicsLayer` 读取，动画期间只触发重绘，不触发重组。
 */
@Stable
class ContentFadeState<T> internal constructor(initial: List<T>) {

    /** 当前应当绘制的内容快照：清空时会延迟到渐隐结束才替换，旧内容不会闪断。 */
    var shown: List<T> by mutableStateOf(initial)
        private set

    private val anim = Animatable(1f)

    /** 正在渐隐到空：此期间任何非空数据源都不许把旧内容闪回来。 */
    private var clearing = false
    private var pending: List<T>? = null

    /** 供 `graphicsLayer` 读取的透明度。 */
    val alpha: Float get() = anim.value

    /**
     * 数据源变化时调用。
     *
     * - 非空：直接同步快照并保证可见；
     * - 变空：旧内容渐隐 → 切换快照 → 立即显形（基准行为）；
     * - 本来就是空：把透明度归位（上一轮渐隐可能被打断）。
     */
    suspend fun accept(next: List<T>) {
        if (clearing) {
            // 删除逐首提交时 StateFlow 可能短暂回退到旧列表；
            // 渐隐期间直接接受它会造成「删空后又闪回删除前页面」。
            if (next.isNotEmpty()) pending = next
            return
        }
        if (next.isNotEmpty()) {
            shown = next
            anim.snapTo(1f)
            return
        }
        if (shown.isEmpty()) {
            anim.snapTo(1f)
            return
        }
        clearing = true
        val previous = shown
        anim.snapTo(1f)
        anim.animateTo(0f, tween(ContentFadeMillis, easing = FastOutSlowInEasing))
        shown = next
        anim.snapTo(1f)
        clearing = false
        pending?.let { restored ->
            // 只有与渐隐前不同的内容才是真正的新数据；相同列表是删除过程的回退。
            if (restored != previous) {
                shown = restored
                anim.snapTo(1f)
            }
        }
        pending = null
    }

    /** 内容整体换序（排序、换页）：瞬间归零后淡入，不会看到旧排列被逐项挪动。 */
    suspend fun blink() {
        anim.snapTo(0f)
        anim.animateTo(1f, tween(ContentFadeMillis, easing = FastOutSlowInEasing))
    }
}

/** 绑定到一份列表数据源的状态机，数据变化自动推进 [ContentFadeState.accept]。 */
@Composable
fun <T> rememberContentFade(source: List<T>): ContentFadeState<T> {
    val state = remember { ContentFadeState(source) }
    LaunchedEffect(source) { state.accept(source) }
    return state
}

/** 把状态机的透明度挂到任意一层容器上。 */
fun Modifier.contentFade(state: ContentFadeState<*>): Modifier =
    graphicsLayer { alpha = state.alpha }

/**
 * 内容整体切换的交叉过渡，与 [ContentFadeState] 同一套时长与缓动。
 *
 * 供 `AnimatedContent` 这类需要两段内容同时在场的切换复用（搜索页 历史 / 加载 / 结果 三个阶段），
 * 避免再出现第二套 240／160ms 的手感。
 */
fun contentCrossfade(): ContentTransform =
    fadeIn(tween(ContentFadeMillis, easing = FastOutSlowInEasing)) togetherWith
        fadeOut(tween(ContentFadeMillis, easing = FastOutSlowInEasing))
