package moe.megurine.music.ui.oobe

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

object OobePolicy {

    const val ContentRevision = 1

    fun requiredKey(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return "${PackageInfoCompat.getLongVersionCode(info)}@$ContentRevision"
    }

    val steps: List<OobeStep> = listOf(OobeStep.Welcome)
}

enum class OobeStep {
    Welcome,
}

class OobeStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun shouldShow(): Boolean = prefs.getString(KEY_COMPLETED, null) != OobePolicy.requiredKey(appContext)

    fun markCompleted() {
        prefs.edit().putString(KEY_COMPLETED, OobePolicy.requiredKey(appContext)).apply()
    }

    private companion object {
        const val PREFS = "oobe"
        const val KEY_COMPLETED = "completed_version"
    }
}
