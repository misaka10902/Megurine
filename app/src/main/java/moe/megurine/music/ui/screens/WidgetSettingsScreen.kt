package moe.megurine.music.ui.screens

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.megurine.music.R
import moe.megurine.music.widget.WidgetPinResult
import moe.megurine.music.widget.WidgetStyle
import moe.megurine.music.widget.requestPlaybackWidget
import moe.megurine.music.widget.widgetAppDetailsIntent
import moe.megurine.music.widget.xiaomiWidgetPermissionIntent
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
fun WidgetSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val context = LocalContext.current
    var pendingStyle by rememberSaveable { mutableStateOf<WidgetStyle?>(null) }
    fun showRequestResult(result: WidgetPinResult) {
        val message = when (result) {
            WidgetPinResult.REQUESTED -> return
            WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED -> R.string.widget_shortcut_permission_required
            WidgetPinResult.UNAVAILABLE -> R.string.widget_add_unavailable
        }
        Toast.makeText(context, context.getString(message), Toast.LENGTH_LONG).show()
    }
    val permissionEditor = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val style = pendingStyle ?: return@rememberLauncherForActivityResult
        pendingStyle = null
        showRequestResult(requestPlaybackWidget(context, style))
    }
    fun addWidget(style: WidgetStyle) {
        val result = requestPlaybackWidget(context, style)
        if (result != WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED) {
            showRequestResult(result)
            return
        }
        pendingStyle = style
        for (intent in listOf(xiaomiWidgetPermissionIntent(context), widgetAppDetailsIntent(context))) {
            try {
                permissionEditor.launch(intent)
                Toast.makeText(
                    context,
                    context.getString(R.string.widget_shortcut_permission_required),
                    Toast.LENGTH_LONG,
                ).show()
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        pendingStyle = null
        showRequestResult(result)
    }

    SettingsPage(
        title = stringResource(R.string.settings_widgets_title),
        onBack = onBack,
        backdrop = backdrop,
    ) {
        SettingsSection {
            ArrowPreference(
                title = stringResource(R.string.widget_add_size, 2, 1),
                onClick = { addWidget(WidgetStyle.MINI) },
            )
            ArrowPreference(
                title = stringResource(R.string.widget_add_size, 2, 2),
                onClick = { addWidget(WidgetStyle.COMPACT) },
            )
            ArrowPreference(
                title = stringResource(R.string.widget_add_size, 4, 2),
                onClick = { addWidget(WidgetStyle.WIDE) },
            )
        }
    }
}
