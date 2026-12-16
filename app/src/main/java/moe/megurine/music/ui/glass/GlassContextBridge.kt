package moe.megurine.music.ui.glass

/**
 * Miuix 的 LocalGlassHeaderContext 在 Kotlin 侧是 internal，JVM 侧是 public getter。
 * 通过反射取得该 CompositionLocal，供曲库页屏蔽玻璃顶栏上下文。
 */
internal val localGlassTopAppBarContext: Any? by lazy {
    Class.forName("top.yukonga.miuix.kmp.glass.internal.GlassHeaderContextKt")
        .getMethod("getLocalGlassHeaderContext")
        .invoke(null)
}
