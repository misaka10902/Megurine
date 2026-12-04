package moe.megurine.music.ui.oobe

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/**
 * OOBE（首次启动引导）的配置与状态。
 *
 * 现在的 OOBE 只有一页欢迎页。以后要加步骤（音源选择、权限说明、条款确认…）时**只改这个文件**：
 *
 *  1. 在 [OobeStep] 里加一项；
 *  2. 在 `OobeHost` 的 `when` 里接上对应的页面；
 *  3. 把它按顺序加进 [OobePolicy.steps]。
 *
 * 展示时机、完成标记、持久化都不用动：`OobeHost` 会按 [OobePolicy.steps] 依次渲染，
 * 最后一页完成时才写完成标记。
 */
object OobePolicy {

    /**
     * 内容版本。想「让所有已完成过的用户再看一次」时把这个数字加一
     * （例如条款更新、引导流程改版）。
     */
    const val ContentRevision = 1

    /**
     * 展示闸门：安装后首次启动、以及每次版本升级后的首次启动都会出现。
     *
     * 之所以带上 versionCode，是因为需求是「安装或更新后首次启动」；
     * 如果哪天只想在全新安装时出现，把这里改成常量 `"install@$ContentRevision"` 即可。
     */
    fun requiredKey(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return "${PackageInfoCompat.getLongVersionCode(info)}@$ContentRevision"
    }

    /** 依次展示的步骤。第一项就是欢迎页。 */
    val steps: List<OobeStep> = listOf(OobeStep.Welcome)
}

/** OOBE 的步骤。加步骤时在这里补一项（见 [OobePolicy] 的说明）。 */
enum class OobeStep {
    Welcome,
}

/**
 * OOBE 完成状态。
 *
 * 记的是「用户看过哪个版本的引导」，而不是一个布尔值：
 * 版本升级或 [OobePolicy.ContentRevision] 变化后，比较结果自然不等，欢迎页会再出现一次。
 */
class OobeStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 这次启动是否需要展示 OOBE。 */
    fun shouldShow(): Boolean = prefs.getString(KEY_COMPLETED, null) != OobePolicy.requiredKey(appContext)

    /** 全部步骤走完后调用，之后同一版本不再出现。 */
    fun markCompleted() {
        prefs.edit().putString(KEY_COMPLETED, OobePolicy.requiredKey(appContext)).apply()
    }

    private companion object {
        const val PREFS = "oobe"
        const val KEY_COMPLETED = "completed_version"
    }
}
