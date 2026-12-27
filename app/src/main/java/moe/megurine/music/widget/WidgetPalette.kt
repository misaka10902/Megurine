package moe.megurine.music.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

internal data class WidgetContainerColors(val background: Color, val foreground: Color)

internal fun widgetContainerColors(seed: Color, dark: Boolean): WidgetContainerColors =
    if (dark) {
        WidgetContainerColors(
            background = lerp(seed, Color(0xFF000000), 0.72f),
            foreground = lerp(seed, Color(0xFFFFFFFF), 0.74f),
        )
    } else {
        WidgetContainerColors(
            background = lerp(seed, Color(0xFFFFFFFF), 0.82f),
            foreground = lerp(seed, Color(0xFF000000), 0.60f),
        )
    }
