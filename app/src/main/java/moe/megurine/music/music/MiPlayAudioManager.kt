package moe.megurine.music.music

import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build

/**
 * 小米妙播「应用侧服务管理类」，按澎湃OS 官方《开发指南（音频）》(pId=1944) 的 API 契约
 * 以源码形式集成在本项目内。
 *
 * 为什么是「源码集成」而不是 Gradle 依赖：文档里的 Maven 坐标 `com.mi.milink:miplay-open-sdk:1.0.0`
 * 只发布在小米内网仓（文档中仓库地址是占位符 `xxxxx/仓库地址`），Maven Central 与阿里云公共仓
 * 都没有该 artifact（均 404），无法作为编译期依赖引入。因此把文档给出的类名、方法名、
 * 构造方式、返回值语义原样落地到本文件，调用方直接强类型调用，不再在业务代码里拼反射字符串。
 *
 * 与文档一一对应的 API：
 *  - `supportMiPlay(context)`：查询本机是否支持妙播服务（不支持返回 false）；
 *  - `MiPlayAudioManager(context)`：创建管理实例；
 *  - `openRoutePicker()`：打开设备选择页，返回 0 成功 / -1 本机妙播服务不支持 / -2 调用方无权限；
 *  - `release()`：释放资源，退出相关页面时调用（见 `MainActivity.onDestroy`）。
 *
 * 传输层（按顺序尝试，任意一级成功即返回）：
 *  1. 系统自带的妙播 SDK：部分机型把妙播类通过 `<uses-library>` 暴露给应用，此时走官方接口；
 *  2. 显式拉起 `miui.systemui.plugin/miui.systemui.miplay.MiPlayDetailActivity`（妙播设备页）。
 *     这条路径来自椒盐音乐 APK 的反汇编验证：它不集成 SDK、不声明 queries，只靠显式组件启动；
 *  3. 系统「媒体输出」面板 `MediaRouter2.showSystemOutputSwitcher()`（Android 14+）。
 */
class MiPlayAudioManager private constructor(private val context: Context) {

    companion object {
        /** 成功打开设备选择页。 */
        const val RESULT_OK = 0

        /** 本机妙播服务不支持。 */
        const val RESULT_UNSUPPORTED = -1

        /** 调用方无权限。 */
        const val RESULT_NO_PERMISSION = -2

        /** 妙播设备页宿主（systemui 插件包），与椒盐音乐反汇编所见一致。 */
        private const val MiPlayHostPackage = "miui.systemui.plugin"

        /** 妙播设备详情页。 */
        private const val MiPlayDetailActivity = "miui.systemui.miplay.MiPlayDetailActivity"

        private var shared: MiPlayAudioManager? = null

        /** `public static boolean supportMiPlay(Context context)`：本机是否支持妙播服务。 */
        @JvmStatic
        fun supportMiPlay(context: Context): Boolean = MiPlaySdkBridge.supported(context)

        /** 单例复用：妙播侧持有与服务的连接，反复 new 会重复建连。 */
        @JvmStatic
        fun create(context: Context): MiPlayAudioManager =
            shared ?: MiPlayAudioManager(context.applicationContext).also { shared = it }

        /** 退出相关页面时释放（`MainActivity.onDestroy` 调用）。 */
        @JvmStatic
        fun releaseShared() {
            shared?.release()
            shared = null
        }
    }

    /** `public int openRoutePicker()`：打开设备选择页面。 */
    fun openRoutePicker(): Int {
        MiPlaySdkBridge.openRoutePicker(context)?.let { return it }

        // 一级（实机可用）：直接拉起系统里妙播的设备详情页。
        // 这条路径是从椒盐音乐（Salt Player）的 APK 反汇编里得到验证的：
        // 它不集成妙播 SDK、不申请权限、也不在清单里声明 queries，
        // 只用显式 ComponentName + FLAG_ACTIVITY_NEW_TASK 启动
        // `miui.systemui.plugin/miui.systemui.miplay.MiPlayDetailActivity`，真机可直接进入妙播设备页。
        if (openMiPlayDetail()) return RESULT_OK

        // 二级：系统「媒体输出」面板（妙播设备就在其中）。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return RESULT_UNSUPPORTED
        }
        val opened = runCatching {
            MediaRouter2.getInstance(context).showSystemOutputSwitcher()
        }.getOrDefault(false)
        return if (opened) RESULT_OK else RESULT_UNSUPPORTED
    }

    /**
     * 显式启动妙播设备页。组件不存在（非小米设备）时 startActivity 抛 ActivityNotFoundException，
     * 由 runCatching 接住返回 false，交给下一级。
     */
    private fun openMiPlayDetail(): Boolean = runCatching {
        val intent = Intent().apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            setClassName(MiPlayHostPackage, MiPlayDetailActivity)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    /** `public void release()`：释放资源；未创建连接时为空操作。 */
    fun release() {
        MiPlaySdkBridge.release()
    }
}

/**
 * 系统自带的妙播实现绑定。
 *
 * 妙播 SDK 的类不在本 APK 的编译期 classpath 上（见类注释），所以这一层是唯一做动态查找的地方；
 * 拿到类之后的方法调用全部按文档签名固定下来，业务侧只看到 [MiPlayAudioManager] 的强类型 API。
 * 将来若把 SDK 的 jar 放进 `app/libs`，只需把本文件里的查找换成直接构造即可。
 */
private object MiPlaySdkBridge {

    /** 文档只写了类名，不同 SDK 版本包名不同，按可能性逐个尝试，命中即缓存。 */
    private val ManagerClasses = listOf(
        "com.miui.miplay.audio.api.MiPlayAudioManager",
        "com.miui.miplay.audio.api.MiplayAudioManager",
        "com.mi.milink.miplay.audio.api.MiPlayAudioManager",
    )

    private var managerClass: Class<*>? = null
    private var manager: Any? = null
    private var resolved = false

    fun supported(context: Context): Boolean {
        val clazz = resolve() ?: return false
        return runCatching {
            clazz.getMethod("supportMiPlay", Context::class.java)
                .invoke(null, context.applicationContext) as? Boolean ?: false
        }.getOrDefault(false)
    }

    /** 打开设备选择页；返回 null 表示这一级不可用，交给下一级。 */
    fun openRoutePicker(context: Context): Int? {
        val clazz = resolve() ?: return null
        return runCatching {
            if (!supported(context)) return null
            val instance = manager ?: newManager(clazz, context).also { manager = it }
            val code = clazz.getMethod("openRoutePicker").invoke(instance) as? Int
            if (code == MiPlayAudioManager.RESULT_OK) code else null
        }.getOrNull()
    }

    fun release() {
        val instance = manager ?: return
        val clazz = managerClass
        manager = null
        if (clazz == null) return
        val _ = runCatching { clazz.getMethod("release").invoke(instance) }
    }

    private fun resolve(): Class<*>? {
        managerClass?.let { return it }
        if (resolved) return null
        resolved = true
        for (name in ManagerClasses) {
            val found = runCatching { Class.forName(name) }.getOrNull() ?: continue
            managerClass = found
            return found
        }
        return null
    }

    /** 文档示例是单参构造 `new MiplayAudioManager(context)`；另有 `(Context, String ref)` 版本。 */
    private fun newManager(clazz: Class<*>, context: Context): Any {
        val app = context.applicationContext
        val singleArg = runCatching { clazz.getConstructor(Context::class.java) }.getOrNull()
        if (singleArg != null) return singleArg.newInstance(app)
        return clazz.getConstructor(Context::class.java, String::class.java)
            .newInstance(app, context.packageName)
    }
}
