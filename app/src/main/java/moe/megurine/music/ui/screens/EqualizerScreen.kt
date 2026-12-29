package moe.megurine.music.ui.screens
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import moe.megurine.music.ui.actions.LocalAppActions
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import moe.megurine.music.music.playback.EqualizerFrequencies
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalSlider
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import moe.megurine.music.ui.theme.AppColors

private val BandLabels = listOf("141", "234", "469", "844", "1.3k", "2.2k", "3.7k", "5.8k", "9k", "13.8k")

private val BandSliderHeight = 224.dp
private val BandRailWidth = 18.dp

private const val FlowmixPackage = "cn.ykload.flowmix"

@Composable
fun EqualizerScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val appActions = LocalAppActions.current
    val context = LocalContext.current
    val settings by appActions.library.settings.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val resetInteraction = remember { MutableInteractionSource() }
    val advancedMaterial = LocalAdvancedMaterialEnabled.current

    SettingsPage(
        title = "均衡器",
        onBack = onBack,
        backdrop = backdrop,
        topPadding = 0.dp,
    ) {
                SettingsSection(
                    title = "均衡器调节",
                    titleTrailing = {
                        Text(
                            text = "重置",
                            style = MiuixTheme.textStyles.subtitle,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    interactionSource = resetInteraction,
                                    indication = null,
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    appActions.library.resetEqualizer()
                                }
                                .padding(start = 12.dp, top = 6.dp, end = 16.dp, bottom = 6.dp),
                        )
                    },
                ) {
                    CompositionLocalProvider(LocalOverscrollFactory provides null) {
                        GlassScrollableTabRow(
                            tabs = MusicSettings.EQUALIZER_PRESET_TABS,
                            selectedIndex = settings.equalizerPreset,
                            onSelect = { index ->
                                if (index != settings.equalizerPreset) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    appActions.library.selectEqualizerPreset(index)
                                }
                            },
                            backdrop = if (advancedMaterial) backdrop else null,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .overScrollHorizontal(),
                            colors = GlassTabRowDefaults.primaryColors(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        EqualizerFrequencies.forEachIndexed { band, _ ->
                            val gain = settings.equalizerGains.getOrElse(band) { 0f }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                EqualizerBandSlider(
                                    gain = gain,
                                    onGainChange = { appActions.library.setEqualizerGain(band, it) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(BandSliderHeight),
                                )
                                Text(
                                    text = BandLabels[band],
                                    modifier = Modifier.padding(top = 4.dp),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    textAlign = TextAlign.Center,
                                    style = MiuixTheme.textStyles.footnote2,
                                    maxLines = 1,
                                )
                                Text(
                                    text = gainLabel(gain),
                                    modifier = Modifier.padding(top = 4.dp),
                                    textAlign = TextAlign.Center,
                                    style = MiuixTheme.textStyles.footnote2,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                SettingsSection {
                    ArrowPreference(
                        title = "在 Flowmix 中定制个性化调音",
                        onClick = { openFlowmix(context) },
                    )
                }
    }
}

private fun openFlowmix(context: Context) {
    val pm = context.packageManager
    val installed = runCatching {
        pm.getPackageInfo(FlowmixPackage, PackageManager.PackageInfoFlags.of(0))
    }.isSuccess
    if (!installed) {
        Toast.makeText(context, "还没有安装 Flowmix", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = pm.getLaunchIntentForPackage(FlowmixPackage)
        ?: Intent().setComponent(
            ComponentName(FlowmixPackage, "$FlowmixPackage.MainActivity"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, "无法启动 Flowmix", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun EqualizerBandSlider(
    gain: Float,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier.drawBehind {
            val trackWidth = BandRailWidth.toPx().coerceAtMost(size.width)
            val radius = trackWidth / 2f
            val limit = MusicSettings.EQUALIZER_GAIN_LIMIT
            val travel = ((size.height - trackWidth) / 2f).coerceAtLeast(0f)
            val position = center.y - gain.coerceIn(-limit, limit) / limit * travel
            val left = center.x - radius
            val corners = CornerRadius(radius)
            drawRoundRect(
                color = colors.sliderBackground,
                topLeft = Offset(left, 0f),
                size = Size(trackWidth, size.height),
                cornerRadius = corners,
            )
            drawRoundRect(
                color = colors.primary,
                topLeft = Offset(left, minOf(position, center.y) - radius),
                size = Size(trackWidth, abs(position - center.y) + trackWidth),
                cornerRadius = corners,
            )
            if (gain != 0f) {
                drawCircle(colors.onPrimary.copy(alpha = 0.45f), 1.5.dp.toPx(), center)
            }
            drawCircle(colors.onPrimary, radius * 0.72f, Offset(center.x, position))
        },
        contentAlignment = Alignment.Center,
    ) {
        VerticalSlider(
            value = gain,
            onValueChange = onGainChange,
            modifier = Modifier.fillMaxSize(),
            valueRange = -MusicSettings.EQUALIZER_GAIN_LIMIT..MusicSettings.EQUALIZER_GAIN_LIMIT,
            width = BandRailWidth,
            steps = 23,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            colors = SliderDefaults.sliderColors(
                foregroundColor = AppColors.Transparent,
                backgroundColor = AppColors.Transparent,
                thumbColor = AppColors.Transparent,
            ),
        )
    }
}

private fun gainLabel(gain: Float): String {
    val halfSteps = (gain * 2).roundToInt()
    val decibels = if (halfSteps % 2 == 0) {
        (halfSteps / 2).toString()
    } else {
        (halfSteps / 2f).toString()
    }
    return if (halfSteps > 0) "+$decibels" else decibels
}
