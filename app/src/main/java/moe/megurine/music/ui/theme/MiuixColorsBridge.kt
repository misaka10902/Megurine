package moe.megurine.music.ui.theme

import androidx.compose.runtime.ProvidableCompositionLocal
import top.yukonga.miuix.kmp.theme.Colors

/**
 * Miuix 的 LocalColors 在 Kotlin 侧是 internal，JVM 侧是 public getter。
 * 通过反射取得同一个 CompositionLocal，才能逐帧替换颜色并触发重组。
 */
internal val miuixLocalColors: ProvidableCompositionLocal<Colors> by lazy {
    @Suppress("UNCHECKED_CAST")
    (Class.forName("top.yukonga.miuix.kmp.theme.ColorsKt")
        .getMethod("getLocalColors")
        .invoke(null) as ProvidableCompositionLocal<Colors>)
}
