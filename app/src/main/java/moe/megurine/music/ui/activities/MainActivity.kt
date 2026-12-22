/*
 * Copyright 2026 Megurine
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package moe.megurine.music.ui.activities
import moe.megurine.music.ui.actions.AppActions
import moe.megurine.music.ui.actions.LocalAppActions
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import moe.megurine.music.music.playback.MiPlayAudioManager
import moe.megurine.music.music.store.CoverLoader
import moe.megurine.music.music.store.WallpaperManager
import moe.megurine.music.ui.theme.MegurineTheme
import moe.megurine.music.ui.utils.WindowFocusState
import moe.megurine.music.ui.utils.applyThemeAwareSystemBars
import android.graphics.Color as AndroidColor

private const val LaunchPrefs = "launch"
private const val KeyNotificationRequested = "notification_requested"

private fun Context.shouldRequestNotificationPermission(): Boolean {
    val prefs = applicationContext.getSharedPreferences(LaunchPrefs, Context.MODE_PRIVATE)
    if (prefs.getBoolean(KeyNotificationRequested, false)) return false
    prefs.edit().putBoolean(KeyNotificationRequested, true).apply()
    val granted = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
    if (granted) return false
    return runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        info.firstInstallTime == info.lastUpdateTime
    }.getOrDefault(false)
}

class MainActivity : ComponentActivity() {
    private lateinit var appActions: AppActions
    companion object {
        val pendingOpenUris = MutableStateFlow<List<String>>(emptyList())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        applyThemeAwareSystemBars()
        WallpaperManager.init(this)
        captureOpenIntent(intent)
        setContent {
            MegurineTheme {
                appActions = LocalAppActions.current
                val context = LocalContext.current
                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { }
                LaunchedEffect(Unit) {
                    if (context.shouldRequestNotificationPermission()) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                MegurineApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOpenIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        WindowFocusState.focused = hasFocus
        super.onWindowFocusChanged(hasFocus)
    }

    @Suppress("DEPRECATION")
    private fun captureOpenIntent(intent: Intent?) {
        if (intent == null) return
        val uris = buildList {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data?.let { add(it.toString()) }
                Intent.ACTION_SEND ->
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { add(it.toString()) }
                Intent.ACTION_SEND_MULTIPLE ->
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                        ?.forEach { add(it.toString()) }
            }
        }
        if (uris.isNotEmpty()) pendingOpenUris.value = uris
    }

    override fun onStop() {
        appActions.playback.saveSession()
        super.onStop()
    }

    override fun onDestroy() {
        MiPlayAudioManager.releaseShared()
        CoverLoader.clearPinned()
        super.onDestroy()
    }
}
