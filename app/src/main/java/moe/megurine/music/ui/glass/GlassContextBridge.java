package moe.megurine.music.ui.glass;

import top.yukonga.miuix.kmp.glass.GlassTopAppBarKt;

/**
 * Kotlin 里 {@code LocalGlassTopAppBarContext} 标记为 internal，但其 JVM getter 是 public 的。
 * 用 Java 桥接取回该 CompositionLocal，供 app 内把顶栏上下文置空，
 * 让 GlassTabRow 恒走页面 backdrop 的模糊分支（与搜索结果页一致）。
 */
public final class GlassContextBridge {
    private GlassContextBridge() {
    }

    public static Object localGlassTopAppBarContext() {
        return GlassTopAppBarKt.getLocalGlassTopAppBarContext();
    }
}
