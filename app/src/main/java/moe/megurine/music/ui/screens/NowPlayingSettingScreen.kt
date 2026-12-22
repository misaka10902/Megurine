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

package moe.megurine.music.ui.screens
import moe.megurine.music.ui.actions.LocalAppActions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.roundToInt
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun TitlePositionRow(backdrop: LayerBackdrop?) {
    val appActions = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    val settings by appActions.library.settings.collectAsStateWithLifecycle()
    val advancedMaterial = LocalAdvancedMaterialEnabled.current

    OverlayDropdownMenu(
        title = "标题位置",
        entry = remember(settings.titleCentered) {
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = "居中",
                        selected = settings.titleCentered,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setTitleCentered(true)
                        },
                    ),
                    DropdownItem(
                        text = "左对齐",
                        selected = !settings.titleCentered,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setTitleCentered(false)
                        },
                    ),
                ),
            )
        },
        backdrop = backdrop?.takeIf { advancedMaterial },
    )
}

@Composable
internal fun LyricsPositionRows(backdrop: LayerBackdrop?) {
    val appActions2 = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    val settings by appActions2.library.settings.collectAsStateWithLifecycle()
    val advancedMaterial = LocalAdvancedMaterialEnabled.current

    OverlayDropdownMenu(
        title = "歌词位置",
        entry = remember(settings.lyricCentered) {
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = "居中",
                        selected = settings.lyricCentered,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions2.library.setLyricCentered(true)
                        },
                    ),
                    DropdownItem(
                        text = "左对齐",
                        selected = !settings.lyricCentered,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions2.library.setLyricCentered(false)
                        },
                    ),
                ),
            )
        },
        backdrop = backdrop?.takeIf { advancedMaterial },
    )
}

@Composable
internal fun LyricsFontRows(dropEmptyTitle: String = "删除歌词中的空白行") {
    val appActions3 = LocalAppActions.current
    val settings by appActions3.library.settings.collectAsStateWithLifecycle()

    SliderPreference(
        value = settings.lyricFontSize,
        onValueChange = { appActions3.library.setLyricFontSize(it) },
        title = "歌词字体大小",
        valueText = "${settings.lyricFontSize.toInt()}sp",
        valueRange = 14f..36f,
        steps = 21,
    )
    SliderPreference(
        value = settings.lyricFontWeight.toFloat(),
        onValueChange = { raw ->
            appActions3.library.setLyricFontWeight(raw.roundToInt())
        },
        title = "歌词字重",
        valueText = "${settings.lyricFontWeight}",
        valueRange = MusicSettings.LYRIC_FONT_WEIGHT_MIN.toFloat()..
            MusicSettings.LYRIC_FONT_WEIGHT_MAX.toFloat(),
        steps = (MusicSettings.LYRIC_FONT_WEIGHT_MAX - MusicSettings.LYRIC_FONT_WEIGHT_MIN) /
            MusicSettings.LYRIC_FONT_WEIGHT_STEP - 1,
        showKeyPoints = true,
    )
    SwitchPreference(
        title = dropEmptyTitle,
        checked = settings.dropEmptyLyricLines,
        onCheckedChange = { appActions3.library.setDropEmptyLyricLines(it) },
    )
}

@Composable
internal fun LyricsTranslationRows(
    translationTitle: String = "歌词翻译",
    includeRomanMode: Boolean = false,
    backdrop: LayerBackdrop? = null,
) {
    val appActions4 = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    val settings by appActions4.library.settings.collectAsStateWithLifecycle()
    val advancedMaterial = LocalAdvancedMaterialEnabled.current

    SwitchPreference(
        title = translationTitle,
        checked = settings.showLyricsTranslation,
        onCheckedChange = {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            appActions4.library.setShowLyricsTranslation(it)
        },
    )
    SwitchPreference(
        title = "显示音译",
        checked = settings.showLyricRoman,
        enabled = settings.showLyricsTranslation,
        onCheckedChange = {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            appActions4.library.setShowLyricRoman(it)
        },
    )
    AnimatedVisibility(
        visible = includeRomanMode && settings.showLyricsTranslation && settings.showLyricRoman,
        modifier = Modifier.fillMaxWidth(),
        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
    ) {
        OverlayDropdownMenu(
            title = "音译显示方式",
            entry = remember(settings.lyricRomanMode) {
                DropdownEntry(
                    items = listOf(
                        DropdownItem(
                            text = "替代翻译行",
                            selected = settings.lyricRomanMode != "parallel",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                appActions4.library.setLyricRomanMode("replace")
                            },
                        ),
                        DropdownItem(
                            text = "并行显示",
                            selected = settings.lyricRomanMode == "parallel",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                appActions4.library.setLyricRomanMode("parallel")
                            },
                        ),
                    ),
                )
            },
            backdrop = if (advancedMaterial) backdrop else null,
        )
    }
}
