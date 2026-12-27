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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
private const val KeyBluetoothRequested = "bluetooth_requested"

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

private fun Context.shouldRequestBluetoothPermission(): Boolean {
    val prefs = applicationContext.getSharedPreferences(LaunchPrefs, Context.MODE_PRIVATE)
    if (prefs.getBoolean(KeyBluetoothRequested, false)) return false
    prefs.edit().putBoolean(KeyBluetoothRequested, true).apply()
    return ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.BLUETOOTH_CONNECT,
    ) != PackageManager.PERMISSION_GRANTED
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
                var requestBluetooth by remember { mutableStateOf(false) }
                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { requestBluetooth = true }
                val bluetoothLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { }
                LaunchedEffect(Unit) {
                    if (context.shouldRequestNotificationPermission()) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        requestBluetooth = true
                    }
                }
                LaunchedEffect(requestBluetooth) {
                    if (requestBluetooth && context.shouldRequestBluetoothPermission()) {
                        bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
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
